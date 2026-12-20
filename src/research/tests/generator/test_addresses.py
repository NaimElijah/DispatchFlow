from pathlib import Path

import pytest
from osmium.osm.mutable import Node, Way

from dispatchflow_research.generator.addresses import Address, read_addresses
from tests.generator.extracts import (
    BEER_SHEVA,
    BOX,
    INSIDE,
    OUTSIDE,
    Boundary,
    square,
    tagged,
    write_extract,
)

AROUND_INSIDE = square(34.75, 31.22, 34.85, 31.30)


def texts_read(extract: Path) -> list[str]:
    return [address.text for address in read_addresses(extract, BOX)]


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
        boundaries=[BEER_SHEVA],
    )

    addresses = read_addresses(extract, BOX)

    assert addresses == [
        Address(text="ביאליק 5, באר שבע", longitude=34.79, latitude=31.25),
        Address(text="רגר 12, באר שבע", longitude=34.81, latitude=31.27),
    ]


def test_given_one_house_tagged_twice_when_addresses_read_then_it_is_read_once(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5")),
            Node(id=2, location=(34.791, 31.251), tags=tagged("ביאליק", "5", "באר-שבע")),
        ],
        boundaries=[BEER_SHEVA],
    )

    assert texts_read(extract) == ["ביאליק 5, באר שבע"]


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
        boundaries=[BEER_SHEVA],
    )

    assert texts_read(extract) == ["ביאליק 12א, באר שבע", "הרצל 4, באר שבע"]


@pytest.mark.parametrize(
    "names",
    [
        pytest.param({"name": "לקיה"}, id="only a name"),
        pytest.param({"name": "اللقية", "name:he": "לקיה"}, id="a Hebrew name beside another"),
    ],
)
def test_given_a_house_with_no_city_inside_a_town_when_read_then_the_towns_name(
    tmp_path: Path, names: dict[str, str]
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5"))],
        boundaries=[Boundary(names, [AROUND_INSIDE])],
    )

    assert texts_read(extract) == ["ביאליק 5, לקיה"]


def test_given_a_house_whose_city_differs_by_a_hyphen_when_read_then_the_towns_name(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5", "באר-שבע"))],
        boundaries=[BEER_SHEVA],
    )

    assert texts_read(extract) == ["ביאליק 5, באר שבע"]


def test_given_a_house_whose_city_names_another_town_when_read_then_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5", "חולון"))],
        boundaries=[BEER_SHEVA],
    )

    assert texts_read(extract) == []


@pytest.mark.parametrize(
    "boundaries",
    [
        pytest.param(
            [Boundary({"name": "מועצה אזורית בני שמעון"}, [AROUND_INSIDE])],
            id="only in a regional council",
        ),
        pytest.param(
            [Boundary({"name": "נפת באר שבע"}, [AROUND_INSIDE], admin_level="5")],
            id="only in a district",
        ),
        pytest.param([], id="in no boundary"),
    ],
)
def test_given_a_house_with_a_city_in_no_town_when_read_then_its_own_city(
    tmp_path: Path, boundaries: list[Boundary]
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("האלון", "5", "להב"))],
        boundaries=boundaries,
    )

    assert texts_read(extract) == ["האלון 5, להב"]


def test_given_a_house_only_in_a_regional_council_with_no_city_when_read_then_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("הזית", "6"))],
        boundaries=[
            Boundary(
                {"name": "مجلس إقليمي القيصوم", "name:he": "מועצה אזורית אל-קסום"}, [AROUND_INSIDE]
            )
        ],
    )

    assert texts_read(extract) == []


def test_given_a_town_of_two_parts_with_a_hole_when_read_then_only_houses_in_its_parts(
    tmp_path: Path,
) -> None:
    town = Boundary(
        {"name": "עומר"},
        outer=[square(34.72, 31.22, 34.78, 31.28), square(34.80, 31.22, 34.86, 31.28)],
        holes=[square(34.74, 31.24, 34.76, 31.26)],
    )
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=(34.73, 31.23), tags=tagged("ארז", "1")),
            Node(id=2, location=(34.83, 31.25), tags=tagged("ארז", "2")),
            Node(id=3, location=(34.75, 31.25), tags=tagged("ארז", "3")),
            Node(id=4, location=(34.79, 31.25), tags=tagged("ארז", "4")),
        ],
        boundaries=[town],
    )

    assert texts_read(extract) == ["ארז 1, עומר", "ארז 2, עומר"]


def test_given_a_town_crossing_the_boxs_edge_when_read_then_its_houses_in_the_box_get_its_name(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=tagged("ביאליק", "5"))],
        boundaries=[Boundary({"name": "רהט"}, [square(34.50, 31.10, 34.85, 31.60)])],
    )

    assert texts_read(extract) == ["ביאליק 5, רהט"]


def test_given_one_street_and_number_in_two_towns_when_read_then_both_houses(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=tagged("הרצל", "4")),
            Node(id=2, location=(34.88, 31.35), tags=tagged("הרצל", "4")),
        ],
        boundaries=[
            BEER_SHEVA,
            Boundary({"name": "עומר"}, [square(34.86, 31.33, 34.89, 31.37)]),
        ],
    )

    assert texts_read(extract) == ["הרצל 4, באר שבע", "הרצל 4, עומר"]
