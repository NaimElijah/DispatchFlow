"""Tiny OSM extracts written in a test's own folder, so no test downloads or commits one."""

from collections.abc import Sequence
from dataclasses import dataclass, field
from itertools import count
from pathlib import Path

import osmium
from osmium.osm.mutable import Node, Relation, Way

from dispatchflow_research.generator.addresses import Address, BoundingBox

BOX = BoundingBox(west=34.70, south=31.20, east=34.90, north=31.40)
INSIDE = (34.79, 31.25)
OUTSIDE = (35.21, 31.77)

FIRST_BOUNDARY_ID = 1_000
"""Where a boundary's generated ids start, past every id a test gives its own nodes and ways."""

type Ring = Sequence[tuple[float, float]]


@dataclass(frozen=True)
class Boundary:
    """An administrative boundary: its names, its outer rings and its holes, each ring unclosed."""

    names: dict[str, str]
    outer: Sequence[Ring]
    holes: Sequence[Ring] = field(default=())
    admin_level: str = "8"


def square(west: float, south: float, east: float, north: float) -> Ring:
    """A box's four corners, as one ring."""
    return [(west, south), (east, south), (east, north), (west, north)]


BEER_SHEVA = Boundary({"name": "באר שבע"}, [square(34.75, 31.22, 34.85, 31.30)])
"""A town around INSIDE, which crosses no edge of BOX."""


def write_extract(
    path: Path,
    nodes: Sequence[Node] = (),
    ways: Sequence[Way] = (),
    boundaries: Sequence[Boundary] = (),
) -> Path:
    """Writes the nodes, the ways and the boundaries as an `.osm.pbf` file, and returns its path."""
    ids = count(FIRST_BOUNDARY_ID)
    all_nodes, all_ways, relations = list(nodes), list(ways), []
    for boundary in boundaries:
        members = []
        rings = [(ring, "outer") for ring in boundary.outer]
        rings += [(ring, "inner") for ring in boundary.holes]
        for ring, role in rings:
            corner_ids = [next(ids) for _ in ring]
            all_nodes += [
                Node(id=corner_id, location=corner)
                for corner_id, corner in zip(corner_ids, ring, strict=True)
            ]
            way_id = next(ids)
            all_ways.append(Way(id=way_id, nodes=[*corner_ids, corner_ids[0]]))
            members.append(("w", way_id, role))
        tags = {
            "type": "boundary",
            "boundary": "administrative",
            "admin_level": boundary.admin_level,
            **boundary.names,
        }
        relations.append(Relation(id=next(ids), members=members, tags=tags))
    writer = osmium.SimpleWriter(str(path))
    try:
        for node in all_nodes:
            writer.add_node(node)
        for way in all_ways:
            writer.add_way(way)
        for relation in relations:
            writer.add_relation(relation)
    finally:
        writer.close()
    return path


def address_tags(street: str, number: str, city: str | None = None) -> dict[str, str]:
    """The address tags of a house: its street and number, and its city when given."""
    tags = {"addr:street": street, "addr:housenumber": number}
    if city is not None:
        tags["addr:city"] = city
    return tags


def addresses_on_one_street(how_many: int) -> list[Address]:
    """As many distinct addresses inside BOX as asked for, without reading an extract."""
    return [
        Address(text=f"ביאליק {number}, באר שבע", longitude=34.75 + number * 1e-5, latitude=31.25)
        for number in range(1, how_many + 1)
    ]
