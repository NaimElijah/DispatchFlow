# ADR-205: A door code's cut reaches its digits, and a marker stuck to its number is cut

- **Status:** Accepted
- **Date:** 2026-12-20

## Context

Decided on 2026-12-20.

[ADR-173] decision 1 has the geocoding adapter cut every apartment, floor, entrance or code marker
"together with the one word after it" before the cache is read or a provider is asked, so a door
code never leaves Israel ([NFR-288], a Must). #165 built that rule in `AddressDetails`.

The review of PR #428 ran it on typed addresses. A code written with a word between the marker and
its digits, or a marker written with no space before its number, still reached Esri:

| Typed | Sent as `SingleLine` |
|---|---|
| `הרצל 30, קוד הכניסה: 1234, אופקים` | `הרצל 30 1234 אופקים` |
| `הרצל 30, דירה מס' 4, אופקים` | `הרצל 30 4 אופקים` |
| `הרצל 30, קוד בניין 1234, אופקים` | `הרצל 30 1234 אופקים` |
| `הרצל 30, דירה4, קוד1234, אופקים` | unchanged |
| `הרצל 30, קוד דלת 1234, אופקים` | `הרצל 30 אופקים` (correct) |

The normalized text has every punctuation mark as a space and `מס׳` written out as `מספר`
([FR-398]), so the cut sees `קוד הכניסה 1234` and `דירה מספר 4`.

A wider cut for every marker would be wrong the other way: `כניסה ב, הרצל 30` would lose its street
if an entrance marker reached for a digit.

## Decision

This **amends** [ADR-173] decision 1's "the one word after it":

1. **A code marker** (`קוד`, `קודן`, `code`, and the two-word `קוד כניסה`, `קוד דלת`,
   `entrance code` and `door code`) is cut together with every word up to and including the first
   word that holds a digit, if one comes within 3 words after the marker, and with each word right
   after that one that holds a digit too, so `קוד 12-34` (normalized `קוד 12 34`) goes whole. If no
   word within 3 holds a digit, the marker is cut with the one word after it, as before.
2. **An apartment, floor or entrance marker** keeps "the one word after it": a number or a letter.
3. **New two-word markers:** `דירה מספר`, `קומה מספר`, `כניסה מספר`, `apartment no`, `apt no` and
   `floor no`. Where markers overlap, the longest still wins.
4. **A one-word marker stuck to its number**, such as `דירה4`, `קוד1234` or `apt4`, is one word, and
   is cut alone.
5. A marker with no word after it still stays whole. `AddressDetailsTest` has a row for every marker
   and for each row above, plus `קוד לבניין 1234`, `door code is 1234`, `קוד 12-34`, and
   `כניסה ב הרצל 30 אופקים`, where the street stays.

## Consequences

- **Easy:** every row of the table above is now sent as `הרצל 30 אופקים`, and one building shares
  one cache entry however its door details are typed.
- **Hard:** nothing; the cut stays one pure class with its marker table as a constant.
- **Cost:** a code marker followed within 3 words by the street's own number, with no digit in its
  code, cuts that number too: `קוד סודי הרצל 30` loses `הרצל 30`. A geocoder answers the town
  alone, which the match quality flags for the dispatcher. Nobody types that, but the window is a
  trade made on purpose.
- **Risk:** an address whose cut changes now misses the cache rows stored under the old cut and
  is looked up once more. The cache holds only synthetic and public addresses until [Q-42], so this
  costs a few lookups at most.

## Alternatives considered

- **One digit window for every marker.** Rejected: an entrance letter before the street,
  `כניסה ב הרצל 30`, would lose the street and its number.
- **Cut everything after a code marker up to the next comma.** Rejected: normalization has already
  turned commas into spaces ([FR-398]), and keeping them for the cut alone would change the cache
  key's text for every address.
- **A longer window.** Rejected: 3 words covers `קוד הכניסה הוא 1234` and `door code is 1234`, and
  each word more puts a street's own number at risk.

## Revisit when

- An address whose door details still reach a provider is found, or #175's 100 addresses show a cut
  that removes a street's own number.
- Normalization stops turning punctuation into spaces.

[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[FR-398]: ../requirements/requirements.md#customers-and-orders
[NFR-288]: ../requirements/requirements.md#nfr-288
[Q-42]: ../requirements/requirements.md#open-questions
