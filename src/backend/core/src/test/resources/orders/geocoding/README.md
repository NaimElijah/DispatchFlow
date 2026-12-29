# Public places for the geocoding accuracy test

`beer-sheva-public-places.csv` holds 114 public places in Be'er Sheva in 161 rows, each with a known
location that doesn't come from Esri or GovMap (#155). #175 sends each row's address to Esri and
measures how far the answer lies from that location ([ADR-085], [ADR-173]). `PublicPlacesListTest`
checks the file.

One row is one lookup. A place written in two ways is two rows with the same `source` and
`source_ref`, and its second ID ends in `-2`. The list holds public places only: no home, no home
daycare, no phone and no person's name beyond a place's public name.

## Source and credit

The locations are from the Be'er Sheva municipality (עיריית באר שבע), published as open data on
[data.gov.il](https://data.gov.il), in the versions updated on 27 December 2026:

| `source` | Dataset | `source_ref` |
|---|---|---|
| `addresses-br7` | [מספרי בתים ושמות הרחובות](https://data.gov.il/api/3/action/package_show?id=addresses-br7), a point per house number | The street's code, a slash, and the house number with its letter |
| `health-br7` | [מרכזי בריאות](https://data.gov.il/api/3/action/package_show?id=health-br7), a point per clinic | The clinic's `ID` |

The portal marks both as open, with the licence "Other (Open)". The government's
[standard for publishing data][STANDARD] (directive 7.1.03) defines an open licence as one that allows
copying, distributing and making the data available to the public (§4.7), and names "gov.il Open License
1.0" as the default for the portal's datasets (§7.3). The standard is written for ministries, and that
licence's own text wasn't read: the portal refuses automated requests. The credit above names the
publisher, the site, the datasets and their date.

## How each place was checked

A place's name and address come from a list kept by someone other than the municipality wherever one
has them, and its location from the municipality's point for that address. No address has points more
than 30 m apart, so none is a guess between two buildings.

| Second source | Places |
|---|---|
| The Bank of Israel's bank branches | BS-001 to BS-009 |
| The Ministry of Labour's daycares, without the home ones | BS-030 to BS-058 |
| The Ministry of Religious Services' mikvehs and religious councils | BS-013, BS-073 to BS-079 |
| The Ministry of Culture and Sport's libraries and sports facilities | BS-012, BS-019 to BS-022, BS-024, BS-085 to BS-093 |
| The Employment Service, the rabbinical courts and the Ministry of Welfare | BS-010, BS-011 |
| The Ministry of Education's institutions: the name, close to the municipality's point | BS-059 to BS-062, BS-064, BS-066, BS-067, BS-069 to BS-071, BS-080 to BS-084 |
| A public directory or Wikipedia | BS-014 to BS-018, BS-023, BS-025 to BS-029, BS-111, BS-112 |
| OpenStreetMap: the name, close to the municipality's point | BS-063, BS-065, BS-068, BS-072, BS-094 to BS-110, BS-113, BS-114 |

OpenStreetMap was only looked at. Nothing in the list is copied from it, so its licence doesn't apply
here ([ADR-219]). For the places checked against the Ministry of Education or OpenStreetMap, the second
source confirms the place and its spot, and the address is the municipality's alone.

## Which rows cover which case

| Case | Rows |
|---|---|
| Latin letters | Every row whose `script` is `latin`, 38 |
| Full or defective spelling: the same place spelled the other way | BS-002-2, BS-010-2, BS-023-2, BS-028-2, BS-030-2, BS-032-2, BS-042-2, BS-060-2, BS-062-2 |
| `רח׳` or `שד׳`, typed with either mark | BS-002 to BS-004, BS-007, BS-009, BS-013, BS-023, BS-028, BS-033, BS-049, BS-057, BS-075, BS-098, BS-099 |
| A house number with a letter | BS-048, BS-055, BS-081, BS-082, BS-090 |
| No house number | BS-111 to BS-114 |
| A street that also exists in Omer or Lehavim | BS-032, BS-039, BS-063, BS-066, BS-067, BS-075, BS-109 |

No row is in Arabic ([ADR-234]).

## What to keep in mind

- Esri doesn't say who supplies its data for Israel. If it is the municipality, its points and these
  share an origin, and the distances #175 measures look better than they are.
- A row with no house number has a clinic's point on a street, so a right answer can still be far from
  it.
- The municipality changes its data. These rows are a copy of one day, so don't refresh a location
  without checking the place again.

[ADR-085]: ../../../../../../../../docs/ADRs/ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md
[ADR-173]: ../../../../../../../../docs/ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-219]: ../../../../../../../../docs/ADRs/ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
[STANDARD]: https://www.gov.il/he/pages/data_publication_standards_and_guidelines
[ADR-234]: ../../../../../../../../docs/ADRs/ADR-234-the-geocoding-accuracy-test-covers-hebrew-and-latin-letters-not-arabic.md
