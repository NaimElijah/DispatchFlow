# ADR-219: The demo day's Esri stubs are generated at OpenStreetMap's points

- **Status:** Accepted; extended by ADR-221
- **Date:** 2026-12-23

## Context

[ADR-200] decision 1 keeps every Esri answer out of the repository, which is public, and says how:
"[#165][ISSUE-165]'s fixtures and the fake's stubs are written by hand, with invented values".

The Alpha demo's day (#179) has 60 real Be'er Sheva addresses, drawn from OpenStreetMap so that OSRM
routes to them ([FR-45]). CI and [#259][ISSUE-259]'s demo script geocode them through the fake Esri
([ADR-173] decision 4), so each needs a stub that matches the text the core sends: the address after
[FR-398]'s normalization, with its door details cut ([ADR-205]). Typing 60 such texts and points by
hand would put a typo in one sooner or later, and the fake would answer "no match" for it in the
demo. And the points would not be invented: they are the houses' own.

## Decision

Decided on 23 December 2026.

1. **The demo day's stubs are generated.** `src/research`'s `demo_day` command writes one stub per
   demo address into `infra/deploy/wiremock/mappings/demo-day/`, at the house's OpenStreetMap point,
   in the answer shape #342 recorded. Nobody edits them; the next run would undo it. Every other stub
   stays written by hand, with invented values, as [ADR-200] says.
2. **No Esri answer enters them.** When the real Esri can't place a demo address, [#222][ISSUE-222]
   replaces the address, never its point. The one doubtful address's point is where Esri would put
   it, on its street, chosen by hand, not copied from an answer.
3. **The address normalization exists twice**, in the core's `NormalizedAddress` (Java) and in
   `fake_esri.normalize` (Python), because the stubs must match what the core sends. Two tests hold
   them together: `test_fake_esri.py` runs the core's own `NormalizedAddressTest` cases through the
   Python copy, and the core's `FakeEsriStubsTest` looks every demo address up through the Java
   normalizer and cutter against the generated stubs. The Python copy differs on characters no
   generated address holds (`İ`, full-width Latin letters, Roman numerals), which the core
   lower-cases and it leaves.
4. **The extract stays small and is drawn once.** The committed day holds 61 houses: 60 orders and
   the depot. [OpenStreetMap's foundation treats fewer than 100 features][OSMF-SUBSTANTIAL] as not
   substantial for a one-off extract, so the day needs no share-alike database of its own beyond the
   attribution `src/research/demo/README.md` gives. Repeated small extracts count as one, so the
   committed day is redrawn only to tune it ([#222][ISSUE-222]), not again and again.

This amends [ADR-200] decision 1: "the fake's stubs are written by hand, with invented values" now
holds for every stub but the demo day's.

## Consequences

- **Easy:** no stub is typed by hand, so none can hold a typo. Replacing a demo address is one run of
  the command, and its stub follows.
- **Hard:** a change to [FR-398]'s normalization must change both copies in one pull request. The
  core's cases in `test_fake_esri.py` fail until it does.
- **Cost:** a second normalization, about 60 lines of Python, and its tests.
- **Risk:** the two copies drift on a character the demo's addresses don't hold, which no test
  catches. The fake would then answer "no match" for a new demo address that holds it, and
  `FakeEsriStubsTest` would fail on it in CI before a demo.

## Alternatives considered

- **Write the 60 stubs by hand.** Rejected: 60 normalized texts and points typed by hand, against a
  rule the core applies, for each change of address.
- **Have the command call the core's normalizer**, through a small Java tool or the running core.
  Rejected: the research project would need a JVM, or a running stack, to write a CSV.
- **Invent the points.** Rejected: the stubs would place the demo's customers away from their
  houses, so OSRM would route to the wrong streets and the demo's routes would look wrong on the map.

## Revisit when

- [FR-398]'s normalization or [ADR-205]'s cut changes.
- The demo needs more than 100 OpenStreetMap features, or a day is drawn again for a new purpose.
- Esri, or its replacement, publishes test fixtures that the stubs could use instead.

[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-200]: ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
[ADR-205]: ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md
[FR-45]: ../requirements/requirements.md#research-and-evaluation
[FR-398]: ../requirements/requirements.md#customers-and-orders
[ISSUE-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[ISSUE-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[ISSUE-259]: https://github.com/NaimElijah/DispatchFlow/issues/259
[OSMF-SUBSTANTIAL]: https://osmfoundation.org/wiki/Licence/Community_Guidelines/Substantial_-_Guideline
