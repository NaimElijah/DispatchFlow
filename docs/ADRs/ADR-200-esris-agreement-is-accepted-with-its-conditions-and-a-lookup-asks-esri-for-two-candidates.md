# ADR-200: Esri's agreement is accepted with its conditions, and a lookup asks Esri for two candidates

- **Status:** Accepted; amended by ADR-219
- **Date:** 2026-12-20

## Context

[ADR-173] made Esri's ArcGIS geocoding, in stored mode, the geocoder behind the `Geocoder` port.
It left Esri's terms unread on two points: showing stored results over our own basemap, and
keeping them after the subscription ends (its *Risk*). It gave [#342][ISSUE-342] the rest: open the
account, create the keys, record what Esri keeps of a request, and confirm the call.

**What was read, on 19 and 20 December 2026.**

| Document | Version |
|---|---|
| [ArcGIS Location Platform Agreement][LPA] (the LPA) | Revised 21 November 2025 |
| [Master Agreement][MLA] (the MLA), which Esri's billing help links for adding a card | Revised 14 August 2026 |
| [Product-Specific Terms of Use][E300] (E300) | 10 November 2026 |
| [Data Processing Addendum][DPA] (the DPA, G666) | 12 March 2024 |
| [Privacy Statement Supplement][PRIVACY] (the supplement) | Revised 9 September 2025 |
| [Trust Center, regional hosting][HOSTING] | Last modified 7 October 2026 |
| Esri's developer, pricing and help pages, linked below, and the account's own settings | Undated |
| The data licensors' extra terms that LPA 3.2 points to | Not read: the page answers 404 |

**What they say.** The LPA and the MLA agree on stored geocodes. Where one is stricter, this ADR
follows it.

- **Our own map: allowed.** No clause ties stored geocodes to an Esri basemap. LPA 3.1.d.6.C:
  "Customer may store Resultant Output from the Geocode (stored) location service for internal
  business use", and may "use in a Customer Application" what it stored. One limit applies, in LPA
  3.1.a.4. Nothing may "combine any ArcGIS Location Platform or Resultant Output in a manner that
  would subject [it] to open-source or open-database use or license terms". OpenStreetMap's
  data is under such a licence.
- **Routing on the points: allowed, as read here.** LPA 3.1.d.3 says: "Customer and Application
  Users may only use Resultant Output for visualization purposes and only within Customer
  Applications." Planning routes is not visualization. The clause on stored geocodes is the more
  specific one, and it allows "internal business use". MLA 3.2.c.2 says the same more plainly:
  "Customer may make any internal use of geocoded results that are obtained and stored in compliance
  with this Agreement."
- **Keeping after the end: allowed.** E300 footnote 66: "Customer may continue to store geocoded
  results generated through a paid subscription." On termination, LPA 7.3.b asks us to "clear any
  client-side data cache derived from the terminated or expired … subscription". That is the
  caching LPA 3.1.d.6.A allows by the service's caching headers. Stored geocodes are a separate
  permission, 3.1.d.6.C.
- **Redistribution: forbidden.** LPA 3.1.d.1 forbids us to "redistribute Resultant Output to third
  parties". LPA 3.1.d.6.C(iii) allows delivering stored geocodes to third parties only "on a
  noncommercial/non-revenue generating basis, static results".
- **Benchmarks: not to be published.** LPA 3.1.b.6: "Customer may not publish or in any other way
  publicly communicate the results of benchmark tests run on versions of ArcGIS Location Platform
  without the prior written permission of Esri and its licensors." MLA B.8.1.f goes further, and
  bars any use that "Benchmarks the availability, performance, or functionality of Cloud Services".
- **Serving several users.** LPA 3.1.d.2: "A single request for Resultant Output may not be used to
  serve multiple users." Stored geocodes come under 3.1.d.6.C, which lets the Customer keep them for
  internal business use and use them in a Customer Application.
- **What Esri keeps of a request.**
  - LPA 5.1 gives Esri no rights in what we send "other than as needed to provide ArcGIS Location
    Platform and Resultant Output".
  - The DPA (II.A.iii, iv) says Esri processes personal data "only with Customer's written
    instructions". It won't "retain, use, or disclose Personal Data … for any purpose other than
    performing under the Agreement, except as otherwise permitted by this Addendum or the Privacy
    Laws".
  - The supplement says customer data is used "only to provide customer the Products & Services
    including purposes compatible with providing those services", such as to "improve features and
    functionality". The DPA's Annex II commits Esri to treat personal data by that supplement.
  - The DPA returns or deletes the data once its purpose is fulfilled, "unless Esri has a legal
    obligation to maintain" it. No page gives a retention period for request content or logs.
  - The DPA covers people in the EU, Switzerland, the UK, California "or other locations covered by
    Privacy Laws". No page says whether that reaches people in Israel, or whether an unsigned copy
    binds. It makes the Customer certify consent or another legal basis, and it approves Microsoft,
    Amazon Web Services, Salesforce and Akamai as subprocessors.
- **Where.** The Trust Center says processing "may occur in either the EU or the US", depending on
  where the request comes from, and that the key is checked in the US. The supplement allows
  customer data to be "transferred to, and stored and processed in, the United States or any other
  country in which Esri or its affiliates or subcontractors maintain facilities". The account's own
  region setting reads United States.
- **Request limits.** Esri publishes none for `findAddressCandidates`, and documents no HTTP 429.
  Nothing caps a day, so [NFR-135]'s 1,000 lookups fit. `SingleLine` takes at most 200 characters,
  and a longer one answers error 400 ([service output][ESRI-OUTPUT]).
- **Billing: per result, on two of Esri's three pages.** Stored geocodes cost $4 per 1,000.
  - The [billing help][ESRI-BILLING]: "Geocoding is charged based on the number of results returned
    (not the number of requests.)" The [geocoding service page][ESRI-REST] says the same.
  - The [pricing page][ESRI-PRICING]: "Billing is determined by number of requests to the
    findAddressCandidates operation with the forStorage=true parameter."
  - [ADR-173] asks for up to three candidates (`maxLocations=3`), so a lookup could cost three
    stored geocodes, not the one its *Cost* counted.
- **The account.**
  - "Login credentials are for designated users only and may not be shared with other individuals"
    (LPA 3.1.b.1). The Customer "may authorize its consultants or contractors" to use the service
    for its benefit, until their work is complete (LPA 2.2).
  - Pay-as-you-go can be turned off "at any time", which stops stored geocoding
    ([billing help][ESRI-BILLING]). Neither that page nor the account's own billing pages offer a
    spending cap or an alert.
  - A failed card suspends the account: "all privileges for location services will be disabled",
    and after 30 days the subscription is cancelled ([account help][ESRI-ACCOUNT]).
  - Multifactor sign-in is offered, and off by default. An organization that turns it on "must
    designate at least two administrators" ([security help][ESRI-SECURITY]), and this account has
    one person.
  - Keys "will expire at 00:00:00 GMT of the date you set" ([credentials help][ESRI-KEYS]).
  - We must "promptly notify Esri" of any unauthorized use (LPA 11.3).
- **Attribution.** "Powered by Esri" is text that "must be clearly displayed on the map,
  application, or in a window that is accessible from a menu or button" ([attribution
  page][ESRI-ATTRIBUTION]). [ADR-173] decision 6 already requires it, served from our own host.
- **The call.** The [findAddressCandidates reference][ESRI-FAC] confirms every parameter of
  [ADR-173] decision 1, and that a key may go in an `Authorization` header "instead of the `token`
  parameter". `Addr_type` has 20 values ([service output][ESRI-OUTPUT]).

**What eight recorded calls showed.** They were sent as [#165][ISSUE-165] will send them, for public
places only, at 23:35 UTC on 19 December. Esri's usage page counts them under that day.

- The POST with a form body and the `Authorization: Bearer` header work with `forStorage=true`.
- `location.x` is the longitude and `location.y` the latitude, in WGS 84 (wkid 4326).
- No match is an empty `candidates` list, not an error.
- A bad key answers **HTTP 200** with `error.code` 498 in the body, so a 200 doesn't prove success.
- A number on a square came back as a street of the same name (`StreetName`), scored above 90.
- An address without its town came back as places of that name in two towns (`Locality`).
- One place can come back twice with equal scores: a street without a number, its two points 2.8 km
  apart, and a town, its two points 0.5 km apart. Each house-level answer came back once.
- **Not recorded:** an interpolated answer (`StreetAddress`, `StreetAddressExt`), a house-level
  answer scored under 90, two house-level candidates, and any HTTP 4xx, 5xx or timeout. Esri
  documents error 403 for a key without the stored-geocoding privilege.

**Against [ADR-173]'s *Revisit when*.** The agreement forbids neither point it doubted, so Esri
stays. Whether Esri "keeps or reuses addresses beyond serving the call" is undecided: the supplement
allows some reuse, and no retention period is published. Decision 5 keeps real addresses back until
that is answered.

## Decision

Decided on 2026-12-20:

1. **The agreement is accepted.** A team member is the Customer, on pay-as-you-go with their own
   card. Every Esri result is held on these conditions:
   - **Kept apart from open-licensed data.** Esri's points are never written into data under an open
     licence: the map tiles, OSRM's road graph, an OpenStreetMap extract or OpenStreetMap itself.
     They stay in our own tables: the customer, the geocode cache, Planning's solve inputs and, from
     Semester B, the depot. Drawing them over the tiles and sending them to OSRM as query points
     combine no data. A plan's matrix stores OSRM's times beside the points they were asked for,
     which is read here as our own output, not a merged database.
   - **Never published.** No answer from Esri goes into the repository or an issue: both are
     public. [#165][ISSUE-165]'s fixtures and the fake's stubs are written by hand, with invented
     values, in the shape [#342][ISSUE-342] recorded. The recordings stay with the team.
   - **No accuracy figures published.** [#175][ISSUE-175]'s report stays with the team: not in the
     repository, an issue or a public talk. That covers totals as well as rows. Only Esri's written
     permission changes it.
   - **Kept after the subscription ends**, within [ADR-075]'s periods. The cache holds stored
     geocodes, so it is not LPA 7.3.b's "client-side data cache".
   - **Shown with "Powered by Esri"** wherever geocoded locations appear, as [ADR-173] decision 6
     and [NFR-289] already say.
2. **One person signs in, and each user of a key has one of their own.**
   - Each key has the one privilege `premium:user:geocode:stored`. It expires on 2027-02-01 at 00:00
     GMT, so it lasts through January, as [ADR-173] decision 9 asks.
   - Teammates use their keys only for DispatchFlow, as LPA 2.2 allows, and stop when the Alpha
     ends.
   - Real calls are kept to what a ticket needs: they are charged to a person's card.
   - **The account has no second sign-in factor.** This is an exception to [ADR-173] decision 9,
     because Esri wants a second administrator for it. In its place the account has a long password
     used nowhere else, and its owner checks the usage page every week.
   - **If a key leaks,** the owner revokes it, turns pay-as-you-go off until the usage is
     understood, and tells Esri.
3. **A lookup asks Esri for two candidates, and `AMBIGUOUS` comes first.** This amends [ADR-173]
   decisions 1 and 2.
   - `maxLocations=2` holds a lookup to at most two stored geocodes.
   - Two of decision 2's rows could match one answer: a street or a town "at any score" is
     `PARTIAL`, and two close candidates at different places are `AMBIGUOUS`. `AMBIGUOUS` wins. When
     the two candidates are within about 5 points of each other and at different places, the match
     is `AMBIGUOUS`, whatever their types and scores. Only then are the other rows read.
   - A long street without a number may therefore read as several candidates. The dispatcher sees
     the address either way ([FR-63]).
   - [#165][ISSUE-165] sets the distance that makes two places different. It is meant for
     house-level candidates, so the 2.8 km and 0.5 km above don't set it.
   - **What is lost:** when both candidates are at one place, a third at a different place goes
     unseen. A house-level answer returned twice could then show as exact. [#175][ISSUE-175] records
     the distance between its two candidates, so it shows whether that happens.
4. **The cost is at most two stored geocodes per lookup.** This amends [ADR-173]'s *Cost*.
   - **Price:** at most $8 per 1,000 lookups.
   - **The Alpha's real runs:** about $8, and at most about $20. ADR-173 counted 11 runs of about
     60 new customers each, or at most 200, plus about 300 lookups for [#175][ISSUE-175]. That is
     about 960 lookups, and at most about 2,500. At the ARD's ₪3.17 to the dollar, that is about
     ₪25 to ₪63, plus VAT if charged.
   - **The pilot:** about $2 to $12 a month. The worst case is $8 a day, at [NFR-135]'s cap of
     1,000.
5. **The real-address gate stays shut until [Q-42]'s advice.** [NFR-148]'s check of the terms is
   done, and the data inventory records what Esri says it keeps. Both leave points open, and Q-42
   now lists them: the reuse the supplement allows, the missing retention period, whether the DPA
   covers people in Israel, and this ADR's readings of LPA 3.1.d.1, 3.1.d.2, 3.1.d.3 and 7.3.b.
   Until then only synthetic and public addresses go to Esri, and the Alpha's account never carries
   a real one.

The rest of [ADR-173] stands.

## Consequences

- **Easy:**
  - [#165][ISSUE-165] builds against a confirmed call and recorded answers. What wasn't recorded is
    listed above.
  - Every lookup costs at most two stored geocodes.
  - The terms, as read here, allow the Alpha's use, so the switch to AWS Location isn't needed.
- **Hard:**
  - Fixtures and stubs are written by hand, never copied from Esri.
  - Success criterion 4's figures can't be shown in public.
  - Normalization can lengthen an address past Esri's 200 characters (ת״א becomes תל אביב). Sent
    as it is, it would be refused, and [ADR-173] decision 2 would retry it for 24 hours.
    [#165][ISSUE-165] settles what the adapter does instead.
  - The account must stay active, with a valid card. A declined card stops geocoding at once, and
    the demo then runs in `fake` mode ([ADR-173] decision 4).
- **Cost:** as decision 4 says. The recorded calls cost at most $0.04.
- **Risk:**
  - **The readings above aren't confirmed by Esri.** The widest is 3.1.d.3's "visualization
    purposes". If it bound stored geocodes, route planning would fall outside the agreement, and
    Esri may suspend an account for a breach that isn't cured (LPA 4.3).
  - **Running [#175][ISSUE-175] may itself count as a benchmark** under MLA B.8.1.f, though its
    results stay with the team.
  - **A stolen password opens an account that spends from a card without a cap.** Only the password
    and the weekly check stand in the way.
  - **One person is the Customer,** and answers to Esri for the team's use (LPA 10.1).
  - **The storage rule names the `token` parameter.** The reference allows storing only with
    `forStorage=true` "and the `token` parameter with a valid token", and elsewhere offers the
    header instead. The usage page itemises stored and not-stored calls, so the recorded calls show
    which the header counts as.

## Alternatives considered

- **Keep `maxLocations=3`.** Rejected: it would show a third place only when the first two are the
  same one, and it raises the most a lookup can cost to three stored geocodes.
- **`maxLocations=1`.** Rejected: it ends ambiguity detection, which [ADR-173] decision 2,
  [FR-63] and the flagged list ([#219][ISSUE-219]) rely on.
- **Let `PARTIAL` win for a street or a town.** Rejected: an address that fits two towns would read
  as "placed only roughly", and the dispatcher wouldn't learn that it fits both.
- **Commit the recorded answers as fixtures, or post them on an issue.** Rejected: both are public,
  and LPA 3.1.d.1 forbids redistribution.
- **Ask Esri to allow [#175][ISSUE-175]'s results and confirm the readings.** Rejected for the
  Alpha: nothing is published, and no real address goes to Esri. Q-42 carries the readings.
- **Add a second administrator, to turn multifactor sign-in on.** Rejected for the Alpha: it gives a
  second person control of an account that spends from one person's card.
- **Send the key as a `token` field in the form body.** Kept as the fallback: it keeps the key out
  of every URL, as the header does, and meets the storage rule's wording.
- **Switch to AWS Location, the runner-up.** Rejected: no term, as read here, fails a hard
  requirement of [ADR-173].

## Revisit when

- Esri revises the LPA, the MLA, the E300 or the DPA. Re-read the clauses this ADR cites.
- The usage page shows the recorded calls as not stored. The key then goes as a `token` field in the
  form body.
- The usage page shows seven stored geocodes for the recorded calls, not nine. Esri then bills each
  request, and `maxLocations` may go back to 3.
- [#175][ISSUE-175] finds a house-level answer whose two candidates are at one place.
- [Q-42]'s advice refuses or conditions sending addresses to Esri, or disagrees with a reading here.
- The pilot's account is opened. Its Customer accepts the agreement for itself, and the Alpha's
  stored results don't move to it without Esri's consent (LPA 12.9).
- Nominatim's answers are designed ([tech stack §22][TS-22]). They are OpenStreetMap's data, so that
  ADR also settles how the two providers' points are kept apart.
- Navigate ([FR-28], [FR-325]) or an export of the company's data is built. Each hands stored points
  to someone outside, which LPA 3.1.d.1 limits.
- Esri offers multifactor sign-in to an account with one person, or publishes a request limit, a
  retention period, a spending cap or an alert.

[ADR-075]: ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md
[ADR-173]: ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[TS-22]: ../architecture/tech_stack.md#22-open-decisions
[LPA]: https://www.esri.com/content/dam/esrisites/en-us/media/legal/platform/platform-legal.pdf
[MLA]: https://www.esri.com/en-us/legal/terms/full-master-agreement/mla-e204-e300-english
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
[FR-28]: ../requirements/requirements.md#publishing-and-the-phone-app
[FR-63]: ../requirements/requirements.md#geocoding
[FR-325]: ../requirements/requirements.md#publishing-and-the-phone-app
[NFR-135]: ../requirements/requirements.md#nfr-135
[NFR-148]: ../requirements/requirements.md#nfr-148
[NFR-289]: ../requirements/requirements.md#nfr-289
[Q-42]: ../requirements/requirements.md#open-questions
