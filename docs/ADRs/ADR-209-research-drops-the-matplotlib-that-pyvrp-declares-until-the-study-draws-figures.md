# ADR-209: Research drops the matplotlib that PyVRP declares until the study draws its figures

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

The `audit` CI job ([ADR-016]) turned red on every branch on 2026-12-22, `dev` included, with no
change to a dependency. That day's advisory `GHSA-rr9w-vmjp-9cg9` (CVE-2026-137940, moderate) covers
every released pillow, up to 13.0.0: an `ImageMath` divide or modulo by -1 on a crafted image crashes
the process.

- **Pillow is only in research's lockfile,** through PyVRP 0.14.1, which declares matplotlib, which
  declares pillow. Research is never deployed.
- **There is no version to upgrade to.** Pillow has merged its fix but not released it. Its release
  schedule puts the next one on 2 January 2027.
- **Nothing uses matplotlib yet.** PyVRP imports it only in `pyvrp.plotting`, which `import pyvrp`
  doesn't load, and reads its version in `pyvrp.show_versions()`. Our code calls neither. The study
  draws its figures with matplotlib from Semester B ([TS §8][TS-8]).

## Decision

Decided on 2026-12-22.

1. **Research leaves out the matplotlib that PyVRP declares,** through uv's `exclude-dependencies` in
   `src/research/pyproject.toml`. That takes matplotlib, pillow and five more packages out of
   `uv.lock`, and moves no other version. No exception goes into an `osv-scanner.toml`.
2. **The exclusion names PyVRP,** so it drops only PyVRP's request. Declaring matplotlib in
   research's own `dependencies` still installs it.
3. **A test solves a small problem with PyVRP,** in `tests/test_environment.py`. It fails if a later
   PyVRP needs matplotlib to load or to solve.

## Consequences

- **Easy:** `audit` passes with the flawed package gone, and no new exception to review.
- **Easy:** research installs seven packages fewer.
- **Hard:** until research declares matplotlib, `pyvrp.plotting` raises `ModuleNotFoundError` and
  `pyvrp.show_versions()` raises `PackageNotFoundError`. A run's manifest reads each version with
  `importlib.metadata.version` instead.
- **Hard:** a matplotlib installed by hand (`uv pip install`, `uv run --with`) skips the lockfile and
  the audit, and can bring the flawed pillow back. Declare it instead.
- **Risk:** the environment differs from the one PyVRP declares, so a PyVRP update could need
  matplotlib elsewhere. The test covers loading and a basic solve, not every PyVRP function.

## Alternatives considered

- **Accept the advisory until 2027-01-31,** as [ADR-208] did for parse5 and plist. Rejected: it keeps
  a flawed package that nothing uses, and adds an entry to review.
- **Exclude matplotlib for the whole project** (`exclude-dependencies = ["matplotlib"]`). Rejected:
  on uv 0.12.7 it also drops, with no message, a matplotlib that research declares itself.
- **Build pillow from its fixed commit.** Rejected: every machine and CI would compile it with its
  image libraries, for a package nothing uses.
- **Wait for the release.** Rejected: `audit` is a required check, so every pull request would stay
  blocked until January.

## Revisit when

- **The study draws its first figure.** Declare matplotlib in `src/research/pyproject.toml`, with a
  pillow later than 13.0.0, and delete the exclusion.
- **A PyVRP update fails the test,** or research needs `pyvrp.plotting` or `pyvrp.show_versions()`.
  Do the same.

[ADR-016]: ADR-016-dependency-audit-with-osv-scanner.md
[ADR-208]: ADR-208-take-spring-boot-4-1-4-and-accept-the-parse5-and-plist-advisories-until-2027-01-31.md
[TS-8]: ../architecture/tech_stack.md#8-research-harness
