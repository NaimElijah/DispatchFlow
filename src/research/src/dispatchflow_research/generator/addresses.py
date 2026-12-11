"""Real house addresses read from an OpenStreetMap extract, for synthetic days (FR-45, TS §8).

A house counts when a node or a way carries both `addr:street` and `addr:housenumber`, and the
number is a single one, `12` or `12א`: a tag such as `59,61,63` names several houses at once. A node
stands where it is; a way, usually a building's outline, stands at the mean of its nodes. Only
houses inside a bounding box are kept, and one address text is kept once, at its first position in
text order, so a house tagged on both its entrance and its outline isn't drawn twice.
"""

import re
from dataclasses import dataclass
from pathlib import Path
from statistics import fmean
from typing import Final

import osmium

STREET: Final = "addr:street"
HOUSE_NUMBER: Final = "addr:housenumber"
CITY: Final = "addr:city"
SINGLE_HOUSE_NUMBER: Final = re.compile(r"[0-9]+[א-תA-Za-z]?")
"""A number and at most one letter, which a person types as one address."""
OSM_DECIMALS: Final = 7
"""OpenStreetMap stores coordinates in units of 1e-7 degrees, so a mean is rounded back to that."""


@dataclass(frozen=True)
class Address:
    """A house's address text, as a person would type it, and where it stands in WGS 84 degrees."""

    text: str
    longitude: float
    latitude: float


@dataclass(frozen=True)
class BoundingBox:
    """A box in WGS 84 degrees, its edges inclusive."""

    west: float
    south: float
    east: float
    north: float

    def contains(self, longitude: float, latitude: float) -> bool:
        """Whether the point lies inside the box or on its edge."""
        return self.west <= longitude <= self.east and self.south <= latitude <= self.north


def read_addresses(extract: Path, box: BoundingBox) -> list[Address]:
    """Reads every house address inside the box, sorted by text, each text once.

    Args:
        extract: An `.osm.pbf` file, such as the one `just data` keeps in `data/osm/`.
        box: The area to keep.

    Returns:
        The addresses, sorted by text and then by position, so the same extract always gives the
        same list.

    Raises:
        RuntimeError: pyosmium's own error when the file is missing or isn't an OSM file.
    """
    found: list[Address] = []
    processor = osmium.FileProcessor(str(extract)).with_locations()
    for item in processor.with_filter(osmium.filter.KeyFilter(HOUSE_NUMBER)):
        if isinstance(item, osmium.osm.Node):
            longitude, latitude = item.location.lon, item.location.lat
        elif isinstance(item, osmium.osm.Way):
            longitude = fmean(node.lon for node in item.nodes)
            latitude = fmean(node.lat for node in item.nodes)
        else:
            continue
        tags = item.tags
        if STREET not in tags or not SINGLE_HOUSE_NUMBER.fullmatch(tags[HOUSE_NUMBER]):
            continue
        longitude, latitude = round(longitude, OSM_DECIMALS), round(latitude, OSM_DECIMALS)
        if box.contains(longitude, latitude):
            found.append(Address(_text(tags), longitude, latitude))
    return _once_per_text(sorted(found, key=lambda a: (a.text, a.longitude, a.latitude)))


def _text(tags: osmium.osm.TagList) -> str:
    street_and_number = f"{tags[STREET]} {tags[HOUSE_NUMBER]}"
    return f"{street_and_number}, {tags[CITY]}" if CITY in tags else street_and_number


def _once_per_text(addresses: list[Address]) -> list[Address]:
    seen: set[str] = set()
    kept: list[Address] = []
    for address in addresses:
        if address.text not in seen:
            seen.add(address.text)
            kept.append(address)
    return kept
