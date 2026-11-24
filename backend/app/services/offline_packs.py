"""
Offline Shield delta sync.

The Android app bundles every region's safety data (police posts, scam advisories, contacts)
as version 0. This service serves only what changed after the version a phone already has,
so a sync never re-downloads the whole pack.
"""

import json
from functools import lru_cache
from pathlib import Path

from app.schemas.offline_pack import (
    PackChangesResponse,
    PackItem,
    PackVersion,
    PackVersionsResponse,
    RegionPack,
)

DEFAULT_CHANGES_FILE = Path(__file__).resolve().parent.parent / "data" / "offline_pack_changes.json"


class UnknownRegionError(KeyError):
    pass


@lru_cache
def load_packs(path: str = str(DEFAULT_CHANGES_FILE)) -> dict[str, RegionPack]:
    """Load and validate the change log once. A malformed file fails loudly at first use."""
    raw = json.loads(Path(path).read_text(encoding="utf-8"))
    return {region_id: RegionPack(**pack) for region_id, pack in raw["packs"].items()}


def pack_versions(packs: dict[str, RegionPack] | None = None) -> PackVersionsResponse:
    packs = packs if packs is not None else load_packs()
    return PackVersionsResponse(
        packs=[PackVersion(region_id=rid, version=p.version) for rid, p in sorted(packs.items())]
    )


def changes_since(
    region_id: str, since: int, packs: dict[str, RegionPack] | None = None
) -> PackChangesResponse:
    packs = packs if packs is not None else load_packs()
    pack = packs.get(region_id)
    if pack is None:
        raise UnknownRegionError(region_id)

    reset = since > pack.version
    effective_since = 0 if reset else since
    # Collapse to the newest entry per id so the client applies each item once.
    latest: dict[str, PackItem] = {}
    for item in sorted(pack.items, key=lambda i: i.version):
        if item.version > effective_since:
            latest[item.id] = item

    return PackChangesResponse(
        region_id=region_id,
        since=since,
        version=pack.version,
        up_to_date=not reset and since == pack.version,
        reset=reset,
        items=sorted(latest.values(), key=lambda i: i.version),
    )
