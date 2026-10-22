"""Repository for the Authenticity Checker feature."""

import json
import uuid
from datetime import UTC, datetime

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.authenticity import AuthenticityEvidence, AuthenticityResult, AuthenticitySession
from app.schemas.authenticity import UncertainItem, VerifiedItem

# ── Sessions ───────────────────────────────────────────────────────────────────


async def create_session(
    db: AsyncSession,
    user_id: uuid.UUID,
    product_name: str,
    product_category: str | None,
    seller_claim: str | None,
) -> AuthenticitySession:
    session = AuthenticitySession(
        user_id=user_id,
        product_name=product_name,
        product_category=product_category,
        seller_claim=seller_claim,
    )
    db.add(session)
    await db.flush()
    return session


async def get_session(
    db: AsyncSession,
    session_id: uuid.UUID,
    user_id: uuid.UUID,
) -> AuthenticitySession | None:
    result = await db.execute(
        select(AuthenticitySession).where(
            AuthenticitySession.session_id == session_id,
            AuthenticitySession.user_id == user_id,
        )
    )
    return result.scalar_one_or_none()


async def list_sessions(
    db: AsyncSession,
    user_id: uuid.UUID,
    limit: int = 20,
    offset: int = 0,
) -> list[AuthenticitySession]:
    result = await db.execute(
        select(AuthenticitySession)
        .where(AuthenticitySession.user_id == user_id)
        .order_by(AuthenticitySession.created_at.desc())
        .limit(limit)
        .offset(offset)
    )
    return list(result.scalars().all())


# ── Evidence ───────────────────────────────────────────────────────────────────


async def add_evidence(
    db: AsyncSession,
    session_id: uuid.UUID,
    evidence_type: str,
    file_url: str | None,
    extracted_text: str | None,
) -> AuthenticityEvidence:
    ev = AuthenticityEvidence(
        session_id=session_id,
        evidence_type=evidence_type,
        file_url=file_url,
        extracted_text=extracted_text,
    )
    db.add(ev)
    await db.flush()
    return ev


async def list_evidence(
    db: AsyncSession,
    session_id: uuid.UUID,
) -> list[AuthenticityEvidence]:
    result = await db.execute(
        select(AuthenticityEvidence).where(AuthenticityEvidence.session_id == session_id)
    )
    return list(result.scalars().all())


# ── Results ────────────────────────────────────────────────────────────────────


async def save_result(
    db: AsyncSession,
    session_id: uuid.UUID,
    overall_status: str,
    ai_summary: str | None,
    verified_items: list[VerifiedItem],
    uncertain_items: list[UncertainItem],
    next_steps: str | None,
) -> AuthenticityResult:
    result_record = await get_result(db, session_id)
    if result_record is None:
        result_record = AuthenticityResult(session_id=session_id)
        db.add(result_record)

    result_record.overall_status = overall_status
    result_record.ai_summary = ai_summary
    result_record.verified_items = json.dumps([i.model_dump() for i in verified_items])
    result_record.uncertain_items = json.dumps([i.model_dump() for i in uncertain_items])
    result_record.next_steps = next_steps
    result_record.generated_at = datetime.now(UTC)
    await db.flush()
    return result_record


async def get_result(
    db: AsyncSession,
    session_id: uuid.UUID,
) -> AuthenticityResult | None:
    result = await db.execute(
        select(AuthenticityResult).where(AuthenticityResult.session_id == session_id)
    )
    return result.scalar_one_or_none()
