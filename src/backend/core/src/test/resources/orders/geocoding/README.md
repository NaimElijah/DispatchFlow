# Public places for the geocoding accuracy test

`beer-sheva-public-places.csv` holds 111 public places in Be'er Sheva in 177 rows, each with a known
location that doesn't come from Esri or GovMap (#155). `PublicPlacesListTest` checks the file.
`EsriMatchRateMeasurement` sends each row's address to Esri and measures how far the answer lies from
that location (#175, [ADR-085], [ADR-173]). Each run is paid for and started by hand, as its own
comment says, and its report stays with the team ([ADR-200]).

One row is one lookup. A place written in several ways has a row for each, with the same `source` and
`source_ref`, and IDs that end in `-2`, `-3` or `-4`. The list holds public places only: no home, no
home daycare, no phone and no person's name beyond a place's public name.

## Source and credit

The locations are from the Be'er Sheva municipality (עיריית באר שבע), published as open data on
[data.gov.il](https://data.gov.il), in the versions updated on 27 December 2026:

| `source` | Dataset | `source_ref` |
|---|---|---|
| `addresses-br7` | [מספרי בתים ושמות הרחובות](https://data.gov.il/api/3/action/package_show?id=addresses-br7), a point per house number | The street's code, a slash, and the house number with its letter |
| `health-br7` | [מרכזי בריאות](https://data.gov.il/api/3/action/package_show?id=health-br7), a point per clinic | The clinic's `ID` |
| `synagogues-br7` | [בתי כנסת](https://data.gov.il/api/3/action/package_show?id=synagogues-br7), a point per synagogue | The synagogue's `Id` |

`addresses-br7` names no place. The names and addresses of BS-037, BS-059 to BS-072 and BS-080 to
BS-085 are from the municipality's
[`education-br7`](https://data.gov.il/api/3/action/package_show?id=education-br7), and those of BS-094
to BS-110 from its `synagogues-br7`. The other names are from the lists below.

[The portal's terms of use](https://data.gov.il/he/terms-of-use) let anyone copy the data, distribute
it and make it available to the public, with a credit to its source, and forbid a use that harms a
person's privacy. They speak of ministries and public bodies, and don't mention municipalities.

The Arabic names are from [Wikidata](https://www.wikidata.org), whose data is in the public domain
([CC0](https://creativecommons.org/publicdomain/zero/1.0/)), as read on 29 December 2026.

## How each place was checked

Each place has a second source beside the municipality's point. No address in the list has points more
than 30 m apart, so none is a guess between two buildings.

| Second source | Places | What it confirms |
|---|---|---|
| The Bank of Israel's bank branches (`branches`) | BS-001 to BS-009 | Name and address |
| The Ministry of Labour's daycares, without the home ones (`daycare-centers`) | BS-030 to BS-036, BS-038, BS-040 to BS-058 | Name and address |
| The Ministry of Religious Services' mikvehs (`mikve`) and religious councils (`councils`) | BS-013, BS-073 to BS-079 | Address |
| The Ministry of Culture and Sport's libraries (`642`) and sports facilities (`408`) | BS-012, BS-024, BS-086 to BS-093 | Name and address |
| The Employment Service (`lishkahebrew`), the rabbinical courts (`861`) and the Ministry of Welfare (`shil-leshachot`) | BS-010, BS-011 | Name and address |
| The Ministry of Education's institutions (`mosdot_edu`) | BS-037, BS-059 to BS-062, BS-067, BS-080 to BS-085 | The name, close to the municipality's point |
| The same list, which places these at the middle of their street because their house number is missing | BS-064, BS-066, BS-069 to BS-071 | The name and the street only |
| [Dapei Zahav](https://www.d.co.il), a business directory | BS-016, BS-017, BS-019 to BS-023, BS-025, BS-026, BS-028, BS-029 | Name and address |
| [Babies Mall](https://babiesmall.co.il)'s list of family health centres | BS-027, BS-112 | Name and address, and for BS-112 the street, which it lists without a number |
| Hebrew Wikipedia | BS-014, BS-015 | Name and address |
| OpenStreetMap | BS-063, BS-065, BS-068, BS-072, BS-094 to BS-110, BS-113, BS-114 | A like name, close to the municipality's point |

The codes in brackets are the lists' names on data.gov.il. OpenStreetMap was only looked at: every name
is the municipality's wording, so its licence doesn't apply here ([ADR-219]).

## Which rows cover which case

| Case | Rows |
|---|---|
| One Hebrew row per place, for the rate per place | The 111 rows without a suffix. The report's rate is over 108 of them, since BS-112, BS-113 and BS-114 have no house number |
| Latin letters | Every row whose `script` is `latin`, 37 |
| Arabic | Every row whose `script` is `ar`, 20 |
| Full or defective spelling: the same place spelled the other way | BS-010-2, BS-023-2, BS-028-2, BS-030-2, BS-032-2, BS-042-2, BS-060-2, BS-062-2 |
| Another spelling of the same length | BS-002-2 |
| `רח׳` or `שד׳`, typed with either mark | BS-002, BS-002-2, BS-003, BS-004, BS-007, BS-009, BS-013, BS-023, BS-023-2, BS-028, BS-028-2, BS-033, BS-049, BS-057, BS-075, BS-098, BS-099 |
| An apostrophe or a geresh that normalization keeps | BS-003-2, BS-004, BS-007-2, BS-014-2, BS-023-3, BS-061, BS-078 |
| A house number with a letter | BS-048, BS-081, BS-090 |
| No house number | BS-112, BS-113, BS-114, BS-114-2 |
| A street that also exists in Omer or Lehavim | BS-032, BS-063, BS-066, BS-067, BS-075, BS-109, and their other rows |

## What to keep in mind when reading the report

- **Rows with no house number are reported apart** from the main rate, the distances and the counts by
  quality and answer type. Each has its clinic's point, and most of its street is hundreds of metres
  away, so a right answer looks like a large error.
- **Arabic rows are reported apart from the same figures:** 20 are too few for a rate of their own. Each
  has the Arabic name of the person or place its street is named after, not a street sign's spelling,
  and those vary. So a miss says little about Esri. What matters is an `EXACT` answer far from the
  known location.
- **The Latin spellings are ours.** The municipality's data has none, so a miss there may be the
  spelling's fault.
- **The letters of BS-048, BS-081 and BS-090 are the municipality's point's.** The lists publish these
  addresses without a letter, so an answer with the plain number is not Esri's error.
- Esri doesn't say who supplies its data for Israel. If it is the municipality, its points and these
  share an origin, and the distances look better than they are.
- Check the largest errors against the municipality's data before reading a threshold from them. These
  rows are a copy of one day, so don't refresh a location without checking the place again.

[ADR-085]: ../../../../../../../../docs/ADRs/ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md
[ADR-173]: ../../../../../../../../docs/ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-200]: ../../../../../../../../docs/ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
[ADR-219]: ../../../../../../../../docs/ADRs/ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
