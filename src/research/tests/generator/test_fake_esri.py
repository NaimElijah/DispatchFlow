"""`fake_esri` normalizes addresses as the core does (FR-398) and writes no stub with a door detail.

A stub is a canned answer that WireMock gives in Esri's place.
"""

import json
from pathlib import Path

import pytest

from dispatchflow_research.generator.fake_esri import (
    DOOR_DETAIL_WORDS,
    Place,
    holds_a_door_detail,
    normalize_address,
    replace_stubs,
    to_stub,
)

HERZL = Place("הרצל 5, באר שבע", 34.79, 31.24)
RINGER = Place("שד' רגר 12, באר שבע", 34.80, 31.25)
PREFIX = "demo-day"

# Cases copied from the core's NormalizedAddressTest, so both copies of FR-398 pass the same ones:
# its steps, the abbreviations it leaves out, its pairs typed two ways, and those that differ.
# Nothing compares the two lists, so a case changed there must be changed here too.
CORE_STEPS = [
    ("cafe\u0301", "caf\u00e9"),
    ("cafe\u200c\u0301", "caf\u00e9"),
    ("  הרצל 5  ", "הרצל 5"),
    ("הרצל \u2003  5", "הרצל 5"),
    ("הרצל\u00a0\u00a05", "הרצל 5"),
    ("רח' הרצל", "רחוב הרצל"),
    ("רח\u2018 הרצל", "רחוב הרצל"),
    ("רח\u2019 הרצל", "רחוב הרצל"),
    ("רח` הרצל", "רחוב הרצל"),
    ("רח\u05f3 הרצל", "רחוב הרצל"),
    ("רח'הרצל 5", "רחוב הרצל 5"),
    ('ת"א', "תל אביב"),
    ("ת''א", "תל אביב"),
    ("ת\u2019\u2019א", "תל אביב"),
    ("ת\u05f3\u05f3א", "תל אביב"),
    ("הר\u200dצל 5", "הרצל 5"),
    ("הר\u200fצל 5", "הרצל 5"),
    ("ה\u05b6ר\u05b0צ\u05b5ל 5", "הרצל 5"),
    ("ת\u201cא", "תל אביב"),
    ("ת\u201dא", "תל אביב"),
    ("ת\u05f4א", "תל אביב"),
    ("שד\u05f3 רוטשילד 1", "שדרות רוטשילד 1"),
    ("ברח\u05f3 3", "ברח\u05f3 3"),
    ("שכ\u05f3 ד\u05f3", "שכונה ד\u05f3"),
    ("סמ\u05f3 הגפן 2", "סמטה הגפן 2"),
    ("ת\u05f4ד 1234", "תא דואר 1234"),
    ("הרצל 5 דיר\u05f3 3", "הרצל 5 דירה 3"),
    ("הרצל 5 כנ\u05f3 ב\u05f3", "הרצל 5 כניסה ב\u05f3"),
    ("הרצל מס\u05f3 5", "הרצל מספר 5"),
    ("הרצל 5 דיר\u05f33", "הרצל 5 דיר\u05f33"),
    ("צ'רנחובסקי 4", "צ\u05f3 רנחובסקי 4"),
    ("הרצל (5), דירה 3!", "הרצל 5 דירה 3"),
    ("הרצל 5/3", "הרצל 5 3"),
    ("5,תל", "5 תל"),
    ("תל-אביב", "תל אביב"),
    ("HaYarkon ST 12", "hayarkon st 12"),
    ("ΑΘΗΝΑ 7", "ΑΘΗΝΑ 7"),
]
CORE_LEFT_OUT = [
    "הרצל 5 ד\u05f3",
    "הרצל 5 ק\u05f3 2",
    "כ\u05f3 המדינה 4",
    "א\u05f4ת עמק שרה 7",
    "אזה\u05f4ת עמק שרה 7",
    "הרצל 5 ב\u05f4ש",
]
CORE_SAME = [
    ("רח' הרצל 5, ת\"א", "  רחוב  הרצל 5 תל אביב "),
    ("5,תל", "5, תל"),
    ("caf\u00e9 5", "cafe\u200c\u0301 5"),
    ("caf\u00e9 5", "cafe\u200d\u0301 5"),
    ("caf\u00e9 5", "cafe\u200e\u0301 5"),
    ("\u0622 5", "\u0627\u061c\u0653 5"),
    ("רח'הרצל", "רח\u05f3 הרצל"),
    ("שכ' ד', באר שבע", "שכונה ד\u05f3 באר שבע"),
    ("שכ\u05f3 התקווה", "שכונה התקווה"),
]
CORE_DIFFERENT = [("הרצל 5/3", "הרצל 53"), ("הרצל 5 ק\u05f3 2", "הרצל 5 קומה 2")]


def read_stubs(folder: Path) -> list[dict[str, object]]:
    return [json.loads(path.read_text(encoding="utf-8")) for path in sorted(folder.iterdir())]


def matched_address(mapping: dict[str, object]) -> str:
    request = mapping["request"]
    assert isinstance(request, dict)
    text = request["formParameters"]["SingleLine"]["equalTo"]
    assert isinstance(text, str)
    return text


def candidate(mapping: dict[str, object]) -> dict[str, object]:
    response = mapping["response"]
    assert isinstance(response, dict)
    only: dict[str, object] = response["jsonBody"]["candidates"][0]
    return only


@pytest.mark.parametrize(("typed", "sent"), CORE_STEPS)
def test_given_the_cores_cases_when_normalized_then_each_step_of_fr398_applies(
    typed: str, sent: str
) -> None:
    assert normalize_address(typed) == sent
    assert normalize_address(sent) == sent


@pytest.mark.parametrize("typed", CORE_LEFT_OUT)
def test_given_an_abbreviation_the_table_leaves_out_when_normalized_then_it_stays(
    typed: str,
) -> None:
    assert normalize_address(typed) == typed


@pytest.mark.parametrize(("one", "other"), CORE_SAME)
def test_given_two_ways_of_typing_one_address_when_normalized_then_they_are_equal(
    one: str, other: str
) -> None:
    assert normalize_address(one) == normalize_address(other)


@pytest.mark.parametrize(("one", "other"), CORE_DIFFERENT)
def test_given_two_different_addresses_when_normalized_then_they_differ(
    one: str, other: str
) -> None:
    assert normalize_address(one) != normalize_address(other)


@pytest.mark.parametrize(
    ("typed", "sent"),
    [
        ("Be'er Sheva 3, Be'er Sheva", "be׳ er sheva 3 be׳ er sheva"),
        ("רח' ז'בוטינסקי 7, באר שבע", "רחוב ז׳ בוטינסקי 7 באר שבע"),
        ("שד’ רגר 12,  באר-שבע", "שדרות רגר 12 באר שבע"),
        ("Rager Blvd. 1", "rager blvd 1"),
    ],
)
def test_given_a_typed_address_when_normalized_then_it_is_the_cores_normalized_text(
    typed: str, sent: str
) -> None:
    assert normalize_address(typed) == sent


# The names of the next two tests run past the line length: each states its whole case.
def test_given_an_address_with_an_apostrophe_when_its_mapping_is_written_then_the_stub_matches_its_normalized_form(  # noqa: E501
    tmp_path: Path,
) -> None:
    place = Place("Be'er Sheva 3, Be'er Sheva", 34.79, 31.25)

    replace_stubs([place], tmp_path, PREFIX)

    (written,) = read_stubs(tmp_path)
    assert matched_address(written) == "be׳ er sheva 3 be׳ er sheva"
    assert candidate(written)["address"] == "Be'er Sheva 3, Be'er Sheva"


def test_given_no_doubtful_address_when_the_mappings_are_written_then_every_address_is_an_exact_match(  # noqa: E501
    tmp_path: Path,
) -> None:
    count = replace_stubs([HERZL, RINGER], tmp_path, PREFIX)

    written = read_stubs(tmp_path)
    assert count == 2
    assert [matched_address(m) for m in written] == ["הרצל 5 באר שבע", "שדרות רגר 12 באר שבע"]
    for mapping in written:
        assert candidate(mapping)["score"] == 100
        assert candidate(mapping)["attributes"] == {"Score": 100, "Addr_type": "PointAddress"}
        assert mapping["priority"] == 1


def test_given_a_place_when_its_stub_is_made_then_the_longitude_is_x_and_the_latitude_y() -> None:
    assert candidate(to_stub(HERZL))["location"] == {"x": 34.79, "y": 31.24}


def test_given_a_doubtful_place_when_the_mappings_are_written_then_it_alone_is_a_street_match(
    tmp_path: Path,
) -> None:
    doubtful = Place("בית יד לבנים, באר שבע", 34.7921, 31.2489, doubtful=True)

    replace_stubs([HERZL, RINGER, doubtful], tmp_path, PREFIX)

    herzl, ringer, street = read_stubs(tmp_path)
    assert candidate(herzl)["attributes"] == {"Score": 100, "Addr_type": "PointAddress"}
    assert candidate(ringer)["attributes"] == {"Score": 100, "Addr_type": "PointAddress"}
    assert candidate(street)["attributes"] == {"Score": 95, "Addr_type": "StreetName"}
    assert candidate(street)["location"] == {"x": 34.7921, "y": 31.2489}


def test_given_two_doubtful_places_when_written_then_refused(tmp_path: Path) -> None:
    first = Place("בית יד לבנים, באר שבע", 34.79, 31.24, doubtful=True)
    second = Place("מרכז הנגב, באר שבע", 34.80, 31.25, doubtful=True)

    with pytest.raises(ValueError, match="more than one place is doubtful"):
        replace_stubs([first, second], tmp_path, PREFIX)


def test_given_two_addresses_sent_as_one_text_when_written_then_refused(tmp_path: Path) -> None:
    alike = Place("הרצל 5 באר שבע", 34.70, 31.20)

    with pytest.raises(ValueError, match="sent as one text"):
        replace_stubs([HERZL, alike], tmp_path, PREFIX)


def test_given_stubs_from_before_when_written_again_then_only_its_numbered_ones_go(
    tmp_path: Path,
) -> None:
    replace_stubs([HERZL, RINGER], tmp_path, PREFIX)
    (tmp_path / "default-exact.json").write_text("{}", encoding="utf-8")
    (tmp_path / "demo-day-typed-in.json").write_text("{}", encoding="utf-8")

    replace_stubs([HERZL], tmp_path, PREFIX)

    assert sorted(path.name for path in tmp_path.iterdir()) == [
        "default-exact.json",
        "demo-day-001.json",
        "demo-day-typed-in.json",
    ]


def test_given_stubs_from_before_when_a_write_is_refused_then_they_stay(tmp_path: Path) -> None:
    replace_stubs([HERZL, RINGER], tmp_path, PREFIX)
    before = {path.name: path.read_bytes() for path in tmp_path.iterdir()}

    with pytest.raises(ValueError, match="sent as one text"):
        replace_stubs([HERZL, Place("הרצל 5 באר שבע", 34.70, 31.20)], tmp_path, PREFIX)

    assert {path.name: path.read_bytes() for path in tmp_path.iterdir()} == before


def test_given_stubs_when_written_then_every_line_ends_with_lf(tmp_path: Path) -> None:
    replace_stubs([HERZL], tmp_path, PREFIX)

    assert b"\r" not in (tmp_path / "demo-day-001.json").read_bytes()


@pytest.mark.parametrize(
    "typed",
    [
        "הרצל 5, דירה 3, באר שבע",
        "הרצל 5 קומה 2 באר שבע",
        "הרצל 5 כניסה ב באר שבע",
        "הרצל 5 והקוד 1234 באר שבע",
        "הרצל 5 דירה4 באר שבע",
        "Herzl 5 apt 3",
    ],
)
def test_given_an_address_with_a_door_detail_when_checked_then_it_holds_one(typed: str) -> None:
    assert holds_a_door_detail(typed)


@pytest.mark.parametrize("word", sorted(DOOR_DETAIL_WORDS))
def test_given_each_door_detail_word_when_checked_then_its_address_holds_one(word: str) -> None:
    assert holds_a_door_detail(f"הרצל 5 {word} 3 באר שבע")


def test_given_an_address_with_a_door_detail_when_written_then_refused(tmp_path: Path) -> None:
    with pytest.raises(ValueError, match="door detail"):
        replace_stubs([Place("הרצל 5, דירה 3, באר שבע", 34.79, 31.24)], tmp_path, PREFIX)


def test_given_a_plain_address_when_checked_then_it_holds_no_door_detail() -> None:
    assert not holds_a_door_detail("שדרות רגר 12, באר שבע")
