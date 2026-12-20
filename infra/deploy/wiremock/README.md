# The fake Esri

The dev stack's `wiremock` service answers the core's geocoding lookups in its default `fake` mode,
so no address leaves the laptop and no lookup costs anything ([ADR-173] decision 4, [ADR-200]). It
listens on <http://127.0.0.1:8089>, and the core reaches it at
`http://wiremock:8089/arcgis/rest/services/World/GeocodeServer`, the path Esri's own server has.

## The stubs

Each file in `mappings/` is one WireMock stub, in WireMock 3's JSON mapping format. Write them by
hand, with invented addresses and invented points inside the service area: never copy an Esri
answer, since the repository is public ([ADR-200]).

- **What is matched:** a `POST` to `/arcgis/rest/services/World/GeocodeServer/findAddressCandidates`
  whose form field `SingleLine` equals the text exactly. The core sends the address as it is after
  normalization, with its apartment, floor, entrance and code details cut: no punctuation, single
  spaces, abbreviations such as `רח'` expanded, and a geresh followed by a space (`ז׳ בוטינסקי`).
- **What is answered:** Esri's shape, `{"spatialReference": {"wkid": 4326}, "candidates": [...]}`,
  each candidate with `location.x` (longitude), `location.y` (latitude), `score` and
  `attributes.Addr_type`. The core asks for two candidates, so a stub gives one or two.
- **Priorities:** every stub takes priority 1; `default-no-match.json`, the catch-all, takes 10 and
  answers no candidate to any other address.

| Stub | Text | Answer |
|---|---|---|
| `default-exact.json` | `רחוב הדוגמה 12 באר שבע` | A house match, EXACT |
| `default-partial.json` | `שדרות הבדיה באר שבע` | A street match, PARTIAL |
| `default-ambiguous.json` | `רחוב התאומים 3 באר שבע` | Two close scores far apart, AMBIGUOUS |
| `default-apostrophe.json` | `רחוב ז׳ בוטינסקי הבדוי 7 באר שבע` | A house match typed with an apostrophe |
| `default-no-match.json` | Anything else | No candidate |

`FakeEsriStubsTest` in the core types each address as a dispatcher would, runs it through the core's
cutter and Esri client against these files, and fails on a stub the core never reaches, two stubs
with one text, or a second catch-all. Add a row to it, and to the table above, with a new stub.

## After a change

WireMock reads `mappings/` at start, so restart the service:
`docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml restart wiremock`.

[ADR-173]: ../../../docs/ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-200]: ../../../docs/ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
