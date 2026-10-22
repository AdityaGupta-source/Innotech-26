"""SQLAlchemy models for the AI Product Authenticity Checker feature."""

import uuid
from datetime import datetime

from sqlalchemy import DateTime, Enum, ForeignKey, String, Text, func
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.session import Base


class AuthenticitySession(Base):
    __tablename__ = "authenticity_sessions"

    session_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("users.user_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    product_name: Mapped[str] = mapped_column(String(255), nullable=False)
    product_category: Mapped[str | None] = mapped_column(String(100), nullable=True)
    seller_claim: Mapped[str | None] = mapped_column(Text, nullable=True)
    image_path: Mapped[str | None] = mapped_column(Text, nullable=True)  # URL to object store
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class AuthenticityEvidence(Base):
    __tablename__ = "authenticity_evidence"

    evidence_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    session_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("authenticity_sessions.session_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    # certificate / qr_code / label / invoice / serial_number / warranty / other
    evidence_type: Mapped[str] = mapped_column(String(50), nullable=False)
    file_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    extracted_text: Mapped[str | None] = mapped_column(Text, nullable=True)
    uploaded_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class AuthenticityResult(Base):
    __tablename__ = "authenticity_results"

    result_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    session_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("authenticity_sessions.session_id", ondelete="CASCADE"),
        nullable=False,
        unique=True,  # One result per session
        index=True,
    )
    # verified / suspicious / unverified / verification_unavailable
    overall_status: Mapped[str] = mapped_column(
        Enum(
            "verified",
            "suspicious",
            "unverified",
            "verification_unavailable",
            name="authenticity_status_enum",
        ),
        nullable=False,
    )
    ai_summary: Mapped[str | None] = mapped_column(Text, nullable=True)
    verified_items: Mapped[str | None] = mapped_column(Text, nullable=True)  # JSON string
    uncertain_items: Mapped[str | None] = mapped_column(Text, nullable=True)  # JSON string
    next_steps: Mapped[str | None] = mapped_column(Text, nullable=True)
    generated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
    is_saved_offline: Mapped[bool] = mapped_column(default=False, nullable=False)
