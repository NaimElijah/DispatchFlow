# ADR-233: The geocoding accuracy test covers Hebrew and Latin letters, not Arabic

- **Status:** Proposed; would amend ADR-085 and ADR-139
- **Date:** 2026-12-29

## Context

The geocoding accuracy test sends one list of public Be'er Sheva addresses, each with a known
location, to the geocoder ([#132][ISSUE-132]). [ADR-085] has the list hold "Hebrew, Arabic and
transliterated addresses", and [ADR-139] decision 1 keeps all three in the Alpha's test. [ADR-173]
moved the test to Esri and left the list as it was.

[#155][ISSUE-155] builds the list, and [#175][ISSUE-175] runs it. Three facts bear on its Arabic rows:

- The interface is Hebrew and English only ([NFR-27], [Q-44]).
- [Q-83] already settles what happens to an Arabic address: a miss is flagged for a hand-placed
  location, and normalization stays Hebrew only. The test's result would change neither.
- The municipal data the list is built from holds no Arabic street names, so each Arabic address would
  be spelled by us. A wrong spelling would count as the geocoder's miss.

## Decision

1. **The list holds addresses in Hebrew and in Latin letters.** No row is in Arabic, and #175 reports
   the match rate for those two scripts.
2. **The product doesn't change.** An address typed in Arabic is accepted, sent to the geocoder and
   flagged when the answer is doubtful or there is none ([FR-63]), as [Q-83] says.

## Consequences

- **Easy:** every row is a spelling that the municipality, or a public page, uses.
- **Hard:** nobody will know how well Esri places an Arabic address. The one tried for [ADR-173], in
  Nazareth, came back as its city alone, and Nominatim found nothing.
- **Risk:** risk R3 of the Application Requirements Document (ARD) names Arabic in this test, and the
  submitted ARD stays as it is. The report to the mentor has to say that Arabic was left out, and why.
- **Risk:** a company whose customers write in Arabic would place many of them by hand, and we would
  learn it only from its orders.

## Alternatives considered

- **Keep about 20 Arabic rows,** spelled as public pages spell them. It would keep the ARD's promise
  and give a rough figure. Rejected: the figure changes no decision, for the reasons above.
- **Keep about 40 Arabic rows,** checked by an Arabic reader. A steadier figure, with the same
  objection and more work.

## Revisit when

- the company's orders hold addresses in Arabic; or
- [FR-121]'s Arabic driver screens are to be built ([Q-44]).

[ADR-085]: ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md
[ADR-139]: ADR-139-govmap-geocoding-comes-into-the-alpha.md
[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[FR-63]: ../requirements/requirements.md#geocoding
[FR-121]: ../requirements/requirements.md#publishing-and-the-phone-app
[ISSUE-132]: https://github.com/NaimElijah/DispatchFlow/issues/132
[ISSUE-155]: https://github.com/NaimElijah/DispatchFlow/issues/155
[ISSUE-175]: https://github.com/NaimElijah/DispatchFlow/issues/175
[NFR-27]: ../requirements/requirements.md#nfr-27
[Q-44]: ../requirements/requirements.md#open-questions
[Q-83]: ../requirements/requirements.md#open-questions
