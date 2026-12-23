# ADR-218: An order import's audit record names its import alone

- **Status:** Proposed; would amend ADR-114
- **Date:** 2026-12-23

## Context

Every call that changes something leaves one audit record, which names the records it touched
([NFR-23], [NFR-93]). [ADR-114] caps those names at 500, so one write stays bounded. A plan names
at most 431. Its *Revisit when* asks again once an operation must name more than 500 records.

Confirming an order import is the first one that must (#213). A file holds up to 1,000 rows
([NFR-287]), and each row that imports adds an order and may add a customer, so one confirmation
can create 2,000 records. Naming each would refuse the audit write, and with it the confirmation.

Placing an order by form names the order it places. An imported order stores no import ID, and a
confirmation deletes the preview's rows ([ADR-172]). So whatever the import's record leaves out,
nothing else keeps.

## Decision

Decided on 23 December 2026.

1. **Each record of an order import names the import alone.** That covers the upload, the
   confirmation, the discard, and a refusal of each. A file the reader refuses never becomes an
   import, so its record names nothing. The 500 cap stays as [ADR-114] set it.
2. **What this loses:** the audit trail can't say which import, or which dispatcher, created a
   given order or customer. It can say who confirmed an import, when, and how it ended. The
   confirmation's answer lists the new orders and customers, but nothing stores that list.
3. **Nothing is added to answer it yet.** No screen asks where an order came from before
   [FR-137]'s order history is built. That history is a record of its own, apart from the audit
   ([FR-137]), so it decides then whether an order keeps its import's ID.

This amends [ADR-114]: its trigger "an operation must name more than 500 records" is answered here
for a bulk import, and fires again for any other operation.

## Consequences

- **Easy:** one record per confirmation, whatever the file's size, written in its transaction
  ([TS §6.2]). A refused confirmation names what the dispatcher acted on, as every other refusal
  does.
- **Hard:** someone tracing an imported order through the audit trail must match it by time to an
  import's confirmation.
- **Cost:** none.
- **Risk:** a support question of the form "who created this order?" has no exact answer for an
  imported order until [FR-137] is built.

## Alternatives considered

- **Split the names over several records of 500.** Rejected: [NFR-23] asks for one record per
  call, and a reader would have to stitch them back together.
- **Raise the cap to 2,000.** Rejected: the cap bounds one write ([ADR-114]), and the next bulk
  operation would raise it again.
- **Store the import's ID on each order now.** Rejected for now: it is a column on every order,
  and a migration, for a question no screen asks yet. [FR-137] decides it with the history.

## Revisit when

- [FR-137]'s order history is built, and needs to say that an order was imported, and by whom.
- An audit question must name the import that created a given order or customer.
- Another operation must name more than 500 records.

[ADR-114]: ADR-114-live-operations-reaches-planning-from-its-own-listener-and-names-every-fact-it-judges.md
[ADR-172]: ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md
[FR-137]: ../requirements/requirements.md#customers-and-orders
[NFR-23]: ../requirements/requirements.md#nfr-23
[NFR-93]: ../requirements/requirements.md#nfr-93
[NFR-287]: ../requirements/requirements.md#nfr-287
[TS §6.2]: ../architecture/tech_stack.md#62-application-layer
