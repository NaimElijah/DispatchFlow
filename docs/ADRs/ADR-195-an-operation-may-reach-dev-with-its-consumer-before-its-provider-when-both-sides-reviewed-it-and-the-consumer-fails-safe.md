# ADR-195: An operation may reach `dev` with its consumer before its provider, when both sides reviewed it and the consumer fails safe

- **Status:** Accepted
- **Date:** 2026-12-18

## Context

[ADR-159] decision 1 puts a contract change in the same pull request as its provider and each
consumer that calls what it adds or changes: "the provider serves every operation in the pull
request that adds it". What the rule protects is that no side drifts from the contract: a provider
never serves what the contract doesn't say, and a consumer never calls what the contract doesn't
have.

The optimization API's `POST /v1/solve` met the rule from the other end:

- **The contract** (#156) was reviewed by the provider's and the consumer's owners over five rounds
  on 7 December, and its fixes were checked on 11 December.
- **The consumer is ready to build.** The core's generated client and its `RouteOptimizer` adapter
  (#198) need nothing from the optimizer but the contract.
- **The provider is not.** The Python operation (#177) and the lane worker it must merge with
  (#189, [ADR-051]) had not started.

Read literally, ADR-159 puts all of that into one pull request: a Python operation, a process
manager, a Java generator, a Java client and its adapter. That is the shape ADR-159's own context
turned down: two languages and two toolchains in one review, across two people, with every part
waiting on the slowest. Until it merged, the consumer would sit on a branch that drifts from `dev`.

The same shape comes again. `POST /v1/evaluate` (#194, the provider) and the core's
`FeasibilityChecker` adapter (#216, the consumer) also plan one shared pull request.

A consumer that lands first calls only what the contract has, so it can't drift. A provider that
lands later serves what the contract says. Only one thing differs from ADR-159: for a while, the
contract has an operation no provider serves. Until one does, a consumer that calls the operation
gets whatever the provider's server answers for a path it doesn't know, here FastAPI's 404.

## Decision

Decided on 18 December 2026.

1. **An operation may reach `dev` with its consumer before its provider,** when all three hold:
   - the provider's owner and the consumer's owner have both reviewed the operation, and the pull
     request links that review, an issue comment or a pull request review;
   - the consumer fails safe while no provider serves it: it maps the missing operation to a
     failure it already handles, never to a crash or a wrong result, and a test shows it;
   - the pull request names the provider's ticket that is still to come.

   Today only the optimization API, whose one consumer is the core, can meet the second
   condition. The client API can't: `ApplicationRules` rule 22 fails the core's build for a generated
   interface no controller serves, and the core answers an unknown `/api` path 401
   `ACCESS_TOKEN_REFUSED`, which a web app reads as signed out, not as a safe failure. Its operations
   stay under [ADR-159] decision 1.
2. **Until a provider serves the operation, it may change in place,** with no `v2/` folder, though
   [ADR-006], [ADR-094] and [ADR-159] decision 2 give every breaking change one: nothing serves it,
   and nothing deployed depends on it. The pull request that changes it updates every
   consumer that calls it, as ADR-159 decision 1 already requires. Once a provider serves it,
   `contracts/CLAUDE.md`'s rule on breaking changes applies as before.
3. **The provider's pull request then serves the operation as the contract says,** and brings the
   provider's generator if it is the first operation the provider serves (ADR-159 decision 3).
4. **The rest of ADR-159 decision 1 stands.** A provider never serves an operation the contract
   lacks, and a consumer never calls one.
5. **First uses:**
   - `POST /v1/solve`: the contract from #156 and the core's client and adapter from #198 land
     together, and #177 with #189 serve it later;
   - `POST /v1/evaluate` (#194) and the core's adapter for it (#216) may follow the same rule.

This amends [ADR-159] decisions 1 and 2, and, for an operation no provider serves yet, the
major-version rule of [ADR-006] and [ADR-094]. The rest of each stands.

## Consequences

- **Easy:**
  - A provider and its consumer each land in their own pull request, in one language, with the
    reviewers that language needs. Neither waits on the other's toolchain.
  - The consumer's generated client proves early that the contract generates and maps. A construct
    the generator can't handle surfaces before the provider is written.
- **Hard:**
  - For a while the contract has an operation no provider serves. Anyone reading
    `architecture.md` learns which operations are served from its *Communication* section.
  - Whoever changes an unserved operation also updates its consumers, possibly in a language that
    isn't theirs. The two owners pair on it.
  - From January, `oasdiff` reports an in-place change to an unserved operation as breaking. The
    reviewer accepts it under decision 2.
- **Cost:** none in tools. The rule's text changes in `contracts/CLAUDE.md`.
- **Risk:**
  - Building the provider may show the contract needs a change after the consumer is built. Both
    change in one pull request, under decision 2.
  - An unserved operation could reach `main` at a promotion. Nothing is deployed from `main` yet;
    the revisit below covers the first deployment.

## Alternatives considered

- **ADR-159 as written: one shared pull request.** Rejected: two languages and two people in one
  review, on the path to the Alpha's 5 January delivery, while the consumer's branch drifts.
- **Split the consumer's ticket:** its parts that need no contract now, its client in the shared
  pull request, its adapter after that. Rejected: three pull requests over weeks, and the ticket and
  its branch stay open while the contract stands still.
- **A one-off exception for `POST /v1/solve`.** Rejected: #194 and #216 have the same shape, so a
  near-identical ADR would follow within weeks.
- **Keep a stand-in until the provider exists, behind a flag.** Rejected: the provider's 404
  already maps to the failure the stand-in gives, *optimizer unavailable*, so the flag adds
  configuration and nothing else.

## Revisit when

- **The provider's ticket the pull request names closes, or misses its milestone, without serving
  the operation.** The operation would stay unserved for good, and its consumer's safe failure would
  read, on screen, as an outage.

- **The first deployed environment.** An operation must not reach a deployed `main` unserved, so
  the promotion checks that every operation has its provider.
- **A consumer outside this repository calls a contract.** This is ADR-159's own trigger: such a
  consumer can't change in the same pull request.
- **`oasdiff` runs on every pull request** ([ADR-094]). Check whether it can tell an unserved
  operation from a served one.

[ADR-006]: ADR-006-versioned-openapi-contracts.md
[ADR-051]: ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md
[ADR-094]: ADR-094-each-pull-requests-contract-check-compares-against-its-base-branch.md
[ADR-159]: ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
