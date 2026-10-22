"""
RAG Conversational Engine for Product Authenticity Verification.
Combines Gemini multimodal AI with grounded official standards from knowledge_base.py.
Prevents hallucination by enforcing citations of official Indian regulatory sources.
"""

import asyncio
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


def _has_any(text: str, phrases: list[str]) -> bool:
    normalized = text.lower()
    return any(phrase in normalized for phrase in phrases)


def _relevant_red_flags(standard: RegulatoryStandard, user_message: str) -> list[str]:
    """Return knowledge-base warnings that match details mentioned by the user."""
    words = {
        word
        for word in re.findall(r"[a-z0-9]+", user_message.lower())
        if len(word) >= 4
    }
    matches: list[str] = []
    for flag in standard.red_flags:
        flag_words = {
            word
            for word in re.findall(r"[a-z0-9]+", flag.lower())
            if len(word) >= 4
        }
        # Require two meaningful matching words, or one distinctive verification term.
        overlap = words & flag_words
        distinctive = overlap & {"huid", "hallmark", "bis", "fssai", "imei", "gi", "silk", "qr"}
        if len(overlap) >= 2 or distinctive:
            matches.append(flag)
    return matches[:3]


def _proof_request_reply(standard: RegulatoryStandard) -> str:
    mandatory = (
        "This is the main proof expected for this product."
        if standard.is_certificate_mandatory
        else "There is no single mandatory government certificate for every item in this category."
    )
    return (
        f"### Official proof to check\n\n"
        f"{mandatory}\n\n"
        f"**Look for:** {standard.mandated_mark_or_certificate}.\n\n"
        f"**How to check it:** {standard.official_verification_method}\n\n"
        f"**Official source:** {standard.verification_portal_or_app}\n\n"
        "A seller's own card, a generic certificate, or a photo of a logo is not enough by itself. "
        "If you have the proof, send a clear photo of the mark, code, label, and invoice. "
        "I can point out what matches the official requirements, but an image alone cannot confirm a live registry record."
    )


def _fallback_followup_reply(
    standard: RegulatoryStandard,
    user_message: str,
    evidence_image_attached: bool,
) -> tuple[str, list[str]]:
    """Give a useful answer even when the external model is unavailable.

    This is intentionally driven by the user's current question instead of returning the
    same certificate reminder for every turn.
    """
    message = user_message.strip()
    lower_message = message.lower()
    relevant_flags = _relevant_red_flags(standard, message)
    asks_for_proof = _has_any(
        lower_message,
        [
            "certificate",
            "proof",
            "document",
            "bill",
            "invoice",
            "receipt",
            "hallmark",
            "huid",
            "qr",
            "official",
            "verify",
            "verification",
            "government",
            "tag",
            "label",
        ],
    )
    asks_for_questions = _has_any(
        lower_message,
        ["what should i ask", "what do i ask", "which question", "questions to ask"],
    )
    describes_seller = _has_any(
        lower_message,
        ["seller said", "seller says", "seller told", "vendor said", "vendor says", "they said"],
    )
    asks_whether_to_buy = _has_any(
        lower_message,
        ["should i buy", "should i proceed", "is it safe", "is it real", "is it fake", "can i trust"],
    )

    if relevant_flags or describes_seller:
        if relevant_flags:
            warning_lines = "\n".join(f"- {flag}" for flag in relevant_flags)
            reply = (
                "### What the seller's answer means\n\n"
                f"Your message was: **{message}**\n\n"
                "That detail matches these known warning signs:\n"
                f"{warning_lines}\n\n"
                "Do not pay until the seller gives the official proof and lets you verify it using the official method."
            )
        else:
            reply = (
                f"I read the seller's answer as: **{message}**\n\n"
                "That answer is not enough to confirm authenticity. Ask for the specific official proof below "
                "and compare it with the official verification method."
                f"\n\n{_proof_request_reply(standard)}"
            )
    elif asks_for_proof:
        reply = _proof_request_reply(standard)
    elif asks_for_questions:
        questions = standard.seller_interrogation_questions[:3]
        question_lines = "\n".join(
            f"{index}. {item['question']}\n   Genuine answer: {item['expected_genuine_answer']}\n"
            f"   Warning sign: {item['red_flag']}"
            for index, item in enumerate(questions, start=1)
        )
        reply = f"### Questions for the seller\n\n{question_lines}"
    elif asks_whether_to_buy:
        reply = (
            f"I cannot confirm that this item is genuine from that detail alone. For {standard.product_category}, "
            f"check **{standard.mandated_mark_or_certificate}** before paying.\n\n"
            f"{standard.official_verification_method}\n\n"
            "If the seller refuses this check or gives only a self-printed certificate, pause the purchase."
        )
    elif evidence_image_attached:
        reply = (
            "I received the evidence photo. A photo can show whether the expected mark, code, label, or invoice "
            "details are present, but it cannot prove a live government record by itself.\n\n"
            f"For this product, compare it with **{standard.mandated_mark_or_certificate}**.\n\n"
            f"{standard.official_verification_method}"
        )
    else:
        reply = (
            f"I read your question: **{message or 'No text was included'}**\n\n"
            f"For {standard.product_category}, the relevant official check is **{standard.mandated_mark_or_certificate}**.\n\n"
            f"{standard.official_verification_method}\n\n"
            "Tell me the seller's exact answer, price, or the name/code on the proof and I will compare that detail with the official requirements."
        )

    return reply, relevant_flags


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

TONE & LANGUAGE RULES:
- Speak in simple, friendly, everyday conversational English (like a savvy local friend giving practical advice).
- Avoid heavy legal jargon, long academic sentences, or confusing bureaucratic phrases.
- Keep it clear, concise, and engaging with easy-to-read bullet points.
- Highlight genuine signs in simple words and explain scams clearly so anyone can understand instantly.

INSTRUCTIONS:
1. Examine the image (if provided) and user input. Identify the product.
2. In your reply, explain in simple terms whether an official government certificate/mark (like GI, BIS Hallmark, or Silk Mark) is required by law for this product, mentioning {standard.official_body}. If NO certificate is required, clearly warn them that certificates for this item are usually fake souvenir tricks!
3. Provide 2-3 practical, simple questions the buyer can ask the seller right now, highlighting the expected honest answer versus obvious scam red flags.
4. Tell the buyer simply what proof to ask the seller for (like a tag, hologram, or bill), and invite them to take a photo of it and upload it here.

Respond in JSON format with two keys:
1. "reply_text": Your conversational, friendly response in clean, simple markdown.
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
        response = await asyncio.wait_for(
            model.generate_content_async(parts),
            timeout=40,
        )
        parsed = _extract_json_block(response.text)

        reply = parsed.get("reply_text")
        if not reply:
            # If JSON parsing failed or reply_text is missing,
            # use the raw response text as a fallback instead of a fixed string.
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
    conversation_history = "\n".join(
        f"{message.role.upper()}: {message.text[:4000]}"
        for message in history[-8:]
    ) or "No earlier messages are available."

    prompt = f"""
You are Scamurai's AI Product Authenticity Expert continuing a verification session with a consumer in India.

TONE & LANGUAGE RULES:
- Use simple, friendly, everyday English that is easy for a first-time buyer to understand.
- Prefer short sentences and common words. Explain any necessary legal or technical term in plain words.
- Avoid heavy legal jargon, academic language, and long paragraphs.
- Give clear, practical advice in short bullet points. Do not sound alarmist or overly certain.

OFFICIAL REGULATORY GROUND TRUTH (RAG):
- Category: {standard.product_category}
- Authority: {standard.official_body}
- Mandated Certificate/Mark: {standard.mandated_mark_or_certificate}
- Verification Method: {standard.official_verification_method}
- Official Portal/App: {standard.verification_portal_or_app}
- Key Signs of Authenticity: {json.dumps(standard.key_authentication_features)}
- Red Flags: {json.dumps(standard.red_flags)}

CONVERSATION HISTORY:
{conversation_history}

CURRENT USER SUBMISSION:
- User's message / Seller's answer: {user_message}
- An evidence image was attached: {evidence_image_base64 is not None}

INSTRUCTIONS:
1. Answer the user's exact current question first. Do not repeat the initial certificate reminder when the user asks something else.
2. Use the conversation history to understand which product and seller claim they mean.
3. If the user asks for official proof, a certificate, a bill, a tag, a code, or another way to verify the item, give the specific official options for this product and explain how to check each one.
4. If an evidence photo was uploaded (e.g., photo of a certificate, label, GI tag, BIS HUID, receipt, packaging):
   - Scrutinize the image closely against the official requirements of {standard.official_body}.
   - Check if it contains authentic hallmarks (e.g., micro-QR code, 6-digit alphanumeric HUID, Silk Mark hologram foil, FSSAI 14-digit number, legitimate lab seal).
   - Point out if it appears to be a generic self-printed card, photocopied certificate, or legitimate regulatory mark.
   - Advise the user whether to proceed with purchase or walk away.
5. If the user is describing what the seller said:
   - Match their response against genuine answers vs. known red flags.
6. Set the overall status:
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
        response = await asyncio.wait_for(
            model.generate_content_async(parts),
            timeout=40,
        )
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

    except Exception:
        fallback_reply, relevant_flags = _fallback_followup_reply(
            standard=standard,
            user_message=user_message,
            evidence_image_attached=evidence_image_base64 is not None,
        )
        stage = VerificationStage(
            stage_name="EVIDENCE_EVALUATION" if evidence_image_base64 else "VENDOR_INTERROGATION",
            overall_status="UNVERIFIED" if evidence_image_base64 else "INVESTIGATING",
            governing_body=standard.official_body,
            required_certificate_or_mark=standard.mandated_mark_or_certificate,
            is_mandatory=standard.is_certificate_mandatory,
            official_verification_url=standard.verification_portal_or_app,
            suggested_seller_questions=(
                [] if evidence_image_base64 else standard.seller_interrogation_questions
            ),
            requested_evidence_prompt=(
                None
                if evidence_image_base64
                else f"Send a clear photo of the {standard.mandated_mark_or_certificate}, any code, and the invoice."
            ),
            red_flags_detected=relevant_flags,
        )
        return ChatResponse(reply_text=fallback_reply, stage=stage)
