# ADR-169: The stack's check closes ADR-167's gaps, and postgres runs as its own user from the start

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

[ADR-167] made the dev stack's check, `infra/deploy/check_dev_stack.py`, allow only the Compose keys
a rule reads. Its Risk section left six gaps for later, each a way past [ADR-019] (no root),
[ADR-140] decision 4 (nothing reachable off the laptop) or [NFR-209] (company and personal data
stay in Israel):

- **A service's settings on the default network.** An alias such as `postgres` would let a second
  container answer for the database, and take the owner's password from `migrate`. A fixed address,
  or `driver_opts` on a service's own attachment, was read by no rule either.
- **The default network's name.** Compose joins a network that already exists under the name it is
  given, another project's included, whose containers could then reach the core.
- **Logging drivers.** `gelf`, `syslog` or a cloud's driver sends every line to a server, and a line
  may carry company or personal data.
- **`include` and `extends`.** Compose resolves both before the check reads the file, so their keys
  pass as the file's own, and a remote file can change after CI read it.
- **postgres's health check ran as root.** postgres set no `user:`, so the container started as
  root. Its entrypoint drops only the server process to the `postgres` user, so the health check,
  and any `docker compose exec`, ran as root. Measured with `postgres:18.7`: started that way, the
  main process runs as uid 999 and an exec as uid 0. The live check read only each main process.
  postgres also kept Docker's default capabilities, which its entrypoint needed to hand its data
  folder over.
- **An `image` given through a variable.** A developer's own `.env` could swap the image, and so the
  user a service with no `user:` runs as.

The review of the first fix found three more ways onto another network, and holes in the first
rules:

- `network_mode: bridge`, or another network's name, takes a service off Compose's default
  network, and no rule read it.
- `just dev` named no project, so a `COMPOSE_PROJECT_NAME` in a developer's `infra/deploy/.env`
  renamed it, and its default network with it.
- The static check resolved the file under its own name, `dispatchflow`, so a default network the
  file pinned to `dispatchflow_default` looked like the project's own.
- A quoted, flow-style, indented, merged or escaped `include` or `extends` key passed a rule that
  read only the plain spelling.
- A service that named no logging driver passed as `json-file`, though Docker then uses the
  daemon's default, which a laptop's `daemon.json` may set.
- Only services built here were held to dropping every capability.

The image's `postgres` user is uid 999 in gid 999, and its `/var/lib/postgresql` and
`/var/run/postgresql` are that user's, and writable by any user. Started as that user, the
entrypoint skips the hand-over and runs the same steps, `initdb` and the init scripts as before.

## Decision

Decided on 2 December 2026.

1. **The stack keeps to Compose's default network, under the project's own name.**
   - No service sets anything on it.
   - No service sets a `network_mode` but `none`.
   - The static check resolves the file under a project of its own, `dispatchflow-check-static`, so
     a name the file fixes shows as one past it. The file as written is read too, where a name given
     through a variable shows.
2. **`just dev` runs under `-p dispatchflow`,** named outright in the root justfile's `dev_stack`,
   and the check fails on a `dev_stack` that doesn't name it.
3. **Every service names its logging driver: `json-file`, `local` or `none`.** None of them sends a
   line off the laptop.
4. **No line but a comment names `include` or `extends`,** in any spelling. No such line writes a
   `\x`, `\u` or `\U` escape, or ends with `\`, either of which could spell one inside quotes. The
   rule reads the file's text, since neither survives into Compose's output. It fails closed: a
   value that names either word is refused too, and the file has none.
5. **postgres runs as its image's `postgres` user from the start,** `user: "999:999"`, and takes the
   file's `*hardening`: no capability, no new privileges. Every service drops every capability, and
   the check now holds each one to it, not only those built here.
6. **The live check reads the user an exec runs as,** by reading `/proc/self/status` through
   `docker compose exec`, and fails when it is root or in root's group, as it does for each main
   process. A health check runs as that same user, the container's. A unit test drives the check
   with a root exec and sees it fail.
7. **`image` and `logging` join the settings the file as written must give outright.**

This extends [ADR-167]. It decides no new protection: each rule holds the file to [ADR-019],
[ADR-140] decision 4 and [NFR-209].

## Consequences

- **Easy:**
  - No process in the stack runs as root, a health check included, and no service holds a
    capability.
  - A developer's `.env` can't change the image a service runs, or the project `just dev` joins.
- **Hard:**
  - Each of these needs this ADR reopened:
    - a log shipper;
    - a second network, a `network_mode` or a fixed address;
    - composing the file from parts;
    - a command or value that names `include` or `extends`.
  - postgres's uid and gid are written in the file. If a new image moved its `postgres` user, the
    server would still run as 999, which the entrypoint's `nss_wrapper` names. Nothing would flag
    the move, and the stack would still run as no root.
- **Cost:**
  - Six rules, a live step, a justfile flag and 49 new test cases.
  - Two settings on postgres.
- **Risk:**
  - **A developer's existing database volume.** One made before this change keeps working. Its
    data folder is already the `postgres` user's, since the entrypoint handed it over on every
    start. The `18` folder above it stays root's, which nothing started as 999 needs to change.
  - **A volume made some other way.** One whose data folder root owns would fail to start, and
    `just db-reset` rebuilds it.
  - **Compose run by hand.** `docker compose -f infra/deploy/compose.dev.yaml` without
    `-p dispatchflow` still takes `COMPOSE_PROJECT_NAME` from `infra/deploy/.env`. The commands the
    README and `src/backend/CLAUDE.md` give name `-p dispatchflow`, and nothing checks one typed
    without it.
  - **CI's Compose is unpinned,** as [ADR-167] records.

## Alternatives considered

- **Parsing the YAML to find `include` and `extends` as keys.** Rejected:
  - the check runs with no dependency (`uv run --no-project`);
  - Python's standard library reads no YAML;
  - a word match outside comments fails closed, and the file never needs either word.
- **Leaving postgres started as root and refusing only its health check.** Rejected: any `docker
  compose exec` into it would still be root, and the root entrypoint needs capabilities the server
  doesn't.
- **Allowing a list of log drivers that stay in Israel.** Rejected: no log shipper exists in the dev
  stack, and a driver's destination is its options, which the check can't judge.
- **Reading every process in each container live,** not just the main one and an exec. Rejected for
  now: with every service started as its final user, no other process can be more privileged than
  those two.

## Revisit when

- The stack needs a log shipper or a second network, for a future observability service.
- The `postgres` image changes its user's uid or gid.
- A service needs to start as root and drop privileges itself, as postgres's entrypoint can.
- A service's command needs the word `include` or `extends`.

[ADR-019]: ADR-019-container-images-run-as-non-root.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-167]: ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md
[NFR-209]: ../requirements/requirements.md#nfr-209
