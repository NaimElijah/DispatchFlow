# ADR-223: No client API URL holds personal data, so the customer search is a `POST` that only reads

- **Status:** Accepted; extended by ADR-225 and ADR-236; amended by ADR-235
- **Date:** 2026-12-25

## Context

`searchCustomers` was `GET /api/v1/customers?text=…&limit=…`, so each search put the name, phone or
address a dispatcher typed in the request's URL ([#481][ISSUE-481]). It was the only operation of the
client API to do so: every other parameter is an ID, a date, a version or the client's name.

URLs end up in logs. The core writes none of the text to its own log, but whatever stands before the
core sees the whole URL. Caddy 2.11.9, the proxy [ADR-069] chose, was run in front of a core that didn't
answer, with an invented name and phone:

- with no log settings, it wrote the whole URL, name and phone included, on the error line of each
  failed request;
- with its access log on, it wrote the whole URL of every request.

[NFR-19] counts names, phones and addresses as personal data, which never appears in logs. ASVS 5.0
item [14.2.1][ASVS-14], Level 1, goes further: sensitive data goes in the body or the headers, and the
URL and its query hold none. [NFR-40] asks for Level 1 before the pilot holds real data ([ADR-070]).

Two rules stand in the way of a `POST`:

- **A changed operation gets a `v2/`** ([ADR-006], [ADR-094], [ADR-159] decision 2). [ADR-197] excepts
  only an operation no provider serves, and the core has served this one since #196.
- **The core takes every `POST` for a change**, and audits its refusal ([ADR-150] decision 4). Reads
  are not audited ([NFR-23]). It also audited every call that lost its last race, a `GET` included.

No release has the operation: `main` doesn't hold it. No code on `dev` calls it either. The order
form's customer picker (#212) will be its first caller.

## Decision

Decided on 25 December 2026.

1. **No URL of the client API holds personal data,** in its path or its query. A read that has to send
   some is a `POST` with a body. This extends [ADR-070] with how 14.2.1 is met.
2. **`searchCustomers` is `POST /customers/search`,** with `text` and `limit` in its body. Its name,
   limits and answer stay. A value it refuses is named by its pointer in the body, but for a `limit`
   too large for an integer, which makes the whole body unreadable ([ADR-212]).
3. **It changes in place, with no `v2/`.** This one operation is an exception to [ADR-006], [ADR-094]
   and [ADR-159] decision 2, for two reasons that both hold today: no release has it, and no merged
   code calls it. `GET /customers` is no longer served.
4. **A `POST` that only reads is marked, and its refusals leave no audit record.** Its controller method
   carries `@ReadsOnly`, which `Caller.mayChange` reads. Every other `POST`, `PUT`, `PATCH` and `DELETE`
   is still taken for a change. `CallRetry` asks the same question before it records a lost race, so no
   read leaves a record. This amends [ADR-150] decision 4, which went by the method alone.
5. **The strict reader of a whole number in a URL goes,** because `limit` was the only one. This amends
   [ADR-212] decision 2. `ServedParametersTest` fails a later operation that brings one, until its
   reader is back.

## Consequences

- **Easy:** a proxy, a trace or an error report that records URLs records no customer's name, phone or
  address, with no setting of its own to get right.
- **Easy:** the ASVS self-check can point item 14.2.1 at this rule for the client API. The core's own
  calls to OSRM still hold customers' coordinates in their URLs ([#479][ISSUE-479]).
- **Hard:** the contract no longer shows by its method alone that the search reads. Its description says
  it.
- **Cost:** the picker of #212, still in review, has to send a body.
- **Risk:** `@ReadsOnly` on an operation that does change something would leave its refused calls
  unrecorded. `ReadsOnlyTest` names each marked method, so a new mark fails it until a reviewer has
  seen it. The use case's own records are not affected.
- **Risk:** a later parameter could still put personal data in a URL as something other than free text.
  `ServedParametersTest` fails any free text in a path or a query; the rest is a reviewer's to see.

## Alternatives considered

- **Keep the `GET`, and have Caddy's log drop the query.** A `format filter` on `request>uri` was tried,
  and removes the text from both kinds of line. Rejected: the URL would still hold it, so 14.2.1 would
  fail, and each later tool that records URLs would need the same care.
- **Add the `POST` beside a deprecated `GET`.** Rejected: nothing calls the `GET`, so keeping it would
  only leave the problem in place.
- **A `v2/` of the contract.** Rejected: it would double the contract for one operation no one calls.
- **Let any operation change in place while no release has it and no merged code calls it.** Rejected
  for now: this is the first such case, and a standing rule would also let a teammate's open pull
  request break without a decision anyone can read.
- **The text in a request header.** 14.2.1 allows it. Rejected: header values are ASCII in
  practice, so Hebrew would need an encoding of its own.
- **HTTP's `QUERY` method,** a safe method with a body. Rejected: our contracts are OpenAPI 3.1, which
  can't describe it, though 3.2 can, and Spring MVC 7.0 has no mapping for it.
- **The mark in the contract, as an extension the generator turns into the annotation.** That is how
  [ADR-068] plans `@RequiresCapability`. Rejected for one operation; see the first trigger below.

## Revisit when

- A second operation needs `@ReadsOnly`. Weigh generating it from the contract, as [ADR-068] plans for
  capabilities, so the contract shows it.
- A second operation that no release has needs a breaking change. Weigh the standing rule above.
- The contracts move to OpenAPI 3.2 ([ADR-026]), and Spring MVC, the generator and the apps' client
  support `QUERY`.

[ADR-006]: ADR-006-versioned-openapi-contracts.md
[ADR-026]: ADR-026-server-sent-events-and-push-for-live-updates.md
[ADR-068]: ADR-068-every-web-handler-is-authorized-by-role-from-the-contract.md
[ADR-069]: ADR-069-sign-in-and-transport-security.md
[ADR-070]: ADR-070-security-and-accessibility-standards.md
[ADR-094]: ADR-094-each-pull-requests-contract-check-compares-against-its-base-branch.md
[ADR-150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[ADR-159]: ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-197]: ADR-197-an-operation-may-reach-dev-with-its-consumer-before-its-provider-when-both-sides-reviewed-it-and-the-consumer-fails-safe.md
[ADR-212]: ADR-212-a-requests-value-is-read-only-in-the-form-the-contract-gives-it.md
[ASVS-14]: https://github.com/OWASP/ASVS/blob/v5.0.0/5.0/en/0x23-V14-Data-Protection.md
[ISSUE-479]: https://github.com/NaimElijah/DispatchFlow/issues/479
[ISSUE-481]: https://github.com/NaimElijah/DispatchFlow/issues/481
[NFR-19]: ../requirements/requirements.md#nfr-19
[NFR-23]: ../requirements/requirements.md#nfr-23
[NFR-40]: ../requirements/requirements.md#nfr-40
