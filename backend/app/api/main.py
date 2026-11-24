from fastapi import APIRouter

from app.api.routes import analysis, auth, authenticity, authenticity_chat, health, trips

api_router = APIRouter()
api_router.include_router(health.router)
api_router.include_router(analysis.router)
api_router.include_router(auth.router)
api_router.include_router(authenticity.router)
api_router.include_router(authenticity_chat.router)
api_router.include_router(trips.router)
