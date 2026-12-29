# Contracts

The versioned OpenAPI contracts between DispatchFlow's components ([ADR-006]). Both sides of
each contract depend on it, and neither side owns it.

| Contract | Provider | Consumers |
|---|---|---|
| `client-api/v1/openapi.yaml` | `src/backend/core` | `src/frontend/web`, `src/frontend/mobile`, and `src/research`'s `just seed` |
| `optimization-api/v1/openapi.yaml` | `src/backend/optimizer` | `src/backend/core` |

Both are OpenAPI 3.1. `client-api` is served under `/api/v1`.

## Rules

- Contract first. Change the contract before the code. The contract change, the provider and
  every consumer that calls an operation it adds or changes go in the same pull request; a
  consumer that calls none changes nothing, but its generated code must still build ([ADR-159]).
  A reviewed operation may reach `dev` with its consumer first, if the consumer fails safe while no
  provider serves it; until one does, it changes in place, with its consumers ([ADR-197]).
- A request that breaks the contract is refused by validation generated from it, on both servers.
  Never hand-write a second check. A rule the contract cannot state, such as an index that must
  stay within its list, stays with the domain ([ADR-073]). A type that the core's libraries read too
  leniently gets one strict reader in the core's `web`, never a check per operation (ADR-212).
- A breaking change gets a new major version in its own folder (`v2/`), next to `v1/`, but for an
  operation no provider serves yet ([ADR-197]). Breaking changes include removing or renaming an
  operation or field, changing a type, making a request field required or a response field
  optional, changing the status a code answers with, and a new enum value or `oneOf` kind in a
  response, except `Problem.code`. Adding an optional field or an operation isn't.
- `oasdiff` checks each pull request against its base branch for breaking changes, from January: a
  pull request into `dev` against `dev`, and `dev` into `main` against `main`, which holds what is
  released ([NFR-134]; [ADR-043], [ADR-094]). Until then, the reviewer catches them.
- Keep the `info.license` block: proprietary, all rights reserved ([ADR-017]).
- Code is generated on both sides of every contract, so no hand-written type crosses a boundary
  ([TS §1][TS-1], rule 5; [ADR-043]). Nobody edits generated code. The core generates the client
  API's interfaces and models, with their validation, at every build (`just gen`, [ADR-160]), and
  the apps' client types come from `just web-gen`, which `just web-setup`, `just web-check` and
  `just gen` run ([ADR-161]): after a contract change, run `just gen`. The optimizer's models come
  from `just optimizer-gen`, which its setup, check and run and `just gen` run ([ADR-195]). A
  consumer gets its generator with the first operation it calls ([ADR-159]). The core generates its
  optimizer client at every build too (`just gen`).
- The exception is `just seed`, a development tool that writes its requests by hand ([ADR-221]), and no
  check runs it against a core. After changing a request it sends, update
  `src/research/src/dispatchflow_research/seed/` and run `just seed` against `just core-run`.
- Both sides' tests read the examples of `POST /v1/solve`. A new 200 example needs its name in the
  core's `OptimizationApiExamplesTest`, and a new problem example the request that provokes it in
  the optimizer's `test_contract_examples.py`; each fails until it has it. The request example
  `threeOrdersWithPins` is the day the core's `OptimizerRouteOptimizerTest` sends (`DailyRequests`):
  change the two together.
- Every `client-api` operation follows the conventions in `client-api/CLAUDE.md`.
- The optimizer API is stateless: each call carries the whole problem. The travel-time matrix is
  base64 little-endian `int32` over distinct locations ([ADR-052](../docs/ADRs/ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md)).
- Lint findings are fixed, not ignored. If a rule does not apply, add the exception to
  `.redocly.lint-ignore.yaml`, and say why in the pull request.

## Commands

| Command | What it does |
|---|---|
| `just contracts-check` | Lints both contracts with the Redocly CLI the justfile's `redocly` pins, `recommended` ruleset |
| `mise exec -- npx --yes @redocly/cli@2.72.1 lint optimization-api@v1` | Lints one contract, run from this folder (aliases are in `redocly.yaml`); the version is the justfile's `redocly` pin, so change both together |

[ADR-006]: ../docs/ADRs/ADR-006-versioned-openapi-contracts.md
[ADR-017]: ../docs/ADRs/ADR-017-proprietary-licence.md
[ADR-043]: ../docs/ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-073]: ../docs/ADRs/ADR-073-runtime-contract-validation.md
[ADR-094]: ../docs/ADRs/ADR-094-each-pull-requests-contract-check-compares-against-its-base-branch.md
[ADR-159]: ../docs/ADRs/ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-160]: ../docs/ADRs/ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ADR-161]: ../docs/ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[ADR-195]: ../docs/ADRs/ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md
[ADR-197]: ../docs/ADRs/ADR-197-an-operation-may-reach-dev-with-its-consumer-before-its-provider-when-both-sides-reviewed-it-and-the-consumer-fails-safe.md
[ADR-221]: ../docs/ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md
[NFR-134]: ../docs/requirements/requirements.md#nfr-134
[TS-1]: ../docs/architecture/tech_stack.md#1-what-decides-close-calls
