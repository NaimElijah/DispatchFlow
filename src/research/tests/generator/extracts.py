"""Tiny OSM extracts written in a test's own folder, so no test downloads or commits one."""

from pathlib import Path

import osmium
from osmium.osm.mutable import Node, Way

from dispatchflow_research.generator.addresses import Address, BoundingBox

BOX = BoundingBox(west=34.70, south=31.20, east=34.90, north=31.40)
INSIDE = (34.79, 31.25)
OUTSIDE = (35.21, 31.77)


def write_extract(path: Path, nodes: list[Node], ways: list[Way]) -> Path:
    """Writes the nodes, then the ways, as an `.osm.pbf` file at the path, and returns the path."""
    writer = osmium.SimpleWriter(str(path))
    try:
        for node in nodes:
            writer.add_node(node)
        for way in ways:
            writer.add_way(way)
    finally:
        writer.close()
    return path


def tagged(street: str, number: str, city: str | None = None) -> dict[str, str]:
    """The address tags of a house: its street and number, and its city when given."""
    tags = {"addr:street": street, "addr:housenumber": number}
    if city is not None:
        tags["addr:city"] = city
    return tags


def addresses_on_a_grid(count: int) -> list[Address]:
    """As many distinct addresses inside BOX as asked for, without reading an extract."""
    return [
        Address(text=f"ביאליק {number}", longitude=34.75 + number * 1e-5, latitude=31.25)
        for number in range(1, count + 1)
    ]
