"""
User repository — all database operations for users and refresh tokens.
All methods accept an AsyncSession and are called from route handlers.
"""

import uuid
from datetime import UTC, datetime

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.user import RefreshToken, User
from app.services.auth import hash_token

# ── User ──────────────────────────────────────────────────────────────────────


async def get_user_by_email(db: AsyncSession, email: str) -> User | None:
    result = await db.execute(select(User).where(User.email == email))
    return result.scalar_one_or_none()


async def get_user_by_id(db: AsyncSession, user_id: uuid.UUID) -> User | None:
    result = await db.execute(select(User).where(User.user_id == user_id))
    return result.scalar_one_or_none()


async def create_user(
    db: AsyncSession,
    email: str,
    password_hash: str,
    display_name: str,
) -> User:
    user = User(email=email, password_hash=password_hash, display_name=display_name)
    db.add(user)
    await db.flush()  # get user_id without committing (session commits via get_db)
    return user


async def update_last_login(db: AsyncSession, user: User) -> None:
    user.last_login_at = datetime.now(UTC)
    db.add(user)


# ── Refresh Tokens ────────────────────────────────────────────────────────────


async def store_refresh_token(
    db: AsyncSession,
    user_id: uuid.UUID,
    raw_token: str,
    expires_at: datetime,
) -> RefreshToken:
    """Hash and store a refresh token. Never stores the raw token."""
    record = RefreshToken(
        user_id=user_id,
        token_hash=hash_token(raw_token),
        expires_at=expires_at,
    )
    db.add(record)
    await db.flush()
    return record


async def get_valid_refresh_token(db: AsyncSession, raw_token: str) -> RefreshToken | None:
    """Look up a non-revoked, non-expired refresh token by its raw value."""
    token_hash = hash_token(raw_token)
    now = datetime.now(UTC)
    result = await db.execute(
        select(RefreshToken).where(
            RefreshToken.token_hash == token_hash,
            RefreshToken.revoked.is_(False),
            RefreshToken.expires_at > now,
        )
    )
    return result.scalar_one_or_none()


async def revoke_refresh_token(db: AsyncSession, raw_token: str) -> None:
    """Mark a refresh token as revoked (logout)."""
    record = await get_valid_refresh_token(db, raw_token)
    if record:
        record.revoked = True
        db.add(record)


async def revoke_all_user_tokens(db: AsyncSession, user_id: uuid.UUID) -> None:
    """Revoke every active refresh token for a user (e.g. password change)."""
    result = await db.execute(
        select(RefreshToken).where(
            RefreshToken.user_id == user_id,
            RefreshToken.revoked.is_(False),
        )
    )
    for token in result.scalars().all():
        token.revoked = True
        db.add(token)
