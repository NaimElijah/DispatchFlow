# Research

The benchmark harness, the disruption simulation and the order generator. Never deployed.
Python 3.14, uv.

It is a primary adapter over the optimizer's application layer ([TS §8]): it calls the
optimizer's code directly, with no HTTP to it and no `core`. The one exception is `seed/`,
`just seed`'s command, which loads a development day through the core's client API ([ADR-221]).

## Layout

Study files are YAML, in `studies/` (NFR-122). Benchmark instances go in the root `data/`, which git
ignores, never here ([ADR-123]).

## How it uses the optimizer

- It depends on `src/backend/optimizer`, package `dispatchflow_optimizer`, as an editable path
  dependency, so it always runs the optimizer's current code.
- It uses the optimizer's `domain`, `application` and solver adapter packages, never
  `adapters/inbound/http`, and builds its own solver registry, which adds the PyVRP adapter in
  `solvers/pyvrp/`. PyVRP and its adapter stay in this project ([ADR-004]).
- After any change to the optimizer's `pyproject.toml`, run `uv lock` here.

## Benchmark rules ([ADR-005])

- Every solver gets the same time limit on the same hardware, and runs alone on it.
- Every run records its seed, the iterations or solutions it reached and the solver versions
  ([NFR-115]), so it can be replayed under that budget.
- Every result is validated and scored by the optimizer's shared validator and objective, never by
  the objective a solver reports about itself.
- In re-optimization, our solver is compared with OR-Tools warm-started from the current plan.
- The CI regression gate uses fixed seeds and a fixed search budget, never a wall-clock limit.
  The equal-time study runs offline.
- Results are reported whether or not our solver wins.
- The solver comparison follows [ADR-091]. Its tests are paired, one-sided Wilcoxon tests. In the
  static study every solver gets 60 seconds and 10 runs per instance, PyVRP and the
  Gehring-Homberger instances included (item 8). The re-optimization study's primary limit is 5
  seconds (item 7), and the scaling study runs 3 times per size. The 30 plans the re-optimization
  study starts from are solved once, by OR-Tools at 60 seconds, and stored (item 2).
- Research instances are exempt from BR-101's plan size ([ADR-091], item 5), as FR-390 exempts them
  from BR-50.
- A crashed study resumes, because the runner skips the results it already holds ([ADR-091], item
  10).
- mutmut runs once over `Problem.validate` before the first measured run. Every surviving mutant
  becomes a test, or is recorded as equivalent with its reason ([ADR-091], item 12).

## Data and provenance

- Data and results derived from pilot data never enter the repository. Only their hash and their
  configuration do (NFR-50, [TS §8]).
- Every run writes its manifest first, so a crashed run still leaves its provenance. It holds the
  commit, the configuration hash, the seeds, the CPU model, the instance type, the `uv` lock hash and
  the package versions ([TS §8], Provenance; [TS §7], Packaging). For the re-optimization study it
  also holds the hash of the 30 solved plans ([ADR-091]).
- Final figures come from scripts, never from a notebook.

## Commands

Run `just` recipes from the repository root, and `uv` from this folder through `mise exec --`, so
the pinned Python and uv run.

| Command | What it does |
|---|---|
| `just research-check` | ruff format check, ruff lint, mypy strict, pytest |
| `just research-format` | ruff format and `ruff check --fix` |
| `mise exec -- uv run --locked pytest tests/test_x.py::test_name` | One test |
| `just seed [YYYY-MM-DD]` | Loads `seed/day.json` into the empty database of the core at `DISPATCHFLOW_CORE_URL`, `http://127.0.0.1:8080` by default |
| `mise exec -- uv run --locked python -m dispatchflow_research.generator --help` | A synthetic day's orders as CSV; write it under the root `data/`, which git ignores. Pass the full `israel-and-palestine-<pin>.osm.pbf`, never the `beer-sheva.osm.pbf` clip: the clip cuts town boundaries, and houses there are dropped silently |
| `mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]` | Re-dates the committed demo day in `demo/` into `data/demo/`, tomorrow in Israel by default, and rewrites the fake Esri's `demo-day/` stubs. `--generate --extract` draws a new day, for tuning only, and `--replace <ref>... --extract` moves a row Esri misses to another house |
| `mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_solve matrix`, or `solve` | Writes the demo day's `matrix.json` from OSRM's `table`, or solves the day with seeds 1 to 10 at 60 s each |

The demo day in `demo/` is committed: change it only through the `demo_day` command, and its
`matrix.json` through `demo_solve matrix`, which a moved point needs again. Then copy its
`orders.csv` over `src/backend/core/src/test/resources/import/demo-day.csv` (`test_demo_day.py`
checks they match) and commit the stubs it writes.

`seed/day.json` is `just seed`'s day, in the shapes of the client API's requests. No check in CI sends
it to a core, so after a change to it, or to a request it uses, run `just seed` against
`just core-run`. It and the demo day hold 82 of the 100 OpenStreetMap features ADR-219 allows, and
the houses `--replace` moved rows away from count too: count before you add a place to either.

Tests are named `test_given_x_when_y_then_z`. Every public module, class and function has a
Google-style docstring, which ruff enforces; tests are exempt.

[ADR-004]: ../../docs/ADRs/ADR-004-pluggable-solver-port.md
[ADR-005]: ../../docs/ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md
[ADR-091]: ../../docs/ADRs/ADR-091-study-design-for-the-solver-comparison.md
[ADR-123]: ../../docs/ADRs/ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md
[ADR-221]: ../../docs/ADRs/ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md
[NFR-115]: ../../docs/requirements/requirements.md#nfr-115
[TS §7]: ../../docs/architecture/tech_stack.md#7-optimization-service-python
[TS §8]: ../../docs/architecture/tech_stack.md#8-research-harness
