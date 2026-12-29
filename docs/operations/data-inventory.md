# DispatchFlow — Data inventory

The personal data DispatchFlow keeps, and the company data it sends to outside services with what
it keeps of the answers. The requirements that call for it are [NFR-72][NFR-72] (the inventory of
the personal data DispatchFlow keeps) and [NFR-217][NFR-217] (each outside service that receives
company data, what it receives, and whether it is kept in Israel or an accepted exception). The
retention periods are in [ADR-075][ADR-075], and the plan for each outside service is in
[TS §13][TS-13].

The list of outside services is not complete: it names one so far, and [TS §13][TS-13] covers the
services it doesn't yet name.


## Personal data in the core's database

Every column of the core's database that holds a personal value, one table per module, as
[NFR-72][NFR-72] asks: what it holds, why it is kept, for how long, and who can read it in the apps.
Personal data kept elsewhere (proof files, logs, traces, error reports and backups) has its period
in [ADR-075][ADR-075]'s table, and joins this inventory as each store is built.
The attribute that maps each column carries `@PersonalColumn`, and `PersonalColumnsIT` fails when a
marked column is missing here, a row names a column that isn't marked, or a row's *Field* isn't the
path that maps its column ([NFR-261][NFR-261], [ADR-181][ADR-181]). The command that is to
answer a person's request ([NFR-49][NFR-49]), not built yet, finds a person's columns in these
tables. Retention is to clear them through each aggregate's own anonymize or erase method, which a new personal column needs too.

- **What counts as personal** ([ADR-181][ADR-181]):
  - a column whose value is a personal value, such as a name, a phone, an address, a note, a
    position, or the hash of a password, a token or a phone;
  - a column that the anonymization `CHECK`s or the erasure indexes of the migrations clear or
    reset, or that the aggregate's anonymization removes, such as the account that set an email, a
    proof's file, a location's kind or an address's flags;
  - a column that holds what such a column holds, such as the account that asked for an email
    change;
  - a free-text column a person writes, such as a reply;
  - the contact times [NFR-280][NFR-280] names.
- **What doesn't count:**
  - IDs of accounts and records, but for those just named. A record that names a person only by an
    account's or a driver's
    ID, such as a delivery's arrival or a roster entry, is personal by reference: a request finds it
    through that ID, and it identifies no one once the account is anonymized ([ADR-075][ADR-075]).
    [Q-42][Q-42] (legal advice on personal data) may widen this list;
  - states and other codes;
  - figures, the rating among them;
  - the company's own data, such as a depot's location, the company's phone and the vehicles'
    plates.
- *Field* is the entity and the path of attributes that maps the column, as the code names them.
- *Kept until* names the row of the requirements or the ADR that sets the period. The retention job
  that applies the periods isn't built yet: it comes with the nightly retention run
  ([ADR-121][ADR-121]). Until then, only an import preview's rows (FR-399) and a finished geocoding
  request are really deleted; every other value below is kept.
- *Who can read* follows the permission matrix in `requirements.md`; "no role" means the core uses
  the value but no screen shows it.
- **A request handles some rows its own way.** A person's request never exports a hash of a
  password, a token or a phone; it clears that person's password and token hashes, and it never
  clears `messaging.opt_out.phone_hash`, which keeps an opt-out whatever a request removes
  ([NFR-202][NFR-202]).
- *Blanked* means the row stays and its personal columns are cleared; *deleted* means the row goes.

### Access

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `access.user_account.email` | `UserAccount.email` | Email address, the sign-in name | FR-296, BR-45 | Anonymized 1 year after the account is deactivated (NFR-258) | Admins and Dispatchers; a Driver their own |
| `access.user_account.email_set_by` | `UserAccount.emailSetByAnother.emailSetBy` | The account whose link set this address | FR-387, ADR-116 | As the email | No role; it stops that account granting the Admin role |
| `access.user_account.email_set_at` | `UserAccount.emailSetByAnother.emailSetAt` | When that address took effect | FR-387, ADR-116 | As the email | No role |
| `access.user_account.password_hash` | `UserAccount.passwordHash` | Password hash | NFR-36 | As the email | No role; it is only compared |
| `access.credential_link.new_email` | `CredentialLink.newEmail` | Email address waiting for its confirmation | FR-388 | Dropped once its link no longer works and was sent more than 72 hours ago (ADR-104), or with the account (NFR-258) | No role; the link goes to it |
| `access.credential_link.token_hash` | `CredentialLink.tokenHash` | Hash of a link's token | NFR-211 | As the link's new email | No role; it is only compared |
| `access.credential_link.requested_by` | `CredentialLink.requestedBy` | The account that asked for an email change | FR-387, FR-388 | As the link's new email | No role; it becomes the account's `email_set_by` once the link is confirmed |
| `access.refresh_token.token_hash` | `RefreshToken.tokenHash` | Hash of a refresh token | NFR-88, NFR-91 | Dropped once it is not current and was issued more than 14 days and 30 seconds ago (ADR-104); the session, with its tokens, is deleted 30 days after it ends (NFR-258) | No role; it is only compared |
| `access.session_contact.contacted_at` | `Session.contactTimes` | When a Driver's session reached the server | NFR-280, BR-133 | 14 days (NFR-280) | No role; it decides whether a held report came in time |

### Fleet

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `fleet.driver.name` | `Driver.contact.name` | Driver's name | FR-06 | Anonymized 1 year after the driver retires (NFR-184), or with their account (NFR-258) | Admins and Dispatchers; a Driver their own |
| `fleet.driver.phone` | `Driver.contact.phone` | Driver's phone | FR-132, FR-200 | As the name | Admins and Dispatchers; a Driver their own |

### Live operations

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `liveops.delivery_outcome.proof_file` | `Delivery.outcomes.stated.proofFile` | The photo or signature of a delivery, by its file's ID | FR-30, FR-105 | Blanked 90 days after it reached the server: when the report arrived, or when a dispatcher recorded or corrected the outcome (NFR-184, ADR-107) | Admins and Dispatchers; a Driver on their own route |
| `liveops.delivery_outcome.proof_note` | `Delivery.outcomes.stated.proofNote` | Note typed with the proof | FR-30, FR-105 | As the proof | Admins and Dispatchers; a Driver on their own route |
| `liveops.delivery_outcome.failure_text` | `Delivery.outcomes.stated.failureText` | Free text of an "other" failure reason | BR-109, BR-11 | As the proof (ADR-107) | Admins and Dispatchers |
| `liveops.delivery_outcome.correction_reason` | `Delivery.outcomes.correctionReason` | Free-text reason for a correction | FR-333 | Blanked 90 days after the correction (ADR-107) | Admins and Dispatchers |
| `liveops.held_report.proof_file` | `StoredHeldReport.stated.proofFile` | A held report's photo or signature, by its file's ID | BR-132, FR-30 | Blanked 90 days after the report arrived (NFR-184) | Admins and Dispatchers |
| `liveops.held_report.proof_note` | `StoredHeldReport.stated.proofNote` | Note typed with that proof | BR-132, FR-30 | As the proof | Admins and Dispatchers |
| `liveops.held_report.failure_text` | `StoredHeldReport.stated.failureText` | Free text of a held report's "other" failure reason | BR-132, BR-109 | Blanked 90 days after the report arrived, with the proofs (ADR-107) | Admins and Dispatchers |
| `liveops.kept_position.latitude` | `StoredPosition.position.latitude` | Where a driver's vehicle was | FR-33, FR-74, BR-79 | 7 days (NFR-184) | Admins and Dispatchers |
| `liveops.kept_position.longitude` | `StoredPosition.position.longitude` | Where a driver's vehicle was | FR-33, FR-74, BR-79 | 7 days (NFR-184) | Admins and Dispatchers |

### Messaging

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `messaging.outgoing_message.phone` | `OutgoingMessage.phone` | Recipient's phone | FR-348 | Deleted 90 days after the stop's last message reached its final state (NFR-184, NFR-193, ADR-108) | No role; the core sends to it |
| `messaging.outgoing_message.text` | `OutgoingMessage.messageText` | Text of a message to a recipient | FR-355, FR-356 | As the phone | No role |
| `messaging.rating_request.phone` | `RatingRequest.phone` | Phone the rating question went to | FR-357, FR-371 | Blanked 90 days after the provider accepted the question; the rating stays (NFR-184, NFR-193) | No role; the core matches replies to it |
| `messaging.rating_request_comment.comment` | `RatingRequest.comments.comment` | A recipient's free-text reply | FR-360 | Deleted 90 days after the reply arrived (NFR-184, NFR-193) | Admins and Dispatchers |
| `messaging.inbound_reply.phone` | `StoredReply.phone` | Phone a reply came from | NFR-199 | Deleted 90 days after the reply arrived (NFR-184) | No role; it keeps a reply from counting twice |
| `messaging.inbound_reply.text` | `StoredReply.replyText` | A reply's text | NFR-199, FR-360 | As the phone | No role |
| `messaging.opt_out.phone_hash` | `StoredOptOut.phone` | Keyed hash of a phone that opted out | FR-363, FR-380 | Until the company leaves (NFR-202) | Admins and Dispatchers see whether a phone opted out |

### Orders

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `orders.customer.name` | `Customer.name` | Customer's name | FR-59 | Anonymized 1 year after the customer retires (NFR-184), or, if never retired, 1 year after their last order, or after they were created if they have none (NFR-257, ADR-102) | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.phone` | `Customer.phone` | Customer's phone | FR-59, FR-377 | As the name | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.address` | `Customer.address` | Customer's address | FR-08, FR-12 | As the name | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.normalized_address` | `Customer.normalizedAddress` | The address in the form matching compares | FR-310, FR-398 | As the name | No role; the core matches addresses with it |
| `orders.customer.note` | `Customer.note` | Standing note for drivers | FR-08 | As the name | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.location_latitude` | `Customer.locationPoint.latitude` | Where the customer's address is | FR-08, FR-12, BR-98 | As the name | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.location_longitude` | `Customer.locationPoint.longitude` | Where the customer's address is | FR-08, FR-12, BR-98 | As the name | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer.match_quality` | `Customer.matchQuality` | How well the geocoder matched the address | FR-12, FR-63 | As the name | Admins and Dispatchers |
| `orders.customer.location_kind` | `Customer.locationKind` | Whether the address's location is missing, geocoded or placed by hand | FR-12, FR-64 | As the name, reset to missing | Admins and Dispatchers |
| `orders.customer_address_flag.flag` | `Customer.addressFlags` | What is doubtful about the address, such as no match or outside the service area | FR-63 | As the name | Admins and Dispatchers |
| `orders.customer_order.reference` | `Order.externalReference` | The order's reference in the company's own system | FR-85, FR-211 | Blanked 90 days after the order's date (NFR-257) | Admins and Dispatchers |
| `orders.customer_order.recipient_name` | `Order.recipientName` | Recipient's name | FR-87 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer_order.recipient_phone` | `Order.recipientPhone` | Recipient's phone | FR-87, FR-348 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer_order.note` | `Order.note` | Delivery note | FR-135 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer_order.floor` | `Order.floor` | Floor | FR-86 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer_order.apartment` | `Order.apartment` | Apartment | FR-86 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.customer_order.entrance_code` | `Order.entranceCode` | Door or gate code | FR-86 | As the reference | Admins and Dispatchers; a Driver for the stops on their route |
| `orders.geocode_cache.address_norm` | `GeocodeCacheEntry.addressNorm` | An address as the geocoder was asked it: normalized, with its apartment, floor, entrance and code details cut | FR-13, NFR-288 | Deleted 1 year after its last use (NFR-259, ADR-075); that deletion is built later, so the Alpha keeps it | No role; the core reads it before asking the geocoder |
| `orders.geocode_cache.lat` | `GeocodeCacheEntry.lat` | The latitude the geocoder answered for that address | FR-12, FR-13 | As the address | No role; a customer copies it |
| `orders.geocode_cache.lon` | `GeocodeCacheEntry.lon` | The longitude the geocoder answered for that address | FR-12, FR-13 | As the address | No role; a customer copies it |
| `orders.geocode_request.address_norm` | `GeocodeRequestEntry.addressNorm` | A customer's normalized address, waiting in the geocoding outbox | FR-12, FR-64 | Deleted once the geocoding job answers it, drops it because the customer no longer awaits it, or gives up on it, which it does at the first try 24 hours or more after the request (FR-64). While the day's 1,000 lookups are used up nothing is tried, so a request can outlast its 24 hours until the next Israel day (NFR-135). A request whose stored address can't be read back is logged and stays until someone repairs or deletes it. Erasing a customer must delete its requests too, which #429 builds | No role; the geocoding job reads it |
| `orders.import_row.address` | `ImportBatch.rows.address` | An imported row's address | FR-399 | Deleted with its preview: at once when it is confirmed or discarded, and within the hour after it expires (FR-399) | Admins and Dispatchers |
| `orders.import_row.name` | `ImportBatch.rows.name` | An imported row's customer name | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.phone` | `ImportBatch.rows.phone` | An imported row's customer phone | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.reference` | `ImportBatch.rows.externalReference` | An imported row's reference | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.recipient_name` | `ImportBatch.rows.recipientName` | An imported row's recipient name | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.recipient_phone` | `ImportBatch.rows.recipientPhone` | An imported row's recipient phone | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.note` | `ImportBatch.rows.note` | An imported row's delivery note | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.floor` | `ImportBatch.rows.floor` | An imported row's floor | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.apartment` | `ImportBatch.rows.apartment` | An imported row's apartment | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.entrance_code` | `ImportBatch.rows.entranceCode` | An imported row's door or gate code | FR-399 | As the address | Admins and Dispatchers |
| `orders.import_row.cell_texts` | `ImportBatch.rows.cellTexts` | The text of each cell of a row that couldn't be read whole, as the file has it: names, phones, address, reference, note and access details among them | FR-420 | As the address | Admins and Dispatchers |

### Planning

| Column | Field | Kind of data | Why kept | Kept until | Who can read |
|---|---|---|---|---|---|
| `planning.plan_matrix.locations` | `StoredMatrix.locations` | The points of a plan's depots and customers, in the order of the travel matrix its latest successful solve was built with | BR-37, ADR-052 | Dropped 90 days after the plan's date, keeping the matrix's numbers and the list's hash (NFR-257, NFR-260, ADR-121 decision 8); that step is built with the nightly retention run, so the Alpha keeps it | No role; the core reuses the matrix with it |

Audit records and Reporting keep no personal data: an audit record names records by ID (NFR-94),
and a baseline holds none ([ADR-109][ADR-109]). Planning's other tables hold none yet. Its
solve jobs' inputs are to hold customers' coordinates, and a re-optimization's inputs vehicles'
positions, until 90 days after the plan's date and 7 days after receipt ([ADR-121][ADR-121]
decision 8); their columns join these tables when a migration adds them. A stored matrix's numbers
and its list's hash stay by the same decision, but they are not anonymous: with some of the plan's points known, such as its
depots, the numbers can give a customer's point back, and with all its other points known, so can the
hash ([ADR-231][ADR-231]). So erasing one customer
has to clear the list, the hash and the numbers of every matrix that held their point, those from before
an address change included.

## Outside services that receive company data

*Kept* is what DispatchFlow keeps of what it sent and of the service's answers, and for how long.

| Service | Used for | Receives | Held in | Kept |
|---|---|---|---|---|
| Esri ArcGIS Geocoding | Geocoding customer addresses ([FR-12]), and depot addresses from Semester B | The address text after normalization ([FR-398]), free text of at most 200 characters, with each apartment, floor or entrance marker and the word after it, and each code marker with its code, removed first ([NFR-288], ADR-205): a code marker, also after a Hebrew prefix letter such as `הקוד`, goes with every word up to its first digit within 3 words and the digit words after it, so a door code typed into the address stays here. The request also carries our API key, in a header, and the calling machine's IP address: in the Alpha, a team member's laptop. The customer's name, phone and other fields never go ([NFR-288]) | Outside Israel: Esri processes a request in the EU or the US, depending on where it comes from, and checks the key in the US. What it receives may be transferred to, stored and processed in the US or any country where Esri, its affiliates or its subcontractors have facilities ([ADR-200]). An accepted exception to [NFR-209] ([NFR-262], [NFR-288]; [ADR-173]) | The point and match quality: on the customer (`orders.customer`) until the customer is anonymized ([ADR-075]); in the geocode cache, `orders.geocode_cache`, keyed by that cut address text and the provider, with Esri's own answer type and score; and in a plan's stored matrix, `planning.plan_matrix`, whose points are to be emptied 90 days after the plan's date ([ADR-121] decision 8; not built yet). Planning's solve inputs are to hold it too. The address waits in `orders.geocode_request` ([#208][ISSUE-208]) until its lookup is done. The cache's deletion of an entry unused for a year ([ADR-075], *Geocode cache*) is built later, so in the Alpha cache entries are kept. The accuracy measurement ([#175][ISSUE-175]), run by hand, also leaves a private report under `data/results/geocoding/` on the laptop that ran it: the match quality, Esri's answer type and score, and the distances of each public place, with no point and no address. The team reads it in private, and nothing deletes it |

Notes on the Esri row:

- Esri is called only in `real` mode (`DISPATCHFLOW_GEOCODER_MODE=real`): by the Alpha demo and its
  rehearsals, the check of the demo day's addresses (`src/research/demo/README.md`), the accuracy
  measurement ([#175][ISSUE-175]) and the adapter's check by hand
  ([#165][ISSUE-165]). Only synthetic and public addresses go until Q-42 (what needs legal advice
  about personal data) covers the transfer ([ADR-139][ADR-139], [ADR-173][ADR-173]).
  [#342][ISSUE-342] checked Esri's terms (NFR-148) and made the record below. Both leave points
  open, which Q-42 lists and must settle first ([ADR-200]). In the default `fake` mode, an address
  never leaves the machine.
- The adapter ([#165][ISSUE-165]) sends Esri the cut address text as `SingleLine` in a POST form,
  with `sourceCountry=ISR`, `maxLocations=2`, `forStorage=true` and the key in an `Authorization:
  Bearer` header, so no URL holds the address or the key. A text longer than Esri's 200 characters
  is never sent. Its log lines hold only a status, Esri's error code, a reason, or the length
  of a text too long to send. The cache's yearly
  deletion is built later ([ADR-139]).
- What Esri keeps of a request, as read on 2026-12-19 ([#342][ISSUE-342], [ADR-200]):
  - **Rights:** Esri gains no rights in what we send beyond serving it (its agreement, 5.1).
  - **Purpose:** it processes personal data on our instructions, and for no other purpose "except as
    otherwise permitted by this Addendum or the Privacy Laws" (its Data Processing Addendum, II.A).
  - **Reuse:** possible. Its privacy supplement, which the addendum adopts, says it "may use Customer
    Data to … improve features and functionality". It rules out advertising.
  - **Retention:** Esri publishes no period for the address text, the key or the calling machine's IP
    address. The addendum returns or deletes the data once its purpose is fulfilled, unless the law
    makes Esri keep it.
  - **Subprocessors** the addendum names: Microsoft, Amazon Web Services, Salesforce and Akamai.
  - **Open for Q-42:** the reuse, the missing period, and whether the addendum covers people in
    Israel.
- Nominatim, the fallback from the pilot, runs on our VM in Israel ([TS §13][TS-13]), so it adds no
  row here.

[ADR-075]: ../ADRs/ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md
[ADR-109]: ../ADRs/ADR-109-reporting-computes-exact-on-time-shares-from-current-facts-and-keeps-no-personal-data.md
[ADR-121]: ../ADRs/ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-139]: ../ADRs/ADR-139-govmap-geocoding-comes-into-the-alpha.md
[ADR-173]: ../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-181]: ../ADRs/ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[ADR-200]: ../ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
[ADR-231]: ../ADRs/ADR-231-a-plans-matrix-is-deflated-and-found-by-a-sha-256-of-its-locations.md
[TS-13]: ../architecture/tech_stack.md#13-outside-services-and-where-data-goes
[ISSUE-165]: https://github.com/NaimElijah/DispatchFlow/issues/165
[ISSUE-175]: https://github.com/NaimElijah/DispatchFlow/issues/175
[ISSUE-208]: https://github.com/NaimElijah/DispatchFlow/issues/208
[ISSUE-342]: https://github.com/NaimElijah/DispatchFlow/issues/342
[FR-12]: ../requirements/requirements.md#geocoding
[FR-398]: ../requirements/requirements.md#customers-and-orders
[NFR-49]: ../requirements/requirements.md#nfr-49
[NFR-72]: ../requirements/requirements.md#nfr-72
[NFR-209]: ../requirements/requirements.md#nfr-209
[NFR-217]: ../requirements/requirements.md#nfr-217
[NFR-261]: ../requirements/requirements.md#nfr-261
[NFR-202]: ../requirements/requirements.md#nfr-202
[NFR-262]: ../requirements/requirements.md#nfr-262
[NFR-280]: ../requirements/requirements.md#nfr-280
[Q-42]: ../requirements/requirements.md#open-questions
[NFR-288]: ../requirements/requirements.md#nfr-288
