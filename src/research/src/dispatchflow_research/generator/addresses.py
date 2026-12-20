"""Real house addresses read from an OpenStreetMap extract, for synthetic days (FR-45, TS §8).

A house counts when a node or a way carries both `addr:street` and `addr:housenumber`, and the
number is a single one, `12` or `12א`: a tag such as `59,61,63` names several houses at once. A node
stands where it is; a way, usually a building's outline, stands at the mean of its nodes. Only
houses inside a bounding box are kept, and one address text is kept once, at its first position in
text order, so a house tagged on both its entrance and its outline isn't drawn twice.

Every address names its city, or a geocoder could place it in another one. Most houses carry no
`addr:city`, and a tagged one can be wrong, so the city is the town whose boundary holds the house
(decided on #159, 2026-12-11):

- inside a town, the town's name; a house whose `addr:city` names a different town is skipped;
- in no town, as when only a regional council holds it, its `addr:city`; a house without one is
  skipped.
"""

import re
from collections.abc import Sequence
from dataclasses import dataclass
from itertools import pairwise
from pathlib import Path
from statistics import fmean
from typing import Final

import osmium

STREET: Final = "addr:street"
HOUSE_NUMBER: Final = "addr:housenumber"
CITY: Final = "addr:city"
BOUNDARY: Final = "boundary"
ADMINISTRATIVE: Final = "administrative"
ADMIN_LEVEL: Final = "admin_level"
TOWN_LEVEL: Final = "8"
"""OpenStreetMap's level for Israel's towns, and for its regional councils too."""
NAME: Final = "name"
HEBREW_NAME: Final = "name:he"
REGIONAL_COUNCIL: Final = "מועצה אזורית"
"""How a regional council's name starts: the only thing that tells its boundary from a town's."""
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


type _Ring = Sequence[tuple[float, float]]
"""A closed ring's corners, longitude first; its last corner repeats its first."""


@dataclass(frozen=True)
class _House:
    """A house as it is tagged, before its town is known."""

    street_and_number: str
    tagged_city: str | None
    longitude: float
    latitude: float


@dataclass(frozen=True)
class _Town:
    """A town's name and every ring of its boundary, its outer rings and its holes alike."""

    name: str
    rings: tuple[_Ring, ...]

    def holds(self, longitude: float, latitude: float) -> bool:
        """Whether the point is inside the town.

        A line east from it then crosses the rings an odd number of times, which counts a hole as
        outside and several parts as one town. A point exactly on the boundary may go either way.
        """
        crossings = sum(_crossings_east(ring, longitude, latitude) for ring in self.rings)
        return crossings % 2 == 1


def read_addresses(extract: Path, box: BoundingBox) -> list[Address]:
    """Reads every house address inside the box, sorted by text, each text once.

    Args:
        extract: An `.osm.pbf` file that holds whole town boundaries, such as the country's in
            `data/osm/`. A clip to the box cuts the boundaries that cross its edge, and a town whose
            boundary isn't whole is read as no town.
        box: The area to keep.

    Returns:
        The addresses, sorted by text and then by position, so the same extract always gives the
        same list.

    Raises:
        RuntimeError: pyosmium's own error when the file is missing or isn't an OSM file.
    """
    houses, towns = _read_houses_and_towns(extract, box)
    found = [address for house in houses if (address := _address(house, towns)) is not None]
    return _once_per_text(sorted(found, key=lambda a: (a.text, a.longitude, a.latitude)))


def _read_houses_and_towns(extract: Path, box: BoundingBox) -> tuple[list[_House], list[_Town]]:
    """Reads the extract once for both, since a boundary is whole only after every house is read."""
    houses: list[_House] = []
    towns: list[_Town] = []
    processor = (
        osmium.FileProcessor(str(extract))
        .with_areas(osmium.filter.TagFilter((BOUNDARY, ADMINISTRATIVE)))
        .with_filter(osmium.filter.KeyFilter(HOUSE_NUMBER, BOUNDARY))
    )
    for item in processor:
        if isinstance(item, osmium.osm.Area):
            town = _town(item)
            if town is not None:
                towns.append(town)
            continue
        tags = item.tags
        if STREET not in tags or HOUSE_NUMBER not in tags:
            continue
        number = tags[HOUSE_NUMBER]
        if not SINGLE_HOUSE_NUMBER.fullmatch(number):
            continue
        if isinstance(item, osmium.osm.Node):
            longitude, latitude = item.location.lon, item.location.lat
        elif isinstance(item, osmium.osm.Way):
            longitude = fmean(node.lon for node in item.nodes)
            latitude = fmean(node.lat for node in item.nodes)
        else:
            continue
        longitude, latitude = round(longitude, OSM_DECIMALS), round(latitude, OSM_DECIMALS)
        if box.contains(longitude, latitude):
            houses.append(_House(f"{tags[STREET]} {number}", tags.get(CITY), longitude, latitude))
    return houses, sorted(towns, key=lambda town: town.name)


def _town(area: osmium.osm.Area) -> _Town | None:
    """The town an area bounds, or None when it bounds something else, such as a district."""
    tags = area.tags
    if tags.get(BOUNDARY) != ADMINISTRATIVE or tags.get(ADMIN_LEVEL) != TOWN_LEVEL:
        return None
    name = tags.get(HEBREW_NAME) or tags.get(NAME)
    if name is None or name.startswith(REGIONAL_COUNCIL):
        return None
    rings: list[_Ring] = []
    for outer in area.outer_rings():
        rings.append([(node.lon, node.lat) for node in outer])
        rings.extend([(node.lon, node.lat) for node in hole] for hole in area.inner_rings(outer))
    return _Town(name, tuple(rings))


def _address(house: _House, towns: Sequence[_Town]) -> Address | None:
    """The house's address with its city, or None when its city is missing or contradicted."""
    town = next((t.name for t in towns if t.holds(house.longitude, house.latitude)), None)
    tagged = house.tagged_city
    if town is not None and tagged is not None and _spelling(tagged) != _spelling(town):
        return None
    city = town or tagged
    if city is None:
        return None
    return Address(f"{house.street_and_number}, {city}", house.longitude, house.latitude)


def _spelling(city: str) -> str:
    """A city's name with a hyphen read as a space, so `באר-שבע` is `באר שבע`."""
    return city.replace("-", " ")


def _crossings_east(ring: _Ring, longitude: float, latitude: float) -> int:
    """How many of the ring's edges a line going east from the point crosses."""
    crossings = 0
    for (from_lon, from_lat), (to_lon, to_lat) in pairwise(ring):
        # One end counts as above and the other as not, so a corner on the line is crossed once.
        if (from_lat > latitude) != (to_lat > latitude):
            crossing = from_lon + (latitude - from_lat) / (to_lat - from_lat) * (to_lon - from_lon)
            crossings += crossing > longitude
    return crossings


def _once_per_text(addresses: list[Address]) -> list[Address]:
    seen: set[str] = set()
    kept: list[Address] = []
    for address in addresses:
        if address.text not in seen:
            seen.add(address.text)
            kept.append(address)
    return kept
