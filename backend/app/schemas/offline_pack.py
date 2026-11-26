"""Schemas for Offline Shield delta sync."""

from typing import Any, Literal

from pydantic import BaseModel, Field, model_validator

ItemKind = Literal["marker", "advisory", "contact"]


class PackItem(BaseModel):
    """One change to a region pack. A later version of the same id replaces an earlier one."""

    id: str = Field(min_length=1, max_length=120)
    kind: ItemKind
    version: int = Field(ge=1)
    deleted: bool = False
    data: dict[str, Any] | None = None

    @model_validator(mode="after")
    def check_data(self) -> "PackItem":
        if self.deleted:
            return self
        if self.data is None:
            raise ValueError(f"Item {self.id} needs data unless it is deleted.")
        required = {
            "marker": {"title", "description", "latitude", "longitude", "type"},
            "advisory": {"text"},
            "contact": {"text"},
        }[self.kind]
        missing = required - self.data.keys()
        if missing:
            raise ValueError(f"Item {self.id} is missing {sorted(missing)}.")
        return self


class RegionPack(BaseModel):
    version: int = Field(ge=0)
    items: list[PackItem] = Field(default_factory=list)

    @model_validator(mode="after")
    def check_versions(self) -> "RegionPack":
        if any(item.version > self.version for item in self.items):
            raise ValueError("An item has a version newer than its region's version.")
        return self


class PackVersion(BaseModel):
    region_id: str
    version: int


class PackVersionsResponse(BaseModel):
    packs: list[PackVersion]


class PackChangesResponse(BaseModel):
    region_id: str
    since: int
    version: int
    up_to_date: bool
    # True when the client's version is unknown to the server (e.g. ahead of it). The client
    # must then drop its local changes and apply `items` on top of the bundled data.
    reset: bool
    items: list[PackItem]
