"""The generator's command writes a seeded day as CSV and refuses a bad count.

Its default box is checked against the bounds of OSRM's region.
"""

import csv
import json
from pathlib import Path

import pytest
from osmium.osm.mutable import Node

from dispatchflow_research.generator.__main__ import main
from dispatchflow_research.generator.addresses import BEER_SHEVA_BOX
from tests.generator.extracts import BOX, OUTSIDE, address_tags, write_extract

REGION = Path(__file__).parents[4] / "infra" / "osrm" / "beer-sheva.geojson"
ORDERS = 5
HOUSES_IN_THE_BOX = 12


@pytest.fixture
def extract(tmp_path: Path) -> Path:
    """Twelve houses inside BOX and one far outside it."""
    houses = [
        Node(id=n, location=(34.70 + n / 100, 31.25), tags=address_tags("ארז", str(n), "להב"))
        for n in range(1, HOUSES_IN_THE_BOX + 1)
    ]
    far = Node(id=100, location=OUTSIDE, tags=address_tags("יפו", "1", "ירושלים"))
    return write_extract(tmp_path / "day.osm.pbf", nodes=[*houses, far])


def arguments(extract: Path, out: Path, **changed: str) -> list[str]:
    """The command's arguments, with the named ones changed."""
    values = {"date": "2027-01-10", "orders": str(ORDERS), "vehicles": "2", "seed": "7", **changed}
    box = [str(edge) for edge in (BOX.west, BOX.south, BOX.east, BOX.north)]
    named = [word for name, value in values.items() for word in (f"--{name}", value)]
    return ["--extract", str(extract), "--out", str(out), *named, "--box", *box]


def test_given_arguments_when_the_command_runs_then_it_writes_the_seeded_day_as_csv(
    extract: Path, tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    first, again, other = (tmp_path / name for name in ("first.csv", "again.csv", "other.csv"))

    main(arguments(extract, first))
    said = capsys.readouterr().out
    main(arguments(extract, again))
    main(arguments(extract, other, seed="8"))

    with first.open(encoding="utf-8-sig", newline="") as file:
        rows = list(csv.DictReader(file))
    assert len(rows) == ORDERS
    assert {row["date"] for row in rows} == {"10/01/2027"}
    assert all(row["address"].endswith("להב") for row in rows)
    assert said == (
        f"wrote {ORDERS} orders on 2027-01-10 to {first}, from {HOUSES_IN_THE_BOX} addresses\n"
    )
    assert again.read_bytes() == first.read_bytes()
    assert other.read_bytes() != first.read_bytes()


@pytest.mark.parametrize("name", ["orders", "vehicles"])
@pytest.mark.parametrize("count", ["0", "-2", "many"])
def test_given_a_count_that_is_no_positive_number_when_the_command_runs_then_refused_naming_it(
    extract: Path, tmp_path: Path, capsys: pytest.CaptureFixture[str], name: str, count: str
) -> None:
    out = tmp_path / "day.csv"

    with pytest.raises(SystemExit):
        main(arguments(extract, out, **{name: count}))

    assert f"argument --{name}: " in capsys.readouterr().err
    assert not out.exists()


def test_given_the_default_box_when_compared_then_it_is_the_osrm_regions_bounds() -> None:
    region = json.loads(REGION.read_text(encoding="utf-8"))

    [ring] = region["geometry"]["coordinates"]

    longitudes, latitudes = zip(*ring, strict=True)
    assert (
        BEER_SHEVA_BOX.west,
        BEER_SHEVA_BOX.south,
        BEER_SHEVA_BOX.east,
        BEER_SHEVA_BOX.north,
    ) == (min(longitudes), min(latitudes), max(longitudes), max(latitudes))
