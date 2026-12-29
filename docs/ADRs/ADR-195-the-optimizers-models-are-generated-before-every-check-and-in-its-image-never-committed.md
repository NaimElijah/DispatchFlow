# ADR-195: The optimizer's models are generated before every check and in its image, never committed

- **Status:** Accepted; extends ADR-043
- **Date:** 2026-12-15

## Context

[ADR-043] chose datamodel-code-generator for the optimizer's side of the optimization API: Pydantic
v2 models, used only in the HTTP adapter ([TS §7], the *HTTP adapter* row). It left open whether
generated code is committed or built each time. [ADR-160] settled that for the core, and
[ADR-161] for the apps: both generate before every check and build, and commit nothing.

Until now the optimizer had no generator. Its one operation, `GET /health/liveness`, answers
through a hand-written `Probe`, which `contracts/CLAUDE.md` allows only until the generator
arrives. #156's contract adds `POST /v1/solve`, with about sixty schemas, and #177 serves it.
#198's client on the core's side is already generated and never committed.

A vetting of the generator on 15 December 2026 found:

- **It is maintained.** 0.112.0 was released on 14 December 2026, and 0.109.0 to 0.112.0 within
  a week. Its classifiers name Python 3.14, and on Python 3.14 it requires Pydantic 2.12 or later;
  the optimizer locks 2.14.2.
- **Licences:** it is MIT. The 14 packages it adds to the lockfile's dev group are 11 MIT, Jinja2
  and MarkupSafe (BSD-3-Clause), and argcomplete (Apache-2.0). It requires black and isort, which
  it runs only as formatters, and the configuration below doesn't use them.
- **It runs only at build time,** on our own contract. Nothing it installs reaches the production
  image: the gen stage below is thrown away.
- **Its output on the contract is clean.** With the options below, it writes one module of about
  760 lines from `contracts/optimization-api/v1/openapi.yaml`, which `mypy --strict` passes with
  no error, and two runs write the same bytes.
- **It reads its options from `pyproject.toml`'s `[tool.datamodel-codegen]` table,** so every
  caller names only the input and the output.

## Decision

1. **The models are generated, never committed.** `just optimizer-gen` writes them to
   `adapters/inbound/http/generated/models.py`, which a `.gitignore` beside it keeps out of git. The
   package's `__init__.py` is committed, so import-linter and mypy see the package before a run.
2. **Every path generates first.** `optimizer-setup` runs it after its install,
   `optimizer-check` before its lint and tests, `optimizer-run` before it starts, and `just gen`
   beside `core-gen` and `web-gen`. A stale model can't be checked or served.
3. **The options live in `pyproject.toml`:** Pydantic v2 models for Python 3.14, snake-case fields
   with the contract's camelCase as their aliases, constraints as `Annotated` fields, no
   timestamp, and the generator's own formatter.
4. **Only the HTTP adapter imports them.** An import-linter contract of its own states the rule
   `src/backend/optimizer/CLAUDE.md` gives. The contracts on the layers, the adapters and the
   process model already bar every other package; this one names the rule when it breaks, and
   holds if one of those changes. Ruff skips the generated module; mypy checks it and the code that
   imports it.
5. **The image generates its own.** The optimizer's image is built from the repository's root, as
   the core's is ([ADR-140] decision 2), so the build sees the contract. A
   `Dockerfile.dockerignore` lets in only `src/backend/optimizer/` and
   `contracts/optimization-api/v1/`, and no `.env` file. A `gen` stage installs the dev group from
   the lockfile and writes the models, which the `dev` and the default stages copy.
6. **Compose Watch rebuilds the optimizer when the contract changes,** and its sync of `src/` skips
   the generated module, which a laptop's own run may have written differently.
7. **The hand-written `Probe` goes.** The liveness answer uses the generated model.

Decided on 2026-12-07, in #177. This settles [ADR-043]'s open point for the optimizer, as
[ADR-160] and [ADR-161] did for the core and the apps, and extends [ADR-043].

## Consequences

- **Easy:** a contract change that breaks a mapping fails mypy, and no generated file appears in
  a diff.
- **Easy:** both sides of the optimization API now generate from the same file at every build.
- **Hard:** a fresh clone can't import the HTTP adapter until `just optimizer-setup` or
  `just optimizer-gen` has run. A `pytest` or `mypy` typed by hand after a contract change needs
  `just optimizer-gen` first.
- **Hard:** the image's build context is the repository's root, so its ignore file is what keeps
  `data/`, every `.venv/` and `infra/deploy/.env` out. `check_dev_stack.py` checks its shape.
- **Cost:** about 15 packages more in the dev group, and a gen stage in every image build.

## Alternatives considered

- **Committing the generated models.** Rejected, as [ADR-160] and [ADR-161] rejected it: every
  contract change would carry a generated diff, and a forgotten regeneration would pass review.
- **Generating at the image's start.** Rejected: the production image would carry the generator
  and its dependencies, and a start could fail on a contract it can't read.
- **A gen stage that copies the contract in as a named build context,** keeping the optimizer's
  own folder as the context. Rejected: it would differ from the core's root context for no gain,
  and `check_dev_stack.py` already checks a root context's ignore file.
- **The options on the command line in two places,** the justfile and the Dockerfile. Rejected:
  the two copies could drift; the `pyproject.toml` table is one.

## Revisit when

- `just audit` reports a vulnerability in datamodel-code-generator or a package it adds.
- A release changes the generated code so that the HTTP adapter's mypy or tests fail.
- The generator's default formatters change, as its warning says they will, and the `builtin`
  option goes away.

[ADR-043]: ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-160]: ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ADR-161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[TS §7]: ../architecture/tech_stack.md#7-optimization-service-python
