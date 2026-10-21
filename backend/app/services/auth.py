"""
Auth service — password hashing and JWT token creation/verification.
Passwords are hashed with bcrypt. Tokens use python-jose (HS256).
"""

import hashlib
import uuid
from datetime import UTC, datetime, timedelta

import bcrypt
from jose import JWTError, jwt

from app.core.config import settings

# ── Password helpers ──────────────────────────────────────────────────────────


def _password_digest(plain: str) -> bytes:
    """Normalize passwords before bcrypt's 72-byte input limit is applied."""
    return hashlib.sha256(plain.encode("utf-8")).digest()


def hash_password(plain: str) -> str:
    """Return a bcrypt hash of a password of any supported API length."""
    return bcrypt.hashpw(_password_digest(plain), bcrypt.gensalt()).decode("ascii")


def verify_password(plain: str, hashed: str) -> bool:
    """Return True if plain matches the stored bcrypt hash."""
    try:
        return bcrypt.checkpw(_password_digest(plain), hashed.encode("ascii"))
    except (UnicodeEncodeError, ValueError):
        return False


# ── JWT helpers ───────────────────────────────────────────────────────────────


def _now_utc() -> datetime:
    return datetime.now(UTC)


def create_access_token(user_id: uuid.UUID) -> tuple[str, datetime]:
    """
    Create a short-lived JWT access token.
    Returns (token_string, expiry_datetime).
    """
    expires_at = _now_utc() + timedelta(minutes=settings.access_token_expire_minutes)
    payload = {
        "sub": str(user_id),
        "type": "access",
        "iat": _now_utc(),
        "exp": expires_at,
    }
    token = jwt.encode(payload, settings.jwt_secret, algorithm=settings.jwt_algorithm)
    return token, expires_at


def create_refresh_token(user_id: uuid.UUID) -> tuple[str, datetime]:
    """
    Create a long-lived JWT refresh token.
    Returns (token_string, expiry_datetime).
    """
    expires_at = _now_utc() + timedelta(days=settings.refresh_token_expire_days)
    payload = {
        "sub": str(user_id),
        "type": "refresh",
        "jti": str(uuid.uuid4()),  # unique per token so we can revoke individually
        "iat": _now_utc(),
        "exp": expires_at,
    }
    token = jwt.encode(payload, settings.jwt_secret, algorithm=settings.jwt_algorithm)
    return token, expires_at


def decode_token(token: str, expected_type: str) -> dict:
    """
    Decode and validate a JWT. Raises JWTError on any problem.
    expected_type must be 'access' or 'refresh'.
    """
    payload = jwt.decode(token, settings.jwt_secret, algorithms=[settings.jwt_algorithm])
    if payload.get("type") != expected_type:
        raise JWTError("Wrong token type")
    return payload


def hash_token(token: str) -> str:
    """SHA-256 hash of a refresh token for safe DB storage."""
    return hashlib.sha256(token.encode()).hexdigest()
