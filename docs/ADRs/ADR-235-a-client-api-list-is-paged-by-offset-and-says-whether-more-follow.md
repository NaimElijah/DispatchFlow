# ADR-235: A client API list is paged by offset, and says whether more follow

- **Status:** Accepted; amended by ADR-237
- **Date:** 2026-12-29

## Context

`listCustomers` ([#534][ISSUE-534]) is the client API's first paged operation: a dispatcher sees every
customer ([FR-56]). Every other list comes whole, as the drivers do, or cut at a limit, as
`searchCustomers` does. The next long list, such as the audit records, will copy what this one does, and
a served operation changes only through a `v2/` ([ADR-006]).

One company has hundreds of customers ([ADR-024]). They change while a dispatcher reads: a colleague
registers one, or an import creates several.

The list is a `GET` on `/customers`, the path the search had until [ADR-223] moved it. Decision 3 there
says that `GET /customers` is no longer served, and decision 5 removed the strict reader of a whole
number, until an operation needs it.

## Decision

Decided on 29 December 2026.

1. **A list too long for one answer is paged by `offset` and `limit`.** Both are required query
   parameters with a range in the contract: for customers, 0 to 100,000 and 1 to 50.
2. **The answer holds `more`,** true when others follow the page, and no total.
3. **The order is total:** it ends with the ID, so two rows with one name never change places.
4. **An app drops a repeated row.** A customer added, renamed or anonymized between two reads moves those
   after it, so a page may repeat or skip one. The app keeps one row per ID, and counts the next offset
   from what the core answered. Reading from 0 again gives the exact list. The contract says so.
5. **`GET /customers` is served again,** as `listCustomers`. It reads only two numbers, so no URL holds
   personal data. This amends [ADR-223] decision 3; its decision 1 stands. The strict whole-number reader
   is back, as its decision 5 foresaw ([ADR-212]).

## Consequences

- **Easy:** the query is an `ORDER BY` with `OFFSET` and `LIMIT`, and any page can be asked for alone.
- **Easy:** the next paged list has a shape to copy.
- **Hard:** each app has to drop repeats, which the server can't do for it.
- **Cost:** with no index on the name, each page reads and sorts the whole table. For one company's
  customers that is nothing to measure. It was not timed.
- **Risk:** a skipped customer shows nowhere until the list is read again. Nothing renames or anonymizes a
  customer yet, so today a page can only repeat one.

## Alternatives considered

- **A cursor made of the last name.** Rejected: it puts a name in the URL ([ADR-223]).
- **A cursor that is the last customer's ID,** from which the core looks up the name. It holds no personal
  data and repeats nothing when a customer is added. Rejected for now: a renamed or anonymized customer
  still moves the page's start, and a few hundred rows don't need it. It is the first choice when this
  decision is revisited.
- **The whole list in one answer.** Rejected: it sends every customer's name, phone and address each time
  the page opens.
- **A total beside `more`.** Rejected: no screen needs it, and it counts the table on every page.

## Revisit when

- a list grows without bound, such as the audit records;
- a list must not skip or repeat a row while it changes;
- a page passes [NFR-59]'s 500 ms.

[ADR-006]: ADR-006-versioned-openapi-contracts.md
[ADR-024]: ADR-024-one-delivery-company-no-multi-tenancy.md
[ADR-212]: ADR-212-a-requests-value-is-read-only-in-the-form-the-contract-gives-it.md
[ADR-223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
[FR-56]: ../requirements/requirements.md#fleet-depots-and-shifts
[ISSUE-534]: https://github.com/NaimElijah/DispatchFlow/issues/534
[NFR-59]: ../requirements/requirements.md#nfr-59
