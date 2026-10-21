"""Compatibility endpoint for the Android product-checker screen."""

import asyncio

from fastapi import APIRouter, HTTPException, status

from app.integrations.gemini_authenticity import analyse_authenticity, generate_seller_questions
from app.schemas.analysis import (
    AndroidAnalysisRequest,
    AndroidAnalysisResponse,
    AndroidClaimAssessment,
    AndroidEvidenceAssessment,
    AndroidSellerQuestion,
)

router = APIRouter(tags=["product-analysis"])

_STATUS_LABELS = {
    "verified": "VERIFIED",
    "suspicious": "SUSPICIOUS",
    "unverified": "UNVERIFIED",
    "verification_unavailable": "VERIFICATION UNAVAILABLE",
}


@router.post(
    "/analyze",
    response_model=AndroidAnalysisResponse,
    summary="Analyze a product for the Android product checker",
)
async def analyze_product(body: AndroidAnalysisRequest) -> AndroidAnalysisResponse:
    """Run an evidence-aware analysis without exposing provider credentials to Android."""
    product_name = body.product_name or "Unidentified product"
    evidence_texts = [
        f"{item.name} ({item.mime_type}) was supplied by the buyer." for item in body.evidence
    ]
    media_parts: list[tuple[str, str]] = []
    if body.product_image is not None:
        evidence_texts.append(
            "A product image was attached for visual context. Visible cues are observations, "
            "not proof."
        )
        media_parts.append((body.product_image.mime_type, body.product_image.base64))
    media_parts.extend(
        (item.mime_type, item.base64) for item in body.evidence if item.base64 is not None
    )

    try:
        analysis, questions = await asyncio.gather(
            analyse_authenticity(
                product_name=product_name,
                product_category=body.category,
                seller_claim=body.seller_claims,
                evidence_texts=evidence_texts,
                media_parts=media_parts,
            ),
            generate_seller_questions(
                product_name=product_name,
                product_category=body.category,
                seller_claim=body.seller_claims,
            ),
        )
    except Exception as error:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="Authenticity analysis is temporarily unavailable. Try again later.",
        ) from error

    overall_status = analysis["overall_status"]
    claim_items = [
        AndroidClaimAssessment(
            claim=item.claim,
            status="VERIFIED" if overall_status == "verified" else "UNVERIFIED",
            explanation=item.finding,
            evidence=(
                "AI observation based on the submitted request; no trusted source was queried."
            ),
            trusted_source="",
        )
        for item in analysis["verified_items"]
    ]
    claim_items.extend(
        AndroidClaimAssessment(
            claim=item.claim,
            status="SUSPICIOUS" if overall_status == "suspicious" else "UNVERIFIED",
            explanation=item.reason,
            evidence="No independent proof was established by this request.",
            trusted_source="",
        )
        for item in analysis["uncertain_items"]
    )

    evidence_items = [
        AndroidEvidenceAssessment(
            item=item.name,
            relation="Submitted as supporting evidence",
            details=(
                "The evidence metadata was received. Uploading a file does not independently "
                "verify its contents or the seller's claims."
            ),
            verification_state="NOT INDEPENDENTLY VERIFIED",
            trusted_source="",
        )
        for item in body.evidence
    ]
    if body.product_image is not None:
        evidence_items.insert(
            0,
            AndroidEvidenceAssessment(
                item="Product image",
                relation="Submitted for product context",
                details=(
                    "The image was received, but visual cues are not treated as proof and were "
                    "not independently verified by this request."
                ),
                verification_state="NOT INDEPENDENTLY VERIFIED",
                trusted_source="",
            ),
        )
    warning_signs = [item.reason for item in analysis["uncertain_items"]]
    if overall_status == "suspicious" and not warning_signs:
        warning_signs = [
            "The response identified concerns that require seller-specific verification."
        ]

    questions_to_ask = [
        AndroidSellerQuestion(
            question=item.question,
            why_it_matters=item.expected_answer,
            useful_evidence=item.further_verification
            or "Ask for a claim-specific document or official reference.",
            warning_signs=item.warning_signs,
        )
        for item in questions
    ]
    recommendations = [analysis["next_steps"]] if analysis.get("next_steps") else []
    if not recommendations:
        recommendations.append(
            "Ask for claim-specific documentation before paying or accepting delivery."
        )

    return AndroidAnalysisResponse(
        product_name=product_name,
        seller_claims=body.seller_claims,
        overall_assessment=_STATUS_LABELS[overall_status],
        explanation=analysis.get("ai_summary")
        or "The available evidence was not enough to establish authenticity.",
        claims_examined=claim_items,
        evidence_review=evidence_items,
        incomplete_checks=[
            "No trusted external registry or manufacturer verification was queried by this request."
        ],
        recommendations=recommendations,
        questions_to_ask=questions_to_ask,
        warning_signs=warning_signs,
        independently_verified=False,
        trusted_verification_source="",
    )
