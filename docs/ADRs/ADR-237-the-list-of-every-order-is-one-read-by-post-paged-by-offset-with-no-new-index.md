# ADR-237: The list of every order is one read by `POST`, paged by offset, with no new index

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

[#533][ISSUE-533] gives the dispatcher a list of every order, of every delivery date ([FR-421]). They find
an order by its customer's name, phone or address or by its reference ([FR-259]), and narrow the list by
delivery dates and to the orders whose address needs checking. Until now the core read one date at a time
(`listOrdersOnDate`, [FR-76]).

Four rules already bear on it:

- **No URL holds personal data** ([ADR-223]). The text can be a name or a phone, so it goes in a body.
- **A `POST` that only reads carries `@ReadsOnly` by hand** ([ADR-236]). That ADR named a third such
  operation, before [ADR-068]'s capabilities are generated, as a reason to look again.
- **A long list is paged by `offset` and `limit`, and answers `more`** ([ADR-235]). One of its reasons to
  look again is a list that grows without bound, and orders grow with every delivery day.
- **A search scans the table until it nears [NFR-59]'s 500 ms** ([ADR-192]).

A draft of the query that picks a page was timed before it was built, on 29 December 2026, on PostgreSQL
18.7 on a laptop with no other load. It used the tables of `V7` and `V20`, 2,000 customers and 230,000
invented orders, about three years of full days:

| Read | Median |
|---|---|
| No filter, first page | 140 ms |
| One date | 30 ms |
| No filter, offset 100,000 | 370 ms |
| A text, over every date | 220 to 490 ms |
| A text, within one month | 170 ms |

Only the text over every date came near 500 ms. It passed it, at up to 700 ms, when PostgreSQL was made to
reuse one general plan for every search. The query as built was then timed on PostgreSQL 16.1, on a busier
laptop, with as many orders. PostgreSQL chose the general plan by itself from the sixth run on. A text over
every date then took 490 to 610 ms in the median, and 670 to 1,340 ms at the 95th percentile. The times
varied between runs, so they are sizes, not exact figures.

## Decision

Decided on 29 December 2026.

1. **The list, the search and the filters are one operation,** `searchOrders`, `POST /orders/search`. Its
   body holds an optional `text`, `fromDate` and `toDate` (both included), `onlyAddressToCheck`, and the
   required `offset` and `limit`. The filters combine, so one query answers them all. `listOrdersOnDate`
   stays as it is, for the planning screen.
2. **It is paged by `offset`, as [ADR-235] pages the customers,** from 0 to 100,000, 1 to 50 a page. The
   order is the delivery date, the latest first, then the window's start, its end and the order's ID.
   New orders are for today or later ([BR-116]), so they stand near the top, and a new order moves the
   older ones down a place: an app drops an ID it already holds. Unlike [ADR-235] decision 1, `offset` and
   `limit` are fields of the body and not query parameters, since the read is a `POST`. That amends the
   sentence, and the rest of [ADR-235] stands.
3. **It adds no index.** The page's IDs are read first, with the customers matched in a subquery, and the
   orders of those IDs are then read with their customers and flags. A missing date reads as the first or
   the last one a delivery date holds, so the query binds no null.
4. **`searchOrders` carries `@ReadsOnly` by hand, as the other two do,** and `ReadsOnlyTest` names all
   three. [ADR-236] decision 3 stands: the marks move into the contract with `x-capability`.
5. **It answers no status and no location.** A status needs reads that are not built ([ADR-214]
   decision 3), and the list draws no map, so it says only whether the customer has a location.

## Consequences

- **Easy:** the web app pages through orders exactly as it pages through customers.
- **Easy:** adding a filter, such as a state once cancelling is built, adds a term to one query.
- **Hard:** a third `@ReadsOnly` method is one more mark a reviewer has to check by hand.
- **Cost:** with no index, a text over every date reads every order. At the timed size its 95th percentile
  can pass [NFR-59]'s 500 ms, and a text near the contract's 200 characters takes about twice as long as a
  short one. Every other timed read stayed under it in the median. A new system holds far fewer orders, and
  [NFR-10]'s load test will measure it.
- **Risk:** an offset past many orders reads all those before it, and gets slower as the table grows.
- **Risk:** a page may repeat an order when one is placed between two reads. It may skip one when an order
  stops matching the filters, as when a customer's location is placed while the list shows only addresses
  to check. [ADR-235] accepts both. Cancelling an order moves nothing.
- **Risk:** a `LIMIT` on the query that joins the flags would give one row per flag, so a page would come
  back short. The two queries keep the limit on the IDs alone, and a test with two flags guards it.

## Alternatives considered

- **A `GET` for the dates alone, beside the `POST` for the text.** Rejected: the filters combine, and two
  operations would need the same query twice.
- **A cursor made of the last order's date, window and ID.** It costs nothing past a deep page, and repeats
  nothing when an order is added. Rejected for now: no screen reads that deep, and it is the first choice
  when this is looked at again, as [ADR-235] says.
- **A trigram index on the reference, the name and the address.** Rejected: it needs `pg_trgm`, which
  [ADR-192] does not adopt, since it brings functions whose grants the owner cannot revoke, and the orders
  of a new system do not need it.
- **An index on the date, the window and the ID.** Rejected for now: in one run each it made the first page
  and one date almost free, which are fast enough without it, and a text that matches nothing about three
  times slower.
- **Matching the customers on every order's row, or through `= ANY (ARRAY(…))`.** Rejected: they took 850 ms
  and 1.6 s on a text that matches many customers.
- **`x-reads-only` in the contract now.** Rejected for [ADR-236]'s reasons: it would build for three
  operations the template work [ADR-068] needs for all of them.

## Revisit when

- the orders reach about 100,000, before the size timed here;
- a search nears [NFR-59]'s 500 ms at the 95th percentile. The first step then is a query that keeps
  PostgreSQL off the general plan, such as `(:everyDate OR o.date BETWEEN …)`;
- a screen reads past offset 10,000, or must neither skip nor repeat an order;
- [ADR-068]'s `@RequiresCapability` is generated, as [ADR-236] says, or a fourth operation needs
  `@ReadsOnly` before then.

[ADR-068]: ADR-068-every-web-handler-is-authorized-by-role-from-the-contract.md
[ADR-192]: ADR-192-the-customer-search-scans-the-table-and-pg-trgm-is-not-adopted.md
[ADR-214]: ADR-214-a-class-a-built-use-case-needs-is-wired-before-its-bodies-are-built-and-two-unbuilt-reads-answer-no-entry.md
[ADR-223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
[ADR-235]: ADR-235-a-client-api-list-is-paged-by-offset-and-says-whether-more-follow.md
[ADR-236]: ADR-236-a-second-read-by-post-keeps-its-hand-written-reads-only-mark.md
[BR-116]: ../requirements/requirements.md#orders-records-and-history
[FR-76]: ../requirements/requirements.md#live-operations-and-re-optimization
[FR-259]: ../requirements/requirements.md#live-operations-and-re-optimization
[FR-421]: ../requirements/requirements.md#live-operations-and-re-optimization
[ISSUE-533]: https://github.com/NaimElijah/DispatchFlow/issues/533
[NFR-10]: ../requirements/requirements.md#nfr-10
[NFR-59]: ../requirements/requirements.md#nfr-59
