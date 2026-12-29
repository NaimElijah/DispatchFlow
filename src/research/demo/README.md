# The demo day

The Alpha demo's synthetic Be'er Sheva day (ARD §5.2, #179): 60 orders, one depot, 5 vehicles and 5
drivers. It is committed for a reference date, 5 January 2027, and re-dated for the demo's own date.

| File | What it holds |
|---|---|
| `orders.csv` | The orders, as Table A.1's CSV, for the web app's import screen (FR-10). A few priorities are blank, which means 3 (BR-53). One row is bad on purpose: row 15's priority is 7, which the import refuses (#222) |
| `orders-fix.csv` | Row 15 alone, with its real priority, for the second import that brings it in |
| `fleet.json` | The values to type into the fleet's forms: the depot, the vehicles, the drivers with their seeded Driver accounts (#181), and the date's roster (FR-04 to FR-06, FR-54) |
| `fleet.json` (`typedIn`) | The customer typed into the form, at the doubtful address, with the place the pin is dragged to, and their order |
| `locations.json` | Where each order's address stands, from which the fake Esri's stubs in `infra/deploy/wiremock/mappings/demo-day/` are written, and the doubtful address |
| `matrix.json` | OSRM's durations and distances between the depot, the 60 rows and the typed-in place, which the tuning test solves on with no OSRM |

The day is tuned so a solve gives 5 routes and drops one order, `SYN-179-0030` on row 31, which is
20 kg heavier than any vehicle carries (`HEAVY_ORDER`). Each vehicle carries the rest of the day's
load times `FLEET_HEADROOM`, shared by the five, so four can't carry it.

## Re-dating it

From `src/research`, for tomorrow in Israel, or for the date given:

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]
```

It writes the files into the root `data/demo/` (`--out` to change it), changing only the CSVs'
date column and the roster's date, and rewrites the stubs, which are the same for any date. A date in
the past, or more than a year ahead, is refused (BR-116, BR-141).

WireMock reads its stubs when it starts, so after a run that changes an address, restart it, or a
running stack answers "no match":
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml restart wiremock`.

## The doubtful address

The demo's doubtful address belongs to the customer typed into the form, so it is in no CSV row
(#222). Give it with a point for the fake Esri's stub, on the address's street, chosen by hand and
never copied from an Esri answer (ADR-219), and with the place the presenter drags the pin to, which
must differ from it:

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day \
    --out demo --date 2027-01-05 --doubtful "<address>" --doubtful-at <lat>,<lon> \
    --doubtful-place <lat>,<lon>
```

That re-dates the committed day in place for its own date, so `locations.json` holds the pick as its
`"doubtful": true` entry, in place of any earlier one, which every later run keeps, with its stub
partial, and `fleet.json`'s typed-in customer moves to the place. Commit them with the stubs, then
write the matrix again.

## An address Esri doesn't match

Every imported address must be an exact match on real Esri, so the flagged list opens with the
typed-in customer alone (#550). The fake Esri can't show a miss: its stubs come from this day's own
files.

Each real lookup is charged to a person's card, so agree on their number on the issue before every
round (ADR-200). After a check, name every row that missed in one call, by its reference:

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day \
    --replace <reference>... --extract ../../data/osm/israel-and-palestine-<pin>.osm.pbf
```

Each named row moves to the nearest free house on a street that a row you don't name stands on,
which may be in another town. Every other cell, the date and the fleet stay.

Check only the new addresses on real Esri, by typing each in as a new customer: a second import
refuses the references it has already taken (FR-211). Don't reset the database, whose geocode cache
keeps the rest. If a new address misses too, run the command again with
`--avoid "<address>" "<address>"...`, naming every house the earlier rounds replaced, or it would
often give the last one back. The command prints each row's old and new address and keeps no record
of them, so note them down after every round. Set the geocoder back to `fake` as soon as the check
ends.

Then write the matrix again, copy `orders.csv` over the core's test copy, commit them with the
stubs, and restart `wiremock`. What Esri answered stays in the team (ADR-200): write down only that
the check is done.

## Solving it

`matrix.json` comes from an OSRM on the pinned Be'er Sheva extract: `just dev`'s, at the address it
prints, takes tables of up to 256 points, and the day has 62.
From `src/research`:

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_solve matrix --osrm <url>
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_solve solve --runs 10
```

The first writes the matrix, the second solves the day with seeds 1 to 10 under the 60-second
limit, with the core's default settings, and prints each run's routes and drops, or why it failed. A
matrix whose points no longer match the day is refused.

## How it was made

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day \
    --generate --extract ../../data/osm/israel-and-palestine-261201.osm.pbf --date 2027-01-05
```

From Geofabrik's extract of 1 December 2026 (`israel-and-palestine-261201.osm.pbf`, the root
justfile's `geofabrik_extract`), with the seed 179. The extract changes every month, so the same
seed may later draw other addresses: these files keep the day stable. Generating again undoes
every `--replace`: after it, check every address on real Esri again.

`just seed`'s day took 20 of the 100 OpenStreetMap features ADR-219 allows, and this one holds 62,
the typed-in building among them. A house that `--replace` moved a row away from stays in git's
history and counts too. So before you add a place, count the distinct addresses `locations.json` has
ever held, and add the depot and `just seed`'s 20.

Generate again only to tune the day (#222), then write the matrix again, copy `orders.csv` over the
core's test copy, `src/backend/core/src/test/resources/import/demo-day.csv`, and commit the stubs
with it.

The names come from Faker and the phones from #159's range, 050-0000000 to 050-0099999: no real
person. The addresses and their points are from OpenStreetMap, except the doubtful address's stub
point, which is chosen by hand, and OSRM computed `matrix.json` from OpenStreetMap's roads: ©
OpenStreetMap contributors, under the
[Open Database Licence](https://opendatacommons.org/licenses/odbl/).
