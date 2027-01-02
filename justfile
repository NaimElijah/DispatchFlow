# DispatchFlow's commands. CI runs these same recipes (.github/workflows/ci.yml and secrets.yml),
# so a check that passes here passes there. `just` lists them all.

# Every recipe line runs through `mise exec`, with JAVA_HOME set to mise.toml's Java and its tools
# first on PATH (ADR-182). A tool not yet installed is installed on first use, except in CI, where
# each job installs only its own tools.
set shell := ["mise", "exec", "--", "sh", "-cu"]
set windows-shell := ["mise", "exec", "--", "powershell.exe", "-NoLogo", "-NoProfile", "-Command"]

# mise.toml's `activate_aggressive` puts those tools ahead of the whole PATH (ADR-183).
# A tool version that mise.lock doesn't list fails, rather than being downloaded with no checksum.
export MISE_LOCKED := "1"

# uv runs on the Python mise installs, never one of its own, so the pin holds for both projects and
# the checker alike.
export UV_PYTHON_PREFERENCE := "only-system"
export UV_PYTHON_DOWNLOADS := "never"

mvnw := if os_family() == "windows" { ".\\mvnw.cmd" } else { "./mvnw" }
redocly := "npx --yes @redocly/cli@2.72.1"
# Pinned by digest as well as tag, so a re-pointed tag cannot change what scans the repository.
osv_scanner_image := "ghcr.io/google/osv-scanner:v2.7.0@sha256:4f3b7e2c64b9d38a5febc5a7e4a3dfef1d1362f726dea7a2ef4762b46469fcd0"
# Google's mirror of Maven Central, where the audit resolves the core's parent pom and BOMs. Central
# answers shared CI runners with HTTP 429 now and then, and a parent the scan can't load fails the
# audit (ADR-134).
maven_mirror := "https://maven-central.storage-download.googleapis.com/maven2"
# The checker of the development stack lives outside the two Python projects, so it borrows the
# optimizer's ruff, mypy and pytest from its lockfile's dev group, hashes and every dependency
# pinned, and Dependabot's bumps of that lockfile reach it too (ADR-152). --only-dev installs
# neither the optimizer nor its own dependencies.
infra_tools := "uv run --project src/backend/optimizer --locked --only-dev"
# The map's files, which `just data` builds. Protomaps keeps a daily build for a week but the
# last build of each basemap version for good (https://build-metadata.protomaps.dev/builds.json),
# so the pin names the newest such build, 4.15.1's, and moves only when a newer version's last build
# is kept: a daily pin would stop downloading a week later (ADR-158). The fonts and sprite come
# from a pinned commit of protomaps/basemaps-assets. The fonts' archive and the cut are checked
# against their SHA-256, because a name or a commit pins the address, not the bytes; the cut is
# byte-for-byte reproducible from the same build, region and pmtiles image, so a changed source
# fails the check. GitHub keeps an archive's files but not its compression, so the archive's hash
# can fail on an unchanged commit: then check that its files are the commit's, and retake the hash.
# A moved build, a new pmtiles image or a changed boundary needs the cut's hash taken again from a
# clean run, and a moved fonts commit the archive's, in a committed change: `just name=value data`
# overrides a pin for one run only. The pmtiles image is pinned by digest, because the cut's hash
# depends on its bytes. The Caddy image is the tiles service's, in compose.dev.yaml, and on a tag
# until January as that file's images are (ADR-047): its sh, wget and tar run the steps the
# pmtiles image can't, as it has no shell. The hashes guard the sources, not that image: its own
# sha256sum runs the checks, so the steps trust the Caddy tag, as the tiles service already does.
# The tiles' build and the fonts and sprite commit pair with @protomaps/basemaps, pinned at 5.7.2 in
# src/frontend/packages/map-style/package.json, whose layers read their fields, font stacks and
# sprite names: a bump of either side checks the other. A sprite that gains a `townhall` icon ends
# buildMapStyle's town-hall swap: delete the swap in the same bump.
pmtiles_image := "protomaps/go-pmtiles:v1.31.2@sha256:06574f01f55a78f78f887bc7ebf729a5c093c0d6e17d9876300cfcb0758b59d3"
protomaps_build := "20260811"
israel_tiles_sha256 := "f0c0d38f8473a029be9fd8212c9fb1db5d8c6600335bf9142e1366562fc8f359"
basemaps_assets_commit := "028c18f713baecad011301ff7a69acc39bcc2ae7"
basemaps_assets_sha256 := "57e40e8c512bd8042d0a3a251f19d0d1c8523ad963c666c3c6643bada4dc92d0"
caddy_image := "caddy:2.11.9-alpine"
# The road network OSRM routes on, which `just data` prepares. Geofabrik keeps a daily
# extract for about a week, a first-of-month one for about three months and a first-of-January one
# for years, so the pin names the extract of 1 December 2026, kept through the Alpha's demos, and
# moves once, after 12 January and before 30 January, to 270101 (ADR-185). The download is checked
# against its SHA-256, retaken in the same change as a moved date. osmium-tool has no official
# image, so infra/osrm/Dockerfile builds one from Debian's package at osmium_tool, and tags it with
# that version; a Docker tag can't hold Debian's + or ~, so each becomes _ there. OSRM's image is on
# its tag until January (ADR-047); when it moves to another version, read again what OSRM logs at
# ERROR, which must hold no coordinate (ADR-224).
geofabrik_extract := "261201"
israel_extract_sha256 := "4d219e40f9b9e13d4cfdbec88ad6761e270ac6f64042503b4071d49a40258704"
osmium_tool := "1.18.0-1"
osmium_image_tag := replace_regex(osmium_tool, '[^A-Za-z0-9_.-]', '_')
osrm_image := "ghcr.io/project-osrm/osrm-backend:26.11.0-debian"
# `just data`'s containers fetch and unpack files from outside, so they run as nobody, holding no
# capability and unable to gain one, as the stack's own services do (ADR-019).
data_container := "--rm --user 65534:65534 --cap-drop ALL --security-opt no-new-privileges:true"
# The road network's steps that fetch nothing run with no network at all.
data_offline := data_container + " --network none"

# List every recipe.
default:
    @{{ just_executable() }} --list

# Install the git hooks and every component's dependencies. Run `mise install` first.
setup: hooks-setup core-setup optimizer-setup research-setup web-setup mobile-setup e2e-setup

# Install the git hooks: format, lint and secret scan on staged files, commitlint on messages.
hooks-setup:
    lefthook install

# .gitleaks.toml's rules and accepted findings apply. An inline `gitleaks:allow` counts for nothing.
# git log shows no merge's changes by default, so a merge of two branches is read for what its
# author changed beyond the automatic merge, such as a conflict's resolution, and a merge of more,
# which git can't merge again, for all it changed against its first parent (ADR-183). A finding is
# rotated, never only deleted (NFR-105), and .gitleaksignore then lists its fingerprint.
# Scan the checked-out branch's whole history for secrets, as CI does on every push.
secrets:
    gitleaks git --redact --no-banner --verbose --ignore-gitleaks-allow --log-opts="--full-history --diff-merges=remerge HEAD"
    gitleaks git --redact --no-banner --verbose --ignore-gitleaks-allow --log-opts="--min-parents=3 --diff-merges=first-parent HEAD"

# CI checks each pull request's title with this, and the commit-msg hook's script runs the same
# command, so a path git names reaches commitlint untouched. It skips pnpm's check that
# src/frontend's packages are current, which a merge that changes them would fail.
# Check a commit message or PR title in a file: Conventional Commit, first line under 72 characters.
commit-message-check file:
    pnpm --config.verify-deps-before-run=false --dir src/frontend exec commitlint --edit "{{ file }}"

# Needs Docker for the core's integration tests, the audit and the development stack. A pull
# request's title is CI's check alone: there is none to check here.
# Run every check that CI runs, but the pull request title's. Needs Docker.
check: core-check optimizer-check research-check web-check mobile-check e2e-check contracts-check audit infra-check secrets

# Reformat every component's code.
format: core-format optimizer-format research-format web-format mobile-format e2e-format infra-format

# Regenerate the code built from the contracts, which is never committed: the core's interfaces and
# models and its optimizer client, which every core build generates too, the apps' client types, which
# web-setup and web-check generate too, and the optimizer's models, which optimizer-setup,
# optimizer-check and optimizer-run generate too (ADR-043, ADR-160, ADR-161, ADR-195).
[doc("Regenerate the code built from the contracts")]
gen: core-gen web-gen optimizer-gen

# --- backend/core: Java 25, Spring Boot, Maven ---

[working-directory('src/backend/core')]
core-setup:
    {{ mvnw }} -B -ntp dependency:go-offline

# Format check, unit tests, and integration tests against a PostgreSQL container.
[working-directory('src/backend/core')]
core-check:
    {{ mvnw }} -B -ntp verify

[working-directory('src/backend/core')]
core-format:
    {{ mvnw }} -B -ntp spotless:apply

# Generate the core's Spring interfaces and models from the client API's contract, and its optimizer
# client from the optimization API's, into target/generated-sources, running the generator's two
# executions alone, so an unformatted file elsewhere doesn't stop them.
[doc("Generate the core's interfaces and models, and its optimizer client, from the two contracts")]
[working-directory('src/backend/core')]
core-gen:
    {{ mvnw }} -B -ntp org.openapitools:openapi-generator-maven-plugin:generate@client-api org.openapitools:openapi-generator-maven-plugin:generate@optimization-api

# The console is readable text with each request's trace ID, and the JSON lines go to logs/core.log
# at the repository's root (ADR-164). A variable, not an argument, carries the path, so neither
# PowerShell nor the Maven plugin splits a path that holds a space.
# Start the core on 127.0.0.1:8080, dev profile, on a throwaway PostgreSQL. Needs Docker.
[working-directory('src/backend/core')]
[env("LOGGING_FILE_NAME", justfile_directory() / "logs" / "core.log")]
core-run:
    {{ mvnw }} -B -ntp spring-boot:test-run

# Run the jar's schema-draft command, which builds only the data source and JPA, under its own
# profile, so no use case or stand-in has to exist (ADR-162).
[doc("Write the DDL Hibernate would generate to target/schema-draft.sql, a migration's draft; no database")]
[working-directory('src/backend/core')]
core-schema-draft:
    {{ mvnw }} -B -ntp spring-boot:run "-Dspring-boot.run.arguments=schema-draft"

# --- backend/optimizer: Python, FastAPI, uv ---

[working-directory('src/backend/optimizer')]
optimizer-setup: && optimizer-gen
    uv sync --locked

# pyproject.toml's [tool.datamodel-codegen] holds the options. The models are never committed
# (ADR-195).
# Generate the HTTP adapter's Pydantic models from the optimization API's contract.
[working-directory('src/backend/optimizer')]
optimizer-gen:
    uv run --locked datamodel-codegen --input ../../../contracts/optimization-api/v1/openapi.yaml --output src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py

# Generate the models first, then format check, lint, strict type check, import-linter and tests.
[working-directory('src/backend/optimizer')]
optimizer-check: optimizer-gen
    uv run --locked ruff format --check .
    uv run --locked ruff check .
    uv run --locked mypy src tests
    uv run --locked lint-imports
    uv run --locked pytest

[working-directory('src/backend/optimizer')]
optimizer-format:
    uv run --locked ruff format .
    uv run --locked ruff check --fix .

# The console is readable text with each request's trace ID, and the JSON lines go to
# logs/optimizer.log at the repository's root; the reloader's own few lines stay uvicorn's text
# (ADR-164).
# Start the optimizer on port 8000, reloading on every change.
[working-directory('src/backend/optimizer')]
[env("DISPATCHFLOW_LOG_FORMAT", "console")]
[env("DISPATCHFLOW_LOG_FILE", justfile_directory() / "logs" / "optimizer.log")]
optimizer-run: optimizer-gen
    uv run --locked uvicorn dispatchflow_optimizer.adapters.inbound.http.app:create_app --factory --reload

# --- research: Python, uv; never deployed ---

[working-directory('src/research')]
research-setup:
    uv sync --locked

# Format check, lint, strict type check and tests.
[working-directory('src/research')]
research-check:
    uv run --locked ruff format --check .
    uv run --locked ruff check .
    uv run --locked mypy src tests
    uv run --locked pytest

[working-directory('src/research')]
research-format:
    uv run --locked ruff format .
    uv run --locked ruff check --fix .

# --- frontend/web: React, TypeScript, Vite; the pnpm workspace in src/frontend ---

# Install the web app's and the shared packages' dependencies from the workspace lockfile, then
# generate the client's types, so the editor and every check see them.
[doc("Install the web app's and the shared packages' dependencies, then generate the client's types")]
[working-directory('src/frontend')]
web-setup: && web-gen
    pnpm ci

# Generate the client's types first (ADR-144 decision 6), then lint, format check, tests and a
# production build, in the web app and every shared package.
[doc("Generate the client's types, then lint, format-check, test and build the web app and its packages")]
[working-directory('src/frontend')]
web-check: web-gen
    pnpm -r run lint
    pnpm -r run format:check
    pnpm -r run test
    pnpm -r run build

[working-directory('src/frontend')]
web-format:
    pnpm -r run format

# Generate @dispatchflow/api-client's types from the client API's contract, which is never
# committed (ADR-161).
[doc("Generate the apps' client types from the client API's contract")]
[working-directory('src/frontend')]
web-gen:
    pnpm --filter @dispatchflow/api-client run gen

# Start the web app's dev server.
[working-directory('src/frontend')]
web-run:
    pnpm --filter dispatchflow-web run dev

# --- frontend/mobile: React Native, Expo, npm ---

[working-directory('src/frontend/mobile')]
mobile-setup:
    npm ci

# Lint, format check, type check, tests and a web export.
[working-directory('src/frontend/mobile')]
mobile-check:
    npm run lint
    npm run format:check
    npm run typecheck
    npm test
    npm run build

[working-directory('src/frontend/mobile')]
mobile-format:
    npm run format

# Start Expo's dev server for phones and the browser.
[working-directory('src/frontend/mobile')]
mobile-run:
    npm start

# --- tests/e2e: the browser tests, Playwright, npm ---

# Install Playwright and the Chromium its version names, which is downloaded again only when that
# version moves. It is the headless one alone, which is all the tests run. On Linux, which only CI
# runs, Chromium also needs the system's libraries, which --with-deps installs as root.
[doc("Install the browser tests' dependencies and their headless Chromium")]
[working-directory('tests/e2e')]
e2e-setup:
    npm ci
    npx --no-install playwright install {{ if os() == "linux" { "--with-deps" } else { "" } }} --only-shell chromium

# Format check, strict type check, then the web app's production build in Chromium: the map under
# the Content Security Policy (ADR-232). It runs the `map` project by name, since the demo's suite,
# once #259 is built, needs a running stack. Needs no Docker, no `just data` and no network.
[doc("Check the browser tests, then run the map's on the web app's production build")]
[working-directory('tests/e2e')]
e2e-check: web-gen
    npm run format:check
    npm run typecheck
    pnpm --dir ../../src/frontend/web run build
    npm run test:map

[working-directory('tests/e2e')]
e2e-format:
    npm run format

# --- contracts and dependencies ---

# Lint both OpenAPI contracts.
[working-directory('contracts')]
contracts-check:
    {{ redocly }} lint

# --- infra: the development stack, infra/deploy/compose.dev.yaml ---

# The stack's project is `dispatchflow`, the file's own name, so every checkout and worktree of the
# repository runs the one stack and its one database (ADR-156). It is named with -p, so a
# COMPOSE_PROJECT_NAME in infra/deploy/.env can't move the stack onto another project's network,
# where that project's containers would reach the core (ADR-169). The `data` profile holds the
# services whose files git ignores, tiles and osrm; `just infra-check` starts none of them, and
# check_dev_stack.py's DEV_PROFILES holds the same name.
dev_stack := "docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml --profile data"
dev_env := justfile_directory() / "infra/deploy/.env"

# Build and start the whole stack, wait until every service is healthy and the migrate step has
# finished, print where each one listens, then watch: an edit to the web app, the shared web packages
# or the optimizer reloads in its container (ADR-151, ADR-156). Ctrl+C stops only the watch, which
# just then reports as a failed recipe, and leaves the stack running. A change to the core, or to
# the client API's contract in contracts/client-api/v1/ or the optimization API's in
# contracts/optimization-api/v1/, needs Ctrl+C and `just dev` again: the watch rebuilds the
# optimizer for the second, and never the core. Needs Docker.
[doc("Start the whole development stack, healthy, then reload edits until Ctrl+C")]
dev: _dev-env _dev-data
    {{ dev_stack }} up --build --wait
    @echo "Web app:    http://$({{ dev_stack }} port web 5173)"
    @echo "Core:       http://$({{ dev_stack }} port core 8080)"
    @echo "Optimizer:  http://$({{ dev_stack }} port optimizer 8000)"
    @echo "Fake Esri:  http://$({{ dev_stack }} port wiremock 8089)"
    @echo "Tiles:      http://$({{ dev_stack }} port tiles 8090)"
    @echo "OSRM:       http://$({{ dev_stack }} port osrm 5000)"
    @echo "PostgreSQL: $({{ dev_stack }} port postgres 5432)"
    @echo "Watching for edits. Ctrl+C stops only the watch, and just reports it as a failed recipe."
    @echo "Stop it before just dev-down, or a lockfile or manifest change starts a service again."
    {{ dev_stack }} watch --no-up

# Stop the stack and remove its containers. Its database stays for the next `just dev`. Stop the
# watch first: one left running rebuilds and starts a service again when a file that a rebuild rule
# of compose.dev.yaml watches changes, such as a lockfile.
[doc("Stop the development stack, keeping its database")]
dev-down: _dev-env
    {{ dev_stack }} down

# Stop the stack and delete its database, every row of local data with it, so the next `just dev`
# migrates an empty one and creates the roles again, as a password changed in infra/deploy/.env
# needs. It is the only volume the stack creates, which `just infra-check` holds it to, and every
# checkout shares it. Asks first, before the .env check; `just --yes db-reset` doesn't ask.
[confirm("This deletes the dev stack's database, which every checkout of this repository shares, and all its data. Continue? [y/N]")]
[doc("Stop the development stack and delete its database")]
db-reset: _dev-env
    {{ dev_stack }} down --volumes

# Give the core that `just dev` or `just core-run` started a day to plan: a depot, 5 vehicles with
# their drivers on the date's roster, and 20 customers in Be'er Sheva with an order each, through
# the client API (ADR-221). It stops before it writes when the core holds a depot, a vehicle, a
# driver or an order on the date, or too few Driver accounts with no driver record. A database takes
# one seeded day, since the seed gives every seeded Driver account its one driver record. So never
# seed the demo's database: the demo enters its own fleet, and starts from `just db-reset`. Run it
# with the fake geocoder: the real one may be asked, and paid, for a customer before the seed places
# it (ADR-200). The date's pattern keeps anything but a date out of the shell.
[doc("Load a day to plan into the running core's empty database: tomorrow in Israel, or YYYY-MM-DD")]
[working-directory('src/research')]
[arg("date", pattern='(\d{4}-\d{2}-\d{2})?')]
seed date="":
    uv run --locked python -m dispatchflow_research.seed.load_day {{ date }}

# On a clean clone data/osrm/ holds no road network, so the osrm service would never turn healthy and
# `up --wait` would fail with no hint. BUILD is written last, after every step of `just data` passed,
# and names the extract and the OSRM image that prepared the files: after either pin moves, the
# files on disk are stale, and every laptop must route on the same roads (ADR-185).
osrm_build_file := justfile_directory() / "data/osrm/BUILD"

_dev-data:
    @{{ if path_exists(osrm_build_file) != "true" { error("data/osrm/ holds no road network: run just data first, which downloads and prepares it") } else if read(osrm_build_file) !~ ('(?m)^geofabrik-extract=israel-and-palestine-' + geofabrik_extract + '\.osm\.pbf\r?$') { error("data/osrm/ was prepared from another geofabrik_extract: run just data again, then restart osrm") } else if read(osrm_build_file) !~ ('(?m)^osrm-image=' + replace(osrm_image, '.', '\.') + '\r?$') { error("data/osrm/ was prepared by another osrm_image: run just data again, then restart osrm") } else { "" } }}

# Every Compose command reads infra/deploy/.env's passwords, so stop with the fix before Compose
# stops with its own message.
_dev-env:
    @{{ if path_exists(dev_env) == "true" { "" } else { error("infra/deploy/.env is missing: copy infra/deploy/.env.example to infra/deploy/.env and fill in its three passwords") } }}

# Format check, lint, strict type check and tests of the checker; then check that the stack's file
# publishes every port on 127.0.0.1 and gives each service only its own secrets, and start every
# service under no profile in a throwaway project with no port on the host, check it, and remove it.
# Check the development stack's checker and its file, then start and check the stack. Needs Docker.
infra-check:
    {{ infra_tools }} ruff format --check infra/deploy
    {{ infra_tools }} ruff check infra/deploy
    {{ infra_tools }} mypy --strict infra/deploy
    {{ infra_tools }} pytest -q infra/deploy
    uv run --no-project --python 3.14 infra/deploy/check_dev_stack.py --live

infra-format:
    {{ infra_tools }} ruff format infra/deploy
    {{ infra_tools }} ruff check --fix infra/deploy

# --- data: the files the development stack serves, in data/, which git ignores ---

# Build the files compose.dev.yaml's data services serve: the map's into data/tiles/ for tiles, and
# the road network's into data/osrm/ for osrm. First the map: Be'er Sheva's tiles,
# cut from Protomaps' build to infra/osrm/beer-sheva.geojson, the style's fonts and its light
# sprite, and BUILD, which names their sources, hashes and licences. Each step runs in a container,
# so the recipe is the same on Windows and macOS (NFR-208). Needs Docker Desktop and the network. A
# native Linux Docker is untested: its bind mount keeps the host's owner, so the containers' user,
# nobody, may be unable to write to data/, and the first step then fails before it writes anything.
# Steps 1-3 write .part files, and only step 3 swaps them in, after every check passed, so a failed
# fetch, cut or check leaves the served tiles and their BUILD as they were. A failure part way
# through step 3's swap leaves the old BUILD beside files that are missing or new: run the recipe
# again. A failure in steps 4-7 leaves data/osrm/ as it was, and one part way through step 8's swap
# leaves no BUILD, so `just dev` refuses the folder; both keep the tiles step 3 already swapped in.
# The cut goes to data/tiles-cut/, which the service doesn't serve, and its step mounts nothing else
# of data/, so an unchecked cut is never served and the pmtiles image can't reach the files beside
# it.
#   1. Remove a failed run's .part files, make the two folders if they are missing, fetch the
#      fonts' archive, check its hash, and copy the fonts and sprite with links resolved: the
#      tiles service follows a link anywhere in its container, so data/tiles/ holds none.
#   2. Cut the tiles into data/tiles-cut/.
#   3. Check the cut's hash, or remove every .part file and stop; then move the three into
#      data/tiles/ and write BUILD last, so it names what is there. data/ is one mount, so each
#      move is a rename.
# Then the road network, which OSRM prepares in data/osrm-build/ and step 8 moves into data/osrm/:
#   4. Build the osmium image, which Docker caches.
#   5. Empty data/osrm-build/ and remove any extract's .part file, then download the pinned extract
#      into data/osm/ and check its hash, unless the file there already has it; a failed download
#      or hash removes the download, and names the pin to move. A checked download replaces any
#      older extract of Israel and Palestine, and leaves every other file in data/osm/.
#   6. Clip it to infra/osrm/beer-sheva.geojson with osmium.
#   7. Prepare the clip for contraction hierarchies with OSRM's car profile, in two steps.
#   8. Keep the clip as data/osm/beer-sheva.osm.pbf, for a look at the roads OSRM routes on,
#      replace data/osrm/'s files with the prepared ones, and write BUILD last. A running osrm
#      service keeps what it loaded until it restarts, so the recipe ends by printing the command
#      that restarts it.
# Steps 6 to 8 fetch nothing, so they run with no network.
# A hash that doesn't match is printed, so a pin that moved on purpose can be retaken from it.
[doc("Build the map's tiles and OSRM's road network into data/, from sources checked by hash")]
data: _data-pins
    docker run {{ data_container }} -v "{{ justfile_directory() }}/data:/data" --entrypoint sh {{ caddy_image }} -c 'set -eo pipefail; rm -rf /data/tiles/fonts.part /data/tiles/sprites.part /data/tiles-cut/israel.pmtiles.part; mkdir -p /data/tiles /data/tiles-cut; wget -q -O /tmp/assets.tar.gz https://codeload.github.com/protomaps/basemaps-assets/tar.gz/{{ basemaps_assets_commit }}; h=$(sha256sum /tmp/assets.tar.gz | cut -c1-64); [ $h = {{ basemaps_assets_sha256 }} ] || { echo the fonts archive has sha256 $h, not basemaps_assets_sha256: a moved commit needs it retaken >&2; exit 1; }; tar -xzf /tmp/assets.tar.gz -C /tmp; mkdir /data/tiles/sprites.part; cp -RL /tmp/basemaps-assets-{{ basemaps_assets_commit }}/fonts /data/tiles/fonts.part; cp -L /tmp/basemaps-assets-{{ basemaps_assets_commit }}/sprites/v4/light* /data/tiles/sprites.part/'
    docker run {{ data_container }} -v "{{ justfile_directory() }}/infra/osrm:/region:ro" -v "{{ justfile_directory() }}/data/tiles-cut:/cut" {{ pmtiles_image }} extract https://build.protomaps.com/{{ protomaps_build }}.pmtiles /cut/israel.pmtiles.part --region=/region/beer-sheva.geojson --quiet
    docker run {{ data_container }} -v "{{ justfile_directory() }}/data:/data" --entrypoint sh {{ caddy_image }} -c 'set -eo pipefail; h=$(sha256sum /data/tiles-cut/israel.pmtiles.part | cut -c1-64); [ $h = {{ israel_tiles_sha256 }} ] || { rm -rf /data/tiles/fonts.part /data/tiles/sprites.part /data/tiles-cut/israel.pmtiles.part; echo the cut tiles have sha256 $h, not israel_tiles_sha256: a moved build, boundary or pmtiles image needs it retaken >&2; exit 1; }; rm -rf /data/tiles/fonts /data/tiles/sprites; mv /data/tiles/fonts.part /data/tiles/fonts; mv /data/tiles/sprites.part /data/tiles/sprites; mv /data/tiles-cut/israel.pmtiles.part /data/tiles/israel.pmtiles; printf protomaps-build={{ protomaps_build }}\\nisrael-tiles-sha256={{ israel_tiles_sha256 }}\\nbasemaps-assets={{ basemaps_assets_commit }}\\nbasemaps-assets-sha256={{ basemaps_assets_sha256 }}\\nsprites-licence=MIT,derived-from-tangrams/icons\\nfonts-licence=OFL-1.1,see-fonts/OFL.txt\\n > /data/tiles/BUILD'
    docker build -q -t dispatchflow-osmium:{{ osmium_image_tag }} --build-arg OSMIUM_TOOL={{ osmium_tool }} "{{ justfile_directory() }}/infra/osrm"
    docker run {{ data_container }} -v "{{ justfile_directory() }}/data:/data" --entrypoint sh {{ caddy_image }} -c 'set -eo pipefail; rm -rf /data/osrm-build; mkdir -p /data/osm /data/osrm /data/osrm-build; find /data/osm -name israel-and-palestine-\*.osm.pbf.part -delete; f=/data/osm/israel-and-palestine-{{ geofabrik_extract }}.osm.pbf; if [ -f $f ] && [ $(sha256sum $f | cut -c1-64) = {{ israel_extract_sha256 }} ]; then exit 0; fi; wget -q -O $f.part https://download.geofabrik.de/asia/israel-and-palestine/israel-and-palestine-{{ geofabrik_extract }}.osm.pbf || { rm -f $f.part; echo the download of geofabrik_extract {{ geofabrik_extract }} failed: if the error above is a 404, Geofabrik no longer keeps it, so move the pin to a kept first-of-month extract and retake israel_extract_sha256 >&2; exit 1; }; h=$(sha256sum $f.part | cut -c1-64); [ $h = {{ israel_extract_sha256 }} ] || { rm -f $f.part; echo the extract has sha256 $h, not israel_extract_sha256: a moved geofabrik_extract needs it retaken >&2; exit 1; }; find /data/osm -name israel-and-palestine-\*.osm.pbf ! -path $f -delete; mv $f.part $f'
    docker run {{ data_offline }} -v "{{ justfile_directory() }}/infra/osrm:/region:ro" -v "{{ justfile_directory() }}/data/osm:/osm:ro" -v "{{ justfile_directory() }}/data/osrm-build:/build" dispatchflow-osmium:{{ osmium_image_tag }} extract --polygon /region/beer-sheva.geojson --no-progress -o /build/beer-sheva.osm.pbf /osm/israel-and-palestine-{{ geofabrik_extract }}.osm.pbf
    docker run {{ data_offline }} -v "{{ justfile_directory() }}/data/osrm-build:/build" {{ osrm_image }} osrm-extract -p /opt/car.lua /build/beer-sheva.osm.pbf
    docker run {{ data_offline }} -v "{{ justfile_directory() }}/data/osrm-build:/build" {{ osrm_image }} osrm-contract /build/beer-sheva.osrm
    docker run {{ data_offline }} -v "{{ justfile_directory() }}/data:/data" --entrypoint sh {{ caddy_image }} -c 'set -eo pipefail; mv /data/osrm-build/beer-sheva.osm.pbf /data/osm/beer-sheva.osm.pbf; find /data/osrm -mindepth 1 -delete; mv /data/osrm-build/* /data/osrm/; rmdir /data/osrm-build; printf geofabrik-extract=israel-and-palestine-{{ geofabrik_extract }}.osm.pbf\\nisrael-extract-sha256={{ israel_extract_sha256 }}\\nboundary=infra/osrm/beer-sheva.geojson\\nosmium-tool={{ osmium_tool }}\\nosrm-image={{ osrm_image }}\\nprofile=car\\nalgorithm=ch\\nlicence=ODbL-1.0,OpenStreetMap-contributors\\n > /data/osrm/BUILD'
    @echo "Restart osrm to load the new road network: {{ dev_stack }} restart osrm"

# The pins are pasted into the steps' shell commands, and `just name=value data` overrides them, so
# each must match its own shape before any step runs. This catches a mistyped override; it guards
# nothing from the person typing the command, who can also override data_container or skip this
# recipe with --no-deps.
_data-pins:
    @{{ if protomaps_build =~ '^[0-9]{8}$' { "" } else { error("protomaps_build must be a build date, eight digits") } }}
    @{{ if israel_tiles_sha256 =~ '^[0-9a-f]{64}$' { "" } else { error("israel_tiles_sha256 must be 64 lowercase hex digits") } }}
    @{{ if basemaps_assets_commit =~ '^[0-9a-f]{40}$' { "" } else { error("basemaps_assets_commit must be a full commit, 40 lowercase hex digits") } }}
    @{{ if basemaps_assets_sha256 =~ '^[0-9a-f]{64}$' { "" } else { error("basemaps_assets_sha256 must be 64 lowercase hex digits") } }}
    @{{ if pmtiles_image =~ '^[a-z0-9][a-z0-9./_-]*:[A-Za-z0-9._-]+@sha256:[0-9a-f]{64}$' { "" } else { error("pmtiles_image must be name:tag@sha256:digest") } }}
    @{{ if caddy_image =~ '^[a-z0-9][a-z0-9./_-]*:[A-Za-z0-9._-]+$' { "" } else { error("caddy_image must be name:tag") } }}
    @{{ if geofabrik_extract =~ '^[0-9]{6}$' { "" } else { error("geofabrik_extract must be an extract's date, six digits") } }}
    @{{ if israel_extract_sha256 =~ '^[0-9a-f]{64}$' { "" } else { error("israel_extract_sha256 must be 64 lowercase hex digits") } }}
    @{{ if osmium_tool =~ '^[0-9][0-9A-Za-z.+~-]*$' { "" } else { error("osmium_tool must be a Debian package version") } }}
    @{{ if osrm_image =~ '^[a-z0-9][a-z0-9./_-]*:[A-Za-z0-9._-]+$' { "" } else { error("osrm_image must be name:tag") } }}

# Scan every lockfile and the pom for known vulnerabilities. Needs Docker.
audit:
    docker run --rm -v "{{ justfile_directory() }}:/src:ro" {{ osv_scanner_image }} scan source --maven-registry "{{ maven_mirror }}" -r /src
