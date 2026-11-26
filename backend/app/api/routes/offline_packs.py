"""Offline Shield delta-sync endpoints (public, read-only, no personal data)."""

from fastapi import APIRouter, HTTPException, Query, status

from app.schemas.offline_pack import PackChangesResponse, PackVersionsResponse
from app.services.offline_packs import UnknownRegionError, changes_since, pack_versions

router = APIRouter(prefix="/offline/packs", tags=["offline-shield"])


@router.get(
    "",
    response_model=PackVersionsResponse,
    summary="Latest version of every region pack (cheap check before fetching changes)",
)
async def list_pack_versions() -> PackVersionsResponse:
    return pack_versions()


@router.get(
    "/{region_id}/changes",
    response_model=PackChangesResponse,
    summary="Only the pack items that changed after the version the phone already has",
)
async def get_pack_changes(
    region_id: str,
    since: int = Query(0, ge=0, description="Version the phone currently has (0 = bundled data)"),
) -> PackChangesResponse:
    try:
        return changes_since(region_id, since)
    except UnknownRegionError as error:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND, detail=f"No offline pack for '{region_id}'."
        ) from error
