# The demo day

The Alpha demo's synthetic Be'er Sheva day (ARD §5.2, #179): 60 orders, one depot, 5 vehicles and 5
drivers. It is committed for a reference date, 5 January 2027, and re-dated for the demo's own date.

| File | What it holds |
|---|---|
| `orders.csv` | The orders, as Table A.1's CSV, for the web app's import screen (FR-10). A few priorities are blank, which means 3 (BR-53) |
| `fleet.json` | The values to type into the fleet's forms: the depot, the vehicles, the drivers with their seeded Driver accounts (#181), and the date's roster (FR-04 to FR-06, FR-54) |
| `locations.json` | Where each order's address stands, from which the fake Esri's stubs in `infra/deploy/wiremock/mappings/demo-day/` are written |

## Re-dating it

From `src/research`, for tomorrow in Israel, or for the date given:

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]
```

It writes the three files into the root `data/demo/` (`--out` to change it), changing only the CSV's
date column and the roster's date, and rewrites the stubs, which are the same for any date. A date in
the past is refused.

## How it was made

```sh
mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day \
    --generate --extract ../../data/osm/israel-and-palestine-261201.osm.pbf --date 2027-01-05
```

From Geofabrik's extract of 1 December 2026 (`israel-and-palestine-261201.osm.pbf`, the root
justfile's `geofabrik_extract`), with the seed 179. The extract changes every month, so the same
seed may later draw other addresses: these files keep the day stable. Generate again only to tune
the day (#222), then copy `orders.csv` over the core's test copy,
`src/backend/core/src/test/resources/import/demo-day.csv`, and commit the stubs with it.

The names come from Faker and the phones from #159's range, 050-0000000 to 050-0099999: no real
person. The addresses and their points are from OpenStreetMap, © OpenStreetMap contributors, under
the [Open Database Licence](https://opendatacommons.org/licenses/odbl/).
