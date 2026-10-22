"""Application settings loaded from environment variables and .env files."""

from functools import lru_cache

from pydantic import Field, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """
    All settings are read from environment variables.

    Prefixed vars  (SCAMURAI_*) → app config
    Unprefixed vars              → secrets  (DATABASE_URL, JWT_SECRET, GEMINI_API_KEY)

    pydantic-settings reads both because we set env_prefix="" and use
    alias= for the prefixed ones. This keeps .env clean and compatible
    with the SECURITY.md rule: secrets are never prefixed or hardcoded.
    """

    # ── App ──────────────────────────────────────────────────────────────────
    project_name: str = Field("Scamurai Backend", alias="SCAMURAI_PROJECT_NAME")
    environment: str = Field("development", alias="SCAMURAI_ENVIRONMENT")
    api_v1_prefix: str = Field("/api/v1", alias="SCAMURAI_API_V1_PREFIX")
    cors_allowed_origins: str = Field("", alias="SCAMURAI_CORS_ALLOWED_ORIGINS")

    # ── Database (Neon PostgreSQL) ────────────────────────────────────────────
    database_url: str = Field("", alias="DATABASE_URL")

    # ── JWT Auth ──────────────────────────────────────────────────────────────
    jwt_secret: str = Field("change_me_in_production", alias="JWT_SECRET")
    jwt_algorithm: str = Field("HS256", alias="JWT_ALGORITHM")
    access_token_expire_minutes: int = Field(15, alias="ACCESS_TOKEN_EXPIRE_MINUTES")
    refresh_token_expire_days: int = Field(30, alias="REFRESH_TOKEN_EXPIRE_DAYS")

    # ── AI ────────────────────────────────────────────────────────────────────
    gemini_api_key: str = Field("", alias="GEMINI_API_KEY")
    gemini_model: str = Field("gemini-3.5-flash", alias="GEMINI_MODEL")
    gemini_fallback_models: str = Field(
        "gemini-3.5-flash-lite,gemini-3.6-flash,gemini-3.1-flash-lite-preview,gemini-3.8-flash",
        alias="GEMINI_FALLBACK_MODELS",
    )

    model_config = SettingsConfigDict(
        env_file=(".env", ".env.local"),
        env_file_encoding="utf-8",
        populate_by_name=True,  # allow access by field name, not just alias
        extra="ignore",
    )

    @model_validator(mode="after")
    def validate_production_secrets(self) -> "Settings":
        if self.environment.lower() == "production" and self.jwt_secret in {
            "change_me_in_production",
            "replace-with-a-random-secret",
        }:
            raise ValueError("JWT_SECRET must be changed before running in production.")
        return self

    @property
    def cors_origins(self) -> list[str]:
        return [origin.strip() for origin in self.cors_allowed_origins.split(",") if origin.strip()]

    @property
    def gemini_model_candidates(self) -> list[str]:
        """Ordered list of Gemini models to try, starting with primary model then fallbacks."""
        candidates: list[str] = []
        if self.gemini_model and self.gemini_model.strip():
            candidates.append(self.gemini_model.strip())
        if self.gemini_fallback_models:
            for m in self.gemini_fallback_models.split(","):
                m = m.strip()
                if m and m not in candidates:
                    candidates.append(m)
        return candidates or ["gemini-3.5-flash"]

    @property
    def async_database_url(self) -> str:
        """
        Return asyncpg-compatible URL.
        asyncpg does not accept sslmode or channel_binding as query params,
        so we strip them here. SSL is enabled separately via connect_args.
        """
        from urllib.parse import parse_qs, urlencode, urlparse

        url = self.database_url
        if not url:
            return url

        if url.startswith("postgresql://"):
            url = url.replace("postgresql://", "postgresql+asyncpg://", 1)

        # Strip params asyncpg doesn't understand
        _STRIP = {"sslmode", "channel_binding"}
        parsed = urlparse(url)
        params = {k: v for k, v in parse_qs(parsed.query).items() if k not in _STRIP}
        # Flatten single-value lists from parse_qs
        flat_params = {k: v[0] if len(v) == 1 else v for k, v in params.items()}
        clean_query = urlencode(flat_params, doseq=True)
        return parsed._replace(query=clean_query).geturl()


@lru_cache
def get_settings() -> Settings:
    return Settings()


settings = get_settings()
