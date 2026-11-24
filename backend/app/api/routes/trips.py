"""AI Trip Planner endpoint (stateless; the Android app stores finalized trips on-device)."""

from fastapi import APIRouter

from app.schemas.trip import TripPlanRequest, TripPlanResponse
from app.services.trip_planner import plan_trip

router = APIRouter(prefix="/trips", tags=["trip-planner"])


@router.post(
    "/plan",
    response_model=TripPlanResponse,
    summary="Generate a budget-aware trip plan with clearly labelled estimates",
)
async def create_trip_plan(body: TripPlanRequest) -> TripPlanResponse:
    return await plan_trip(body)
