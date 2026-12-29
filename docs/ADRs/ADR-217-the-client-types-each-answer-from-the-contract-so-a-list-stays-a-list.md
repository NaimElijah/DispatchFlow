# ADR-217: The apps' client types each answer from the contract itself, so a list stays a list

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

The apps' types are generated read-only ([ADR-161] decision 1), because a screen holds an answer
that TanStack Query's cache holds too, and must not change it. openapi-fetch 0.17.0 doesn't hand
those types on as they are. It rebuilds each answer through its `Readable` type, whose test for a
list, `T extends (infer E)[]`, only a mutable array passes. So it took every read-only list for an
object and rebuilt its methods as `{}`: `answer.data.plans.find(…)` did not compile.

Three reads got around it by asserting the contract's type, each with a comment (#407). Every later
list would have needed the same, and an assertion also hides a wrong type. A refusal's list of
`errors` was mistyped too, which nothing had met, since the web app reads a refusal through its own
guard ([ADR-154]).

openapi-fetch is frozen ([ADR-161]), so no release will fix it.

## Decision

Decided on 22 December 2026.

- `@dispatchflow/api-client` types a call itself, as `CoreCall`: what a call *takes* stays
  openapi-fetch's own type, and what it *answers* is the contract's type, unchanged. A refusal is
  the contract's `Problem` for every operation ([ADR-043]).
- `CoreClient` lists the five methods an operation may have, `GET`, `PUT`, `POST`, `DELETE` and
  `PATCH`, each a `CoreCall`. `createCoreClient` asserts that type once, where it makes the client.
- Nothing changes when an app runs: the client is still openapi-fetch's own.
- `coreCall.test.ts` compares the success and each refusal of every operation in the generated types
  with the contract's, and pins what a call must refuse to compile. `tsc -b`, the package's build,
  checks it.
- This amends [ADR-162] decision 1, which gave `CoreClient` openapi-fetch's own type, less three of
  its members.

## Consequences

- **Easy:** a screen reads a list as `answerOf(await coreClient.GET(…))`, with no assertion. A new
  operation is covered by the test as soon as the types are generated.
- **Hard:** the package holds about 50 lines of types of its own, which follow openapi-fetch's shape
  of a call. An operation whose refusal isn't a `Problem` fails the build until `CoreCall` learns
  it.
- **Cost:** none; no dependency is added.
- **Risk:** the one assertion could hide a difference between the two types. The test over every
  operation, and the tests that call the client, would show it.

## Alternatives considered

- **Generate the types without `--immutable`.** Then openapi-fetch's own types work. Rejected: a
  screen could sort or change a list in the cache, and nothing would say so.
- **Patch `openapi-typescript-helpers` with `pnpm patch`.** Two changed lines at the source of the
  flaw. Rejected: every install, the dev image's included, would need the patch file, and the audit
  would read a lockfile entry whose name carries a patch hash.
- **Keep an assertion in each read, or one in `answerOf`.** Rejected: `answerOf` can't tell which
  operation answered, so either one lets a wrong type through.
- **Report it upstream and wait.** Rejected: the project publishes no more releases.

## Revisit when

- openapi-fetch is replaced or vendored ([ADR-161], [ADR-162]): `CoreCall` goes if the new client
  keeps a read-only list.
- The contract gets a property that only a request or only an answer may hold (`readOnly` or
  `writeOnly`), which `Readable` was made for.

[ADR-043]: ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[ADR-162]: ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md
