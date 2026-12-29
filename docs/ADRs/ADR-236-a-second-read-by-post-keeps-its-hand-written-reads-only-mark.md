# ADR-236: A second read by `POST` keeps its hand-written `@ReadsOnly` mark

- **Status:** Accepted; extended by ADR-237
- **Date:** 2026-12-29

## Context

[ADR-223] made the customer search a `POST` that only reads, so that no URL holds personal data, and
marked its controller method `@ReadsOnly`, so its refusals leave no audit record ([NFR-23]). It
rejected writing the mark in the contract for one operation, and named a trigger to weigh it again:
a second operation that needs `@ReadsOnly`.

[#535][ISSUE-535] brings that second operation. FR-212 warns a dispatcher before saving a customer
that likely exists already, and `findLikelyDuplicateCustomers` sends the phone and the address it
checks. Both are personal data, so by ADR-223's decision 1 it is a `POST` with a body, and it
changes nothing.

Two ways stand open:

- **By hand,** as the search is: the controller method carries `@ReadsOnly`, and `ReadsOnlyTest`
  names it, so the mark fails the build until a reviewer has seen it.
- **From the contract:** an extension such as `x-reads-only: true` on the operation, which the
  generator turns into the annotation on the generated `<Tag>Api`. [ADR-068] plans the same for
  `x-capability` and `@RequiresCapability`, but that generation isn't built yet: the core has no role
  check so far ([ADR-140] decision 3).

## Decision

Decided on 29 December 2026.

1. **`findLikelyDuplicateCustomers` carries `@ReadsOnly` by hand,** as `searchCustomers` does, and
   `ReadsOnlyTest` names both methods.
2. **Its contract description says it only reads,** as the search's does, so a reader of the
   contract still learns it.
3. **The mark moves into the contract together with `x-capability`,** when [ADR-068]'s
   `@RequiresCapability` is generated. That work adds the generator's template for an operation's
   extension anyway, and one more annotation costs little once it exists.

## Consequences

- **Easy:** no change to the generator, its templates or its build for one more annotation.
- **Hard:** the contract still doesn't show by its method that either `POST` only reads; each
  description says it.
- **Risk:** as in ADR-223, a mark on an operation that does change something would leave its
  refused calls unrecorded. `ReadsOnlyTest` still names each marked method, so a new one fails the
  build until a reviewer adds it.

## Alternatives considered

- **`x-reads-only` now, with a generator template of its own.** Rejected: it builds, for two
  operations, the template work ADR-068 will need for every operation, and it would have to be
  redone, or kept apart, when the capabilities come.
- **A `GET` with the phone and the address in a header.** Rejected for the reason ADR-223 gives:
  header values are ASCII in practice, and the address is Hebrew.

## Revisit when

- [ADR-068]'s `@RequiresCapability` is generated from `x-capability`: move `@ReadsOnly` into the
  contract in the same change.
- A third operation needs `@ReadsOnly` before then.

[ADR-068]: ADR-068-every-web-handler-is-authorized-by-role-from-the-contract.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-223]: ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md
[NFR-23]: ../requirements/requirements.md#nfr-23
[ISSUE-535]: https://github.com/NaimElijah/DispatchFlow/issues/535
