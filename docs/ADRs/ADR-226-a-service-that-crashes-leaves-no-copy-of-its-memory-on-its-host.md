# ADR-226: A service that crashes leaves no copy of its memory on its host

- **Status:** Accepted
- **Date:** 2026-12-25

## Context

When a process crashes, Linux can save its whole memory, a core dump. A service's memory holds what it
was working on: customers' names, phones, addresses and coordinates, and the service's own password or
key. We keep personal data out of every log ([NFR-19]) and secrets out of the repository and the logs
([NFR-03]). A dump would hold both, in a folder that neither `just db-reset` nor a retention rule
reaches. [ADR-224] named the risk for OSRM, and the review of [#479][ISSUE-479] found its test runs'
dumps, which held the readable addresses of OSRM's requests.

What was found on 2026-12-25, under Docker Engine 29.10.2 on Windows (WSL 2, Linux 6.18.58), with a
process crashed on purpose in a container of the pinned OSRM image:

- **WSL saves every dump on the Windows side,** in `%LOCALAPPDATA%\Temp\wsl-crashes`, and keeps the
  newest ten. The containers' `/proc/sys/kernel/core_pattern` is `|/wsl-capture-crash …`: the kernel
  hands the dump to a program instead of writing a file.
- **Docker's default limit doesn't stop it, and neither does 0.** With no core-file limit set, which
  leaves a soft one of 0, a dump appeared, and so it did with `--ulimit core=0`. With `--ulimit core=1`
  none did.
- **That is the kernel's own rule.** Its `coredump_pipe` ignores the limit for a dump it hands to a
  program, except a limit of exactly 1, which it takes as "no dump" ([`fs/coredump.c`][COREDUMP]).
- **What `docker exec` starts in the container gets the same limit.** A process may lower its own to 0,
  though, and then leaves a dump again.
- **Java writes a report of its own when it crashes,** `hs_err_pid<n>.log`, whatever the limit is. Not
  the whole memory, but it quotes the texts the crashed thread was working on: a made-up customer's
  name and phone were in one. The core and the fake Esri, WireMock, both left one in their container's
  `/tmp`, and neither did with `-XX:ErrorFile=/dev/null`. The log still named the failing frame.

## Decision

Decided on 25 December 2026.

1. **Every service of `compose.dev.yaml` runs with `ulimits: core: 1`,** in its `*hardening`.
2. **A service that runs Java starts it with `-XX:ErrorFile=/dev/null`:** the core's image for every
   place it runs, and WireMock through its `JAVA_OPTS`. Git ignores such a report wherever a Java
   program run outside a container leaves one, since the repository is public.
3. **`just infra-check` fails on a service without the limit.** Any other number fails, and so does a
   soft limit under a higher hard one, which a process could raise, and a limit given through a
   variable. `ulimits` joins the keys a service may set ([ADR-167]). On the running stack it also reads
   the limit each process of a service has by then and, if one runs Java, its option.
4. **The deployed Compose file does the same** when it is written ([#250][ISSUE-250]). A server's
   Linux often hands its dumps to a program too, and the limit stops a dump written to a file as well:
   1 byte is too small for one. It doesn't stop a third way, a `core_pattern` that starts with `@` and
   sends the dump to a socket, so that server's `core_pattern` is read before the first deployment.

## Consequences

- **Easy:** a crash in the stack leaves nothing of a service's memory to find, protect or delete, with
  nothing for a developer to set up.
- **Hard:** a crash inside native code leaves no dump to debug, and Java no report. The exit code stays,
  such as 139 for a segmentation fault, and so do the last log lines, Java's failing frame among them.
  To look into one, run that image without the limit or the option, on made-up data.
- **Risk:** `tiles` and `osrm` start only in `just dev`, so no check sees one of them lower its own
  limit. Neither did when this was tried.
- **Risk:** this covers the stack alone. The containers of the tests, of `just data` and of `just
  core-run`'s database run without the limit, and so does whatever `just core-run`, `just
  optimizer-run` and `just web-run` start on the laptop itself, which follows that laptop's settings.
  They hold made-up customers and public map data.

## Alternatives considered

- **`core: 0`,** the usual way to say it. It changed nothing here.
- **Keep Java's report,** in the container's `/tmp`, which `just dev-down` deletes with the container.
  On a server the container lives for weeks, and the image is the same.
- **WSL's own setting,** `maxCrashDumpCount` in `.wslconfig`. It sits in each developer's Windows
  profile, where no check of ours can hold it, and it covers no other host.
- **Docker's `default-ulimits` in `daemon.json`.** The same: a setting of each laptop, and it would
  reach every other project on it.
- **Delete the dumps,** in `just dev-down`, say. The data still lies on disk until then, and the folder
  holds other projects' dumps too.

## Revisit when

- a crash can't be explained without its dump; or
- Docker, WSL or the server's Linux changes how it takes a dump; or
- the tests, `just core-run` or `just data` start to read real customers' data.

[ADR-167]: ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md
[ADR-224]: ADR-224-osrm-logs-only-errors-so-no-customers-coordinates-reach-its-log.md
[NFR-03]: ../requirements/requirements.md#nfr-03
[NFR-19]: ../requirements/requirements.md#nfr-19
[COREDUMP]: https://github.com/torvalds/linux/blob/v6.18/fs/coredump.c#L971-L992
[ISSUE-250]: https://github.com/NaimElijah/DispatchFlow/issues/250
[ISSUE-479]: https://github.com/NaimElijah/DispatchFlow/issues/479
