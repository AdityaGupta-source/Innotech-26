"""Authenticated API routes for product authenticity sessions and analysis."""

import json
import uuid

from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import get_current_user
from app.db.session import get_db
from app.integrations.gemini_authenticity import analyse_authenticity, generate_seller_questions
from app.models.authenticity import AuthenticityResult
from app.models.user import User
from app.repositories import authenticity as authenticity_repo
from app.schemas.authenticity import (
    EvidenceCreateRequest,
    EvidenceResponse,
    FullSessionResponse,
    ResultResponse,
    SellerQuestionsResponse,
    SessionResponse,
    StartSessionRequest,
)

router = APIRouter(prefix="/authenticity", tags=["authenticity"])


def _result_response(result: AuthenticityResult | None) -> ResultResponse | None:
    if result is None:
        return None

    def decode_items(value: str | None) -> list[dict]:
        if not value:
            return []
        try:
            parsed = json.loads(value)
        except json.JSONDecodeError:
            return []
        return parsed if isinstance(parsed, list) else []

    return ResultResponse(
        result_id=result.result_id,
        session_id=result.session_id,
        overall_status=result.overall_status,
        ai_summary=result.ai_summary,
        verified_items=decode_items(result.verified_items),
        uncertain_items=decode_items(result.uncertain_items),
        next_steps=result.next_steps,
        generated_at=result.generated_at,
        is_saved_offline=result.is_saved_offline,
    )


def _analysis_unavailable(error: Exception | None = None) -> HTTPException:
    msg = f": {error}" if error else ""
    return HTTPException(
        status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
        detail=f"Authenticity analysis is temporarily unavailable. Try again later.{msg}",
    )


@router.post(
    "/sessions",
    response_model=SessionResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Start a product authenticity session",
)
async def create_session(
    body: StartSessionRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SessionResponse:
    session = await authenticity_repo.create_session(
        db,
        user_id=current_user.user_id,
        product_name=body.product_name,
        product_category=body.product_category,
        seller_claim=body.seller_claim,
    )
    return SessionResponse.model_validate(session)


@router.get(
    "/sessions",
    response_model=list[SessionResponse],
    summary="List the current user's authenticity sessions",
)
async def list_sessions(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
    limit: int = Query(default=20, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
) -> list[SessionResponse]:
    sessions = await authenticity_repo.list_sessions(
        db,
        user_id=current_user.user_id,
        limit=limit,
        offset=offset,
    )
    return [SessionResponse.model_validate(session) for session in sessions]


@router.get(
    "/sessions/{session_id}",
    response_model=FullSessionResponse,
    summary="Get an authenticity session, evidence, and latest result",
)
async def get_session(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> FullSessionResponse:
    session = await authenticity_repo.get_session(db, session_id, current_user.user_id)
    if session is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")

    evidence = await authenticity_repo.list_evidence(db, session_id)
    result = await authenticity_repo.get_result(db, session_id)
    return FullSessionResponse(
        session=SessionResponse.model_validate(session),
        evidence=[EvidenceResponse.model_validate(item) for item in evidence],
        result=_result_response(result),
    )


@router.post(
    "/sessions/{session_id}/evidence",
    response_model=EvidenceResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Attach extracted evidence metadata to a session",
)
async def add_evidence(
    session_id: uuid.UUID,
    body: EvidenceCreateRequest,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> EvidenceResponse:
    session = await authenticity_repo.get_session(db, session_id, current_user.user_id)
    if session is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")

    evidence = await authenticity_repo.add_evidence(
        db,
        session_id=session_id,
        evidence_type=body.evidence_type,
        file_url=body.file_url,
        extracted_text=body.extracted_text,
    )
    return EvidenceResponse.model_validate(evidence)


@router.post(
    "/sessions/{session_id}/analyze",
    response_model=ResultResponse,
    summary="Analyze the evidence attached to a session",
)
async def analyze_session(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> ResultResponse:
    session = await authenticity_repo.get_session(db, session_id, current_user.user_id)
    if session is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")

    evidence = await authenticity_repo.list_evidence(db, session_id)
    evidence_texts = [item.extracted_text for item in evidence if item.extracted_text]
    try:
        data = await analyse_authenticity(
            product_name=session.product_name,
            product_category=session.product_category,
            seller_claim=session.seller_claim,
            evidence_texts=evidence_texts,
        )
        result = await authenticity_repo.save_result(
            db,
            session_id=session_id,
            overall_status=data["overall_status"],
            ai_summary=data.get("ai_summary"),
            verified_items=data["verified_items"],
            uncertain_items=data["uncertain_items"],
            next_steps=data.get("next_steps"),
        )
    except Exception as error:
        raise _analysis_unavailable(error) from error

    response = _result_response(result)
    assert response is not None
    return response


@router.get(
    "/sessions/{session_id}/questions",
    response_model=SellerQuestionsResponse,
    summary="Generate product-specific questions for the seller",
)
async def seller_questions(
    session_id: uuid.UUID,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
) -> SellerQuestionsResponse:
    session = await authenticity_repo.get_session(db, session_id, current_user.user_id)
    if session is None:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Session not found.")

    try:
        questions = await generate_seller_questions(
            product_name=session.product_name,
            product_category=session.product_category,
            seller_claim=session.seller_claim,
        )
    except Exception as error:
        raise _analysis_unavailable() from error

    return SellerQuestionsResponse(
        session_id=session.session_id,
        product_name=session.product_name,
        product_category=session.product_category,
        questions=questions,
    )
