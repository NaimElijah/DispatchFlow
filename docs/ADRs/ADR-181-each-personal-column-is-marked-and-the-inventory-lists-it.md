# ADR-181: Each personal column is marked, and the data inventory lists it

- **Status:** Accepted; extended by ADR-183
- **Date:** 2026-12-09

## Context

[ADR-075] decided that a test compares the data inventory ([NFR-72]) with a `@PersonalData`
annotation on each personal column, so a new personal column can't pass unnoticed. [ADR-126] moved
the annotation onto the entity attribute that maps the column. [NFR-261] requires every column the
schema marks as personal to be in the inventory. More than CI hangs on the list: the command that
exports, corrects or anonymizes a person's rows on request ([NFR-49], [NFR-185]) finds a person's
columns through it, so a column missing from it is never handled on request. Retention's
anonymization ([NFR-260]) doesn't read it: each aggregate's own anonymize or erase method clears
its personal columns.

None of it was built (#251):
- No annotation existed, and its planned name was taken: `com.dispatchflow.shared.PersonalData` is
  the interface every personal value type implements ([ADR-106]).
- `docs/operations/data-inventory.md` named only the outside services.
- No test compared anything, and a column no entity maps, which [ADR-128] decision 2 allows, was out
  of any marker's sight.

[ADR-164] and [ADR-165] also gave #251 the check of `LogScrubber`'s list of names against the
inventory ([NFR-156]). [ADR-165]'s *Revisit when* asked what to do if #251 found personal fields
that only a generic name holds. It found eight entity fields so named:
- `Order.reference` and `StoredPreviewRow.reference`, an outside system's reference;
- `OutgoingMessage.text`, a message to a recipient;
- `StoredReply.text`, a recipient's reply;
- `EmailSetByAnother.by` and `.at`, the account whose link set an email, and when;
- `StoredPosition.at`, a driver's position;
- `Customer.flags`, what is doubtful about a customer's address.

## Decision

Decided on 2026-12-09.

1. **The annotation is `@PersonalColumn`, in `com.dispatchflow.shared`.** A domain class may import
   only the kernel, so the mark lives there. It goes on the field that maps the columns, in a domain
   class or an adapter's stored class alike.
   - A mark on an embedded value covers each of its columns.
   - A mark on a collection covers its elements' columns, not the columns that tie an element to its
     owner or keep its place.
   - This amends [ADR-075]'s name for it, and [ADR-126]'s bullet that restates that name. It extends
     [ADR-097]: the kernel's building blocks gain `@PersonalColumn`.
2. **A column is personal when:**
   - its value is a personal value: its attribute's type implements `PersonalData`, or it is one
     part of such a value stored over several columns, as a `GeoPoint`'s latitude is. A row type
     that implements `PersonalData` only because some of its fields are personal values, as an
     import's preview row does, doesn't make its other columns personal;
   - or an anonymization `CHECK` or an erasure index of the migrations clears or resets it, or the
     aggregate's anonymization removes it: `email_set_by`, `email_set_at`, `normalized_address`,
     `match_quality`, `location_kind`, a customer's address flags, a proof's file, and the free text
     of a failure or a correction;
   - or it holds what such a column holds: an email-change link's `requested_by` becomes the
     account's `email_set_by`;
   - or it is free text a person writes, such as a reply;
   - or it holds the contact times [NFR-280] names.

   IDs, states and other codes, figures (the rating among them, until [Q-42] is answered) and the
   company's own data are not personal.
3. **The inventory lists them in `data-inventory.md`, one table per module,** with the header
   `| Column | Field | Kind of data | Why kept | Kept until | Who can read |`. *Field* is the path
   of attributes that maps the column, as the code names them. People and the test read the same
   rows.
   - A credential link's new email and token hash are kept as [ADR-104] decides: dropped once the
     link no longer works and was sent more than 72 hours ago. No requirement row restates it.
4. **`PersonalColumnsIT` checks, against the migrated database:**
   - each marked column is listed, and each listed column is marked;
   - each column whose value is a personal value is marked, except the company's own values, which
     the test names: today `Depot.location`;
   - each column of the module schemas is mapped, or on the test's list of columns no entity maps,
     each with its reason in `data-model.md`, so personal data can't hide in unmapped state;
   - each row's *Field* is the path that maps its column;
   - each `@PersonalColumn` sits on a field the mapping stores.

   It reads every relation of the module schemas that holds rows: tables, partitioned tables,
   materialized views and foreign tables. A control pins the typed check on both sides, so it can't
   pass by finding nothing. It reads the mapping through `MappedColumns`, which it extends
   ([ADR-180]), and the inventory through `DataInventory`, which refuses a row it can't read rather
   than skip it. The list of unmapped columns turns [ADR-128] decision 2 into a check, which extends
   it.
5. **`LogScrubberInventoryTest` checks that each listed field's own name, and each marked field's,
   is on `LogScrubber`'s list,** not only caught by a stem. This is the check [ADR-164] and
   [ADR-165] gave #251, and it extends [ADR-165].
6. **The eight persistence fields are renamed for what they hold,** as the core's `CLAUDE.md` asks
   of a field that holds a personal value: `externalReference` (twice), `messageText`, `replyText`,
   `emailSetBy` and `emailSetAt`, `position`, and `addressFlags`. Each keeps its column. So no
   listed field's name is a generic word, and [ADR-165]'s trigger is answered without masking every
   member but a list of known keys. `emailSetByAnother`, `emailSetBy`, `emailSetAt`, `requestedBy`,
   `matchQuality`, `locationKind`, `addressFlags`, `contactTimes`, `proofFile`, `failureText` and
   `replyText` join the scrubber's list. Accessors and port records that keep a generic name, such
   as `OutgoingMessage.text()` and `KeptPosition.at`, are no column's field and stay as they are.

## Consequences

- **Easy:**
  - a new personal column fails `just check` until it is marked and listed, and a listed column that
    stops being personal fails until it leaves the list;
  - the request command has one list to read, which the test keeps true;
  - a log key named after a personal field is masked, field by field.
- **Hard:**
  - every new column of a module schema needs a decision: personal or not, and if personal, a row
    with its reason, period and readers, and its aggregate's anonymize or erase method must clear
    it, which no test here checks;
  - a column no entity maps is refused until the test's list and `data-model.md` name it;
  - the kernel grows by one annotation, and a change to it needs the agreement of every module's
    owner ([DL §2.3] rule 5);
  - the scrubber now masks keys such as `matchQuality` and `contactTimes`, which a diagnostic line
    can't use as names.
- **Cost:**
  - now: the annotation, 47 marks over 54 columns, the inventory's tables, three test classes, eight
    renamed fields and this ADR;
  - per run: a catalog query, and a walk of the mapping and a read of the file for each check, on
    the integration tests' shared context.
- **Risk:**
  - a column of a plain type that holds personal data, a free-text `String` for example, is caught
    only if someone marks it: the typed check sees personal value types, not meaning. Review checks
    each new column, and [ADR-106] asks every personal value to implement `PersonalData`.
  - the list is the request command's source ([ADR-075]), but not every row is handled alike: a
    request never exports a password, token or phone hash, and never clears the opt-out's phone hash
    ([NFR-202]). The inventory says so in prose; the command, when it is built, must too.
  - *Who can read* follows the permission matrix as it stands. A capability that changes who sees a
    field changes the row by hand; no test reads that cell.

## Alternatives considered

- **`@PersonalData.Column`, nested in the interface.** Not chosen: it reads well, but an annotation
  nested in a marker interface is an unusual shape, and `@PersonalColumn` names what it marks.
- **A narrower list: only values that identify a person by themselves.** Rejected: it leaves out
  `email_set_by` and `match_quality`, which the anonymization `CHECK`s clear. An anonymization
  driven by the list would then break the database's own rule that an anonymized row holds
  nothing.
- **A machine-readable list beside the inventory, in YAML.** Rejected: two sources for one list,
  which drift. The test reads the people's file.
- **A list of personal columns in the test, with no annotation in the code.** Rejected: [ADR-075]
  decided a mark, and a mark on the field is what a developer changing an entity sees. It would also
  keep the kernel one type smaller. Revisit if retention or the request command reads the list from
  code rather than from the inventory.
- **Mark only, with no typed check.** Rejected: a new attribute of a personal value type would pass
  until someone also forgets the inventory row; the typed check catches it first.
- **Mask every log member except a list of known keys** ([ADR-165], *Revisit when*). Not needed: the
  eight fields that only a generic name held are renamed, so the list of personal names covers every
  listed field.

## Revisit when

- Retention or the request command is built and needs more from a row than the column and its
  field, such as the key that finds a person's rows. Add a cell, or move the list into code.
- A personal value is found in a column the typed check can't see, such as a `String`. Consider a
  personal value type for it, so the check sees it.
- A personal field must keep a generic name, or a personal value is found in a log under one.
  Weigh masking every member but a list of known keys again.

[ADR-075]: ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md
[ADR-097]: ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md
[ADR-104]: ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md
[ADR-106]: ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-128]: ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md
[ADR-164]: ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md
[ADR-165]: ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md
[ADR-180]: ADR-180-a-test-holds-each-enum-check-to-its-enum-and-the-shared-lists-stay-copies.md
[DL §2.3]: ../architecture/domain_layer/domain_layer_design.md#23-rules-between-contexts
[NFR-49]: ../requirements/requirements.md#nfr-49
[NFR-72]: ../requirements/requirements.md#nfr-72
[NFR-156]: ../requirements/requirements.md#nfr-156
[NFR-185]: ../requirements/requirements.md#nfr-185
[NFR-202]: ../requirements/requirements.md#nfr-202
[NFR-260]: ../requirements/requirements.md#nfr-260
[NFR-261]: ../requirements/requirements.md#nfr-261
[NFR-280]: ../requirements/requirements.md#nfr-280
[Q-42]: ../requirements/requirements.md#open-questions
