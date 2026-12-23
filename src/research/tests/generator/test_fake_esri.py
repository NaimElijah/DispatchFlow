import json
from pathlib import Path

import pytest

from dispatchflow_research.generator.fake_esri import (
    Place,
    holds_a_door_detail,
    normalize,
    stub,
    write_stubs,
)

HERZL = Place("הרצל 5, באר שבע", 34.79, 31.24)
RINGER = Place("שד' רגר 12, באר שבע", 34.80, 31.25)
PREFIX = "demo-day"


def stubs(folder: Path) -> list[dict[str, object]]:
    return [json.loads(path.read_text(encoding="utf-8")) for path in sorted(folder.iterdir())]


def matched(mapping: dict[str, object]) -> str:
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


@pytest.mark.parametrize(
    ("typed", "sent"),
    [
        ("Be'er Sheva 3, Be'er Sheva", "be׳ er sheva 3 be׳ er sheva"),
        ("רח' ז'בוטינסקי 7, באר שבע", "רחוב ז׳ בוטינסקי 7 באר שבע"),
        ("שד’ רגר 12,  באר-שבע", "שדרות רגר 12 באר שבע"),
        ('ת"א 4', "תל אביב 4"),
        ("הֶרְצֵל 5/3, באר שבע", "הרצל 5 3 באר שבע"),
        ("הרצל\u200f 5 באר שבע", "הרצל 5 באר שבע"),
        ("Rager Blvd. 1", "rager blvd 1"),
    ],
)
def test_given_a_typed_address_when_normalized_then_it_is_the_cores_normalized_text(
    typed: str, sent: str
) -> None:
    assert normalize(typed) == sent
    assert normalize(sent) == sent


# #179 names these two tests; their names run past the line length.
def test_given_an_address_with_an_apostrophe_when_its_mapping_is_written_then_the_stub_matches_its_normalized_form(  # noqa: E501
    tmp_path: Path,
) -> None:
    place = Place("Be'er Sheva 3, Be'er Sheva", 34.79, 31.25)

    write_stubs([place], tmp_path, PREFIX, doubtful=None)

    (written,) = stubs(tmp_path)
    assert matched(written) == "be׳ er sheva 3 be׳ er sheva"
    assert candidate(written)["address"] == "Be'er Sheva 3, Be'er Sheva"


def test_given_no_doubtful_address_when_the_mappings_are_written_then_every_address_is_an_exact_match(  # noqa: E501
    tmp_path: Path,
) -> None:
    count = write_stubs([HERZL, RINGER], tmp_path, PREFIX, doubtful=None)

    written = stubs(tmp_path)
    assert count == 2
    assert [matched(m) for m in written] == ["הרצל 5 באר שבע", "שדרות רגר 12 באר שבע"]
    for mapping in written:
        assert candidate(mapping)["score"] == 100
        assert candidate(mapping)["attributes"] == {"Score": 100, "Addr_type": "PointAddress"}
        assert mapping["priority"] == 1


def test_given_a_place_when_its_stub_is_made_then_the_longitude_is_x_and_the_latitude_y() -> None:
    assert candidate(stub(HERZL, doubtful=False))["location"] == {"x": 34.79, "y": 31.24}


def test_given_a_doubtful_address_when_the_mappings_are_written_then_it_alone_is_a_street_match(
    tmp_path: Path,
) -> None:
    write_stubs([HERZL, RINGER], tmp_path, PREFIX, doubtful=RINGER.address)

    herzl, ringer = stubs(tmp_path)
    assert candidate(herzl)["attributes"] == {"Score": 100, "Addr_type": "PointAddress"}
    assert candidate(ringer)["attributes"] == {"Score": 95, "Addr_type": "StreetName"}


def test_given_a_doubtful_address_that_is_none_of_the_days_when_written_then_refused(
    tmp_path: Path,
) -> None:
    with pytest.raises(ValueError, match="none of the day's addresses"):
        write_stubs([HERZL], tmp_path, PREFIX, doubtful="רחוב אחר 1, באר שבע")


def test_given_two_addresses_sent_as_one_text_when_written_then_refused(tmp_path: Path) -> None:
    alike = Place("הרצל 5 באר שבע", 34.70, 31.20)

    with pytest.raises(ValueError, match="sent as one text"):
        write_stubs([HERZL, alike], tmp_path, PREFIX, doubtful=None)


def test_given_stubs_from_before_when_written_again_then_only_the_days_own_old_ones_go(
    tmp_path: Path,
) -> None:
    write_stubs([HERZL, RINGER], tmp_path, PREFIX, doubtful=None)
    (tmp_path / "default-exact.json").write_text("{}", encoding="utf-8")

    write_stubs([HERZL], tmp_path, PREFIX, doubtful=None)

    assert sorted(path.name for path in tmp_path.iterdir()) == [
        "default-exact.json",
        "demo-day-001.json",
    ]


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


def test_given_an_address_with_a_door_detail_when_written_then_refused(tmp_path: Path) -> None:
    with pytest.raises(ValueError, match="door detail"):
        write_stubs([Place("הרצל 5, דירה 3, באר שבע", 34.79, 31.24)], tmp_path, PREFIX, None)


def test_given_a_plain_address_when_checked_then_it_holds_no_door_detail() -> None:
    assert not holds_a_door_detail("שדרות רגר 12, באר שבע")
