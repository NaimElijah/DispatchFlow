from pathlib import Path

from osmium.osm.mutable import Node, Way

from dispatchflow_research.generator.addresses import Address, read_addresses
from tests.generator.extracts import BOX, INSIDE, OUTSIDE, tagged, write_extract


def test_given_an_extract_when_addresses_read_then_only_tagged_ones_inside_the_box(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5", "באר שבע")),
            Node(id=2, location=OUTSIDE, tags=tagged("יפו", "1", "ירושלים")),
            Node(id=3, location=INSIDE, tags={"addr:street": "הרצל"}),
            Node(id=4, location=INSIDE, tags={"addr:housenumber": "7"}),
            Node(id=5, location=(34.80, 31.26)),
            Node(id=6, location=(34.82, 31.28)),
            Node(id=7, location=OUTSIDE),
            Node(id=8, location=(35.23, 31.79)),
        ],
        ways=[
            Way(id=10, nodes=[5, 6], tags=tagged("רגר", "12")),
            Way(id=11, nodes=[7, 8], tags=tagged("יפו", "3", "ירושלים")),
        ],
    )

    addresses = read_addresses(extract, BOX)

    assert addresses == [
        Address(text="ביאליק 5, באר שבע", longitude=34.79, latitude=31.25),
        Address(text="רגר 12", longitude=34.81, latitude=31.27),
    ]


def test_given_one_house_tagged_twice_when_addresses_read_then_it_is_read_once(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5")),
            Node(id=2, location=(34.791, 31.251), tags=tagged("ביאליק", "5")),
        ],
        ways=[],
    )

    addresses = read_addresses(extract, BOX)

    assert [address.text for address in addresses] == ["ביאליק 5"]


def test_given_a_house_tagged_with_several_numbers_when_addresses_read_then_it_is_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=tagged("רינגלבלום", "102,106,108")),
            Node(id=2, location=INSIDE, tags=tagged("רגר", "7, 9")),
            Node(id=3, location=INSIDE, tags=tagged("הנשיאים", "33/8")),
            Node(id=4, location=INSIDE, tags=tagged("ביאליק", "12א")),
            Node(id=5, location=INSIDE, tags=tagged("הרצל", "4")),
        ],
        ways=[],
    )

    addresses = read_addresses(extract, BOX)

    assert [address.text for address in addresses] == ["ביאליק 12א", "הרצל 4"]
