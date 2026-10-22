"""Auth routes: /register, /login, /refresh, /logout, /me."""

from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, status
from jose import JWTError
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.security import get_current_user
from app.db.session import get_db
from app.models.user import User
from app.repositories import user as user_repo
from app.schemas.auth import (
    LoginRequest,
    RefreshRequest,
    RegisterRequest,
    RegisterResponse,
    TokenResponse,
    UserResponse,
)
from app.services.auth import (
    create_access_token,
    create_refresh_token,
    decode_token,
    hash_password,
    verify_password,
)

router = APIRouter(prefix="/auth", tags=["auth"])


@router.post(
    "/register",
    response_model=RegisterResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Create a new user account",
)
async def register(body: RegisterRequest, db: AsyncSession = Depends(get_db)) -> RegisterResponse:
    email = str(body.email).strip().lower()
    existing = await user_repo.get_user_by_email(db, email)
    if existing:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="An account with this email already exists.",
        )
    user = await user_repo.create_user(
        db,
        email=email,
        password_hash=hash_password(body.password),
        display_name=body.display_name,
    )
    return RegisterResponse.model_validate(user)


@router.post(
    "/login",
    response_model=TokenResponse,
    summary="Log in and receive access + refresh tokens",
)
async def login(body: LoginRequest, db: AsyncSession = Depends(get_db)) -> TokenResponse:
    email = str(body.email).strip().lower()
    user = await user_repo.get_user_by_email(db, email)
    if not user or not verify_password(body.password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Incorrect email or password.",
        )
    if not user.is_active:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="This account has been deactivated.",
        )

    access_token, _ = create_access_token(user.user_id)
    refresh_token, refresh_expires = create_refresh_token(user.user_id)

    await user_repo.store_refresh_token(db, user.user_id, refresh_token, refresh_expires)
    await user_repo.update_last_login(db, user)

    return TokenResponse(
        access_token=access_token,
        refresh_token=refresh_token,
        expires_in=60 * 15,  # 15 minutes in seconds
    )


@router.post(
    "/refresh",
    response_model=TokenResponse,
    summary="Exchange a refresh token for a new access + refresh token pair",
)
async def refresh(body: RefreshRequest, db: AsyncSession = Depends(get_db)) -> TokenResponse:
    _401 = HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Invalid or expired refresh token.",
    )
    try:
        payload = decode_token(body.refresh_token, expected_type="refresh")
        user_id = UUID(payload["sub"])
    except (JWTError, KeyError, ValueError):
        raise _401 from None

    record = await user_repo.get_valid_refresh_token(db, body.refresh_token)
    if not record:
        raise _401

    # Rotate: revoke old token, issue new pair
    await user_repo.revoke_refresh_token(db, body.refresh_token)

    user = await user_repo.get_user_by_id(db, user_id)
    if not user or not user.is_active:
        raise _401

    access_token, _ = create_access_token(user_id)
    new_refresh_token, refresh_expires = create_refresh_token(user_id)
    await user_repo.store_refresh_token(db, user_id, new_refresh_token, refresh_expires)

    return TokenResponse(
        access_token=access_token,
        refresh_token=new_refresh_token,
        expires_in=60 * 15,
    )


@router.post(
    "/logout",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Revoke the current refresh token (log out this device)",
)
async def logout(body: RefreshRequest, db: AsyncSession = Depends(get_db)) -> None:
    # Best-effort revocation — don't reveal if token existed
    await user_repo.revoke_refresh_token(db, body.refresh_token)


@router.get(
    "/me",
    response_model=UserResponse,
    summary="Get the currently authenticated user's profile",
)
async def me(current_user: User = Depends(get_current_user)) -> UserResponse:
    return UserResponse.model_validate(current_user)
