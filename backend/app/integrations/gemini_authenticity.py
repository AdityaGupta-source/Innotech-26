"""
Gemini AI integration service for the Product Authenticity Checker.

Handles:
- Generating product-specific seller questions
- Analysing uploaded evidence and producing an authenticity assessment
"""

import asyncio
import base64
import binascii
import json
import logging
import re
from typing import Any

from app.core.config import settings
from app.schemas.authenticity import (
    AuthenticityStatus,
    SellerQuestion,
    UncertainItem,
    VerifiedItem,
)

logger = logging.getLogger(__name__)


def _get_model(model_name: str | None = None) -> Any:
    """Create a Gemini model only when an analysis request is made."""
    if not settings.gemini_api_key:
        raise RuntimeError("Gemini analysis is not configured.")

    try:
        import google.generativeai as genai
    except ImportError as error:
        raise RuntimeError("The Gemini client dependency is not installed.") from error

    genai.configure(api_key=settings.gemini_api_key, transport="rest")
    return genai.GenerativeModel(model_name or settings.gemini_model)


async def generate_content_with_fallback(contents: Any, timeout: float = 40.0) -> Any:
    """
    Generate content with an automatic multi-model fallback cascade.
    If the primary model is throttled, rate-limited, or unavailable,
    it automatically falls back to subsequent models in order.
    """
    candidates = settings.gemini_model_candidates
    last_error: Exception | None = None

    for model_name in candidates:
        try:
            try:
                model = _get_model(model_name)
            except TypeError:
                model = _get_model()
            # With transport="rest" the SDK's generate_content_async returns a plain response
            # object, which cannot be awaited and made every candidate fail. Run the
            # synchronous REST call in a worker thread instead.
            if hasattr(model, "generate_content"):
                call = asyncio.to_thread(model.generate_content, contents)
            else:
                call = model.generate_content_async(contents)
            if timeout:
                return await asyncio.wait_for(call, timeout=timeout)
            return await call
        except Exception as error:
            logger.warning(
                "Gemini model '%s' failed (%s: %s). Trying next fallback candidate...",
                model_name,
                type(error).__name__,
                error,
            )
            last_error = error

    raise RuntimeError(
        f"All configured Gemini models failed ({candidates}). Last error: {last_error}"
    ) from last_error


def _extract_json(text: str) -> str:
    """Extract first JSON block from Gemini's response (strips markdown fences)."""
    match = re.search(r"```(?:json)?\s*([\s\S]+?)```", text)
    if match:
        return match.group(1).strip()
    # Try to find raw JSON object/array
    match = re.search(r"(\{[\s\S]+\}|\[[\s\S]+\])", text)
    if match:
        return match.group(1).strip()
    return text.strip()


# ── Seller Questions ───────────────────────────────────────────────────────────

_QUESTIONS_PROMPT = """
You are an expert consumer-protection advisor helping tourists verify product authenticity.

Product: {product_name}
Category: {product_category}
Seller's claims: {seller_claim}

Generate 4-6 specific, practical questions a buyer should ask the seller to verify the authenticity
of this product. For each question explain the expected honest answer, warning signs that suggest
misrepresentation, and any further verification steps if needed.

Use simple, friendly, everyday English. Keep sentences short and avoid legal or technical jargon
unless you explain it in plain words.

Respond ONLY with a valid JSON array. No prose, no markdown fences. Example format:
[
  {{
    "question": "...",
    "expected_answer": "...",
    "warning_signs": "...",
    "further_verification": "..."
  }}
]
"""


async def generate_seller_questions(
    product_name: str,
    product_category: str | None,
    seller_claim: str | None,
) -> list[SellerQuestion]:
    prompt = _QUESTIONS_PROMPT.format(
        product_name=product_name,
        product_category=product_category or "Not specified",
        seller_claim=seller_claim or "No specific claims provided",
    )
    response = await generate_content_with_fallback(prompt)
    raw = _extract_json(response.text)
    data = json.loads(raw)
    return [SellerQuestion(**item) for item in data]


# ── Authenticity Analysis ──────────────────────────────────────────────────────

_ANALYSIS_PROMPT = """
You are an expert consumer-protection advisor helping a tourist assess product authenticity.

Product: {product_name}
Category: {product_category}
Seller's claims: {seller_claim}

Evidence provided by the seller (text extracted from uploaded documents/images):
{evidence_text}

Analyse the evidence carefully. Use simple, friendly, everyday English with short sentences. Avoid
legal or technical jargon unless you explain it in plain words. Apply these rules strictly:
- Do NOT invent certificate records or verification results that are not in the evidence.
- A photograph alone cannot reliably prove authenticity.
- A missing certificate does NOT automatically mean the product is fake.
- An inaccessible verification website does NOT mean the product is fake.
- Do NOT present an unsupported numerical authenticity percentage.
- Distinguish clearly between what is verified, suspicious, and merely unverified.

Determine the overall status (one of: verified, suspicious, unverified, verification_unavailable).
- verified: a specific claim is supported by the evidence provided.
- suspicious: specific inconsistencies or red flags exist.
- unverified: insufficient evidence to establish the claim.
- verification_unavailable: the relevant verification service or source could not be accessed.

Respond ONLY with valid JSON, no markdown fences, no prose:
{{
  "overall_status": "...",
  "ai_summary": "2-3 sentence plain-language summary for the tourist",
  "verified_items": [
    {{"claim": "...", "finding": "..."}}
  ],
  "uncertain_items": [
    {{"claim": "...", "reason": "..."}}
  ],
  "next_steps": "Plain-language advice on what the tourist should do next"
}}
"""


MAX_MEDIA_BYTES = 6 * 1024 * 1024
MAX_TOTAL_MEDIA_BYTES = 12 * 1024 * 1024


def _build_model_contents(
    prompt: str,
    media_parts: list[tuple[str, str]] | None,
) -> str | list[Any]:
    """Build Gemini content while ignoring unsupported or malformed user attachments."""
    if not media_parts:
        return prompt

    contents: list[Any] = [prompt]
    total_bytes = 0
    for mime_type, encoded in media_parts:
        if not (mime_type.startswith("image/") or mime_type == "application/pdf"):
            continue
        try:
            decoded = base64.b64decode(encoded, validate=True)
        except (ValueError, binascii.Error):
            continue
        if not decoded or len(decoded) > MAX_MEDIA_BYTES:
            continue
        if total_bytes + len(decoded) > MAX_TOTAL_MEDIA_BYTES:
            break
        contents.append({"mime_type": mime_type, "data": decoded})
        total_bytes += len(decoded)
    return contents


async def analyse_authenticity(
    product_name: str,
    product_category: str | None,
    seller_claim: str | None,
    evidence_texts: list[str],
    media_parts: list[tuple[str, str]] | None = None,
) -> dict:
    evidence_block = "\n\n".join(evidence_texts) if evidence_texts else "No evidence uploaded yet."
    prompt = _ANALYSIS_PROMPT.format(
        product_name=product_name,
        product_category=product_category or "Not specified",
        seller_claim=seller_claim or "No specific claims provided",
        evidence_text=evidence_block,
    )
    response = await generate_content_with_fallback(_build_model_contents(prompt, media_parts))
    raw = _extract_json(response.text)
    data = json.loads(raw)

    # This integration does not query an independent trusted registry yet. Never expose a
    # model-only VERIFIED result as fact; preserve the observations as uncertainty instead.
    if data.get("overall_status") == "verified":
        model_verified_items = data.get("verified_items")
        if not isinstance(model_verified_items, list):
            model_verified_items = []
        data["overall_status"] = "unverified"
        data["verified_items"] = []
        if not isinstance(data.get("uncertain_items"), list):
            data["uncertain_items"] = []
        data["uncertain_items"].extend(
            {
                "claim": item.get("claim", "Claim from the seller"),
                "reason": (
                    "The model found supporting signs, but no trusted external source was checked."
                ),
            }
            for item in model_verified_items
            if isinstance(item, dict)
        )

    # Validate status value
    valid_statuses: list[AuthenticityStatus] = [
        "verified",
        "suspicious",
        "unverified",
        "verification_unavailable",
    ]
    if data.get("overall_status") not in valid_statuses:
        data["overall_status"] = "unverified"

    # Ensure lists exist
    if not isinstance(data.get("verified_items"), list):
        data["verified_items"] = []
    if not isinstance(data.get("uncertain_items"), list):
        data["uncertain_items"] = []

    # Parse into typed objects for validation
    data["verified_items"] = [VerifiedItem(**i) for i in data["verified_items"]]
    data["uncertain_items"] = [UncertainItem(**i) for i in data["uncertain_items"]]

    return data
