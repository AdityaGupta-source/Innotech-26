"""SQLAlchemy models for the AI Trip Planner feature."""

import uuid
from datetime import date as date_type
from datetime import datetime

from sqlalchemy import Date, DateTime, Enum, Float, ForeignKey, Integer, String, Text, func
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column

from app.db.session import Base


class Trip(Base):
    __tablename__ = "trips"

    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("users.user_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    trip_name: Mapped[str] = mapped_column(String(255), nullable=False)
    destination_name: Mapped[str] = mapped_column(String(255), nullable=False)
    start_date: Mapped[date_type | None] = mapped_column(Date, nullable=True)
    end_date: Mapped[date_type | None] = mapped_column(Date, nullable=True)
    total_budget: Mapped[float | None] = mapped_column(Float, nullable=True)
    currency: Mapped[str] = mapped_column(String(10), default="INR", nullable=False)
    num_travellers: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    # planning / finalized
    status: Mapped[str] = mapped_column(
        Enum("planning", "finalized", name="trip_status_enum"), default="planning", nullable=False
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )


class TripPreferences(Base):
    __tablename__ = "trip_preferences"

    pref_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trips.trip_id", ondelete="CASCADE"),
        nullable=False,
        unique=True,
        index=True,
    )
    accommodation_type: Mapped[str | None] = mapped_column(String(100), nullable=True)
    interests: Mapped[str | None] = mapped_column(Text, nullable=True)  # comma-separated
    food_preferences: Mapped[str | None] = mapped_column(Text, nullable=True)
    transport_preferences: Mapped[str | None] = mapped_column(Text, nullable=True)
    other_notes: Mapped[str | None] = mapped_column(Text, nullable=True)


class TripRecommendation(Base):
    __tablename__ = "trip_recommendations"

    rec_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trips.trip_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    # hotel / restaurant / attraction / transport
    category: Mapped[str] = mapped_column(String(50), nullable=False)
    name: Mapped[str] = mapped_column(String(255), nullable=False)
    estimated_price: Mapped[float | None] = mapped_column(Float, nullable=True)
    # confirmed / estimated / outdated / unverified
    price_source: Mapped[str] = mapped_column(String(50), default="estimated", nullable=False)
    booking_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    is_selected: Mapped[bool] = mapped_column(default=False, nullable=False)
    notes: Mapped[str | None] = mapped_column(Text, nullable=True)


class TripItineraryDay(Base):
    __tablename__ = "trip_itinerary_days"

    day_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trips.trip_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    day_number: Mapped[int] = mapped_column(Integer, nullable=False)
    date: Mapped[date_type | None] = mapped_column(Date, nullable=True)
    notes: Mapped[str | None] = mapped_column(Text, nullable=True)


class TripItineraryItem(Base):
    __tablename__ = "trip_itinerary_items"

    item_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    day_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trip_itinerary_days.day_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    rec_id: Mapped[uuid.UUID | None] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trip_recommendations.rec_id", ondelete="SET NULL"),
        nullable=True,
    )
    title: Mapped[str] = mapped_column(String(255), nullable=False)
    time_slot: Mapped[str | None] = mapped_column(String(50), nullable=True)  # e.g. "09:00-11:00"
    estimated_cost: Mapped[float | None] = mapped_column(Float, nullable=True)
    booking_status: Mapped[str] = mapped_column(String(50), default="not_booked", nullable=False)


class TripBudgetBreakdown(Base):
    __tablename__ = "trip_budget_breakdown"

    budget_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trips.trip_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    # accommodation / food / transport / activities / emergency_reserve
    category: Mapped[str] = mapped_column(String(50), nullable=False)
    allocated_amount: Mapped[float] = mapped_column(Float, default=0.0, nullable=False)
    actual_spent: Mapped[float] = mapped_column(Float, default=0.0, nullable=False)


class TripDocument(Base):
    __tablename__ = "trip_documents"

    doc_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), primary_key=True, default=uuid.uuid4
    )
    trip_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("trips.trip_id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    # booking / ticket / visa / other
    document_type: Mapped[str] = mapped_column(String(50), nullable=False)
    file_url: Mapped[str] = mapped_column(Text, nullable=False)  # URL to object store
    description: Mapped[str | None] = mapped_column(Text, nullable=True)
    uploaded_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now(), nullable=False
    )
