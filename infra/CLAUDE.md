# Infra

## Rules

- `deploy/compose.dev.yaml`'s header holds the rules for every service in it, those still to come
  included. `just infra-check` fails on most of them; review checks the rest, such as a new core
  setting's line in `src/backend/core/.env.example` and a published port's address line in
  `just dev` ([ADR-151], [ADR-152], [ADR-167]).
- Run Compose by hand only as `docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml`:
  without `-p` it takes `COMPOSE_PROJECT_NAME` from `deploy/.env`, and nothing checks a command
  typed without it ([ADR-169]).
- A step that prepares data goes in `just data`, through the justfile's `data_container`; one the
  stack needs before a service starts is a service it waits on. Neither is a `jobs:` entry or a
  `pre_start` container ([ADR-167] decision 9).
- `check_dev_stack.py` imports only the standard library, since `just infra-check` runs it with
  `uv run --no-project`. Its lint, types and tests borrow the optimizer's dev group, so a change
  there reaches them ([ADR-152]). Its tests feed it Compose's JSON output and need no Docker.
- CI's Compose is unpinned, so a key a new Compose adds can turn `just infra-check` red on an
  unchanged file: add the key to `check_dev_stack.py`'s lists with the rule that reads it
  ([ADR-167]).
- A changed `osrm/beer-sheva.geojson` changes the map's cut: take `israel_tiles_sha256` in the
  justfile again from a clean `just data` run, in the same change. The core reads it too, as the
  service area (FR-320), so it also changes which hand-placed locations the core accepts.
- A moved `geofabrik_extract` needs `israel_extract_sha256` retaken from the new download in the
  same change; [ADR-185] says when it moves. The `osrm` service loads its files at start, so
  restart it after `just data`.
- The fake Esri's stubs are written by hand with invented values, except
  `deploy/wiremock/mappings/demo-day/`, which research's `demo_day` command writes and nobody edits.
  None is copied from an Esri answer: the repository is public ([ADR-200], [ADR-219]).
- ruff enforces Google-style docstrings (`deploy/ruff.toml`); tests are exempt.

## Commands

Run them from the repository root, `uv` through `mise exec --` so the pinned Python and uv run.

| Command | What it does |
|---|---|
| `just infra-check` | ruff, mypy strict and pytest over `deploy/`, then the stack check, which starts the stack in a throwaway project; needs Docker |
| `just infra-format` | ruff format and `ruff check --fix` over `deploy/` |
| `mise exec -- uv run --project src/backend/optimizer --locked --only-dev pytest -q infra/deploy -k <name>` | One test |

[ADR-151]: ../docs/ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md
[ADR-152]: ../docs/ADRs/ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md
[ADR-167]: ../docs/ADRs/ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md
[ADR-169]: ../docs/ADRs/ADR-169-the-stack-check-closes-adr-167s-gaps-and-postgres-runs-as-its-own-user-from-the-start.md
[ADR-185]: ../docs/ADRs/ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md
[ADR-200]: ../docs/ADRs/ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md
[ADR-219]: ../docs/ADRs/ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md
