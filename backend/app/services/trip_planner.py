"""
AI Trip Planner service.

Reliability rules (see Scamurai_Project_Memory.md, Feature 3):
- The budget split is computed here, deterministically, never by the model.
- Model output is treated as *suggestions*: every price is labelled as an estimate, and booking
  links are search links built here, never URLs produced by the model.
- When the model is unavailable, a clearly labelled template plan is returned that does not
  name any specific business.
"""

import asyncio
import json
import logging
import math
from datetime import timedelta
from typing import Any
from urllib.parse import quote_plus

from pydantic import BaseModel

from app.schemas.trip import (
    BudgetLine,
    ItineraryDay,
    ItineraryItem,
    Recommendation,
    TripPlanRequest,
    TripPlanResponse,
)

logger = logging.getLogger(__name__)

# Share of the total budget per category. The emergency reserve is never planned against.
_BUDGET_SHARES: dict[str, dict[str, int]] = {
    "budget": {"accommodation": 28, "food": 24, "transport": 18, "activities": 18, "reserve": 12},
    "standard": {"accommodation": 35, "food": 22, "transport": 15, "activities": 18, "reserve": 10},
    "premium": {"accommodation": 45, "food": 20, "transport": 12, "activities": 13, "reserve": 10},
}
_BUDGET_LABELS = {
    "accommodation": "Accommodation",
    "food": "Food",
    "transport": "Transport",
    "activities": "Activities & entry fees",
    "reserve": "Emergency reserve",
}
# Below this per-person, per-day amount (INR) a trip in India is very hard to do safely.
MIN_DAILY_PER_PERSON_INR = 1200.0

_AI_SOURCE = "AI suggestion (Gemini). Not checked against a live provider."
_TEMPLATE_SOURCE = "Search link only. No specific place has been recommended."

_CAVEATS = [
    "Prices are rough estimates, not live quotes. Confirm the price and availability with the "
    "provider before you pay.",
    "Places are suggestions. Check opening days, reviews, and that the place still operates.",
    "Booking links open a search. Scamurai does not make reservations for you.",
]


def _tier(accommodation: str | None) -> str:
    value = (accommodation or "").lower()
    if any(word in value for word in ("hostel", "budget", "dorm", "homestay", "guest")):
        return "budget"
    if any(word in value for word in ("premium", "luxury", "resort", "5")):
        return "premium"
    return "standard"


def allocate_budget(request: TripPlanRequest) -> list[BudgetLine]:
    shares = _BUDGET_SHARES[_tier(request.accommodation)]
    return [
        BudgetLine(
            category=category,
            label=_BUDGET_LABELS[category],
            amount=round(request.budget * percent / 100, 0),
            percent=percent,
        )
        for category, percent in shares.items()
    ]


def nights_for(days: int) -> int:
    return max(1, days - 1)


def rooms_for(travellers: int) -> int:
    return max(1, math.ceil(travellers / 2))


def maps_search_url(query: str) -> str:
    return f"https://www.google.com/maps/search/?api=1&query={quote_plus(query)}"


def web_search_url(query: str) -> str:
    return f"https://www.google.com/search?q={quote_plus(query)}"


def _as_price(value: Any) -> float | None:
    try:
        number = float(value)
    except (TypeError, ValueError):
        return None
    if not math.isfinite(number) or number < 0 or number > 10_000_000:
        return None
    return round(number, 0)


def _text(value: Any, limit: int) -> str:
    return str(value or "").strip()[:limit]


# ── Prompt ─────────────────────────────────────────────────────────────────────

_PLAN_PROMPT = """
You are a careful travel planner for tourists visiting India.

Trip details:
- Destination: {destination}
- Length: {days} day(s), {nights} night(s)
- Start date: {start_date}
- Travellers: {travellers}
- Total budget for the whole group: {budget} {currency}
- Spendable budget (after an emergency reserve): {spendable} {currency}
- Stay preference: {accommodation}
- Interests: {interests}
- Food preferences: {food}
- Transport preferences: {transport}
- Other notes: {notes}

Rules:
- Only suggest places you are confident are real, well-known and long-established. If you are not
  sure a specific business exists, describe a type of place instead (for example "Family-run
  guesthouse near the old town") rather than inventing a name.
- Do NOT include any URLs, phone numbers, or claims about current availability.
- All prices are rough estimates in {currency}. Use realistic local prices.
- Keep the whole plan inside the spendable budget where possible. If it cannot fit, say so in
  "alternatives" with concrete cheaper options.
- Itinerary "estimated_cost" is the total for the WHOLE group for that item (meals, tickets,
  local transport). Do not include the hotel in the itinerary costs.
- Use simple, friendly English with short sentences.
- The itinerary must have exactly {days} day(s).

Respond ONLY with valid JSON in this shape, no markdown fences:
{{
  "summary": "2-3 sentences describing the plan",
  "stays": [{{"name": "...", "description": "...", "price_per_room_per_night": 0}}],
  "food": [{{"name": "...", "description": "...", "price_for_two": 0}}],
  "attractions": [{{"name": "...", "description": "...", "entry_fee_per_person": 0}}],
  "transport": [{{"name": "...", "description": "...", "typical_cost": 0}}],
  "itinerary": [
    {{"day": 1, "title": "...", "items": [
      {{"time_slot": "09:00-11:00", "title": "...", "details": "...", "estimated_cost": 0}}
    ]}}
  ],
  "alternatives": ["..."]
}}
Give 3 stays, 4 food places, 4-6 attractions, 2-3 transport options.
"""


def _build_prompt(request: TripPlanRequest, allocation: list[BudgetLine]) -> str:
    reserve = next(line.amount for line in allocation if line.category == "reserve")

    def joined(values: list[str]) -> str:
        return ", ".join(v.strip() for v in values if v.strip()) or "No preference"

    return _PLAN_PROMPT.format(
        destination=request.destination.strip(),
        days=request.days,
        nights=nights_for(request.days),
        start_date=request.start_date.isoformat() if request.start_date else "Not fixed",
        travellers=request.travellers,
        budget=round(request.budget),
        spendable=round(request.budget - reserve),
        currency=request.currency,
        accommodation=request.accommodation or "No preference",
        interests=joined(request.interests),
        food=joined(request.food_preferences),
        transport=joined(request.transport_preferences),
        notes=(request.notes or "None").strip(),
    )


# ── Parsing model output ───────────────────────────────────────────────────────

_CATEGORY_FIELDS = {
    "stay": ("stays", "price_per_room_per_night", "per room per night"),
    "food": ("food", "price_for_two", "for two"),
    "attraction": ("attractions", "entry_fee_per_person", "per person"),
    "transport": ("transport", "typical_cost", "typical cost"),
}
_CATEGORY_LIMITS = {"stay": 3, "food": 4, "attraction": 6, "transport": 3}


def _recommendations_from_model(data: dict, destination: str) -> list[Recommendation]:
    results: list[Recommendation] = []
    for category, (key, price_key, unit) in _CATEGORY_FIELDS.items():
        items = data.get(key)
        if not isinstance(items, list):
            continue
        for index, item in enumerate(items[: _CATEGORY_LIMITS[category]]):
            if not isinstance(item, dict):
                continue
            name = _text(item.get("name"), 120)
            if not name:
                continue
            query = f"{name}, {destination}"
            results.append(
                Recommendation(
                    id=f"{category}-{index + 1}",
                    category=category,  # type: ignore[arg-type]
                    name=name,
                    description=_text(item.get("description"), 400),
                    estimated_price=_as_price(item.get(price_key)),
                    price_unit=unit,
                    price_status="estimated",
                    source=_AI_SOURCE,
                    booking_url=(
                        web_search_url(query) if category == "transport" else maps_search_url(query)
                    ),
                )
            )
    return results


def _itinerary_from_model(data: dict, request: TripPlanRequest) -> list[ItineraryDay]:
    raw_days = data.get("itinerary")
    parsed: list[ItineraryDay] = []
    if isinstance(raw_days, list):
        for raw in raw_days[: request.days]:
            if not isinstance(raw, dict):
                continue
            items = []
            for raw_item in (raw.get("items") or [])[:8]:
                if not isinstance(raw_item, dict):
                    continue
                title = _text(raw_item.get("title"), 160)
                if not title:
                    continue
                items.append(
                    ItineraryItem(
                        time_slot=_text(raw_item.get("time_slot"), 30),
                        title=title,
                        details=_text(raw_item.get("details"), 400),
                        estimated_cost=_as_price(raw_item.get("estimated_cost")),
                    )
                )
            parsed.append(
                ItineraryDay(
                    day=len(parsed) + 1,
                    date=_day_date(request, len(parsed)),
                    title=_text(raw.get("title"), 120) or f"Day {len(parsed) + 1}",
                    items=items,
                )
            )
    # Pad if the model returned fewer days than requested.
    template = _template_itinerary(request)
    while len(parsed) < request.days:
        parsed.append(template[len(parsed)])
    return parsed


def _day_date(request: TripPlanRequest, index: int):
    return request.start_date + timedelta(days=index) if request.start_date else None


def estimate_total(
    recommendations: list[Recommendation],
    itinerary: list[ItineraryDay],
    request: TripPlanRequest,
) -> float | None:
    stays = [r for r in recommendations if r.category == "stay" and r.estimated_price is not None]
    item_costs = [
        item.estimated_cost
        for day in itinerary
        for item in day.items
        if item.estimated_cost is not None
    ]
    if not stays and not item_costs:
        return None
    # Use the cheapest suggested stay so the warning is not overly alarming.
    stay_cost = (
        min(s.estimated_price for s in stays)  # type: ignore[type-var]
        * nights_for(request.days)
        * rooms_for(request.travellers)
        if stays
        else 0.0
    )
    return round(stay_cost + sum(item_costs), 0)


# ── Template fallback ──────────────────────────────────────────────────────────


def _template_itinerary(request: TripPlanRequest) -> list[ItineraryDay]:
    interests = [i for i in request.interests if i.strip()] or ["local sights"]
    days: list[ItineraryDay] = []
    for index in range(request.days):
        if index == 0:
            title = "Arrive and settle in"
            items = [
                ItineraryItem(time_slot="Afternoon", title="Check in to your stay",
                              details="Confirm the price you agreed before handing over cash."),
                ItineraryItem(time_slot="Evening", title="Walk the area near your stay",
                              details="Note the nearest police help desk, pharmacy and ATM."),
            ]
        elif index == request.days - 1 and request.days > 1:
            title = "Final day and departure"
            items = [
                ItineraryItem(time_slot="Morning", title="Last visits and shopping",
                              details="Check printed MRP on packaged goods before paying."),
                ItineraryItem(time_slot="Afternoon", title="Travel to your departure point",
                              details="Use a prepaid or app-metered taxi where available."),
            ]
        else:
            focus = interests[(index - 1) % len(interests)]
            title = f"Explore: {focus}"
            items = [
                ItineraryItem(time_slot="Morning", title=f"{focus.capitalize()} highlights",
                              details="Use the search links below to pick specific places."),
                ItineraryItem(time_slot="Afternoon", title="Local lunch and rest",
                              details="Ask for the menu with prices before ordering."),
                ItineraryItem(time_slot="Evening", title="Optional evening activity",
                              details="Return before late night if you are unsure of the area."),
            ]
        days.append(ItineraryDay(day=index + 1, date=_day_date(request, index), title=title,
                                 items=items))
    return days


def _template_recommendations(request: TripPlanRequest) -> list[Recommendation]:
    destination = request.destination.strip()
    stay_kind = request.accommodation or "Hotels"
    entries = [
        ("stay", f"{stay_kind} in {destination}", "Search and compare stays on the map."),
        ("food", f"Restaurants in {destination}",
         "Search restaurants near your stay and compare reviews."),
        ("attraction", f"Tourist attractions in {destination}",
         "Search the main sights and check official opening hours."),
        ("transport", f"Prepaid taxi and public transport in {destination}",
         "Look for official prepaid counters and metered or app-based rides."),
    ]
    return [
        Recommendation(
            id=f"{category}-search",
            category=category,  # type: ignore[arg-type]
            name=name,
            description=description,
            estimated_price=None,
            price_unit="",
            price_status="unverified",
            source=_TEMPLATE_SOURCE,
            booking_url=(
                web_search_url(name) if category == "transport" else maps_search_url(name)
            ),
        )
        for category, name, description in entries
    ]


# ── Structured output schema (Gemini JSON mode) ────────────────────────────────


class _Stay(BaseModel):
    name: str
    description: str
    price_per_room_per_night: float | None


class _Food(BaseModel):
    name: str
    description: str
    price_for_two: float | None


class _Attraction(BaseModel):
    name: str
    description: str
    entry_fee_per_person: float | None


class _Transport(BaseModel):
    name: str
    description: str
    typical_cost: float | None


class _Item(BaseModel):
    time_slot: str
    title: str
    details: str
    estimated_cost: float | None


class _Day(BaseModel):
    day: int
    title: str
    items: list[_Item]


class _ModelPlan(BaseModel):
    summary: str
    stays: list[_Stay]
    food: list[_Food]
    attractions: list[_Attraction]
    transport: list[_Transport]
    itinerary: list[_Day]
    alternatives: list[str]


# ── Public entry point ─────────────────────────────────────────────────────────


async def _ask_model(prompt: str) -> dict:
    from app.integrations.gemini_authenticity import _extract_json, generate_content_with_fallback

    response = await asyncio.wait_for(
        generate_content_with_fallback(prompt, timeout=60.0, response_schema=_ModelPlan),
        timeout=110.0,
    )
    data = json.loads(_extract_json(response.text))
    if not isinstance(data, dict):
        raise ValueError("Model response was not a JSON object.")
    return data


async def plan_trip(request: TripPlanRequest) -> TripPlanResponse:
    allocation = allocate_budget(request)
    reserve = next(line.amount for line in allocation if line.category == "reserve")
    spendable = request.budget - reserve

    generated_by_ai = True
    try:
        data = await _ask_model(_build_prompt(request, allocation))
        recommendations = _recommendations_from_model(data, request.destination.strip())
        itinerary = _itinerary_from_model(data, request)
        summary = _text(data.get("summary"), 600)
        alternatives = [
            _text(a, 300) for a in (data.get("alternatives") or []) if isinstance(a, str)
        ][:5]
        if not recommendations:
            raise ValueError("Model returned no usable recommendations.")
    except Exception as error:  # noqa: BLE001 — any provider failure falls back to a template
        logger.warning("Trip planner AI unavailable, using template plan: %s", error)
        generated_by_ai = False
        recommendations = _template_recommendations(request)
        itinerary = _template_itinerary(request)
        summary = (
            "AI suggestions are not available right now, so this is a basic plan with no "
            "specific places. Use the search links to choose places, or try again later."
        )
        alternatives = []

    estimated = estimate_total(recommendations, itinerary, request)
    per_person_day = request.budget / request.travellers / request.days
    warnings: list[str] = []
    over_budget = False
    if request.currency.upper() == "INR" and per_person_day < MIN_DAILY_PER_PERSON_INR:
        over_budget = True
        warnings.append(
            f"Your budget is about ₹{per_person_day:,.0f} per person per day. Most trips need "
            f"at least ₹{MIN_DAILY_PER_PERSON_INR:,.0f} for a basic stay, meals and local travel."
        )
    if estimated is not None and estimated > spendable:
        over_budget = True
        warnings.append(
            f"The suggested plan is estimated at {request.currency} {estimated:,.0f}, which is "
            f"more than the {request.currency} {spendable:,.0f} you can spend after keeping an "
            "emergency reserve."
        )
    if over_budget and not alternatives:
        alternatives = [
            "Choose a guesthouse or hostel instead of a hotel.",
            "Shorten the trip by a day or pick fewer paid attractions.",
            "Use shared autos, buses or the metro instead of private taxis.",
        ]

    return TripPlanResponse(
        destination=request.destination.strip(),
        start_date=request.start_date,
        days=request.days,
        travellers=request.travellers,
        currency=request.currency,
        total_budget=request.budget,
        budget_allocation=allocation,
        estimated_total=estimated,
        over_budget=over_budget,
        budget_warning=" ".join(warnings) or None,
        alternatives=alternatives,
        summary=summary,
        recommendations=recommendations,
        itinerary=itinerary,
        data_source=_AI_SOURCE if generated_by_ai else _TEMPLATE_SOURCE,
        generated_by_ai=generated_by_ai,
        caveats=list(_CAVEATS),
    )
