import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app.main import app
from app.schemas.offline_pack import RegionPack
from app.services import offline_packs

client = TestClient(app)

MARKER = {"title": "New Police Booth", "description": "Gate 2", "latitude": 26.9,
          "longitude": 75.8, "type": "police"}


def _packs():
    return {
        "rajasthan_jaipur": RegionPack(
            version=3,
            items=[
                {"id": "advisory:0", "kind": "advisory", "version": 1, "data": {"text": "old"}},
                {"id": "marker:new-police-booth", "kind": "marker", "version": 2, "data": MARKER},
                {"id": "advisory:0", "kind": "advisory", "version": 3, "data": {"text": "newer"}},
            ],
        )
    }


def test_only_changes_after_since_are_returned() -> None:
    result = offline_packs.changes_since("rajasthan_jaipur", 2, _packs())
    assert result.version == 3
    assert result.up_to_date is False
    assert [i.id for i in result.items] == ["advisory:0"]
    assert result.items[0].data == {"text": "newer"}


def test_full_history_is_collapsed_to_latest_per_id() -> None:
    result = offline_packs.changes_since("rajasthan_jaipur", 0, _packs())
    assert [(i.id, i.version) for i in result.items] == [
        ("marker:new-police-booth", 2),
        ("advisory:0", 3),
    ]


def test_up_to_date_returns_nothing() -> None:
    result = offline_packs.changes_since("rajasthan_jaipur", 3, _packs())
    assert result.up_to_date is True
    assert result.items == []


def test_client_ahead_of_server_gets_reset() -> None:
    result = offline_packs.changes_since("rajasthan_jaipur", 9, _packs())
    assert result.reset is True
    assert len(result.items) == 2


def test_unknown_region() -> None:
    with pytest.raises(offline_packs.UnknownRegionError):
        offline_packs.changes_since("atlantis", 0, _packs())


def test_invalid_items_are_rejected() -> None:
    with pytest.raises(ValidationError):
        RegionPack(version=1, items=[{"id": "m", "kind": "marker", "version": 1,
                                      "data": {"title": "x"}}])
    with pytest.raises(ValidationError):
        RegionPack(version=1, items=[{"id": "a", "kind": "advisory", "version": 2,
                                      "data": {"text": "too new"}}])


def test_bundled_change_log_is_valid_and_served() -> None:
    offline_packs.load_packs.cache_clear()
    versions = client.get("/api/v1/offline/packs").json()["packs"]
    ids = {p["region_id"] for p in versions}
    assert {"rajasthan_jaipur", "india_national", "goa_coastal"} <= ids

    response = client.get("/api/v1/offline/packs/rajasthan_jaipur/changes?since=0")
    assert response.status_code == 200
    assert response.json()["region_id"] == "rajasthan_jaipur"

    assert client.get("/api/v1/offline/packs/atlantis/changes").status_code == 404
    assert client.get("/api/v1/offline/packs/goa_coastal/changes?since=-1").status_code == 422
