# ADR-200: Esri's agreement is accepted with its conditions, and a lookup asks Esri for two candidates

- **Status:** Accepted
- **Date:** 2026-12-19

## Context

[ADR-173] made Esri's ArcGIS geocoding, in stored mode, the geocoder behind the `Geocoder` port.
It left Esri's terms unread on two points: showing stored results over our own basemap, and
keeping them after the subscription ends (its *Risk*). It gave [#342][ISSUE-342] the rest: open the
account, create the keys, record what Esri keeps of a request, and confirm the call. Its *Revisit
when* switches to the runner-up, AWS Location, if the agreement forbids either point or if Esri
keeps or reuses addresses beyond serving the call.

**What was read, on 19 December 2026,** and the pricing page, the account's own settings and the
multifactor help on 20 December.

| Document | Version |
|---|---|
| [ArcGIS Location Platform Agreement][LPA] (the LPA, Esri's E204 for this product) | Revised 21 November 2025 |
| [Product-Specific Terms of Use][E300] (E300) | 10 November 2026 |
| [Data Processing Addendum][DPA] (G666) | 12 March 2024 |
| [Privacy Statement Supplement][PRIVACY] | Revised 9 September 2025 |
| [Trust Center, regional hosting][HOSTING] | Last modified 7 October 2026 |
| Esri's developer and help pages, linked below | Undated |

**What they say.**

- **Our own map: allowed.** No clause ties stored geocodes to an Esri basemap. LPA 3.1.d.6.C:
  "Customer may store Resultant Output from the Geocode (stored) location service for internal
  business use", and may "use in a Customer Application" what it stored. One limit applies, in LPA
  3.1.a.4. Nothing may "combine any ArcGIS Location Platform or Resultant Output in a manner that
  would subject [it] to open-source or open-database use or license terms". OpenStreetMap's
  data is under such a licence.
- **Keeping after the end: allowed.** E300 footnote 66: "Customer may continue to store geocoded
  results generated through a paid subscription." On termination, LPA 7.3.b asks us to "clear any
  client-side data cache derived from the terminated or expired … subscription". That is the
  caching LPA 3.1.d.6.A allows by the service's caching headers. Stored geocodes are a separate
  permission, 3.1.d.6.C.
- **What Esri keeps of a request.**
  - LPA 5.1 gives Esri no rights in what we send "other than as needed to provide ArcGIS Location
    Platform and Resultant Output".
  - The DPA (iii, iv) says Esri processes personal data "only with Customer's written
    instructions". It will not "retain, use, or disclose Personal Data … for any purpose other
    than performing under the Agreement".
  - On retention, the DPA says only that it "depends on the duration of processing as determined
    by Customer". Esri publishes no retention period for request content or its logs.
  - The Privacy Statement Supplement says Esri "may use Customer Data to … improve features and
    functionality of the Products & Services". It also says "Esri will not use Customer Data … for
    any advertising or similar commercial purposes". LPA 11.5 sends personal data to the DPA's
    terms.
- **Where a request is processed.** The Trust Center says processing "may occur in either the EU or
  the US", depending on where the request comes from. It also says "Authentication for ArcGIS
  Online/Platform is processed in the US". The supplement allows storing Customer Data "in, the
  United States or any other country in which Esri or its affiliates or subcontractors maintain
  facilities". The account's own *Regional data hosting* setting reads United States. It covers
  stored items, such as hosted layers, and we store none there.
- **Request limits.** Esri publishes none for `findAddressCandidates`, and documents no HTTP 429.
  A request longer than 60 seconds ends in error 504 ([service output][ESRI-OUTPUT]). Nothing caps
  a day, so [NFR-135]'s 1,000 lookups fit.
- **Billing: Esri's own pages disagree.** Both price stored geocodes at $4 per 1,000.
  - The [geocoding service page][ESRI-REST] says: "Billing occurs for the number of geocoding
    results returned from a request." [ADR-173] asks for up to three candidates (`maxLocations=3`),
    so a lookup could cost three stored geocodes, not the one its *Cost* counted.
  - The [pricing page][ESRI-PRICING] says: "Billing is determined by number of requests to the
    findAddressCandidates operation with the forStorage=true parameter." A lookup would then cost
    one, whatever it returns.
- **The account.**
  - "Login credentials are for designated users only and may not be shared" (LPA 3.1.b.1).
  - The Customer "may authorize its consultants or contractors to use ArcGIS Location Platform and
    Resultant Output exclusively for Customer's benefit" (LPA 2.2).
  - Pay-as-you-go "is turned off by default for new accounts" ([billing help][ESRI-BILLING]). The
    page offers no spending cap and no alert, only turning pay-as-you-go off, and neither do the
    account's own billing pages.
  - Multifactor authentication is offered, and is off until the account's organization allows it.
    Esri then asks for "at least two administrators" ([security help][ESRI-SECURITY]).
  - A failed card suspends the account: "all privileges for location services will be disabled",
    and after 30 days the subscription is cancelled ([account help][ESRI-ACCOUNT]).
  - Keys "will expire at 00:00:00 GMT of the date you set" ([credentials help][ESRI-KEYS]).
- **Redistribution.** LPA 3.1.d.1 forbids us to "redistribute Resultant Output to third parties".
  LPA 3.1.d.6.C(iii) allows delivering stored geocodes to third parties "on a
  noncommercial/non-revenue generating basis, static results".
- **Serving several users.** LPA 3.1.d.2: "A single request for Resultant Output may not be used to
  serve multiple users." Stored geocodes come under 3.1.d.6.C, which lets the Customer keep them for
  internal business use and use them in a Customer Application.
- **Attribution.** "Powered by Esri" is text that "must be clearly displayed on the map,
  application, or in a window that is accessible from a menu or button" ([attribution
  page][ESRI-ATTRIBUTION]). Linking the word Esri to esri.com is recommended, not required.
  [ADR-173] decision 6 already requires it, as text served from our own host.
- **The call.** The [findAddressCandidates reference][ESRI-FAC] confirms every parameter of
  [ADR-173] decision 1:
  - `SingleLine` takes at most 200 characters;
  - `sourceCountry` takes the three-character code;
  - `maxLocations` allows up to 50;
  - a key may go in an `Authorization` header "instead of the `token` parameter";
  - answers are in WGS 84 (wkid 4326);
  - Esri's own example sends the call as a POST with a form body.

  `Addr_type` has 20 values ([service output][ESRI-OUTPUT]).
- **The recorded calls.** Eight calls on 20 December 2026, for public places only, were sent as
  [#165][ISSUE-165] will send them ([#342][ISSUE-342]). They showed:
  - the `Authorization: Bearer` header works with `forStorage=true`;
  - `location.x` is the longitude and `location.y` the latitude, in wkid 4326;
  - no match is an empty `candidates` list, not an error;
  - a bad key answers **HTTP 200** with `error.code` 498 in the body, so the status alone never
    shows a failure. [ADR-173] decision 2 already maps any body that holds an `error` object;
  - a number on a square came back as a street of the same name (`StreetName`), scored above 90;
  - an address without its town came back as places of that name in two towns (`Locality`);
  - one place can come back twice with equal scores: a street without a number did, kilometres
    apart, and so did a town. Each house-level answer came back once.

None of this meets ADR-173's *Revisit when*. The agreement allows both points it doubted, and it
limits what Esri may do with what we send. The cost per lookup is what changes.

## Decision

Decided on 2026-12-19:

1. **The LPA is accepted.** A team member is the Customer, on pay-as-you-go with their own card.
   Every Esri result is held on these conditions:
   - **Kept apart from open-licensed data.** Esri's points stay in our own tables
     (`orders.customer`, `orders.geocode_cache` and Planning's solve inputs). They are never written
     into data under an open licence: the map tiles, OSRM's road graph, an OpenStreetMap extract or
     OpenStreetMap itself (LPA 3.1.a.4). Drawing them as a layer over the tiles, and sending them to
     OSRM as query points, combines no data.
   - **Never committed.** No answer from Esri goes into the repository, which is public (LPA
     3.1.d.1). [#165][ISSUE-165]'s fixtures and the fake's stubs are written by hand, with invented
     values, in the shape [#342][ISSUE-342] recorded. The recordings, from public places only, are
     posted on [#165][ISSUE-165] as static results (LPA 3.1.d.6.C(iii)).
   - **Kept after the subscription ends.** Stored geocodes stay on customers and in the cache (E300
     footnote 66). The cache's name doesn't make it LPA 7.3.b's "client-side data cache": it holds
     stored geocodes.
   - **Shown with "Powered by Esri"** wherever geocoded locations appear, as [ADR-173] decision 6
     and [NFR-289] already say.
2. **Only the account's owner signs in, and each user of a key has one of their own** (LPA 3.1.b.1).
   - Teammates use their keys only for DispatchFlow's Alpha, as LPA 2.2 allows contractors working
     for the Customer.
   - Each key's expiry date is 2027-02-01. Esri expires a key at 00:00 GMT of its date, so the key
     lasts through January, as [ADR-173] decision 9 asks. Use ends with the Alpha.
3. **A lookup asks Esri for two candidates: `maxLocations=2`.** This amends [ADR-173] decision 1.
   - Two candidates hold a lookup to at most two stored geocodes, whichever of Esri's billing
     statements is right. [ADR-173] decision 2's ambiguity rule compares the top candidate with the
     next one, so two are enough.
   - **What is lost:** when the top two are one place, a third within about 5 points at a different
     place goes unseen. The recorded calls show Esri does return one place twice, for a street
     without a number and for a town. [ADR-173] decision 2 flags those answers as partial at any
     score, so the dispatcher still sees them. Only a house-level answer returned twice would show
     as exact instead of ambiguous, and none was.
   - [#175][ISSUE-175]'s list shows whether that happens, and its results reopen this.
4. **The cost is at most two stored geocodes per lookup.** This amends [ADR-173]'s *Cost*.
   - **Price:** at most $8 per 1,000 lookups.
   - **The Alpha's real runs:** about $8, and at most about $20. ADR-173 counted 11 runs of about
     60 new customers each, or at most 200, plus about 300 lookups for [#175][ISSUE-175]. That is
     about 960 lookups, and at most about 2,500, each now billed at most twice. At the ARD's ₪3.17
     to the dollar, that is about ₪25 to ₪63, plus VAT if charged.
   - **The pilot:** about $2 to $12 a month. The worst case is $8 a day, at [NFR-135]'s cap of
     1,000.
5. **What Esri keeps is recorded, and the real-address gate stays shut.**
   - The data inventory records:
     - Esri's contract terms: LPA 5.1, the DPA's processing on instructions and its retention left
       to the Customer;
     - that no retention period is published;
     - the US and EU processing, with authentication in the US;
     - the supplement's "improve features and functionality" line.
   - That meets the third condition of [ADR-173] decision 4 as far as Esri publishes.
   - Real addresses still wait for [Q-42]'s advice. That advice reads the supplement's line against
     the DPA, and LPA 3.1.d.2 and 7.3.b against this ADR's reading. Until then only synthetic and
     public addresses go to Esri.

The rest of [ADR-173] stands.

## Consequences

- **Easy:**
  - [#165][ISSUE-165] builds against confirmed parameters, error codes and answer shapes, not
    guesses.
  - Every lookup costs at most two stored geocodes.
  - The fallback to AWS Location is not needed: nothing in the terms forbids our use.
- **Hard:**
  - Test fixtures are written by hand, never copied from Esri.
  - Esri offers no spending cap and no alert, so the owner's weekly check of the usage page
    ([ADR-173] decision 9) is the only brake besides the keys' expiry.
  - The account must stay active: pay-as-you-go on with a valid card ([account
    help][ESRI-ACCOUNT]). A declined card stops geocoding at once, and the demo then runs in `fake`
    mode ([ADR-173] decision 4).
- **Cost:** as decision 4 says. The recorded calls of [#342][ISSUE-342] cost at most $0.04.
- **Risk:**
  - **Readings not confirmed by Esri in writing:** stored geocodes outside 3.1.d.2's single-user
    rule, and the cache outside 7.3.b. Both are recorded for [Q-42].
  - **No retention period is published** for what Esri keeps of a request.
  - **The storage rule names the `token` parameter.** The reference says storing is prohibited
    "unless they make the request by passing the `forStorage` parameter with a value of `true` and
    the `token` parameter with a valid token". It also offers the header "instead of the `token`
    parameter". The first day's usage, itemised as stored or not stored, shows which the header
    counts as.
  - **What Esri bills is unsettled.** The same usage settles it: the recorded calls made seven
    requests with a real key, and got nine results. Decision 4's cost is the higher reading.

## Alternatives considered

- **Keep `maxLocations=3`.** Rejected while Esri's billing is unsettled: up to three stored
  geocodes per lookup, for a third candidate that [ADR-173] decision 2's rule doesn't read.
- **`maxLocations=1`.** Rejected: it ends ambiguity detection, which [ADR-173] decision 2,
  [FR-63] and the flagged list ([#219][ISSUE-219]) rely on.
- **Commit the recorded answers as [#165][ISSUE-165]'s fixtures.** Rejected: the repository is
  public, LPA 3.1.d.1 forbids redistribution, and 3.1.d.6.C(iii)'s allowance is for noncommercial
  delivery only. DispatchFlow is built for a company.
- **Send the key as a `token` field in the form body.** It is kept as the fallback. It keeps the key
  out of every URL, as the header does, and it meets the storage rule's wording. The header stays
  first, because [ADR-173] decision 1 chose it and Esri documents both.
- **Ask Esri to confirm the readings before accepting.** Rejected for the Alpha: only synthetic and
  public addresses go to Esri until [Q-42] answers, so a wrong reading costs no personal data. Q-42
  carries the questions.
- **Switch to AWS Location, the runner-up.** Rejected: no term fails a hard requirement of
  [ADR-173].

## Revisit when

- Esri revises the LPA (21 November 2025), the E300 (10 November 2026) or the DPA (G666, 12 March
  2024). Re-read the clauses this ADR cites.
- The first day's usage shows the header-authenticated calls billed as not stored. The key then
  goes as a `token` field in the form body.
- The usage shows a lookup billed once whatever its candidates. `maxLocations` may then go back to
  3.
- [#175][ISSUE-175] finds ambiguous answers that a comparison of the top two misses.
- [Q-42]'s advice refuses or conditions sending addresses to Esri. [ADR-173]'s *Revisit when*
  applies.
- Esri publishes a request limit, a retention period, a spending cap or a usage alert.

[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[LPA]: https://www.esri.com/content/dam/esrisites/en-us/media/legal/platform/platform-legal.pdf
[E300]: https://www.esri.com/content/dam/esrisites/en-us/media/legal/product-specific-terms-of-use/e300.pdf
[DPA]: https://www.esri.com/content/dam/esrisites/en-us/media/legal/gdpr-data-processing-addendums/data-process-addend.pdf
[PRIVACY]: https://www.esri.com/en-us/privacy/privacy-statements/privacy-supplement
[HOSTING]: https://trust.arcgis.com/en/security/regional-hosting.htm
[ESRI-REST]: https://developers.arcgis.com/rest/geocode/
[ESRI-PRICING]: https://location.arcgis.com/pricing/
[ESRI-SECURITY]: https://doc.esri.com/en/arcgis-online/latest/administer/configure-security.html
[ESRI-FAC]: https://developers.arcgis.com/rest/geocode/find-address-candidates/
[ESRI-OUTPUT]: https://developers.arcgis.com/rest/geocode/service-output/
[ESRI-ATTRIBUTION]: https://developers.arcgis.com/documentation/esri-and-data-attribution/
[ESRI-BILLING]: https://location.arcgis.com/help/billing/
[ESRI-ACCOUNT]: https://location.arcgis.com/help/account-management/
[ESRI-KEYS]: https://location.arcgis.com/help/developer-credentials/
[ISSUE-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[ISSUE-175]: https://github.com/NaimElijah/DispatchFlow/issues/175
[ISSUE-219]: https://github.com/NaimElijah/DispatchFlow/issues/219
[ISSUE-342]: https://github.com/NaimElijah/DispatchFlow/issues/342
[FR-63]: ../requirements/requirements.md#geocoding
[NFR-135]: ../requirements/requirements.md#nfr-135
[NFR-289]: ../requirements/requirements.md#nfr-289
[Q-42]: ../requirements/requirements.md#open-questions
