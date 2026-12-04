# DispatchFlow — Data inventory

What company data DispatchFlow sends to outside services, and what it keeps of the answers. The
requirements that call for it are [NFR-72][NFR-72] (the inventory of the personal data DispatchFlow
keeps) and [NFR-217][NFR-217] (each outside service that receives company data, what it receives,
and whether it is kept in Israel or an accepted exception). The retention periods are in
[ADR-075][ADR-075], and the plan for each outside service is in [TS §13][TS-13].

This file is not complete. It names one outside service so far. [#251][ISSUE-251] completes it with
the lists of personal data that [NFR-72] asks for. Until then, [TS §13][TS-13] covers the services
this file doesn't yet name.

## Outside services that receive company data

*Kept* is what DispatchFlow keeps of what it sent and of the service's answers, and for how long.

| Service | Used for | Receives | Held in | Kept |
|---|---|---|---|---|
| Esri ArcGIS Geocoding | Geocoding customer addresses ([FR-12]), and depot addresses from Semester B | The address text after normalization ([FR-398]), free text of at most 200 characters, with each apartment, floor, entrance or code marker and the word after it removed first ([NFR-288]), so a door code typed into the address stays here. The request also carries our API key, in a header, and the calling machine's IP address: in the Alpha, a team member's laptop. The customer's name, phone and other fields never go ([NFR-288]) | Outside Israel (the country is recorded once [#342][ISSUE-342] confirms it), an accepted exception to [NFR-209] ([NFR-262], [NFR-288]; [ADR-173]) | The point and match quality: on the customer (`orders.customer`) until the customer is anonymized ([ADR-075]); in the geocode cache, `orders.geocode_cache`, keyed by that cut address text, with Esri's own answer type and score, which [#165][ISSUE-165] creates; and in Planning's solve inputs until 90 days after the plan's date ([ADR-121] decision 8). The address waits in `orders.geocode_request` ([#208][ISSUE-208]) until its lookup is done. The cache's deletion of an entry unused for a year ([ADR-075], *Geocode cache*) is built later, so in the Alpha cache entries are kept |

Notes on the Esri row:

- Esri is called only in `real` mode (`DISPATCHFLOW_GEOCODER_MODE=real`): by the Alpha demo and its
  rehearsals, the accuracy measurement ([#175][ISSUE-175]) and the adapter's check by hand
  ([#165][ISSUE-165]). Only synthetic and public addresses go until three things are done: Q-42
  (what needs legal advice about personal data) covers the transfer, NFR-148's check of Esri's
  terms is done, and this inventory records what Esri keeps of a request, for how long, where it
  processes it and whether it reuses it ([ADR-139][ADR-139], [ADR-173][ADR-173]). In the default
  `fake` mode, an address never leaves the machine.
- No company data goes to Esri before [#165][ISSUE-165] merges, and the cache's yearly deletion is
  built later ([ADR-139]).
- What Esri keeps of our requests, where it processes them, and its terms, price and request
  limits, are read in [#342][ISSUE-342].
- Nominatim, the fallback from the pilot, runs on our VM in Israel ([TS §13][TS-13]), so it adds no
  row here.

[ADR-075]: ../ADRs/ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md
[ADR-121]: ../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-139]: ../ADRs/ADR-139-govmap-geocoding-comes-into-the-alpha.md
[ADR-173]: ../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[TS-13]: ../architecture/tech_stack.md#13-outside-services-and-where-data-goes
[ISSUE-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[ISSUE-175]: https://github.com/NaimElijah/DispatchFlow/issues/175
[ISSUE-208]: https://github.com/NaimElijah/DispatchFlow/issues/208
[ISSUE-251]: https://github.com/NaimElijah/DispatchFlow/issues/251
[ISSUE-342]: https://github.com/NaimElijah/DispatchFlow/issues/342
[FR-12]: ../requirements/requirements.md#geocoding
[FR-398]: ../requirements/requirements.md#customers-and-orders
[NFR-72]: ../requirements/requirements.md#nfr-72
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-217]: ../requirements/requirements.md#nfr-217
[NFR-262]: ../requirements/requirements.md#nfr-262
[NFR-288]: ../requirements/requirements.md#nfr-288
