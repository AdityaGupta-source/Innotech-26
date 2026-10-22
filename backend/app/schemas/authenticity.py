"""Pydantic schemas for the AI Product Authenticity Checker feature."""

import uuid
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field

# ── Create Session ─────────────────────────────────────────────────────────────


class StartSessionRequest(BaseModel):
    product_name: str = Field(min_length=1, max_length=255)
    product_category: str | None = Field(default=None, max_length=100)
    seller_claim: str | None = Field(default=None, max_length=2000)


class SessionResponse(BaseModel):
    session_id: uuid.UUID
    product_name: str
    product_category: str | None
    seller_claim: str | None
    image_path: str | None
    created_at: datetime

    model_config = {"from_attributes": True}


# ── Evidence ───────────────────────────────────────────────────────────────────

EvidenceType = Literal[
    "certificate",
    "qr_code",
    "label",
    "invoice",
    "serial_number",
    "warranty",
    "product_image",
    "other",
]


class EvidenceCreateRequest(BaseModel):
    evidence_type: EvidenceType
    file_url: str | None = Field(default=None, max_length=2000)
    extracted_text: str | None = Field(default=None, max_length=20_000)


class EvidenceResponse(BaseModel):
    evidence_id: uuid.UUID
    session_id: uuid.UUID
    evidence_type: str
    file_url: str | None
    extracted_text: str | None
    uploaded_at: datetime

    model_config = {"from_attributes": True}


# ── AI Analysis Result ─────────────────────────────────────────────────────────

AuthenticityStatus = Literal["verified", "suspicious", "unverified", "verification_unavailable"]


class VerifiedItem(BaseModel):
    claim: str
    finding: str


class UncertainItem(BaseModel):
    claim: str
    reason: str


class ResultResponse(BaseModel):
    result_id: uuid.UUID
    session_id: uuid.UUID
    overall_status: AuthenticityStatus
    ai_summary: str | None
    verified_items: list[VerifiedItem]
    uncertain_items: list[UncertainItem]
    next_steps: str | None
    generated_at: datetime
    is_saved_offline: bool

    model_config = {"from_attributes": True}


# ── Full Session with Result ───────────────────────────────────────────────────


class FullSessionResponse(BaseModel):
    session: SessionResponse
    evidence: list[EvidenceResponse]
    result: ResultResponse | None


# ── Seller Questions ───────────────────────────────────────────────────────────


class SellerQuestion(BaseModel):
    question: str
    expected_answer: str
    warning_signs: str
    further_verification: str | None = None


class SellerQuestionsResponse(BaseModel):
    session_id: uuid.UUID
    product_name: str
    product_category: str | None
    questions: list[SellerQuestion]
