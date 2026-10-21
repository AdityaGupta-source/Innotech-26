"""
RAG Conversational Engine for Product Authenticity Verification.
Combines Gemini multimodal AI with grounded official standards from knowledge_base.py.
Prevents hallucination by enforcing citations of official Indian regulatory sources.
"""

import base64
import json
import re
from typing import Any, List, Optional
from pydantic import BaseModel

from app.core.config import settings
from app.rag.knowledge_base import RegulatoryStandard, retrieve_standards_for_product


class ChatMessage(BaseModel):
    role: str  # "user" or "assistant"
    text: str
    image_base64: Optional[str] = None
    image_mime_type: Optional[str] = None


class VerificationStage(BaseModel):
    stage_name: str  # "TRIAGE", "VENDOR_INTERROGATION", "EVIDENCE_REQUEST", "FINAL_ASSESSMENT"
    overall_status: str  # "INVESTIGATING", "VERIFIED", "SUSPICIOUS", "UNVERIFIED"
    governing_body: str
    required_certificate_or_mark: str
    is_mandatory: bool
    official_verification_url: str
    suggested_seller_questions: List[dict]
    requested_evidence_prompt: Optional[str] = None
    red_flags_detected: List[str] = []


class ChatResponse(BaseModel):
    reply_text: str
    stage: VerificationStage


def _get_gemini_model():
    if not settings.gemini_api_key:
        raise RuntimeError("GEMINI_API_KEY is not configured in backend .env.")
    try:
        import google.generativeai as genai
    except ImportError as exc:
        raise RuntimeError("google.generativeai dependency is not installed.") from exc

    genai.configure(api_key=settings.gemini_api_key)
    return genai.GenerativeModel(settings.gemini_model)


def _extract_json_block(text: str) -> dict:
    match = re.search(r"```(?:json)?\s*([\s\S]+?)```", text)
    if match:
        content = match.group(1).strip()
    else:
        match = re.search(r"(\{[\s\S]+\})", text)
        content = match.group(1).strip() if match else text.strip()

    try:
        return json.loads(content)
    except json.JSONDecodeError:
        return {}


async def start_authenticity_chat(
    product_image_base64: Optional[str],
    product_image_mime: Optional[str],
    product_hint: str,
    seller_claims: str,
) -> ChatResponse:
    """
    Initializes product verification chat with the first product photo and user description.
    Retrieves official government/regulatory standards and generates guided seller questions.
    """
    # 1. RAG retrieval of official ground truth
    standard: RegulatoryStandard = retrieve_standards_for_product(
        product_name=product_hint,
        category="",
        seller_claim=seller_claims,
    )

    prompt = f"""
You are Scamurai's AI Product Authenticity Expert. Your job is to protect consumers and tourists from counterfeit goods and scams in India.
You must be conversational, helpful, and strictly grounded in real official Indian standards. NEVER hallucinate certificates or make up random rules.

OFFICIAL GROUND TRUTH REGULATORY STANDARD (Retrieved via RAG):
- Category/Domain: {standard.product_category}
- Official Authority: {standard.official_body}
- Mandated Certificate/Mark: {standard.mandated_mark_or_certificate}
- Is Mandatory: {standard.is_certificate_mandatory}
- Official Verification Method: {standard.official_verification_method}
- Official Portal/App: {standard.verification_portal_or_app}
- Key Signs: {json.dumps(standard.key_authentication_features)}
- Known Red Flags: {json.dumps(standard.red_flags)}
- Consumer Rights Note: {standard.consumer_rights_note}

USER CONTEXT:
- Product info from user: {product_hint or "Examine the attached image"}
- Seller claims: {seller_claims or "User is inquiring about authenticity"}

INSTRUCTIONS:
1. Examine the image (if provided) and user input. Identify the product.
2. In your reply, explain clearly whether official government certification/hallmarking/GI is required by law or standards for this product, citing {standard.official_body}. If NO certificate is required, explicitly say so so the buyer isn't fooled by fake laminated certificates!
3. Provide 2-3 specific questions the buyer should ask the seller right now, highlighting the expected genuine answer versus red flags.
4. Tell the buyer what specific evidence to ask the seller for (e.g. GI tag with micro-QR, BIS 6-digit HUID code, Silk Mark label, FSSAI seal), and invite the buyer to snap a photo of it and upload it in this chat.

Respond in JSON format with two keys:
1. "reply_text": Your conversational, polite response to the user formatted in clean markdown.
2. "metadata": An object with:
   - "stage_name": "VENDOR_INTERROGATION"
   - "overall_status": "INVESTIGATING"
   - "governing_body": "{standard.official_body}"
   - "required_certificate_or_mark": "{standard.mandated_mark_or_certificate}"
   - "is_mandatory": {str(standard.is_certificate_mandatory).lower()}
   - "official_verification_url": "{standard.verification_portal_or_app}"
   - "suggested_seller_questions": [
       {{
         "question": "...",
         "expected_genuine_answer": "...",
         "red_flag": "..."
       }}
     ]
   - "requested_evidence_prompt": "Specific description of the tag/certificate/HUID/receipt to upload next"
   - "red_flags_detected": []
"""

    parts = [prompt]
    if product_image_base64:
        try:
            image_bytes = base64.b64decode(product_image_base64)
            parts.append({
                "mime_type": product_image_mime or "image/jpeg",
                "data": image_bytes,
            })
        except Exception:
            pass

    try:
        model = _get_gemini_model()
        response = await model.generate_content_async(parts)
        parsed = _extract_json_block(response.text)

        reply = parsed.get("reply_text")
        if not reply:
            reply = response.text

        meta = parsed.get("metadata", {})
        stage = VerificationStage(
            stage_name=meta.get("stage_name", "VENDOR_INTERROGATION"),
            overall_status=meta.get("overall_status", "INVESTIGATING"),
            governing_body=meta.get("governing_body", standard.official_body),
            required_certificate_or_mark=meta.get(
                "required_certificate_or_mark", standard.mandated_mark_or_certificate
            ),
            is_mandatory=meta.get("is_mandatory", standard.is_certificate_mandatory),
            official_verification_url=meta.get(
                "official_verification_url", standard.verification_portal_or_app
            ),
            suggested_seller_questions=meta.get(
                "suggested_seller_questions", standard.seller_interrogation_questions
            ),
            requested_evidence_prompt=meta.get(
                "requested_evidence_prompt",
                f"Ask the seller to show the official {standard.mandated_mark_or_certificate} and upload a photo here.",
            ),
            red_flags_detected=meta.get("red_flags_detected", []),
        )
        return ChatResponse(reply_text=reply, stage=stage)

    except Exception as exc:
        # Graceful fallback grounded on RAG standards even if Gemini is temporarily unreachable
        fallback_reply = (
            f"### Product Authenticity Analysis: {standard.product_category}\n\n"
            f"**Official Standard:** According to **{standard.official_body}**, "
            f"authentic items in this category rely on: **{standard.mandated_mark_or_certificate}**.\n\n"
            f"**How to verify:** {standard.official_verification_method}\n\n"
            f"**Official Verification Portal:** [{standard.verification_portal_or_app}]({standard.verification_portal_or_app})\n\n"
            f"💡 **Next Step:** Ask the vendor the questions below and upload a clear photo of their label, certificate, or receipt to verify it."
        )
        stage = VerificationStage(
            stage_name="VENDOR_INTERROGATION",
            overall_status="INVESTIGATING",
            governing_body=standard.official_body,
            required_certificate_or_mark=standard.mandated_mark_or_certificate,
            is_mandatory=standard.is_certificate_mandatory,
            official_verification_url=standard.verification_portal_or_app,
            suggested_seller_questions=standard.seller_interrogation_questions,
            requested_evidence_prompt=f"Upload a photo of the {standard.mandated_mark_or_certificate} or receipt.",
            red_flags_detected=[],
        )
        return ChatResponse(reply_text=fallback_reply, stage=stage)


async def continue_authenticity_chat(
    history: List[ChatMessage],
    user_message: str,
    evidence_image_base64: Optional[str] = None,
    evidence_image_mime: Optional[str] = None,
) -> ChatResponse:
    """
    Continues the multi-turn chat when the user replies or uploads evidence (e.g. photo of GI tag, HUID, bill).
    Evaluates evidence against official regulatory standards.
    """
    # Infer standard from conversation history
    full_context_text = " ".join([m.text for m in history]) + " " + user_message
    standard: RegulatoryStandard = retrieve_standards_for_product(
        product_name=full_context_text,
        category="",
        seller_claim=user_message,
    )

    prompt = f"""
You are Scamurai's AI Product Authenticity Expert continuing a verification session with a consumer in India.

OFFICIAL REGULATORY GROUND TRUTH (RAG):
- Category: {standard.product_category}
- Authority: {standard.official_body}
- Mandated Certificate/Mark: {standard.mandated_mark_or_certificate}
- Verification Method: {standard.official_verification_method}
- Official Portal/App: {standard.verification_portal_or_app}
- Key Signs of Authenticity: {json.dumps(standard.key_authentication_features)}
- Red Flags: {json.dumps(standard.red_flags)}

CURRENT USER SUBMISSION:
- User's message / Seller's answer: {user_message}
- An evidence image was attached: {evidence_image_base64 is not None}

INSTRUCTIONS:
1. If an evidence photo was uploaded (e.g., photo of a certificate, label, GI tag, BIS HUID, receipt, packaging):
   - Scrutinize the image closely against the official requirements of {standard.official_body}.
   - Check if it contains authentic hallmarks (e.g., micro-QR code, 6-digit alphanumeric HUID, Silk Mark hologram foil, FSSAI 14-digit number, legitimate lab seal).
   - Point out if it appears to be a generic self-printed card, photocopied certificate, or legitimate regulatory mark.
   - Advise the user whether to proceed with purchase or walk away.
2. If the user is describing what the seller said:
   - Match their response against genuine answers vs. known red flags.
3. Set the overall status:
   - "VERIFIED" only if solid, official evidence (verifiable QR/HUID/Hologram) is confirmed.
   - "SUSPICIOUS" if inconsistencies, fake certificates, evasion, or red flags are detected.
   - "UNVERIFIED" if evidence is inconclusive or seller cannot provide official proof.

Respond in JSON format with:
1. "reply_text": Your conversational, direct assessment in clean markdown.
2. "metadata":
   - "stage_name": "FINAL_ASSESSMENT" or "EVIDENCE_EVALUATION"
   - "overall_status": "VERIFIED" | "SUSPICIOUS" | "UNVERIFIED" | "INVESTIGATING"
   - "governing_body": "{standard.official_body}"
   - "required_certificate_or_mark": "{standard.mandated_mark_or_certificate}"
   - "is_mandatory": {str(standard.is_certificate_mandatory).lower()}
   - "official_verification_url": "{standard.verification_portal_or_app}"
   - "suggested_seller_questions": []
   - "requested_evidence_prompt": null
   - "red_flags_detected": ["list of specific warning signs detected, if any"]
"""

    parts = [prompt]
    if evidence_image_base64:
        try:
            image_bytes = base64.b64decode(evidence_image_base64)
            parts.append({
                "mime_type": evidence_image_mime or "image/jpeg",
                "data": image_bytes,
            })
        except Exception:
            pass

    try:
        model = _get_gemini_model()
        response = await model.generate_content_async(parts)
        parsed = _extract_json_block(response.text)

        reply = parsed.get("reply_text") or response.text
        meta = parsed.get("metadata", {})

        stage = VerificationStage(
            stage_name=meta.get("stage_name", "FINAL_ASSESSMENT"),
            overall_status=meta.get("overall_status", "UNVERIFIED"),
            governing_body=meta.get("governing_body", standard.official_body),
            required_certificate_or_mark=meta.get(
                "required_certificate_or_mark", standard.mandated_mark_or_certificate
            ),
            is_mandatory=meta.get("is_mandatory", standard.is_certificate_mandatory),
            official_verification_url=meta.get(
                "official_verification_url", standard.verification_portal_or_app
            ),
            suggested_seller_questions=meta.get("suggested_seller_questions", []),
            requested_evidence_prompt=meta.get("requested_evidence_prompt"),
            red_flags_detected=meta.get("red_flags_detected", []),
        )
        return ChatResponse(reply_text=reply, stage=stage)

    except Exception as exc:
        fallback_reply = (
            f"### Evidence Assessment Update\n\n"
            f"We evaluated your submission against **{standard.official_body}** standards.\n\n"
            f"**Official Criterion:** {standard.mandated_mark_or_certificate}\n\n"
            f"Please ensure you verify the credentials directly via: [{standard.verification_portal_or_app}]({standard.verification_portal_or_app}) before completing any financial transaction."
        )
        stage = VerificationStage(
            stage_name="EVIDENCE_EVALUATION",
            overall_status="UNVERIFIED",
            governing_body=standard.official_body,
            required_certificate_or_mark=standard.mandated_mark_or_certificate,
            is_mandatory=standard.is_certificate_mandatory,
            official_verification_url=standard.verification_portal_or_app,
            suggested_seller_questions=[],
            requested_evidence_prompt=None,
            red_flags_detected=["External AI analysis service temporarily unavailable for image deep scan."],
        )
        return ChatResponse(reply_text=fallback_reply, stage=stage)
