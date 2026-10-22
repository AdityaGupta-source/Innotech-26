"""
FastAPI route for RAG-powered Product Authenticity Chat.
Provides multi-turn conversational verification, grounded in official Indian regulatory standards.
"""

import uuid
from typing import Dict, List, Optional
from fastapi import APIRouter, HTTPException, status
from pydantic import BaseModel, Field

from app.rag.engine import (
    ChatMessage,
    ChatResponse,
    VerificationStage,
    continue_authenticity_chat,
    start_authenticity_chat,
)

router = APIRouter(prefix="/authenticity/chat", tags=["authenticity-chat"])

# In-memory session history store (backed by session ID)
# For production/scale, persist in PostgreSQL session tables
_ACTIVE_CHAT_SESSIONS: Dict[str, List[ChatMessage]] = {}


class StartChatRequest(BaseModel):
    product_name: Optional[str] = Field(default="", description="Name or brief description of the product")
    seller_claims: Optional[str] = Field(default="", description="What the seller claims about the product")
    product_image_base64: Optional[str] = Field(default=None, description="Base64 encoded photo of the product")
    product_image_mime: Optional[str] = Field(default="image/jpeg", description="MIME type of product photo")


class SendMessageRequest(BaseModel):
    message: str = Field(description="User message or response to seller question")
    evidence_image_base64: Optional[str] = Field(default=None, description="Base64 encoded certificate/tag/receipt photo")
    evidence_image_mime: Optional[str] = Field(default="image/jpeg", description="MIME type of uploaded evidence")


class AuthenticityChatResponse(BaseModel):
    session_id: str
    reply_text: str
    stage: VerificationStage


@router.post(
    "/start",
    response_model=AuthenticityChatResponse,
    summary="Start an interactive RAG-grounded product verification chat",
)
async def start_chat(body: StartChatRequest) -> AuthenticityChatResponse:
    """
    Begins the verification conversation when a user uploads a product photo and description.
    Retrieves official government requirements (GI, BIS, Silk Mark, FSSAI) and provides probing seller questions.
    """
    session_id = str(uuid.uuid4())
    
    chat_response = await start_authenticity_chat(
        product_image_base64=body.product_image_base64,
        product_image_mime=body.product_image_mime,
        product_hint=body.product_name or "",
        seller_claims=body.seller_claims or "",
    )

    # Initialize session history
    history = [
        ChatMessage(
            role="user",
            text=f"Product: {body.product_name}. Claims: {body.seller_claims}",
            image_base64=body.product_image_base64,
            image_mime_type=body.product_image_mime,
        ),
        ChatMessage(
            role="assistant",
            text=chat_response.reply_text,
        ),
    ]
    _ACTIVE_CHAT_SESSIONS[session_id] = history

    return AuthenticityChatResponse(
        session_id=session_id,
        reply_text=chat_response.reply_text,
        stage=chat_response.stage,
    )


@router.post(
    "/{session_id}/message",
    response_model=AuthenticityChatResponse,
    summary="Send a message or upload supporting evidence in the verification chat",
)
async def send_chat_message(session_id: str, body: SendMessageRequest) -> AuthenticityChatResponse:
    """
    Follow-up turn in the verification chat.
    Evaluates seller answers or inspects uploaded evidence (photos of certificates, GI tags, HUID)
    against the grounded regulatory standards.
    """
    history = _ACTIVE_CHAT_SESSIONS.get(session_id, [])

    chat_response = await continue_authenticity_chat(
        history=history,
        user_message=body.message,
        evidence_image_base64=body.evidence_image_base64,
        evidence_image_mime=body.evidence_image_mime,
    )

    # Append to session history
    history.append(
        ChatMessage(
            role="user",
            text=body.message,
            image_base64=body.evidence_image_base64,
            image_mime_type=body.evidence_image_mime,
        )
    )
    history.append(
        ChatMessage(
            role="assistant",
            text=chat_response.reply_text,
        )
    )
    _ACTIVE_CHAT_SESSIONS[session_id] = history

    return AuthenticityChatResponse(
        session_id=session_id,
        reply_text=chat_response.reply_text,
        stage=chat_response.stage,
    )
