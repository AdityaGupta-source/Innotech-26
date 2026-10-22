"""Request and response models for the Android product-analysis contract."""

from typing import Literal

from pydantic import BaseModel, ConfigDict, Field


class ProductImagePayload(BaseModel):
    mime_type: str = Field(alias="mimeType", max_length=100)
    base64: str = Field(min_length=1, max_length=8_000_000)

    model_config = ConfigDict(populate_by_name=True)


class EvidencePayload(BaseModel):
    name: str = Field(min_length=1, max_length=255)
    mime_type: str = Field(alias="mimeType", max_length=100)
    base64: str | None = Field(default=None, max_length=8_000_000)

    model_config = ConfigDict(populate_by_name=True)


class AndroidAnalysisRequest(BaseModel):
    schema_name: str = Field(default="scamurai_product_authenticity_v1", alias="schema")
    product_name: str = Field(default="", alias="productName", max_length=255)
    category: str = Field(min_length=1, max_length=100)
    seller_claims: str = Field(default="", alias="sellerClaims", max_length=2_000)
    product_image: ProductImagePayload | None = Field(default=None, alias="productImage")
    evidence: list[EvidencePayload] = Field(default_factory=list, max_length=20)

    model_config = ConfigDict(populate_by_name=True)


class AndroidClaimAssessment(BaseModel):
    claim: str
    status: str
    explanation: str
    evidence: str
    trusted_source: str = Field(default="", alias="trustedSource")

    model_config = ConfigDict(populate_by_name=True)


class AndroidEvidenceAssessment(BaseModel):
    item: str
    relation: str
    details: str
    verification_state: str = Field(alias="verificationState")
    trusted_source: str = Field(default="", alias="trustedSource")

    model_config = ConfigDict(populate_by_name=True)


class AndroidSellerQuestion(BaseModel):
    question: str
    why_it_matters: str = Field(alias="whyItMatters")
    useful_evidence: str = Field(alias="usefulEvidence")
    warning_signs: str = Field(alias="warningSigns")

    model_config = ConfigDict(populate_by_name=True)


class AndroidAnalysisResponse(BaseModel):
    product_name: str = Field(alias="productName")
    seller_claims: str = Field(alias="sellerClaims")
    overall_assessment: Literal[
        "VERIFIED", "SUSPICIOUS", "UNVERIFIED", "VERIFICATION UNAVAILABLE"
    ] = Field(alias="overallAssessment")
    explanation: str
    claims_examined: list[AndroidClaimAssessment] = Field(alias="claimsExamined")
    evidence_review: list[AndroidEvidenceAssessment] = Field(alias="evidenceReview")
    incomplete_checks: list[str] = Field(alias="incompleteChecks")
    recommendations: list[str]
    questions_to_ask: list[AndroidSellerQuestion] = Field(alias="questionsToAsk")
    warning_signs: list[str] = Field(alias="warningSigns")
    independently_verified: bool = Field(alias="independentlyVerified")
    trusted_verification_source: str = Field(alias="trustedVerificationSource")

    model_config = ConfigDict(populate_by_name=True)
