# ADR-173: Esri ArcGIS geocodes in stored mode, with self-hosted Nominatim as the fallback

- **Status:** Accepted; extended by ADR-204; amended by ADR-200 and ADR-205
- **Date:** 2026-12-04

## Context

[ADR-085] chose GovMap as the geocoding provider ([Q-02]), with self-hosted Nominatim replacing it
only if GovMap's terms failed. Its check of those terms was [#153][ISSUE-153]. [ADR-139] then
brought geocoding into the Alpha, with the real GovMap for the demo and a WireMock fake by default.

**What the Survey of Israel answered.** On 1 December 2026 the Survey of Israel, which runs GovMap,
answered a team member's email. Its answers:

| Our question | Their answer |
|---|---|
| Can we call address search from the server, not only the browser? | No. It is client side only. |
| May we store the coordinates, and for how long? | No answer yet; a policy document is still being written. |
| May we show results on our own map? | Yes, within reasonable use. |
| Is there a limit or a cost? | Free today; it may start charging during the next year. |
| Where are the addresses we send stored on your side? | They did not understand the question. |
| What attribution wording is required? | No answer yet; the document is still being written. |

**What the geocoder must do.** Four hard requirements decide between providers:

1. It is callable from the server. The outbox, the retries and the `Geocoder` port all run there
   ([FR-12], [FR-64]).
2. Its results may be stored permanently. The cache and the coordinates copied onto customers need
   it ([FR-13], [NFR-17], [NFR-148]).
3. Its results may be shown on our own map, not only the vendor's ([ADR-084]).
4. It is accurate at the house number for Israeli addresses, in Hebrew, and ideally in Arabic and
   transliteration ([Q-83]).

The soft criteria are the cost at our volume (tens of lookups a day, a cap of 1,000 a day under
[NFR-135]), the work of running it, vendor lock-in and what attribution it demands.

GovMap fails the first requirement outright: its address search runs only in the browser. It fails
the second by default: storage is undecided. A charge during the pilot year is possible. Nothing
the Survey of Israel said can be built on.

**What the hands-on test showed.** On 4 December 2026 six real Israeli addresses went through
Esri's public non-stored endpoint and through the public Nominatim server. Nothing was kept.

| Address | Esri | Nominatim |
|---|---|---|
| שדרות רגר 151, באר שבע | House point (`PointAddress`), score 100 | House node, about 10 m from Esri's point |
| הרצל 30, אופקים | House point, score 99.4 | Street only; its centre is about 950 m from Esri's point |
| Rothschild Blvd 22, Tel Aviv (English) | House point, score 100 | Building, the same spot |
| רח׳ יפו 97, ירושלים (abbreviated) | House point, score 97.4 | No result; [FR-398]'s normalization expands `רח׳` before a lookup |
| שדרות לכיש 10, קריית גת | Interpolated along the street (`StreetAddressExt`), score 98.9 | Street only; its centre is about 460 m from Esri's point |
| شارع بولس السادس, الناصرة (Arabic, no number) | City centre only (`Locality`), score 73 | No result |

Esri placed 4 of 6 at the house and 1 more by interpolation. Nominatim placed 2 of 6. Six addresses
are a small sample, but they agree with the gap in OpenStreetMap's house numbers outside the big
cities. Both providers failed the Arabic address.

An earlier test measured Nominatim alone ([#153][ISSUE-153], comment of 27 November 2026).
`mediagis/nominatim:5.3` ran on Geofabrik's 116 MB "Israel and Palestine" extract, over 992 cleaned
bank-branch addresses with known coordinates. It found 81% of them, matched the building for 43%
(median error 33 m) and only the street for 37.5% (median error 363 m). The import took about 17
minutes, memory peaked at about 3.1 GiB and sat at 2.0 GiB idle, and the database took 3.8 GB of
disk. Some answers were confident and wrong: `שדרות הרצל 106, ירושלים` came back in Ashdod, 51 km
away.

**What Esri offers.** Esri lists Israel in Level 1, the top of its four coverage tiers, built from
Israeli sources, and Hebrew, Arabic and English among its languages ([Esri's coverage
page][ESRI-COVERAGE]). Its stored mode, `forStorage=true`, allows keeping the results. It charges $4
per 1,000 stored geocodes. Its [pricing page][ESRI-PRICING], checked on 2026-12-04, lists no free
allowance for stored geocodes. Non-stored geocodes get 20,000 free and then cost $0.50 per 1,000.

**What the rules already say.** [NFR-209] hosts the server and its data in Israel, and
[NFR-262] lists the accepted exceptions ([ADR-077]). [ADR-085] and [ADR-139] counted on GovMap
holding addresses in Israel, so geocoding needed no exception. Esri holds them elsewhere.
[TS §1][TS-1], rule 6, prefers tools that are free and open source or free for students.

## Decision

Decided on 2026-12-04: Esri's ArcGIS Geocoding service in stored mode is the primary geocoder,
behind the existing `Geocoder` port, and self-hosted Nominatim is its fallback, built before the
pilot. GovMap is dropped. The port is
`src/backend/core/src/main/java/com/dispatchflow/orders/application/port/out/Geocoder.java`.

1. **Esri ArcGIS Geocoding (ArcGIS Location Platform) is the primary geocoder.** The call is
   `findAddressCandidates` at
   `https://geocode-api.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates`.
   - `SingleLine` is the normalized address text ([FR-398]) with its apartment, floor and
     entrance details removed. Normalization has already turned punctuation into spaces, so before
     the cache is read and before any provider is asked, the geocoding adapter removes each
     apartment, floor, entrance or code marker together with the one word after it, by a fixed
     word list like [FR-398]'s abbreviation table (`דירה`, `קומה`, `כניסה`, `קוד כניסה`, `קוד`,
     `apt`, `floor`, `entrance` and the like; a two-word marker is one entry). So the normalized
     `הרצל 30 דירה 4 קוד כניסה 1234 אופקים` is sent as `הרצל 30 אופקים`: a door code never leaves
     Israel ([NFR-288]), and one building shares one cache entry, keyed by the text that is sent.
     A marker with no word after it is left alone; [#165][ISSUE-165]'s tests pin the cases.
   - `sourceCountry=ISR`, `outFields=Addr_type,Score`, `maxLocations=3` (enough to detect an
     ambiguous answer) and `f=json`.
   - `forStorage=true` on every call. The cache and the coordinates on customers are storage, so
     there is one code path, and [#175][ISSUE-175]'s measurement uses it too.
   - These parameters are confirmed against [Esri's REST reference][ESRI-REST] when
     [#165][ISSUE-165] builds the client.
   - The API key is scoped to the stored-geocoding privilege only, and only the server uses it,
     never the web or the phone app. It goes in the `Authorization: Bearer` header, which Esri's
     [authentication reference][ESRI-AUTH] shows for `findAddressCandidates`, never as a `token`
     parameter. The call is a POST with a form body, so no URL, trace or proxy log holds the key
     or the address, and the address text can't add parameters of its own; [#165][ISSUE-165]
     confirms the POST form against Esri's reference. Neither the address nor an exception message
     that quotes it is ever logged ([NFR-19]), and the key never appears in a log or an error
     ([NFR-03]).
2. **The port maps Esri's answer as follows.** The port, as it is in code for the Alpha, is
   `Optional<GeocodeMatch> lookUp(NormalizedAddress)`, throwing `GeocoderUnavailable`. A
   `GeocodeMatch` holds a `GeoPoint at` and a `MatchQuality` of `EXACT`, `PARTIAL` or `AMBIGUOUS`.
   The values below are starting values. [#175][ISSUE-175] tunes them, and a change comes with a
   new ADR. An answer the table can't place with confidence is flagged rather than dropped.

   | Esri's answer | Port result | Flag ([FR-63]) |
   |---|---|---|
   | `PointAddress`, `StreetAddress` or `StreetAddressExt` (interpolated along the street), top score 90 or more, a clear winner | `EXACT` | none |
   | `PointAddress`, `StreetAddress` or `StreetAddressExt` scored under 90 | `PARTIAL`, with Esri's location kept | partial match |
   | `StreetName`, `Locality`, `PostalExt`, `Postal` or coarser, at any score, or an answer type this table doesn't name | `PARTIAL`, with Esri's location kept | partial match |
   | Two or more candidates within about 5 points of each other, at different places | `AMBIGUOUS` | ambiguous match |
   | No candidate | empty | no match |
   | HTTP 5xx, HTTP 429 (rate limit) or a timeout | `GeocoderUnavailable`, retried ([FR-64]) | none |
   | Any other HTTP 4xx, or any answer whose body holds an `error` object, such as an expired or revoked key | `GeocoderUnavailable`, logged at ERROR with Esri's code only, never cached | none |

   No score turns an answer into "no match" until [#175][ISSUE-175]'s results set a cut-off, in a
   new ADR. The distance that makes two candidates "different places" is a named constant that
   [#165][ISSUE-165] states.

   The flags for an address outside the service area and for a location far from a road
   (`Customer.FAR_FROM_ROAD_METRES`) still apply on top ([ADR-085], [FR-63]).
3. **The cache keeps the provider's own answer beside ours.** [ADR-085]'s `geocode_cache` row
   gains two provider-neutral columns: the provider's answer type, and its score where it gives
   one. For Esri they hold `Addr_type` and `Score`. Its `provider` column is `esri`, and later
   also `nominatim`. That is where an interpolated answer is recorded.
   - The customer's `match_quality` keeps its three values, which V7's `CHECK` in
     `src/backend/core/src/main/resources/db/migration/V7__orders.sql` allows. So there is no
     migration and no new domain value.
   - [#165][ISSUE-165] creates the table. With the raw type and score kept, [#175][ISSUE-175]'s
     tuning can map cached answers again without paying for them again.
   - The cache is read before every Esri call. Every lookup the geocoding job tries counts against
     [NFR-135]'s daily cap (`GeocodeRequests.DAILY_LOOKUPS`), so Esri calls stay within it.
4. **Run modes.** [ADR-139] decision 4 stands, with Esri in GovMap's place.
   - **The keys are renamed:** `DISPATCHFLOW_GEOCODER_MODE` (`fake`, the default, or `real`) and
     `DISPATCHFLOW_ESRI_API_KEY`, in the git-ignored `infra/deploy/.env` on a laptop and in SSM
     Parameter Store in production ([TS §15][TS-15]). Their properties are
     `dispatchflow.geocoder.mode` and `dispatchflow.esri.*`.
   - **Who uses `real` mode:** the demo, its rehearsals ([#259][ISSUE-259]'s ten runs), the accuracy
     measurement ([#175][ISSUE-175]) and [#165][ISSUE-165]'s check by hand. [ADR-042]'s WireMock
     fake answers in Esri's response shapes.
   - **The startup guards of [ADR-139] are unchanged.** In `real` mode the core fails at startup
     without the key or with a base URL that isn't `https`. The `test` profile refuses `real`
     mode. The core refuses `fake` mode unless `dev`, `test`, `e2e` or `schema-draft` is the only
     active profile.
   - **Only synthetic and public addresses** go to Esri until three things are done: the legal
     advice of [Q-42] covers sending addresses to a third-party geocoder; [NFR-148]'s check of the
     terms is done; and [#342][ISSUE-342] has recorded in the data inventory what
     Esri keeps of a request, for how long, where it processes it, and whether it reuses it.
   - **If Esri can't be reached on a demo day,** the demo runs in `fake` mode, as [ADR-139]
     provided for GovMap.
5. **The fallback is self-hosted Nominatim behind the same port.** A composite adapter asks Esri
   first, and it records which provider answered.
   - When Esri finds no candidate, it asks Nominatim at once.
   - When Esri is unavailable, the lookup retries Esri every 15 minutes for 24 hours, as [FR-64]
     says, and asks Nominatim only if Esri is still unavailable when those retries run out. So a
     short Esri outage never leaves a Nominatim answer in the cache for a year. Meanwhile the
     dispatcher can place an urgent location by hand ([FR-218]).
   - The composite sits behind the port, so it can't tell the last try from the first: the
     geocoding job owns [FR-64]'s 24 hours (`GeocodeRequest`'s `requestedAt`). So at the pilot
     `lookUp` gains a signal that a try is the last, which the job passes, and the composite asks
     Nominatim on that try instead of giving up. The Alpha's port is unchanged; the signal's shape
     is settled when the composite is built.
   - How Nominatim's answers map onto the port is decided when it is built (Risk).
   - Nominatim and the composite adapter are built before the pilot, and Nominatim runs on the VM
     ([TS §20][TS-20], the *Before the pilot* row). In the Alpha there is no Nominatim: a miss is
     flagged ([FR-63]) and the dispatcher places the location by hand ([FR-218], [FR-14],
     [BR-13]).
6. **Attribution.** "Powered by Esri" appears wherever geocoded results are shown, beside the
   OpenStreetMap attribution ([NFR-289], [NFR-18]), as text or an image served from our own host,
   never loaded from Esri. Nominatim's answers carry OpenStreetMap's ODbL
   attribution, which the maps already show.
7. **Residency.** Esri is the fifth accepted exception to [NFR-209], listed in [NFR-262]. Its
   condition is [NFR-288]: the geocoder receives only the normalized address text and our key,
   sent from the server, and never a name, a phone number or any other field. Hosting stays in
   Israel ([ADR-078]).
8. **Packages.** One adapter, named for its job, replaces `adapter/out/govmap`, in Customers &
   Orders ([ADR-130]) and in Fleet ([ADR-131]):
   - `adapter/out/geocoding/` holds the composite adapter and the client of the cache;
   - `adapter/out/geocoding/esri/` holds Esri's client and the mapping of decision 2;
   - `adapter/out/geocoding/nominatim/` is declared now, empty, and built before the pilot.

   [ADR-130] decision 7 keeps adapters apart: one adapter package never uses another, but a
   subpackage counts as the same adapter. With each provider in a package of its own beside the
   other, as ADR-130 decision 3 had it, the composite could call neither. The name follows `sms`,
   `email` and `push`, which name a job, not a vendor. Fleet's adapter geocodes depots, from
   Semester B ([TS §20][TS-20]), with its own port and mapping, decided with that port.
9. **Accounts and keys.** For the Alpha, a team member opens the ArcGIS Location Platform account
   ([#342][ISSUE-342]). Each person who runs `real` mode gets a key of their own, so a
   leaked key is traced and revoked alone. Esri keys last at most a year, so each key's expiry date,
   never the key, is recorded on the spike, and the account's owner revokes and reissues a leaked
   key. The pilot's key is created fresh and held only in SSM Parameter Store.
   - Esri's billing help names no spending cap and no alert, and [NFR-135]'s cap binds only our own
     server. So each Alpha key expires at the end of January 2027, the account's owner checks
     Esri's usage page every week, and the account uses a second sign-in factor if Esri offers one.
     [#342][ISSUE-342] finds out whether Esri offers a budget alert, and what Esri
     does when the card is declined.
   - For the pilot, the account is the company's, or the team's own if there is no company, as for
     the AWS account ([ADR-080], [TS §20][TS-20]).
10. **This ADR amends eight accepted ones:**
    - **[ADR-085]:** the provider, the condition "only if GovMap's terms fail" for Nominatim, the
      provider the accuracy test runs on, and the consequence that the data stays in Israel. What
      counts as a partial match changes too: ADR-085 counted a street-level answer as exact, and
      decision 2 counts a street with no house number as partial. The cache row gains the columns of
      decision 3. The rest stands, with Esri in GovMap's place: the check of the terms before the
      geocoding code is built. Suggestions while typing ([FR-139]) come from Photon on the VM:
      Esri's suggestions would put a key in the browser or send each keystroke abroad, so they need
      a new ADR.
    - **[ADR-139]:** GovMap becomes Esri in decisions 1 and 4, the key names change as decision 4
      here says, and the *Revisit when* items about [#153][ISSUE-153] give way to this ADR's. Its
      decisions 2, 3 and 6 stand.
    - **[ADR-042]:** the WireMock fake of GovMap becomes a fake of Esri.
    - **[ADR-130] and [ADR-131]:** the `govmap` packages become `geocoding`, with a subpackage per
      provider, in place of ADR-130 decision 3's "a second system behind the same port gets its
      own package beside the first" (decision 8).
    - **[ADR-077]:** the geocoder is a fifth accepted exception (decision 7).
    - **[ADR-074]:** Nominatim no longer runs "only if GovMap's terms fail": it is one of the GPL
      services, from the pilot.
    - **[ADR-078]:** Nominatim is no longer a possible extra on the VM: its memory, about 2 GiB
      idle and 3.1 GiB at peak, is part of the VM's sizing from the pilot.

## Consequences

- **Easy:**
  - The best Israeli address data of the providers evaluated: Esri lists Israel in Level 1, built
    from Israeli sources, and it won the hands-on test.
  - Storage is allowed, so the cache, the copies on customers and the retries keep their design
    ([ADR-085], [FR-13], [FR-64]).
  - A plain REST call from the server fits the outbox, the retries and the cache unchanged.
  - Providers swap behind the port: a new one touches one adapter.
- **Hard:**
  - A paid outside service and a key to guard. The key is a secret, held only by the server: in
    the git-ignored `.env` on a laptop, and in SSM Parameter Store in production.
  - "Powered by Esri" on every map that shows geocoded results ([NFR-289]).
  - Nominatim is one more service to run and to refresh on the VM, from the pilot.
  - The inventory of outside services gains the geocoder's row, held outside Israel, and it must
    stay true ([NFR-217]).
- **Cost:** $4 per 1,000 stored geocodes, and no free allowance for stored geocodes on Esri's
  [pricing page][ESRI-PRICING] (checked on 2026-12-04).
  - **The Alpha's real runs** cost about $4 and at most about $10. The demo and its ten
    rehearsals are 11 runs: about $4 if each looks up the demo's 60 or so new customers, and at
    most $10 at [ADR-139]'s bound of 200 lookups for a run on a clean laptop. Both include about
    300 lookups for [#175][ISSUE-175]. At the ARD's ₪3.17 to the dollar that is about ₪13 to
    ₪32, plus VAT if charged.
  - **The pilot** looks up tens of addresses a day, about $1 to $6 a month. The worst case is $4 a
    day, at [NFR-135]'s cap of 1,000.
  - This knowingly departs from two of [TS §1][TS-1]'s rules, for accuracy: rule 2 (self-host
    what touches personal data when self-hosting is cheap; Nominatim is self-hosted, but places 2
    of 6 at the house) and rule 6 (free and open source, or free for students).
  - [#175][ISSUE-175] runs in stored mode too. Non-stored calls for a test whose results are thrown
    away would save about $1 and add a second code path.
  - Nominatim is a GPL service run unmodified ([ADR-085]), so it costs no licence fee.
- **Risk:**
  - **Arabic is weak on both providers.** The test's Arabic address failed on both. The flags and
    the hand-placed locations are the safety net ([Q-83]).
  - **Vendor lock-in,** contained by the port and by the fallback.
  - **Nominatim's weight on the VM.** It needs about 2 GiB of RAM idle, 3.1 GiB at peak, and 3.8 GB
    of disk (the test of 27 November). The pilot VM's sizing and the hosting cap ([NFR-52],
    [ADR-078]) must include them.
  - **Nominatim's answers need checks.** The 27 November test found confident answers in the wrong
    city and street-only answers a few hundred metres off. How the fallback maps its answers onto
    the port is not decided here: it is settled, in a new ADR, when Nominatim is built.
  - **A leaked key's bill has no cap at Esri.** The short expiry, one key per person and the weekly
    check of usage bound it (decision 9). CI has no secret scan yet, though [TS §20][TS-20] plans
    Gitleaks for the Alpha.
  - **Esri's terms are not yet read** on two points: showing stored results over our own
    basemap, and keeping them after the subscription ends. [#342][ISSUE-342] reads
    them before the geocoding code is built ([NFR-148]).

## Alternatives considered

Ranked by what they would give us, from the comparison of 4 December 2026.

- **AWS Location Service with `IntendedUse=Storage`.** Rejected as the first choice, kept as the
  runner-up. AWS rates Israel's point-address coverage "Comprehensive", storage is allowed for
  about $4 per 1,000, and it shares our AWS account and bill. But nobody has tested it, it needs a
  key, its data provider for Israel isn't stated, and its Arabic and transliteration support isn't
  documented.
- **Self-hosted Nominatim alone.** Rejected: 2 of 6 addresses at the house in the hands-on test, and
  street-only answers up to about 1 km off. It stays as the fallback.
- **Geoapify.** Rejected: its data is OpenStreetMap's, so it has the same gaps as Nominatim. It
  would only save running Nominatim.
- **OpenCage.** Rejected: $50 a month for the same OpenStreetMap data; its free plan is for testing
  only.
- **geocode.earth and Geolith.** Rejected: both add nothing to Israeli addresses beyond
  OpenStreetMap, and geocode.earth's price wasn't found.
- **Ruled out for failing a hard requirement:**

  | Option | Why |
  |---|---|
  | GovMap | Client side only, storage undecided, a charge possible (Context). |
  | Mapbox | No address-level data for Israel in its coverage table. |
  | Google | Its results must be shown on a Google map, and caching is restricted ([ADR-085]). |
  | HERE, direct | Storage is capped at 30 days without a paid add-on ([ADR-085]). |
  | TomTom | No persistent storage of results. |
  | Azure Maps | Stored results must stay inside Azure, and we host on AWS ([ADR-078]). |
  | LocationIQ, free plan | Results may be cached for 48 hours only. |
  | Stadia Maps, free plan | Permanent storage needs a paid subscription. |

- **Drop [NFR-209] and [NFR-262] instead of adding a fifth exception.** Rejected: the geocoder is
  the only new service that needs company data outside Israel, and the four existing exceptions
  already have their conditions. The rule keeps every other outside service a deliberate decision,
  and [Q-42] already lists sending addresses to a third-party geocoder for legal advice.
- **Run the Alpha demo on the fake alone.** Rejected, as in [ADR-139]: it shows nothing of the real
  matching, which is the ARD's risk R3.
- **Build Nominatim and the composite adapter in the Alpha.** Rejected: it costs about 3 GiB of RAM
  in `just dev` and a first import of about 17 minutes, and Nominatim matched only 2 of 6 addresses.
- **A new `INTERPOLATED` match quality.** Rejected: a migration and a contract change for a value
  nothing reads. The cache keeps it instead (decision 3).
- **Interpolated answers as `PARTIAL`.** Rejected: it would flag every location this decision
  accepts, many of them in towns where Esri has no house points.
- **Non-stored calls for [#175][ISSUE-175].** Rejected: a second code path to save about $1.
- **`out/esri` and `out/nominatim` side by side, with [ADR-130] decision 7 relaxed for a
  composite.** Rejected: it weakens a tested rule for one case, where a subpackage per provider
  keeps the rule as it is.
- **Nominatim at once when Esri is unavailable.** Rejected: a two-minute outage would leave
  Nominatim's answers, 2 of 6 at the house in the test, cached for a year, and Esri never asked
  again about those addresses.
- **A score cut-off for "no match" from the start, such as 70.** Rejected: the number would be a
  guess, and dropping a location hides it from the dispatcher, where a partial flag shows it.
- **Send the address text as typed.** Rejected: an apartment or a door code typed into the address
  would leave Israel and split the cache by apartment, for no gain in the match.
- **Rely on the git-ignored `.env` and the finish skill's secret scan alone.** Rejected: a leak's
  bill would have no bound.

## Revisit when

- [#342][ISSUE-342] finds that Esri's agreement forbids showing stored results over
  our own basemap, or keeping them after the subscription ends. The runner-up, AWS Location with
  `IntendedUse=Storage`, then replaces Esri, in a new ADR.
- [#175][ISSUE-175]'s match rate is low. The same list runs through AWS Location, and the choice is
  made from both results.
- Esri's price changes enough to matter at the pilot's volume.
- GovMap publishes terms that allow server-side use and storage.
- Esri keeps or reuses addresses beyond serving the call, or [Q-42]'s advice refuses or conditions
  the transfer: real addresses then go to Nominatim alone, or the runner-up replaces Esri, in a new
  ADR.
- The geocoding provider changes. The fifth exception covers Esri only, so a new provider outside
  Israel reopens it, in a new ADR amending [ADR-077].
- Another outside service needs company data outside Israel. The residency choice is then
  reopened, in a new ADR amending [ADR-077].

[ADR-042]: ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md
[ADR-074]: ADR-074-dependency-licences-checked-against-an-allow-list.md
[ADR-077]: ADR-077-push-builds-and-app-stores-are-accepted-exceptions-to-hosting-in-israel.md
[ADR-078]: ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md
[ADR-080]: ADR-080-team-accounts-stand-in-when-there-is-no-company.md
[ADR-084]: ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md
[ADR-085]: ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md
[ADR-130]: ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-131]: ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md
[ADR-139]: ADR-139-govmap-geocoding-comes-into-the-alpha.md
[TS-1]: ../architecture/tech_stack.md#1-what-decides-close-calls
[TS-15]: ../architecture/tech_stack.md#15-infrastructure-and-operations
[TS-20]: ../architecture/tech_stack.md#20-adoption-order
[ESRI-AUTH]: https://developers.arcgis.com/documentation/security-and-authentication/reference/http-authorization-headers/
[ESRI-COVERAGE]: https://developers.arcgis.com/rest/geocode/geocode-coverage/
[ESRI-PRICING]: https://location.arcgis.com/pricing/
[ESRI-REST]: https://developers.arcgis.com/rest/geocode/
[ISSUE-153]: https://github.com/NaimElijah/DispatchFlow/issues/153
[ISSUE-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[ISSUE-175]: https://github.com/NaimElijah/DispatchFlow/issues/175
[ISSUE-259]: https://github.com/NaimElijah/DispatchFlow/issues/259
[ISSUE-342]: https://github.com/NaimElijah/DispatchFlow/issues/342
[BR-13]: ../requirements/requirements.md#orders-records-and-history
[FR-12]: ../requirements/requirements.md#geocoding
[FR-13]: ../requirements/requirements.md#geocoding
[FR-14]: ../requirements/requirements.md#geocoding
[FR-63]: ../requirements/requirements.md#geocoding
[FR-64]: ../requirements/requirements.md#geocoding
[FR-139]: ../requirements/requirements.md#geocoding
[FR-218]: ../requirements/requirements.md#geocoding
[FR-398]: ../requirements/requirements.md#customers-and-orders
[NFR-03]: ../requirements/requirements.md#nfr-03
[NFR-17]: ../requirements/requirements.md#nfr-17
[NFR-18]: ../requirements/requirements.md#nfr-18
[NFR-19]: ../requirements/requirements.md#nfr-19
[NFR-52]: ../requirements/requirements.md#nfr-52
[NFR-135]: ../requirements/requirements.md#nfr-135
[NFR-148]: ../requirements/requirements.md#nfr-148
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-217]: ../requirements/requirements.md#nfr-217
[NFR-262]: ../requirements/requirements.md#nfr-262
[NFR-288]: ../requirements/requirements.md#nfr-288
[NFR-289]: ../requirements/requirements.md#nfr-289
[Q-02]: ../requirements/requirements.md#open-questions
[Q-42]: ../requirements/requirements.md#open-questions
[Q-83]: ../requirements/requirements.md#open-questions
