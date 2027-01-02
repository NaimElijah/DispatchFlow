"""Real house addresses read from an OpenStreetMap extract, for synthetic days (FR-45, TS §8).

A house counts when a node or a way carries both `addr:street` and `addr:housenumber`, and the
number is a single one, `12` or `12א`: a tag such as `59,61,63` names several houses at once. A node
stands where it is; a way, usually a building's outline, stands at the mean of its corners. Only
houses inside a bounding box are kept. An address text is kept once, at the first of its
positions by longitude and then latitude, so a house tagged on both its entrance and its outline
isn't drawn twice.

Every address names its city, or a geocoder could place it in another one. Most houses carry no
`addr:city`, and a tagged one can be wrong, so the city is the town whose boundary holds the house
(decided on 2026-12-11):

- inside a town, the town's name; a house whose `addr:city` differs from that name, with a hyphen
  read as a space, is skipped;
- in no town, as when only a regional council holds it, its `addr:city`; a house without one is
  skipped.

A tag is free text, so a house is also skipped when its address would break a reader of the CSV:
it is over 200 characters, which the core's import refuses; or it holds a character in
`REFUSED_CATEGORIES`, such as a control or a format character; or it starts with `=`, `+`, `-` or
`@`, which Excel runs as a formula.
"""

import re
import unicodedata
from collections.abc import Sequence
from dataclasses import dataclass
from itertools import pairwise
from pathlib import Path
from statistics import StatisticsError, fmean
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
"""How a regional council's name starts, which is how its boundary is told from a town's here."""
SINGLE_HOUSE_NUMBER: Final = re.compile(r"[0-9]+[א-תA-Za-z]?")
"""A number and at most one letter, which a person types as one address."""
LONGEST_ADDRESS: Final = 200
"""The most code points the core takes in an address, its `TextKind.ADDRESS`."""
REFUSED_CATEGORIES: Final = frozenset({"Cc", "Cf", "Cs", "Co", "Cn", "Zl", "Zp"})
"""Unicode's categories the core's `PlainText` refuses in an address.

They are the control and format characters (the newline, the bidi and the zero-width among them),
the surrogates, the private-use and unassigned code points, and the line and paragraph separators.
The core allows a few format characters that this skips too, and refuses a few invisible letters,
such as Hangul fillers, that this lets through.
"""
FORMULA_STARTS: Final = ("=", "+", "-", "@")
"""What Excel reads as the start of a formula."""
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


BEER_SHEVA_BOX: Final = BoundingBox(west=34.71, south=31.19, east=34.90, north=31.39)
"""The bounds of `infra/osrm/beer-sheva.geojson`, so every address lies where OSRM routes."""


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
    """A town's name, every ring of its boundary, outer rings and holes alike, and their bounds."""

    name: str
    rings: tuple[_Ring, ...]
    bounds: BoundingBox

    def contains(self, longitude: float, latitude: float) -> bool:
        """Whether the point is inside the town.

        A line east from it then crosses the rings an odd number of times, which counts a hole as
        outside and several parts as one town. A point exactly on the boundary may go either way.
        The bounds come first, since most towns are nowhere near the point.
        """
        if not self.bounds.contains(longitude, latitude):
            return False
        crossings = sum(_count_crossings_east(ring, longitude, latitude) for ring in self.rings)
        return crossings % 2 == 1


def read_addresses(extract: Path, box: BoundingBox) -> list[Address]:
    """Reads every house address inside the box, sorted by text, each text once.

    Args:
        extract: An `.osm.pbf` file that holds whole town boundaries, such as the country's in
            `data/osm/`. A clip to the box cuts the boundaries that cross its edge, and a town whose
            boundary isn't whole is read as no town.
        box: The area to keep.

    Returns:
        The addresses, sorted by text. A repeated text keeps its first position by longitude and
        then latitude, so the same extract and box always give the same list.

    Raises:
        RuntimeError: pyosmium's own error when the file is missing or isn't an OSM file.
        ValueError: When a house's outline has a node the extract lacks, naming the way and the
            file. An extract cut by osmium's `simple` strategy can hold one.
    """
    houses, towns = _read_houses_and_towns(extract, box)
    found = [address for house in houses if (address := _to_address(house, towns)) is not None]
    return _remove_repeated_texts(sorted(found, key=lambda a: (a.text, a.longitude, a.latitude)))


def _read_houses_and_towns(extract: Path, box: BoundingBox) -> tuple[list[_House], list[_Town]]:
    """Reads the houses inside the box and every town, in one loop over the extract.

    Towns are matched to houses only afterwards, since a boundary may come after a house it holds.
    """
    houses: list[_House] = []
    towns: list[_Town] = []
    processor = (
        osmium.FileProcessor(str(extract))
        .with_areas(osmium.filter.TagFilter((BOUNDARY, ADMINISTRATIVE)))
        .with_filter(osmium.filter.KeyFilter(HOUSE_NUMBER, BOUNDARY))
    )
    for item in processor:
        if isinstance(item, osmium.osm.Area):
            town = _to_town(item)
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
            try:
                longitude, latitude = _middle(item)
            except (osmium.InvalidLocationError, StatisticsError) as error:
                raise ValueError(
                    f"way {item.id} in {extract} has no position: the file lacks its nodes"
                ) from error
        else:
            continue
        longitude, latitude = round(longitude, OSM_DECIMALS), round(latitude, OSM_DECIMALS)
        if box.contains(longitude, latitude):
            houses.append(_House(f"{tags[STREET]} {number}", tags.get(CITY), longitude, latitude))
    return houses, sorted(towns, key=lambda town: town.name)


def _middle(way: osmium.osm.Way) -> tuple[float, float]:
    """The mean of a way's corners. A closed way repeats its first node, which counts once."""
    corners = [(node.lon, node.lat) for node in way.nodes]
    if len(corners) > 1 and way.is_closed():
        corners.pop()
    return fmean(lon for lon, _ in corners), fmean(lat for _, lat in corners)


def _to_town(area: osmium.osm.Area) -> _Town | None:
    """The town an area bounds, or None when there is none to use.

    That is when the area bounds something else, such as a district or a regional council, has no
    name, or has no ring, because libosmium couldn't close it.
    """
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
    if not rings:
        # libosmium hands over an empty area for a boundary it can't close.
        return None
    longitudes = [longitude for ring in rings for longitude, _ in ring]
    latitudes = [latitude for ring in rings for _, latitude in ring]
    bounds = BoundingBox(min(longitudes), min(latitudes), max(longitudes), max(latitudes))
    return _Town(name, tuple(rings), bounds)


def _to_address(house: _House, towns: Sequence[_Town]) -> Address | None:
    """The house's address with its city, or None when the house is skipped.

    It is skipped when its city is missing or contradicted, or when a reader of the CSV would
    refuse the text or run it.
    """
    town = next((t.name for t in towns if t.contains(house.longitude, house.latitude)), None)
    tagged = house.tagged_city
    if (
        town is not None
        and tagged is not None
        and _replace_hyphens(tagged) != _replace_hyphens(town)
    ):
        return None
    city = town or tagged
    if city is None:
        return None
    text = f"{house.street_and_number}, {city}"
    return Address(text, house.longitude, house.latitude) if _is_safe_in_csv(text) else None


def _is_safe_in_csv(text: str) -> bool:
    """Whether the text passes the checks for the core's import and against Excel's formulas."""
    return (
        len(text) <= LONGEST_ADDRESS
        and not text.startswith(FORMULA_STARTS)
        and not any(unicodedata.category(character) in REFUSED_CATEGORIES for character in text)
    )


def _replace_hyphens(city: str) -> str:
    """A city's name with a hyphen read as a space, so `באר-שבע` is `באר שבע`."""
    return city.replace("-", " ")


def _count_crossings_east(ring: _Ring, longitude: float, latitude: float) -> int:
    """How many of the ring's edges a line going east from the point crosses."""
    crossings = 0
    for (from_lon, from_lat), (to_lon, to_lat) in pairwise(ring):
        # One end counts as above and the other as not, so a ring that passes through the line at a
        # corner crosses it once.
        if (from_lat > latitude) != (to_lat > latitude):
            crossing = from_lon + (latitude - from_lat) / (to_lat - from_lat) * (to_lon - from_lon)
            crossings += crossing > longitude
    return crossings


def _remove_repeated_texts(addresses: list[Address]) -> list[Address]:
    seen: set[str] = set()
    kept: list[Address] = []
    for address in addresses:
        if address.text not in seen:
            seen.add(address.text)
            kept.append(address)
    return kept
