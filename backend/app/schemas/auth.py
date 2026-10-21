"""Pydantic schemas for auth and user endpoints."""

import uuid
from datetime import datetime

from pydantic import BaseModel, EmailStr, Field

# ── Register ──────────────────────────────────────────────────────────────────


class RegisterRequest(BaseModel):
    email: EmailStr
    password: str = Field(min_length=8, max_length=128)
    display_name: str = Field(min_length=1, max_length=100)


class RegisterResponse(BaseModel):
    user_id: uuid.UUID
    email: str
    display_name: str
    created_at: datetime

    model_config = {"from_attributes": True}


# ── Login ─────────────────────────────────────────────────────────────────────


class LoginRequest(BaseModel):
    email: EmailStr
    password: str


class TokenResponse(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"
    expires_in: int  # seconds until access token expires


# ── Refresh ───────────────────────────────────────────────────────────────────


class RefreshRequest(BaseModel):
    refresh_token: str


# ── Current User ──────────────────────────────────────────────────────────────


class UserResponse(BaseModel):
    user_id: uuid.UUID
    email: str
    display_name: str
    created_at: datetime
    last_login_at: datetime | None

    model_config = {"from_attributes": True}
