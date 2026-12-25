# ADR-167: The stack's check allows only the Compose keys a rule reads, and checks every id a container runs as

- **Status:** Accepted; extended by ADR-169 and ADR-226
- **Date:** 2026-12-02

## Context

`infra/deploy/check_dev_stack.py` is what holds the dev stack's Compose file to [ADR-019]: no
container runs as root, none is privileged, and none reaches the host or the laptop's network
([ADR-140] decision 4). [ADR-152] decision 4 made it check what its docstring claims, and [ADR-156]
decision 5 added the rule for a service under a profile, which #311 tightened to
`user: "<uid>:<gid>"` with both numbers non-zero.

An audit after #311 merged, and the reviews of its fix, probed the check with Docker Compose v5.8.1,
the version on the machine the audit ran on. Every rule read only the keys it knew, so these
passed:

- **A top-level `jobs:` entry,** a container Compose starts on a `docker compose run` or on a
  schedule. One with `user: "0"` and `privileged: true` passed every rule, and no live check starts
  it.
- **Six service keys:**
  - `pre_start` init containers, each a whole container with a user, `privileged`, namespaces and
    mounts of its own;
  - `use_api_socket`, which hands the container the Docker API;
  - `provider`, which runs a program on the host;
  - `device_cgroup_rules`, `gpus` and `deploy` devices, beside the `devices` the check refuses.
- **A build's own keys:** `privileged`, `network: host`, `entitlements` and `ssh`. Its context, or
  an additional one, could also name `~/.ssh`.
- **A volume's own keys:** the local driver's `driver_opts` make a named volume a bind of any host
  path.
- **Networks:** an external network named `host`, or a `macvlan` one, would put a service past the
  `127.0.0.1` rule, where the stand-in session signs in anyone who reaches the core.
- **Bind mounts and watch rules:**
  - Docker's socket spelled `//var/run/docker.sock`, the developer's SSH agent and the host's
    `/proc` passed the rule that names the socket's path.
  - A writable bind of the repository could change `.git/hooks`, which the host then runs.
  - A Compose Watch rule could copy `~/.ssh` into a container.
- **Lifecycle hooks and Compose Watch `exec`,** which carry a user and a `privileged` flag of their
  own. One that names no user runs as its image's user, which for postgres is root, though its
  entrypoint drops the main process to the postgres user.
- **Variables.** The rules read the file with CI's throwaway values, so `privileged:
  ${X:-false}` or `user: ${Y:-10001}` passed, though a developer's own `infra/deploy/.env` could
  set them to true or 0.
- **Groups and one-shot steps.**
  - Root's group was refused only on a service under a profile.
  - The live check read only the effective uid of each running main process. An image whose user
    has no `/etc/passwd` line runs in group 0, and a process whose real or saved id is 0 can take
    root back with no privilege.
  - A step another service waits on to finish, such as `migrate`, has exited before the live check
    reads anything.

The first fix refused `jobs:` and checked the hooks that name a user. Its reviews found the rest in
Compose's own schema: each fix that names one more key leaves the next one open.

## Decision

Decided on 2 December 2026.

1. **The check allows only the keys a rule reads,** and refuses every other one by name. It does so
   at four levels:
   - the file's top level: `name`, `services`, `networks`, `volumes`, `secrets` and `configs`, with
     top-level `x-` extension fields aside;
   - a service: the keys the file uses, those Compose writes into every resolved service
     (`entrypoint`, `networks`), and those a rule judges;
   - a build: `context`, `dockerfile` and `target`;
   - a volume: `name` and `external`.

   It reads the file as resolved and as written, since Compose leaves a model no service uses out
   of the resolved file. A key Compose adds later fails until it joins the list with the rule that
   reads it.
2. **The stack uses only Compose's default network,** set by its name and its addresses alone: no
   other network, no `external`, `driver` or `driver_opts`.
3. **Everything the stack reads from the laptop lies inside the repository:** each bind mount's
   source, each build's context and each Compose Watch rule's path, followed through its links.
   - Every bind is read-only.
   - No watch rule sets `initial_sync`, as [ADR-152] already decided.
4. **No service runs in root's group,** by number or by name, in `user:` or in `group_add`, whether
   or not it is under a profile.
5. **A step another service waits on with `service_completed_successfully` names a numeric non-root
   `"<uid>:<gid>"` user and adds no group but by number,** as a service under a profile does,
   since no live check reads it. `migrate` is written `user: "10001:10001"`: uid 10001 is the core
   image's `dispatchflow` user, and gid 10001 a group the image doesn't name, where the running
   core keeps the image's own system group. Nothing `migrate` reads is open to a group alone.
6. **The file as written sets no user, group, privilege, capability, security option, device,
   namespace, mount, build or watch rule through a variable,** so a developer's own `.env` can't
   point one at root or outside the repository.
7. **Every lifecycle hook and Compose Watch `exec` names a numeric non-root `"<uid>:<gid>"` user,
   and none runs privileged.** An `exec` counts when it holds a command. Compose writes one with no
   command into every watch rule of the resolved file.
8. **The live check reads all four of a main process's user ids and group ids,** real, effective,
   saved and file-system, and the groups added to it, and fails on 0 in any of them.
9. **A step that prepares data runs in `just data`,** through the justfile's `data_container`, as
   the tiles' steps do (#168). A step the stack needs before a service starts is a service held to
   decision 5. Neither is a `jobs:` entry or a `pre_start` init container.

This extends [ADR-152] decision 4 and [ADR-156] decision 5. It decides no new protection: each rule
holds the file to [ADR-019] and [ADR-140] decision 4.

## Consequences

- **Easy:**
  - A new Compose feature can't slip past the check unread: it fails, naming its key.
  - The check reads the same on every laptop whatever a developer's `.env` sets.
  - A run-once step has one written place to go.
- **Hard:**
  - A harmless key, such as `working_dir` or `tmpfs`, needs a line in `SERVICE_KEYS_READ` before a
    service can use it.
  - A second network, a mount from outside the repository or a writable bind needs this ADR
    reopened.
  - A hook can't simply inherit its service's user.
- **Cost:**
  - The checker's new rules and 145 new tests.
  - One line of the real file: `migrate`'s user.
- **Risk:**
  - **CI's Compose is unpinned.** CI's `infra` job runs whatever Compose its runner image ships,
    which the workflow doesn't pin. A Compose that writes a new key into every resolved service, as
    5.8.1 writes `entrypoint` and `networks`, turns the check red on an unchanged file, in CI and on
    the laptops that update. The fix is a line in the list; pinning Compose in CI is the lasting one.
  - **Known gaps, kept for later:**
    - a service's own `networks` settings (aliases, a fixed address);
    - the default network's name;
    - logging drivers that send off the laptop;
    - a remote `include` or `extends`, which Compose resolves before the check reads the file;
    - postgres's health check, which runs as the image's root;
    - an `image` given through a variable.

## Alternatives considered

- **Refusing each dangerous key by name,** as the check did. Rejected: Compose 5.8.1 accepts the
  twelve keys listed above, each of which passed it, and the next release can add more.
- **Refusing hooks and Compose Watch `exec` outright.** Rejected: watch rules may need a command,
  and holding a hook to a profiled service's rule is enough.
- **Reading only the effective ids in the live check,** as before. Rejected: a real or saved id of
  0 lets the process take root back.
- **Reading a one-shot step's user live,** by starting it again with another entrypoint. Rejected:
  the file already states the user, and an image without `cat` would defeat it.
- **Pinning Compose in CI** in this change. Deferred: the allow-list fails closed on either
  version, and a pin is a change to the workflow of its own.

## Revisit when

- Keys are added to the lists often enough that the allow-list costs more than it catches.
- A service needs a second network, or a mount that is outside the repository or writable.
- CI's Compose is pinned, or the laptops' and CI's Compose versions disagree on a key the file uses.
- One of the known gaps under Risk is reached by a change, such as a logging driver or a fixed
  address for a service.
- The stack moves to a deployed environment, whose own checks take over ([ADR-019]).

[ADR-019]: ADR-019-container-images-run-as-non-root.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-152]: ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md
[ADR-156]: ADR-156-just-dev-waits-for-a-healthy-stack-then-watches-and-the-stack-outlives-the-watch.md
