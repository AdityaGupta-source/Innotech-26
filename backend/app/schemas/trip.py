"""Pydantic schemas for the AI Trip Planner."""

import datetime as dt
from typing import Literal

from pydantic import BaseModel, Field

PriceStatus = Literal["confirmed", "estimated", "unverified"]
RecommendationCategory = Literal["stay", "food", "attraction", "transport"]


class TripPlanRequest(BaseModel):
    destination: str = Field(min_length=2, max_length=120)
    start_date: dt.date | None = None
    days: int = Field(default=3, ge=1, le=14)
    budget: float = Field(gt=0, le=100_000_000, description="Total budget for all travellers")
    currency: str = Field(default="INR", max_length=10)
    travellers: int = Field(default=1, ge=1, le=20)
    accommodation: str | None = Field(default=None, max_length=80)
    interests: list[str] = Field(default_factory=list, max_length=12)
    food_preferences: list[str] = Field(default_factory=list, max_length=8)
    transport_preferences: list[str] = Field(default_factory=list, max_length=8)
    notes: str | None = Field(default=None, max_length=1000)


class BudgetLine(BaseModel):
    category: str
    label: str
    amount: float
    percent: int


class Recommendation(BaseModel):
    id: str
    category: RecommendationCategory
    name: str
    description: str
    estimated_price: float | None = None
    price_unit: str = ""
    price_status: PriceStatus = "estimated"
    source: str
    booking_url: str


class ItineraryItem(BaseModel):
    time_slot: str
    title: str
    details: str = ""
    estimated_cost: float | None = None


class ItineraryDay(BaseModel):
    day: int
    date: dt.date | None = None
    title: str
    items: list[ItineraryItem]


class TripPlanResponse(BaseModel):
    destination: str
    start_date: dt.date | None
    days: int
    travellers: int
    currency: str
    total_budget: float
    budget_allocation: list[BudgetLine]
    estimated_total: float | None
    over_budget: bool
    budget_warning: str | None
    alternatives: list[str]
    summary: str
    recommendations: list[Recommendation]
    itinerary: list[ItineraryDay]
    data_source: str
    generated_by_ai: bool
    caveats: list[str]
