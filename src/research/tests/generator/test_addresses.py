"""Which houses `read_addresses` takes from an OSM extract, and the text and point of each.

The tests write their own tiny extracts (`extracts.py`).
"""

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
    address_tags,
    square,
    write_extract,
)

AROUND_INSIDE = square(34.75, 31.22, 34.85, 31.30)


def read_address_texts(extract: Path) -> list[str]:
    return [address.text for address in read_addresses(extract, BOX)]


def test_given_an_extract_when_addresses_read_then_only_tagged_ones_inside_the_box(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5", "באר שבע")),
            Node(id=2, location=OUTSIDE, tags=address_tags("יפו", "1", "ירושלים")),
            Node(id=3, location=INSIDE, tags={"addr:street": "הרצל"}),
            Node(id=4, location=INSIDE, tags={"addr:housenumber": "7"}),
            Node(id=5, location=(34.80, 31.26)),
            Node(id=6, location=(34.82, 31.28)),
            Node(id=7, location=OUTSIDE),
            Node(id=8, location=(35.23, 31.79)),
        ],
        ways=[
            Way(id=10, nodes=[5, 6], tags=address_tags("רגר", "12")),
            Way(id=11, nodes=[7, 8], tags=address_tags("יפו", "3", "ירושלים")),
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
            Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5")),
            Node(id=2, location=(34.791, 31.251), tags=address_tags("ביאליק", "5", "באר-שבע")),
        ],
        boundaries=[BEER_SHEVA],
    )

    assert read_addresses(extract, BOX) == [
        Address(text="ביאליק 5, באר שבע", longitude=34.79, latitude=31.25)
    ]


def test_given_a_house_tagged_with_several_numbers_when_addresses_read_then_it_is_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=address_tags("רינגלבלום", "102,106,108")),
            Node(id=2, location=INSIDE, tags=address_tags("רגר", "7, 9")),
            Node(id=3, location=INSIDE, tags=address_tags("הנשיאים", "33/8")),
            Node(id=4, location=INSIDE, tags=address_tags("ביאליק", "12א")),
            Node(id=5, location=INSIDE, tags=address_tags("הרצל", "4")),
        ],
        boundaries=[BEER_SHEVA],
    )

    assert read_address_texts(extract) == ["ביאליק 12א, באר שבע", "הרצל 4, באר שבע"]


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
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5"))],
        boundaries=[Boundary(names, [AROUND_INSIDE])],
    )

    assert read_address_texts(extract) == ["ביאליק 5, לקיה"]


def test_given_a_house_whose_city_differs_by_a_hyphen_when_read_then_the_towns_name(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5", "באר-שבע"))],
        boundaries=[BEER_SHEVA],
    )

    assert read_address_texts(extract) == ["ביאליק 5, באר שבע"]


def test_given_a_house_whose_city_names_another_town_when_read_then_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5", "חולון"))],
        boundaries=[BEER_SHEVA],
    )

    assert read_address_texts(extract) == []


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
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("האלון", "5", "להב"))],
        boundaries=boundaries,
    )

    assert read_address_texts(extract) == ["האלון 5, להב"]


def test_given_a_house_only_in_a_regional_council_with_no_city_when_read_then_skipped(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("הזית", "6"))],
        boundaries=[
            Boundary(
                {"name": "مجلس إقليمي القيصوم", "name:he": "מועצה אזורית אל-קסום"}, [AROUND_INSIDE]
            )
        ],
    )

    assert read_address_texts(extract) == []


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
            Node(id=1, location=(34.73, 31.23), tags=address_tags("ארז", "1")),
            Node(id=2, location=(34.83, 31.25), tags=address_tags("ארז", "2")),
            Node(id=3, location=(34.75, 31.25), tags=address_tags("ארז", "3")),
            Node(id=4, location=(34.79, 31.25), tags=address_tags("ארז", "4")),
        ],
        boundaries=[town],
    )

    assert read_address_texts(extract) == ["ארז 1, עומר", "ארז 2, עומר"]


def test_given_a_town_crossing_the_boxs_edge_when_read_then_its_houses_in_the_box_get_its_name(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=address_tags("ביאליק", "5"))],
        boundaries=[Boundary({"name": "רהט"}, [square(34.50, 31.10, 34.85, 31.60)])],
    )

    assert read_address_texts(extract) == ["ביאליק 5, רהט"]


def test_given_one_street_and_number_in_two_towns_when_read_then_both_houses(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=address_tags("הרצל", "4")),
            Node(id=2, location=(34.88, 31.35), tags=address_tags("הרצל", "4")),
        ],
        boundaries=[
            BEER_SHEVA,
            Boundary({"name": "עומר"}, [square(34.86, 31.33, 34.89, 31.37)]),
        ],
    )

    assert read_address_texts(extract) == ["הרצל 4, באר שבע", "הרצל 4, עומר"]


def test_given_a_town_with_slanted_edges_when_read_then_only_houses_inside_them(
    tmp_path: Path,
) -> None:
    # An arrowhead pointing east: at latitude 31.30 its slanted edge stands at longitude 34.79.
    arrowhead = [(34.75, 31.22), (34.85, 31.27), (34.75, 31.32)]
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=(34.78, 31.30), tags=address_tags("ארז", "1")),
            Node(id=2, location=(34.82, 31.30), tags=address_tags("ארז", "2")),
            Node(id=3, location=(34.78, 31.27), tags=address_tags("ארז", "3")),
        ],
        boundaries=[Boundary({"name": "עומר"}, [arrowhead])],
    )

    # House 3 is level with the arrowhead's point, whose two edges must count as one crossing.
    assert read_address_texts(extract) == ["ארז 1, עומר", "ארז 3, עומר"]


def test_given_houses_exactly_on_the_boxs_edges_when_read_then_they_are_kept(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=(BOX.west, BOX.south), tags=address_tags("ארז", "1", "להב")),
            Node(id=2, location=(BOX.east, BOX.north), tags=address_tags("ארז", "2", "להב")),
        ],
    )

    assert read_address_texts(extract) == ["ארז 1, להב", "ארז 2, להב"]


def test_given_a_buildings_closed_outline_when_read_then_it_stands_at_the_mean_of_its_corners(
    tmp_path: Path,
) -> None:
    corners = square(34.78, 31.24, 34.80, 31.26)
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=number, location=corner) for number, corner in enumerate(corners, 1)],
        ways=[Way(id=10, nodes=[1, 2, 3, 4, 1], tags=address_tags("רגר", "12"))],
        boundaries=[BEER_SHEVA],
    )

    assert read_addresses(extract, BOX) == [
        Address(text="רגר 12, באר שבע", longitude=34.79, latitude=31.25)
    ]


@pytest.mark.parametrize(
    "street",
    [
        pytest.param("דקל\n", id="a control character"),
        pytest.param("\u202eדקל", id="a bidi control"),
        pytest.param("דקל\u2028", id="a line separator"),
        pytest.param("\ue000דקל", id="a private-use character"),
        pytest.param("ד" * 200, id="over 200 characters with its number and town"),
        pytest.param("=1+1", id="a formula"),
        pytest.param("+דקל", id="a plus"),
        pytest.param("-דקל", id="a minus"),
        pytest.param("@דקל", id="an at sign"),
    ],
)
def test_given_a_street_the_csvs_readers_would_refuse_or_run_when_read_then_skipped(
    tmp_path: Path, street: str
) -> None:
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[
            Node(id=1, location=INSIDE, tags=address_tags(street, "5")),
            Node(id=2, location=INSIDE, tags=address_tags("הרצל", "4")),
        ],
        boundaries=[BEER_SHEVA],
    )

    assert read_address_texts(extract) == ["הרצל 4, באר שבע"]


def test_given_an_address_of_exactly_200_characters_when_read_then_it_is_kept(
    tmp_path: Path,
) -> None:
    ending = " 5, באר שבע"
    street = "ד" * (200 - len(ending))
    extract = write_extract(
        tmp_path / "day.osm.pbf",
        nodes=[Node(id=1, location=INSIDE, tags=address_tags(street, "5"))],
        boundaries=[BEER_SHEVA],
    )

    assert read_address_texts(extract) == [street + ending]


def test_given_a_way_whose_node_is_missing_when_read_then_refused_naming_the_way_and_file(
    tmp_path: Path,
) -> None:
    extract = write_extract(
        tmp_path / "cut.osm.pbf",
        nodes=[Node(id=1, location=INSIDE)],
        ways=[Way(id=42, nodes=[1, 2], tags=address_tags("רגר", "12"))],
    )

    with pytest.raises(ValueError, match=r"way 42 in .*cut\.osm\.pbf"):
        read_addresses(extract, BOX)


def test_given_no_file_at_the_path_when_read_then_pyosmiums_error(tmp_path: Path) -> None:
    with pytest.raises(RuntimeError):
        read_addresses(tmp_path / "missing.osm.pbf", BOX)
