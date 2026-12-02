# ADR-169: The stack's check closes ADR-167's gaps, and postgres runs as its own user from the start

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

[ADR-167] made the dev stack's check, `infra/deploy/check_dev_stack.py`, allow only the Compose keys
a rule reads. Its Risk section left six gaps for later, each a way past [ADR-019] (no root),
[ADR-140] decision 4 (nothing reachable off the laptop) or NFR-209 (company and personal data stay
in Israel):

- **A service's settings on the default network.** An alias such as `postgres` would let a second
  container answer for the database, and take the owner's password from `migrate`. A fixed address
  or the network's `driver_opts` was read by no rule either.
- **The default network's name.** Compose joins a network that already exists under the name it is
  given, another project's included, whose containers could then reach the core.
- **Logging drivers.** `gelf`, `syslog` or a cloud's driver sends every line to a server, and a line
  may carry company or personal data.
- **`include` and `extends`.** Compose resolves both before the check reads the file, so their keys
  pass as the file's own, and a remote file can change after CI read it.
- **postgres's health check ran as root.** postgres set no `user:`, so the container started as
  root. Its entrypoint drops only the server process to the `postgres` user, so the health check,
  and any `docker compose exec`, ran as root. The live check reads only each main process. postgres
  also kept Docker's default capabilities, which its entrypoint needed to hand its data folder over.
- **An `image` given through a variable.** A developer's own `.env` could swap the image, and so the
  user a service with no `user:` runs as.

The image's `postgres` user is uid 999 in gid 999, and its data folder, `/var/lib/postgresql`, is
that user's, as is `/var/run/postgresql`. Started as that user, the entrypoint skips the hand-over
and runs the same steps.

## Decision

Decided on 2 December 2026.

1. **A service sets nothing on the default network,** and the default keeps the project's own name,
   `<name>_default`. The file as written is read too, where a name given through a variable shows.
2. **A service logs only through Docker's own files,** the `json-file` or `local` driver.
3. **The file uses neither `include` nor `extends`.** The check reads the file's text for both,
   since neither survives into Compose's output.
4. **postgres runs as its image's `postgres` user from the start,** `user: "999:999"`, and takes the
   file's `*hardening`: no capability, no new privileges. Every service now drops every
   capability.
5. **The live check reads the user an exec runs as,** by reading `/proc/self/status` through
   `docker compose exec`, and fails when it is root or in root's group, as it does for each main
   process. A health check runs as that same user.
6. **`image` and `logging` join the settings the file as written must give outright.**

This extends [ADR-167]. It decides no new protection: each rule holds the file to [ADR-019],
[ADR-140] decision 4 and NFR-209.

## Consequences

- **Easy:**
  - No process in the stack runs as root, a health check included, and no service holds a
    capability.
  - A developer's `.env` can't change what image a service runs.
- **Hard:**
  - A log shipper, a second network, a fixed address, or composing the file from parts, each
    needs this ADR reopened.
  - postgres's uid and gid are written in the file. A new image whose `postgres` user changes them
    fails the live check, which then names the fix.
- **Cost:**
  - Four rules and a live step in the checker, and their tests.
  - Two settings on postgres.
- **Risk:**
  - **A developer's existing database volume.** One made before this change is already the
    `postgres` user's, since the entrypoint handed it over then, so it keeps working.
  - **A volume made some other way.** One owned by root would fail to start, and `just db-reset`
    rebuilds it.

## Alternatives considered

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

[ADR-019]: ADR-019-container-images-run-as-non-root.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-167]: ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md
