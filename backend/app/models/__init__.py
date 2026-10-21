"""
Models package — import all models here so Alembic autogenerate can discover them.
"""

from app.db.session import Base  # noqa: F401
from app.models.authenticity import (  # noqa: F401
    AuthenticityEvidence,
    AuthenticityResult,
    AuthenticitySession,
)
from app.models.incident import IncidentEvidence, IncidentReport  # noqa: F401
from app.models.trip import (  # noqa: F401
    Trip,
    TripBudgetBreakdown,
    TripDocument,
    TripItineraryDay,
    TripItineraryItem,
    TripPreferences,
    TripRecommendation,
)
from app.models.user import RefreshToken, User  # noqa: F401

__all__ = [
    "Base",
    "User",
    "RefreshToken",
    "AuthenticitySession",
    "AuthenticityEvidence",
    "AuthenticityResult",
    "Trip",
    "TripPreferences",
    "TripRecommendation",
    "TripItineraryDay",
    "TripItineraryItem",
    "TripBudgetBreakdown",
    "TripDocument",
    "IncidentReport",
    "IncidentEvidence",
]
