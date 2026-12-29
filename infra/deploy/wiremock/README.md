# The fake Esri

The dev stack's `wiremock` service answers the core's geocoding lookups in its default `fake` mode,
so no address leaves the laptop and no lookup costs anything ([ADR-173] decision 4, [ADR-200]). It
listens on <http://127.0.0.1:8089>, and the core reaches it at
`http://wiremock:8089/arcgis/rest/services/World/GeocodeServer`, the path Esri's own server has.

## The stubs

Each file in `mappings/` is one WireMock stub, in WireMock 3's JSON mapping format. Write them by
hand, with invented addresses and invented points inside the service area, except the demo day's in
`mappings/demo-day/`, which a command writes (below). Never copy an Esri answer, since the
repository is public ([ADR-200], [ADR-219]).

- **What is matched:** a `POST` to `/arcgis/rest/services/World/GeocodeServer/findAddressCandidates`
  whose form field `SingleLine` equals the text exactly. The core sends the address as it is after
  normalization, with its apartment, floor, entrance and code details cut: no punctuation, single
  spaces, abbreviations such as `רח'` expanded, and a geresh followed by a space (`ז׳ בוטינסקי`).
- **What is answered:** Esri's shape, `{"spatialReference": {"wkid": 4326}, "candidates": [...]}`,
  each candidate with `location.x` (longitude), `location.y` (latitude), `score` and
  `attributes.Addr_type`. The core asks for two candidates, so a stub gives one or two. A failure
  stub answers as Esri fails: a bad key is a `200` whose body holds `error.code` 498, the shape #342
  recorded ([ADR-200]); #342 recorded no body for a 403, a 429 or a 500, so those stubs answer a bare
  status.
- **Priorities:** every stub takes priority 1; `default-no-match.json`, the catch-all, takes 10 and
  answers no candidate to any other address.

| Stub | Text | `Addr_type`, score | The core reads it as |
|---|---|---|---|
| `default-exact.json` | `רחוב הדוגמה 12 באר שבע` | `PointAddress`, 100 | EXACT |
| `default-house-low-score.json` | `רחוב הדמיון 8 באר שבע` | `PointAddress`, 85 | PARTIAL: a house scored under 90 |
| `default-interpolated.json` | `רחוב המשוער 40 באר שבע` | `StreetAddressExt`, 95 | EXACT |
| `default-partial.json` | `שדרות הבדיה באר שבע` | `StreetName`, 95 | PARTIAL |
| `default-locality.json` | `רחוב שלא נמצא 1 באר שבע` | `Locality`, 80 | PARTIAL: the town alone |
| `default-ambiguous.json` | `רחוב התאומים 3 באר שבע` | Two `PointAddress`, 97 and 96, 3 km apart | AMBIGUOUS |
| `default-apostrophe.json` | `רחוב ז׳ בוטינסקי הבדוי 7 באר שבע` | `PointAddress`, 99, typed with an apostrophe | EXACT |
| `default-expired-key.json` | `רחוב המפתח הפג 1 באר שבע` | A `200` with `error.code` 498 | Unavailable, `esri 498` |
| `default-forbidden.json` | `רחוב האסור 1 באר שבע` | A bare `403` | Unavailable, `status 403` |
| `default-busy.json` | `רחוב העומס 1 באר שבע` | A bare `429` | Unavailable, `status 429`, retried |
| `default-down.json` | `רחוב התקלה 1 באר שבע` | A bare `500` | Unavailable, `status 500`, retried |
| `default-no-match.json` | Anything else | No candidate | No match |

The demo day's addresses (#179) must not use any text above.

`FakeEsriStubsTest` in the core types an address for each stub as a dispatcher would, runs it through
the core's cutter and Esri client against these files, and checks the answer. It fails when a stub's
text is none that its typed addresses are sent as, when two stubs share a text, and on a second
catch-all. Add a typed address to it, and a row to the table above, with a new stub.

## The demo day's stubs

`mappings/demo-day/` holds one stub per address of the Alpha demo's day, `demo-day-001.json` and on
([ADR-219]). They aren't written by hand: #179's command writes them from
`src/research/demo/locations.json`, so never edit one; the next run would undo it. Each matches the
address's normalized text, which the command computes as the core does, and answers a `PointAddress`
scoring 100 at the house's OpenStreetMap point, which the core reads as EXACT. The one doubtful
address #222 picks, kept in `locations.json` with `"doubtful": true`, answers a `StreetName` scoring
95, PARTIAL, at a point chosen by hand. The other points are OpenStreetMap's (ODbL), and none is
Esri's: when Esri can't place a demo address, replace the address, never its point.

`FakeEsriStubsTest` reads them too: every address of the core's copy of the demo CSV,
`src/backend/core/src/test/resources/import/demo-day.csv`, must come back EXACT. WireMock reads the
folder's tree, so the service loads them with the stubs above. A command run deletes and rewrites
only the numbered files, `demo-day-001.json` and on.

To write them again, from `src/research`:
`mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day`. It re-dates the
day into `data/demo/` and rewrites the stubs, which are the same for any date. Then restart the
service, as below.

## After a change

WireMock reads `mappings/` at start, so restart the service:
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml restart wiremock`.

[ADR-173]: ../../../docs/ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-200]: ../../../docs/ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
[ADR-219]: ../../../docs/ADRs/ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
