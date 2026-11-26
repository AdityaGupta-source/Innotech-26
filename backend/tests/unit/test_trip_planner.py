import json
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.schemas.trip import TripPlanRequest
from app.services import trip_planner

client = TestClient(app)


def _payload(**overrides):
    body = {
        "destination": "Jaipur",
        "start_date": "2026-12-10",
        "days": 3,
        "budget": 30000,
        "travellers": 2,
        "accommodation": "Mid-range hotel",
        "interests": ["Heritage", "Food"],
    }
    body.update(overrides)
    return body


def test_budget_allocation_is_deterministic_and_sums_to_total() -> None:
    lines = trip_planner.allocate_budget(TripPlanRequest(**_payload()))
    assert sum(line.percent for line in lines) == 100
    assert sum(line.amount for line in lines) == pytest.approx(30000, abs=5)
    assert any(line.category == "reserve" for line in lines)


def test_template_plan_when_ai_unavailable(monkeypatch) -> None:
    async def fail(_prompt):
        raise RuntimeError("Gemini analysis is not configured.")

    monkeypatch.setattr(trip_planner, "_ask_model", fail)
    response = client.post("/api/v1/trips/plan", json=_payload())

    assert response.status_code == 200
    data = response.json()
    assert data["generated_by_ai"] is False
    assert len(data["itinerary"]) == 3
    assert data["itinerary"][1]["date"] == "2026-12-11"
    # Template must not invent prices for specific places.
    assert all(r["estimated_price"] is None for r in data["recommendations"])
    assert all(r["price_status"] == "unverified" for r in data["recommendations"])


def test_ai_plan_uses_server_built_links_and_flags_over_budget(monkeypatch) -> None:
    model_json = {
        "summary": "A heritage trip.",
        "stays": [{"name": "Some Palace Hotel", "description": "Grand",
                   "price_per_room_per_night": 20000, "url": "https://evil.example"}],
        "food": [{"name": "Old City Dhaba", "description": "Thalis", "price_for_two": 600}],
        "attractions": [{"name": "Amber Fort", "description": "Fort", "entry_fee_per_person": 200}],
        "transport": [{"name": "App-based taxi", "description": "Metered", "typical_cost": "abc"}],
        "itinerary": [{"day": 1, "title": "Forts", "items": [
            {"time_slot": "09:00", "title": "Amber Fort", "estimated_cost": 400}]}],
        "alternatives": [],
    }

    async def fake_model(_prompt):
        return model_json

    monkeypatch.setattr(trip_planner, "_ask_model", fake_model)
    data = client.post("/api/v1/trips/plan", json=_payload()).json()

    assert data["generated_by_ai"] is True
    stay = next(r for r in data["recommendations"] if r["category"] == "stay")
    assert stay["booking_url"].startswith("https://www.google.com/maps/search/")
    assert "evil" not in json.dumps(data)
    transport = next(r for r in data["recommendations"] if r["category"] == "transport")
    assert transport["estimated_price"] is None
    # Missing days are padded so the itinerary always matches the requested length.
    assert len(data["itinerary"]) == 3
    # 20000 * 2 nights * 1 room + 400 = 40400 > spendable (30000 - reserve)
    assert data["over_budget"] is True
    assert data["estimated_total"] == 40400
    assert data["alternatives"]


def test_low_budget_warning(monkeypatch) -> None:
    async def fail(_prompt):
        raise RuntimeError("offline")

    monkeypatch.setattr(trip_planner, "_ask_model", fail)
    data = client.post(
        "/api/v1/trips/plan", json=_payload(budget=1000, days=2, travellers=2)
    ).json()
    assert data["over_budget"] is True
    assert "per person per day" in data["budget_warning"]
    assert data["alternatives"]


def test_rejects_invalid_days() -> None:
    response = client.post("/api/v1/trips/plan", json=_payload(days=0))
    assert response.status_code == 422


def test_model_response_parsing_with_fenced_json(monkeypatch) -> None:
    async def fake_generate(_prompt, **_kwargs):
        return SimpleNamespace(text='```json\n{"summary": "x", "stays": []}\n```')

    import app.integrations.gemini_authenticity as gemini

    monkeypatch.setattr(gemini, "generate_content_with_fallback", fake_generate)
    import asyncio

    data = asyncio.run(trip_planner._ask_model("prompt"))
    assert data["summary"] == "x"
