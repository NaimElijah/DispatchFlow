r"""The command that writes a seeded synthetic day's orders to CSV (FR-45).

Run from `src/research`, after `just data` has put the extract in `data/osm/`::

    uv run --locked python -m dispatchflow_research.generator \
        --extract ../../data/osm/israel-and-palestine-<pin>.osm.pbf \
        --date <today to a year ahead> --orders 200 --vehicles 15 --seed 1 --out ../../data/day.csv

The pin is the root justfile's `geofabrik_extract`. Pass that full extract, never the
`beer-sheva.osm.pbf` clip beside it: the clip cuts the boundaries of towns on its edge, and their
houses with no `addr:city` are dropped. The date is from today to a year ahead, since the import
refuses an order dated before or after that (BR-116, BR-141).

The box defaults to `BEER_SHEVA_BOX`. argparse, since Typer arrives in Semester B (TS §8).
"""

import argparse
from collections.abc import Sequence
from datetime import date
from pathlib import Path
from typing import Final

from dispatchflow_research.generator.addresses import BoundingBox, read_addresses
from dispatchflow_research.generator.csv_file import write_csv
from dispatchflow_research.generator.day import DayParameters, generate

BEER_SHEVA_BOX: Final = BoundingBox(west=34.71, south=31.19, east=34.90, north=31.39)
"""The bounds of `infra/osrm/beer-sheva.geojson`, so every address lies where OSRM routes."""


def main(arguments: Sequence[str] | None = None) -> None:
    """Reads the addresses, generates the day and writes it, then says what it wrote.

    Raises:
        SystemExit: When an argument is missing or malformed, or a count is below 1, from argparse.
        RuntimeError: When the extract is missing or isn't an OSM file, from pyosmium.
        ValueError: When a house's outline has no position, or the day needs too many phones.
        NotEnoughAddressesError: When the box holds too few addresses for the orders and depot.
        OSError: When the CSV file can't be written.
    """
    parsed = _parser().parse_args(arguments)
    box = BoundingBox(*parsed.box) if parsed.box else BEER_SHEVA_BOX
    addresses = read_addresses(parsed.extract, box)
    day = generate(
        addresses, DayParameters(parsed.date, parsed.orders, parsed.vehicles), parsed.seed
    )
    write_csv(day, parsed.out)
    print(
        f"wrote {len(day.orders)} orders on {day.date} to {parsed.out}, "
        f"from {len(addresses)} addresses"
    )


def _positive(text: str) -> int:
    """A count of at least 1, or the error argparse shows beside the argument's name."""
    count = int(text)
    if count < 1:
        raise argparse.ArgumentTypeError(f"must be at least 1, but is {count}")
    return count


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m dispatchflow_research.generator",
        description="Write a seeded synthetic day's orders, at real addresses, as Table A.1's CSV.",
    )
    parser.add_argument(
        "--extract", type=Path, required=True, help="the country's full .osm.pbf file, never a clip"
    )
    parser.add_argument(
        "--date", type=date.fromisoformat, required=True, help="YYYY-MM-DD, today to a year ahead"
    )
    parser.add_argument(
        "--orders",
        type=_positive,
        required=True,
        help="how many orders; the import takes 200 on one date, and 1,000 rows in a file",
    )
    parser.add_argument(
        "--vehicles",
        type=_positive,
        required=True,
        help="how many vehicles, each with a driver; the CSV holds neither",
    )
    parser.add_argument("--seed", type=int, required=True, help="the same seed gives the same day")
    parser.add_argument("--out", type=Path, required=True, help="the CSV file to write")
    parser.add_argument(
        "--box",
        type=float,
        nargs=4,
        metavar=("WEST", "SOUTH", "EAST", "NORTH"),
        help="the area to draw addresses from, in degrees; Be'er Sheva's by default",
    )
    return parser


if __name__ == "__main__":
    main()
