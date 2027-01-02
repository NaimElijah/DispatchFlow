"""Checks infra/deploy/compose.dev.yaml, as `just infra-check` runs it (ADR-151, ADR-152, ADR-156).

The static checks read the file as Compose resolves it, with every profile, .env.example's keys and
a throwaway value for each secret, never a developer's own infra/deploy/.env or exported settings:

- the file, each service, each build and each volume set no key but those a rule reads (ADR-167):
  a Compose job, a pre_start init container, use_api_socket, a provider or a volume's driver_opts,
  which Compose 5.8.1 accepts and which could run as root or reach the host, fails, and so does any
  key Compose adds later; the stack uses only Compose's default network, set by its name and
  addresses alone, under the project's own name and set by no service, and no service leaves it
  through network_mode; each service names a log driver that keeps its lines on the laptop; no
  line but a comment names include or extends, or writes an escape that could spell either; and
  the stack reads nothing from the laptop outside the repository: each bind, read-only, each
  build's context and Dockerfile, and each watch rule's path, none of which sets initial_sync;
- every published port binds 127.0.0.1, written so rather than through a variable, and no service
  shares a namespace of the host or of another container, runs privileged or with a security
  option but no-new-privileges, adds a capability or a device, sets a root user or root's group,
  or mounts Docker's socket, infra/deploy/.env or anything outside the repository, so the stand-in
  session answers nobody off the laptop (ADR-019, ADR-140 decision 4); the file as written sets
  none of these, nor the capabilities it drops or its limits, through a variable, which a
  developer's own infra/deploy/.env could change;
- each lifecycle hook and Compose Watch exec, and each step another service waits on to finish,
  names a numeric non-root `"<uid>:<gid>"` user, and no hook runs privileged, since the live checks
  see none of them run;
- every service gains no privilege, drops every capability, and leaves no dump of its memory when
  it crashes (ADR-226);
- each service holds only its own secrets, and no service reads an env file or a Compose secret or
  config, which the holder rule can't follow: the core never sees the owner's password (ADR-041,
  ADR-145). A key read with no default, a bare environment entry among them, is a secret, and must
  name the services that may hold it in SECRET_HOLDERS;
- .env.example lists every key the file reads;
- the core waits for the migrate step to succeed and for the optimizer to be healthy, and the
  migrate step for PostgreSQL to be healthy;
- every service under a profile is under `data`, the one `just dev` starts, runs as
  `user: "<uid>:<gid>"`, both numbers and neither of them 0, adds no group but by a non-zero
  number, and drops every capability, since the live checks below never start it;
- the database's is the only named volume the file creates, and no service mounts an anonymous
  one, since `just db-reset` runs `down --volumes`, which deletes both; only postgres mounts the
  database's volume, and no other key names it again (ADR-145);
- the stack's PostgreSQL tag and server settings are the tests', and the tiles and osrm services'
  images are the root justfile's caddy_image and osrm_image, which `just data` runs, as is the
  OSRM image the core's OSRM tests start, from TestRoadsOsrm;
- the wiremock service runs the WireMock version the core's pom names for its tests;
- the osrm service logs only errors, since OSRM's warning for a request it fails on holds every
  coordinate of a call by GET (NFR-19, ADR-224);
- each default the core's environment gives a setting of the core's application.properties is
  that file's value, since Compose always passes it and the core never reads the file's own; and
  each such variable for a solve value, the optimizer's grace or OSRM's timeout binds a property
  there (ADR-187 decision 7);
- mise.toml's pins match their copies (ADR-182): its Node major is the web image's, its pnpm the
  frontend's packageManager, and its uv the one the optimizer's image copies;
- the root justfile runs `just dev` under the project `dispatchflow`, named with -p, so a
  COMPOSE_PROJECT_NAME in a developer's infra/deploy/.env can't move it onto another project's
  network;
- the tiles service's Caddyfile lets no file it serves be read as a page: every answer carries
  nosniff and a sandboxing policy, the map's binary files get a type of their own, and no folder
  is listed;
- an image built from a context that holds infra/deploy/.env, such as the core's from the root, has
  its own ``<dockerfile>.dockerignore`` beside its Dockerfile, which ignores everything first, lets
  back in neither the .env file nor a folder that holds it, and ignores every .env file after its
  last re-include.

With ``--live``, every service under no profile then starts, in a project of its own, with a
random name and no port on the host, so it never meets a running ``just dev`` or another check. It
first removes what an interrupted earlier check left stopped. Then it checks that:

- a crash of any process of a service would leave nothing of its memory: its own core-file limit is
  still 1, and one that runs Java writes no crash report (ADR-226);
- every long-running service turns healthy, neither its main process nor what it execs, its health
  check among them, runs as root or in root's group inside its container, by any of its real,
  effective, saved and file-system ids, and the migrate step exits 0;
- the PostgreSQL server runs with #250's settings, and every Java connection is ``app``'s, past
  ``DatabaseSessionGuard``;
- the core's JVM runs in Israel's zone (ADR-088);
- through the web app's proxy, the stand-in signs in a same-origin call from a loopback host,
  refuses a same-site one and one whose Host is another name, and the dev server answers no other
  origin's CORS request (ADR-148).

The project, its volume and its images are removed afterwards, when a check fails, on Ctrl-C and on
SIGTERM or SIGHUP alike. Only SIGKILL, or a kill during the build, leaves anything behind. Exits 0
when every check passes and 1 when one fails, naming it, or when the removal fails. It prints no
secret.
"""

from __future__ import annotations

import fnmatch
import itertools
import json
import os
import posixpath
import re
import secrets
import signal
import subprocess
import sys
import tempfile
import tomllib
from collections.abc import Iterable, Mapping
from dataclasses import dataclass
from pathlib import Path
from types import FrameType
from typing import Any

DEPLOY = Path(__file__).resolve().parent
REPOSITORY = DEPLOY.parent.parent
COMPOSE_FILE = DEPLOY / "compose.dev.yaml"
ENV_EXAMPLE = DEPLOY / ".env.example"
ENV_FILE = DEPLOY / ".env"
TILES_CADDYFILE = DEPLOY / "tiles" / "Caddyfile"
TESTCONTAINERS_CONFIGURATION = (
    REPOSITORY / "src/backend/core/src/test/java/com/dispatchflow/TestcontainersConfiguration.java"
)
WEB_DOCKERFILE = REPOSITORY / "src/frontend/web/Dockerfile.dev"
JUSTFILE = REPOSITORY / "justfile"
# Every toolchain's pin (ADR-038, ADR-182), and the files that repeat some of them.
MISE_TOML = REPOSITORY / "mise.toml"
FRONTEND_PACKAGE = REPOSITORY / "src/frontend/package.json"
OPTIMIZER_DOCKERFILE = REPOSITORY / "src/backend/optimizer/Dockerfile"
CORE_PROPERTIES = REPOSITORY / "src/backend/core/src/main/resources/application.properties"
# The core's pom, whose wiremock.version Dependabot bumps, and the stack's fake Esri must follow.
CORE_POM = REPOSITORY / "src/backend/core/pom.xml"
OSRM_TEST = (
    REPOSITORY
    / "src/backend/core/src/test/java/com/dispatchflow/planning/adapter/out/osrm"
    / "TestRoadsOsrm.java"
)
LOOPBACK = "127.0.0.1"
PROJECT_PREFIX = "dispatchflow-check"
# The project the static checks resolve the file under, which starts nothing: a default network
# whose name the file fixes keeps it under any project, so under this one it shows.
STATIC_PROJECT = f"{PROJECT_PREFIX}-static"
# The project `just dev` runs under, which the root justfile names with -p.
DEV_PROJECT = "dispatchflow"
CORE_IMAGE = "dispatchflow-core"

# Each secret's key, and the services that may hold its value (ADR-041, ADR-145). A key the file
# reads with no default is a secret, and the static check fails until it is listed here.
SECRET_HOLDERS = {
    "POSTGRES_PASSWORD": {"postgres"},
    "DISPATCHFLOW_OWNER_PASSWORD": {"postgres", "migrate"},
    "DISPATCHFLOW_APP_PASSWORD": {"postgres", "core"},
    "DISPATCHFLOW_ESRI_API_KEY": {"core"},
}

# Settings of the developer's own that would make a local check differ from CI's.
COMPOSE_SETTINGS_PREFIX = "COMPOSE_"

# The services that run the core's image, which the live check tags with its own project's name.
CORE_IMAGE_SERVICES = ("migrate", "core")

# Namespaces a service may share with neither the host nor another container, and the values that
# would share one with another container.
HOST_NAMESPACES = ("network_mode", "pid", "ipc", "userns_mode", "cgroup", "uts")
ROOT_NAME = "root"
SHARED_NAMESPACE_PREFIXES = ("service:", "container:")
DOCKER_SOCKETS = ("/var/run/docker.sock", "/run/docker.sock")
NO_NEW_PRIVILEGES = "no-new-privileges:true"
ALL_CAPABILITIES = "ALL"
# The core-file limit, in bytes, under which a crash leaves no dump. Where the kernel hands the dump
# to a program, as under Docker Desktop on Windows, it ignores every limit but exactly 1 (ADR-226).
NO_CRASH_DUMP = 1
# What a service's shell runs to print each of its processes' name and limits, and each one's
# command line, a NUL after every argument and a line for every process. One that ends meanwhile
# prints nothing, or its name alone. The name is read first: a process that Docker starts takes its
# limits before its own name, so one that already has its own name has its own limits too.
READ_EVERY_LIMIT = (
    'for process in /proc/[0-9]*; do cat "$process/comm" "$process/limits" 2>/dev/null; done; true'
)
READ_EVERY_COMMAND_LINE = (
    'for process in /proc/[0-9]*; do cat "$process/cmdline" 2>/dev/null; echo; done'
)
# A process's name, then the line of its /proc/<pid>/limits that holds its own core-file limit, the
# soft one first.
CORE_FILE_LIMIT = re.compile(
    r"^(?P<process>.*)\nLimit .*\n(?:Max .*\n)*?Max core file size\s+(?P<soft>\S+)", re.MULTILINE
)
# How the names of Docker's own steps begin, runc:[1:CHILD] and runc:[2:INIT], which start a health
# check or an exec. Each shows in the container for a moment before it takes the service's limits.
# By then it can hold the service's environment, but its crash leaves no dump: runc marks itself as
# not dumpable until it has those limits (nsexec.c and process_linux.go in runc 1.5.3).
DOCKER_STEP_PREFIX = "runc:["
# The option that keeps the report Java itself writes when it crashes, hs_err_pid<n>.log, off the
# disk. The limit doesn't reach it, and it quotes the texts the crashed thread held (ADR-226).
JAVA = "java"
NO_JAVA_CRASH_REPORT = "-XX:ErrorFile=/dev/null"

# The one profile `just dev` starts, for the services whose files git ignores (ADR-152).
DEV_PROFILES = frozenset({"data"})

# The top-level keys the file may hold, each read by a rule: the holder rule refuses Compose
# secrets and configs, and the network rule holds the stack to Compose's default network. Any
# other, such as Compose's jobs, could start a container no rule reads, save an extension
# field, which only feeds the file's anchors. The checks fail closed on a key Compose adds later.
TOP_LEVEL_KEYS_READ = frozenset({"name", "services", "networks", "volumes", "secrets", "configs"})
EXTENSION_PREFIX = "x-"

# The keys a service may set: those the file uses, those Compose writes into every service of the
# resolved file (entrypoint, networks), and those a rule judges, so that it names what is wrong
# with them. Any other, such as Compose's pre_start init containers, use_api_socket or provider,
# could start a container, hand one the Docker API or run a program on the host, past every rule.
# The same holds for a build's keys, one of which could grant its steps the host's network, and for
# a volume's, whose driver_opts could bind a path of the host.
SERVICE_KEYS_READ = frozenset(
    {
        "build",
        "cap_add",
        "cap_drop",
        "command",
        "depends_on",
        "develop",
        "devices",
        "entrypoint",
        "env_file",
        "environment",
        "group_add",
        "healthcheck",
        "image",
        "init",
        "logging",
        "networks",
        "ports",
        "post_start",
        "pre_stop",
        "privileged",
        "profiles",
        "restart",
        "security_opt",
        "ulimits",
        "user",
        "volumes",
        "volumes_from",
        *HOST_NAMESPACES,
    }
)
BUILD_KEYS_READ = frozenset({"context", "dockerfile", "target"})
VOLUME_KEYS_READ = frozenset({"name", "external"})

# The one network the stack uses, Compose's default, and what it may set: its name and its
# addresses. Another network, an external one or another driver could put a service on the host's
# network or the laptop's, past the 127.0.0.1 rule (ADR-140 decision 4).
DEFAULT_NETWORK = "default"
DEFAULT_NETWORK_KEYS = frozenset({"name", "ipam"})

# The condition under which a service waits for a step that runs once and exits, which the live
# check, reading only running containers, never sees.
RUNS_ONCE = "service_completed_successfully"

# The commands a service runs in its container beside its main process, each with a user and a
# privileged flag of its own: its lifecycle hooks, and the exec of a Compose Watch rule.
LIFECYCLE_HOOKS = ("post_start", "pre_stop")
WATCH_EXEC = "develop.watch exec"

# The settings that decide a service's user, groups, powers, limits, namespaces and mounts, and what
# its build and its watch rules read from the laptop, which the file as written must give outright:
# a developer's own infra/deploy/.env could set a variable in one to root, privileged, the host's or
# a folder outside the repository, though CI's throwaway values pass.
SETTINGS_WITHOUT_VARIABLES = (
    "user",
    "group_add",
    "privileged",
    "cap_add",
    "cap_drop",
    "devices",
    "security_opt",
    "ulimits",
    "volumes",
    "build",
    "develop",
    "image",
    "logging",
    *HOST_NAMESPACES,
)

# The logging drivers that send none of a container's lines off the laptop: Docker's own files, or
# none at all. Any other, such as gelf, syslog or a cloud's, sends them to a server, and a line may
# carry company or personal data, which stays in Israel (NFR-209). A service names its driver,
# since with none named Docker uses the daemon's default, which a laptop's daemon.json may set.
LOGGING_DRIVERS_ON_THE_LAPTOP = frozenset({"json-file", "local", "none"})

# The one network_mode a service may set: none, which joins no network at all. Any other leaves
# Compose's default network, for the laptop's bridge, another project's network or the host's.
NETWORK_MODE_NONE = "none"

# Compose's two keys that bring in another Compose file, a top-level include and a service's
# extends, which Compose resolves before the check reads the file; a comment line, which names
# neither; and the YAML escapes that could spell either inside quotes, or join two lines of one.
COMPOSITION_KEYS = re.compile(r"\b(?P<key>include|extends)\b")
COMMENT_LINE = re.compile(r"^[ \t]*#.*$", re.MULTILINE)
SPELLING_ESCAPE = re.compile(r"\\[xuU]|\\$", re.MULTILINE)

# The only volume the stack creates. `just db-reset` runs `down --volumes`, which deletes every
# named volume the file creates and every anonymous one, so any other service's data sits in a
# folder git ignores, which it mounts read-only (ADR-156).
NAMED_VOLUMES = frozenset({"postgres-data"})

# The database's volume, and the one service that may mount it: any other could read or change
# the database's files past its roles (ADR-145).
DATABASE_VOLUME = "postgres-data"
DATABASE_SERVICE = "postgres"

# The start order, as (service, the service it waits for, the condition). ADR-041 and ADR-145 put
# PostgreSQL before migrate and migrate before the core. The core also waits for the optimizer, so
# that its first solve finds a solver worker that has loaded (ADR-199).
START_ORDER = (
    ("core", "migrate", "service_completed_successfully"),
    ("core", "optimizer", "service_healthy"),
    ("migrate", "postgres", "service_healthy"),
)

# A variable Compose reads: ${KEY}, ${KEY:-default}, ${KEY:?error} and the like, or a bare $KEY,
# but not $$, which is a literal dollar sign.
VARIABLE = re.compile(
    r"(?<!\$)\$(?:\{(?P<braced>[A-Za-z_][A-Za-z0-9_]*)(?P<operator>:?[-?+])?[^}]*\}"
    r"|(?P<bare>[A-Za-z_][A-Za-z0-9_]*))"
)
DEFAULT_OPERATORS = ("-", ":-")
LISTED_KEY = re.compile(r"^([A-Z0-9_]+)=", re.MULTILINE)
# A setting of a .properties file, `key=value`; a comment line starts with # and matches nothing.
PROPERTY_LINE = re.compile(r"^(?P<key>[a-z][a-z0-9.-]*)=(?P<value>.*)$", re.MULTILINE)
# A service's environment value that is only a variable with a default, ${KEY:-default}.
DEFAULTED_VARIABLE = re.compile(r"^\$\{(?P<key>[A-Z0-9_]+):?-(?P<default>[^}]*)\}$")
# The core's variables that copy a setting of its application.properties, which each must bind: the
# solve's values, the optimizer's grace and OSRM's timeout. Not the two base URLs, which the file
# leaves out.
COPIED_SETTINGS_PREFIXES = (
    "DISPATCHFLOW_SOLVE_",
    "DISPATCHFLOW_OPTIMIZER_GRACE",
    "DISPATCHFLOW_OSRM_TIMEOUT",
)

# Where the tests' PostgreSQL tag, the tests' server command, the web image's Node major and the
# justfile's Caddy image are written.
TESTS_POSTGRES_TAG = re.compile(
    r'POSTGRES_IMAGE\s*=\s*DockerImageName\.parse\("(?P<image>[^"]+)"\)'
)
# The core's test WireMock, which the stack's fake Esri runs as an image of the same version.
POM_WIREMOCK_VERSION = re.compile(r"<wiremock\.version>(?P<version>[^<]+)</wiremock\.version>")
WIREMOCK_IMAGE = "wiremock/wiremock"
TESTS_OSRM_IMAGE = re.compile(r'OSRM_IMAGE\s*=\s*DockerImageName\.parse\("(?P<image>[^"]+)"\)')
TESTS_POSTGRES_COMMAND = re.compile(r"POSTGRES_COMMAND\s*=\s*\{(?P<body>[^}]*)\}")
JAVA_STRING = re.compile(r'"([^"]*)"')
NODE_BASE_MAJOR = re.compile(r"^FROM node:(?P<major>\d+)", re.MULTILINE)
MISE_NODE_MAJOR = re.compile(r"(?P<major>\d+)(?:\.|$)")
UV_COPIED = re.compile(r"^COPY --from=ghcr\.io/astral-sh/uv:(?P<version>[^\s@]+)", re.MULTILINE)
# What the tiles service's Caddyfile must say, with its comments left out: the headers on every
# answer, in a `header` with no matcher, block or line; the matchers that name the binary files and
# the type they get; and a directory listing it must not turn on.
CADDY_COMMENT = re.compile(r"(?:^|\s)#.*$", re.MULTILINE)
CADDY_HEADER_BLOCK = re.compile(r"^\s*header\s*\{(?P<body>[^}]*)\}", re.MULTILINE)
CADDY_HEADER_LINE = re.compile(r"^\s*header\s+(?P<body>[^@{\s][^{\n]*)$", re.MULTILINE)
CADDY_NOSNIFF = re.compile(r"X-Content-Type-Options\s+nosniff\b")
CADDY_SANDBOX_POLICY = re.compile(r'Content-Security-Policy\s+"[^"]*\bsandbox\b')
CADDY_PATH_MATCHER = re.compile(r"^\s*@(?P<name>[\w-]+)\s+path\s+(?P<paths>[^\n]+)$", re.MULTILINE)
CADDY_BINARY_TYPE = re.compile(
    r"^\s*header\s+@(?P<name>[\w-]+)\s+Content-Type\s+application/octet-stream\s*$", re.MULTILINE
)
CADDY_BROWSE = re.compile(r"\bbrowse\b")
# The files Caddy gives no type of its own, which a browser could otherwise sniff as a page.
TILES_BINARY_PATHS = ("*.pmtiles", "*.pbf")
# Each data service whose image a `just data` step also runs, and the justfile's pin of that image.
DATA_IMAGE_PINS = (("tiles", "caddy_image"), ("osrm", "osrm_image"))
# OSRM's server, and the option that keeps its log to its errors, as the osrm service's command
# writes them.
OSRM_SERVER = "osrm-routed"
OSRM_LOGS_ONLY_ERRORS = ("--verbosity", "ERROR")
JUSTFILE_DEV_STACK = re.compile(r'^dev_stack := "(?P<command>[^"]+)"', re.MULTILINE)
# A build's ignore file, beside its Dockerfile as BuildKit looks for it, and the patterns it needs
# when the context holds infra/deploy/.env: ignore everything first, and every .env file last.
DEFAULT_DOCKERFILE = "Dockerfile"
IGNORE_FILE_SUFFIX = ".dockerignore"
IGNORE_EVERYTHING = "*"
EVERY_ENV_FILE = "**/.env*"
# Docker drops a UTF-8 byte-order mark at the start of an ignore file before it reads the patterns.
BYTE_ORDER_MARK = "\ufeff"
# The tests' own server option, which a throwaway database can afford and the stack can't.
TESTS_ONLY_OPTION = ("-c", "fsync=off")

# --wait-timeout counts from the start of the containers, after the images are built.
WAIT_SECONDS = 600
LOG_LINES_ON_FAILURE = 80

# What the PostgreSQL JDBC driver sets as application_name when the core sets none.
JDBC_APPLICATION_NAME = "PostgreSQL JDBC Driver"

# #250's server settings, as SHOW reports them.
SERVER_SETTINGS = {
    "log_error_verbosity": "terse",
    "log_parameter_max_length": "0",
    "log_parameter_max_length_on_error": "0",
    "lc_messages": "C",
}

JVM_ZONE_FLAG = b"-Duser.timezone=Asia/Jerusalem"

# A path under /api/v1 that no operation serves: signed in, the core answers 404; not signed in,
# 401 before any lookup (ADR-148 decision 4).
PROBE_PATH = "/api/v1/infra-check"
SIGNED_IN_UNKNOWN_PATH = 404
NOT_SIGNED_IN = 401
OTHER_ORIGIN = "http://localhost:8888"

# A host Vite lets through, as it does every *.localhost name, but the stand-in refuses, as it does
# every name but localhost, 127.0.0.1 and [::1]: only a Host passed on as the browser sent it gets
# 401 for it.
OTHER_LOOPBACK_NAME = "dispatchflow.localhost:5173"

# The proxy calls the probe makes: the request's headers, and the status the core must answer.
PROXY_CALLS = (
    ({"sec-fetch-site": "same-origin"}, SIGNED_IN_UNKNOWN_PATH),
    ({"sec-fetch-site": "same-site"}, NOT_SIGNED_IN),
    ({"sec-fetch-site": "same-origin", "host": OTHER_LOOPBACK_NAME}, NOT_SIGNED_IN),
)

# Asks the web container's own dev server as a browser on the laptop would, with Host
# localhost:5173 unless the headers name another: the method, the path and the request's other
# headers as JSON are its arguments, and it prints the answer's status and its
# Access-Control-Allow-Origin. node:http, because fetch may refuse to set a Sec- header.
PROXY_PROBE = """
const http = require('node:http');
const [method, path, headers] = process.argv.slice(1);
const request = http.request(
  { host: '127.0.0.1', port: 5173, method, path,
    headers: { host: 'localhost:5173', ...JSON.parse(headers) } },
  (answer) => {
    const allowOrigin = answer.headers['access-control-allow-origin'] ?? null;
    console.log(JSON.stringify({ status: answer.statusCode, allowOrigin }));
    answer.resume();
  });
request.on('error', (error) => { console.error(error.message); process.exit(1); });
request.end();
"""

# The states of a project's containers that mean no check is still running it.
FINISHED_STATES = {"exited", "dead"}
PROJECT_STATE = re.compile(r"(?P<state>[a-z]+)\(\d+\)")

# The lines of /proc/<pid>/status that name a process's real, effective, saved and file-system
# users and groups, as numbers inside the container's own user namespace, and the line that names
# the groups added to them. A process whose real or saved id is 0 can take root's back with no
# privilege, and a file-system id of 0 opens root's files, so each of the four counts.
STATUS_IDS = {
    kind: re.compile(rf"^{kind}:\s+(?P<ids>\d+(?:\s+\d+){{3}})[ \t]*$", re.MULTILINE)
    for kind in ("Uid", "Gid")
}
STATUS_GROUPS = re.compile(r"^Groups:(?P<groups>[^\n]*)$", re.MULTILINE)

# The signals that end a run without Python's own unwinding, which the run turns into an exit so
# its project is removed; SIGHUP exists only off Windows.
ENDING_SIGNALS = ("SIGTERM", "SIGHUP")
SIGNAL_EXIT_BASE = 128


class CheckFailedError(Exception):
    """A check that did not pass, with what it found."""


Configuration = dict[str, Any]


@dataclass(frozen=True)
class Sources:
    """The files the static checks read as text, besides the Compose file as Compose reads it."""

    compose_text: str
    env_example_text: str
    testcontainers_text: str
    dockerfile_text: str
    mise_text: str
    frontend_package_text: str
    optimizer_dockerfile_text: str
    justfile_text: str
    caddyfile_text: str
    core_properties_text: str
    core_pom_text: str
    osrm_test_text: str


def main(arguments: list[str]) -> int:
    """Runs the static checks, then the live one when asked.

    Args:
        arguments: the command line, without the script's name; ``--live`` adds the live check.

    Returns:
        The process's exit status: 0 when every check passed and, with ``--live``, the stack was
        removed; 1 otherwise.
    """
    for name in ENDING_SIGNALS:
        if hasattr(signal, name):
            signal.signal(getattr(signal, name), exit_on_signal)
    try:
        environment = throwaway_environment(os.environ, read(ENV_EXAMPLE))
        run_static_checks(environment)
        say("ok: compose.dev.yaml passes every static check")
        if "--live" in arguments:
            return check_live_stack(environment)
    except CheckFailedError as failure:
        print(f"FAILED: {failure}", file=sys.stderr, flush=True)
        return 1
    return 0


def exit_on_signal(number: int, frame: FrameType | None) -> None:
    """Ends the run as an exit, so every ``finally`` runs and removes the stack."""
    raise SystemExit(SIGNAL_EXIT_BASE + number)


def say(message: str) -> None:
    """Prints a line at once, so it keeps its place among Compose's own output in CI's log."""
    print(message, flush=True)


def read(path: Path) -> str:
    """A file the checks read, or a failure naming it when it is gone, as after a move."""
    try:
        return path.read_text(encoding="utf-8")
    except FileNotFoundError as missing:
        raise CheckFailedError(f"{path} is gone: point check_dev_stack.py at its new place") from (
            missing
        )


def throwaway_environment(inherited: Mapping[str, str], env_example_text: str) -> dict[str, str]:
    """The environment the checks run Compose in.

    Args:
        inherited: this process's environment.
        env_example_text: .env.example, whose keys a developer may have exported.

    Returns:
        The inherited environment without Compose's own settings or any key .env.example lists, so
        a local run reads the file as CI does, and with a fresh, distinct value for each secret.
    """
    listed = set(LISTED_KEY.findall(env_example_text))
    environment = {
        key: value
        for key, value in inherited.items()
        if key not in listed and not key.startswith(COMPOSE_SETTINGS_PREFIX)
    }
    for key in SECRET_HOLDERS:
        environment[key] = secrets.token_hex(24)
    return environment


def build_compose_command(*arguments: str, project: str | None = None) -> list[str]:
    """The docker compose command line for compose.dev.yaml, read with .env.example alone."""
    command = ["docker", "compose", "--env-file", str(ENV_EXAMPLE), "-f", str(COMPOSE_FILE)]
    if project is not None:
        command += ["-p", project]
    return command + list(arguments)


def run(command: list[str], environment: dict[str, str]) -> subprocess.CompletedProcess[str]:
    """Runs a command and captures its output, without raising on a non-zero status."""
    return subprocess.run(command, env=environment, capture_output=True, text=True, check=False)


def read_compose_configuration(environment: dict[str, str], *, interpolate: bool) -> Configuration:
    """The file as Compose resolves it under every profile, which validates it as it resolves it.

    Interpolated, Compose also folds each env_file into the service's environment, so only the
    file as written still shows that a service reads one. It resolves under STATIC_PROJECT, never
    the file's own name, so a default network whose name the file fixes shows as one past it.
    """
    arguments = ["--profile", "*", "config", "--format", "json"]
    if not interpolate:
        arguments.append("--no-interpolate")
    result = run(build_compose_command(*arguments, project=STATIC_PROJECT), environment)
    if result.returncode != 0:
        raise CheckFailedError(f"docker compose config refused the file:\n{result.stderr.strip()}")
    configuration: Configuration = json.loads(result.stdout)
    return configuration


def run_static_checks(environment: dict[str, str]) -> None:
    """Runs every check that reads the files alone."""
    sources = Sources(
        compose_text=read(COMPOSE_FILE),
        env_example_text=read(ENV_EXAMPLE),
        testcontainers_text=read(TESTCONTAINERS_CONFIGURATION),
        dockerfile_text=read(WEB_DOCKERFILE),
        mise_text=read(MISE_TOML),
        frontend_package_text=read(FRONTEND_PACKAGE),
        optimizer_dockerfile_text=read(OPTIMIZER_DOCKERFILE),
        justfile_text=read(JUSTFILE),
        caddyfile_text=read(TILES_CADDYFILE),
        core_properties_text=read(CORE_PROPERTIES),
        core_pom_text=read(CORE_POM),
        osrm_test_text=read(OSRM_TEST),
    )
    problems = static_problems(
        read_compose_configuration(environment, interpolate=True),
        read_compose_configuration(environment, interpolate=False),
        sources,
        {key: environment[key] for key in SECRET_HOLDERS},
    )
    if problems:
        raise CheckFailedError("; ".join(problems))


def static_problems(
    resolved: Configuration,
    written: Configuration,
    sources: Sources,
    secret_values: Mapping[str, str],
) -> list[str]:
    """Every problem the static rules find, each named once.

    Args:
        resolved: the file as Compose resolves it, with each secret's throwaway value.
        written: the file as written, the only one that still names an env_file or a bare key.
        sources: the files the rules read as text.
        secret_values: each secret's key and the throwaway value it was given.

    Returns:
        The problems, in the order the rules run, none repeated.
    """
    keys = environment_keys_read(sources.compose_text, written)
    problems = [
        *top_level_key_problems(resolved),
        *top_level_key_problems(written),
        *published_port_problems(resolved),
        *published_port_problems(written),
        *host_access_problems(resolved),
        *service_key_problems(resolved),
        *service_key_problems(written),
        *build_key_problems(resolved),
        *volume_key_problems(resolved),
        *volume_key_problems(written),
        *network_problems(resolved),
        *network_problems(written),
        *logging_problems(resolved),
        *included_file_problems(sources.compose_text),
        *bind_mount_problems(resolved),
        *build_outside_repository_problems(resolved),
        *watch_rule_problems(resolved),
        *run_once_service_problems(resolved),
        *run_once_service_problems(written),
        *root_group_problems(resolved),
        *setting_from_variable_problems(written),
        *hook_problems(resolved),
        *hook_problems(written),
        *hardening_problems(resolved),
        *credential_problems(resolved, written, secret_values),
        *start_order_problems(resolved),
        *never_started_service_problems(resolved),
        *profiled_service_problems(resolved),
        *profiled_service_problems(written),
        *volume_lost_on_reset_problems(resolved),
        *database_volume_problems(resolved),
        *unlisted_key_problems(keys, sources.env_example_text),
        *unmapped_secret_problems(keys),
        *postgres_tag_problems(resolved, sources.testcontainers_text),
        *wiremock_tag_problems(resolved, sources.core_pom_text),
        *core_default_problems(written, sources.core_properties_text),
        *toolchain_pin_problems(
            sources.mise_text,
            sources.dockerfile_text,
            sources.frontend_package_text,
            sources.optimizer_dockerfile_text,
        ),
        *data_image_pin_problems(resolved, sources.justfile_text),
        *osrm_test_image_problems(sources.justfile_text, sources.osrm_test_text),
        *osrm_log_problems(written),
        *just_dev_project_name_problems(sources.justfile_text),
        *caddyfile_problems(sources.caddyfile_text),
        *env_file_in_build_problems(resolved),
        *postgres_command_problems(resolved, sources.testcontainers_text),
    ]
    return list(dict.fromkeys(problems))


def top_level_key_problems(configuration: Configuration) -> list[str]:
    """Each top-level key no rule reads, such as Compose's jobs.

    The rules on containers read only the services, so a key beside them that starts a container
    of its own would escape them all: Compose runs a job on a `docker compose run` or on a schedule,
    and the live check starts neither. Run on the file as written too, since Compose leaves out of
    the resolved file a model no service uses.
    """
    return [
        f"the file declares Compose {key}, which no rule here reads"
        for key in configuration
        if key not in TOP_LEVEL_KEYS_READ and not key.startswith(EXTENSION_PREFIX)
    ]


def service_key_problems(configuration: Configuration) -> list[str]:
    """Each key a service sets that no rule reads, such as Compose's pre_start init containers.

    The rules name what is wrong with a key they know; one they don't, such as use_api_socket,
    which hands the container the Docker API, or provider, which runs a program on the host, would
    pass them all. Run on the file as written too, which may show a key the resolved file folds.
    """
    return [
        f"{name} sets {key}, which no rule here reads"
        for name, service in configuration["services"].items()
        for key in service
        if key not in SERVICE_KEYS_READ
    ]


def build_key_problems(configuration: Configuration) -> list[str]:
    """Each key a service's build sets that no rule reads, such as privileged or entitlements.

    Either would grant the build's steps more than the image needs: the host's network, a
    privileged container or the developer's SSH agent.
    """
    return [
        f"{name}'s build sets {key}, which no rule here reads"
        for name, service in configuration["services"].items()
        for key in service.get("build") or {}
        if key not in BUILD_KEYS_READ
    ]


def network_problems(configuration: Configuration) -> list[str]:
    """Each network beside Compose's default one, and each other setting of the default.

    A network of another driver, an external one or the default's own driver_opts could put a
    service on the host's network, or on the laptop's own through macvlan, where the stand-in
    session would answer anyone who reaches it (ADR-140 decision 4). The default keeps the
    project's own name, since Compose joins a network that already exists under the name it is
    given, and a service sets nothing on it: an alias could answer for postgres, and take the
    owner's password from migrate. No service leaves the network through network_mode, but for
    none. Run on the file as written too, where a name given through a variable shows. Compose
    writes a service's list of networks as a mapping, which is what this reads.
    """
    networks = configuration.get("networks") or {}
    problems = [
        f"the file declares the network {network}, beside Compose's default one"
        for network in networks
        if network != DEFAULT_NETWORK
    ]
    default = networks.get(DEFAULT_NETWORK) or {}
    problems += [
        f"the default network sets {key}, which no rule here reads"
        for key in default
        if key not in DEFAULT_NETWORK_KEYS
    ]
    project = configuration.get("name")
    if project is not None and "name" in default and default["name"] != f"{project}_default":
        problems.append(
            f"the default network is named {default['name']}, not {project}_default, so it may"
            " join another project's"
        )
    problems += [
        f"{name} sets {key} on the default network, which no rule here reads"
        for name, service in configuration["services"].items()
        for key in ((service.get("networks") or {}).get(DEFAULT_NETWORK) or {})
    ]
    problems += [
        f"{name} sets network_mode {service['network_mode']}, off Compose's default network"
        for name, service in configuration["services"].items()
        if service.get("network_mode", NETWORK_MODE_NONE) != NETWORK_MODE_NONE
    ]
    return problems


def logging_problems(configuration: Configuration) -> list[str]:
    """Each service whose log lines may leave the laptop (NFR-209).

    That is one whose driver isn't Docker's own files or none, or one that names no driver, which
    leaves it to the daemon's default, set outside the repository.
    """
    problems = []
    for name, service in configuration["services"].items():
        driver = (service.get("logging") or {}).get("driver")
        if not driver:
            problems.append(
                f"{name} names no logging driver, so the daemon's default applies, which may send"
                " its lines off the laptop: take *logging"
            )
        elif driver not in LOGGING_DRIVERS_ON_THE_LAPTOP:
            problems.append(
                f"{name} logs through the {driver} driver, which may send its lines off the laptop"
            )
    return problems


def included_file_problems(compose_text: str) -> list[str]:
    """Each way the file may bring in another Compose file, through include or extends.

    Compose resolves both before the check reads the file, so their keys pass as the file's own,
    and a remote file can change after CI read it. Only the text as written still shows them, and
    a key may be quoted, in a flow mapping, indented, behind a merge key or spelled through an
    escape, so no line but a comment may name either word, or write an escape that could spell a
    letter or join two lines. It fails closed: a value that names either is refused too, and the
    file has none.
    """
    text = COMMENT_LINE.sub("", compose_text)
    problems = [
        f"the file names Compose's {key} outside a comment, which may bring in a file the check"
        " never reads as written"
        for key in sorted({match.group("key") for match in COMPOSITION_KEYS.finditer(text)})
    ]
    if SPELLING_ESCAPE.search(text):
        problems.append(
            "the file writes a \\x, \\u or \\U escape, or ends a line with \\, outside a"
            " comment, which could spell include or extends: write the characters themselves"
        )
    return problems


def just_dev_project_name_problems(justfile_text: str) -> list[str]:
    """Whether the root justfile runs `just dev` under the project `dispatchflow`, named with -p.

    Without -p, Compose takes the project's name from COMPOSE_PROJECT_NAME, which a developer's
    own infra/deploy/.env may set, and the stack would join that project's default network, whose
    containers then reach the core, where the stand-in signs them in (ADR-140 decision 4).
    """
    found = JUSTFILE_DEV_STACK.search(justfile_text)
    if found is None:
        return ["the root justfile sets no dev_stack, the command `just dev` runs"]
    if f" -p {DEV_PROJECT} " not in f" {found.group('command')} ":
        return [
            f"the root justfile's dev_stack names no -p {DEV_PROJECT}, so a COMPOSE_PROJECT_NAME"
            " in infra/deploy/.env could move `just dev` onto another project's network"
        ]
    return []


def is_within(path: str, folder: str) -> bool:
    """Whether an absolute path is the folder or lies below it, its case read as the OS reads it."""
    path, folder = os.path.normcase(path), os.path.normcase(folder)
    return path == folder or path.startswith(folder + os.sep)


def is_inside_the_repository(source: str) -> bool:
    """Whether a path the stack reads from the laptop lies in the repository, however spelled.

    Compose writes each local path as an absolute one, so one that isn't is outside: a Git remote,
    or a folder on a Windows drive read by CI's Linux. There a backslash is outside too: it is part
    of a name, while a Windows laptop would follow it. A path that reads as inside is then followed
    through its links, so a link committed in the repository can't point a mount outside it. Only
    such a path is, so that a path outside, such as //var/run/docker.sock, is never looked up on the
    network.
    """
    if os.sep == "/" and "\\" in source:
        return False
    return (
        os.path.isabs(source)
        and is_within(os.path.abspath(source), os.path.abspath(REPOSITORY))
        and is_within(os.path.realpath(source), os.path.realpath(REPOSITORY))
    )


def bind_mount_problems(configuration: Configuration) -> list[str]:
    """Each bind mount whose source lies outside the repository, or that a container may write.

    Every file the stack mounts is in the repository, its ignored data/ folder among them, and
    read-only. A path outside it could be Docker's socket spelled another way, such as
    //var/run/docker.sock, the developer's SSH agent, or the host's /proc, which the rules that name
    a path can't foresee; a writable one could change .git/hooks, which the host then runs.
    """
    problems = []
    for name, service in configuration["services"].items():
        for volume in service.get("volumes", []):
            if volume.get("type") != "bind":
                continue
            source = str(volume.get("source"))
            if not is_inside_the_repository(source):
                problems.append(f"{name} mounts {source}, outside the repository")
            if volume.get("read_only") is not True:
                problems.append(f"{name} mounts {source} writable")
    return problems


def build_outside_repository_problems(configuration: Configuration) -> list[str]:
    """Each build whose context lies outside the repository, or whose Dockerfile is no file of it.

    Such a context is ~/.ssh, for example, or a Git remote, such as git@github.com:org/repo.git. A
    build's steps read its whole context, and a remote one can change after CI checked it. A
    Dockerfile's path starts at the context and may lead out of it, to steps that no review of the
    repository sees. It must be a file that is there, since on CI's Linux a Windows path reads as an
    odd name inside the context.
    """
    problems = []
    for name, service in configuration["services"].items():
        build = service.get("build") or {}
        context = build.get("context")
        if context is None:
            continue
        if not is_inside_the_repository(str(context)):
            problems.append(f"{name} builds from {context}, outside the repository")
            continue
        dockerfile = str(build.get("dockerfile") or DEFAULT_DOCKERFILE)
        path = os.path.join(str(context), dockerfile)
        if not is_inside_the_repository(path) or not os.path.isfile(path):
            problems.append(f"{name} builds with {dockerfile}, which is no file of the repository")
    return problems


def watch_rule_problems(configuration: Configuration) -> list[str]:
    """Each Compose Watch rule that reads outside the repository, or syncs as the stack starts.

    A rule copies what it watches into the container; initial_sync copies even what its ignore
    rules leave out, the reason no sync sets it (ADR-152).
    """
    problems = []
    for name, service in configuration["services"].items():
        for rule in (service.get("develop") or {}).get("watch") or []:
            path = str(rule.get("path"))
            if not is_inside_the_repository(path):
                problems.append(f"{name} watches {path}, outside the repository")
            if rule.get("initial_sync"):
                problems.append(f"{name} syncs {path} with initial_sync")
    return problems


def run_once_service_problems(configuration: Configuration) -> list[str]:
    """Each step another service waits on to finish that may run as root or in root's group.

    It must name a numeric non-root `<uid>:<gid>` and add no group but by number. Such a step,
    migrate among them, has exited before the live check reads any process, so the file is all that
    holds it to ADR-019, as it is for a service under a profile. Run on the file as written too,
    where a user given through a variable shows.
    """
    run_once = {
        dependency
        for service in configuration["services"].values()
        for dependency, waits in (service.get("depends_on") or {}).items()
        if (waits or {}).get("condition") == RUNS_ONCE
    }
    problems = []
    for name in sorted(run_once & configuration["services"].keys()):
        service = configuration["services"][name]
        if not is_numeric_non_root_pair(str(service.get("user", ""))):
            problems.append(
                f"{name} runs once, which no live check reads, but not as a numeric non-root"
                " `<uid>:<gid>`"
            )
        problems += [
            f"{name} runs once but adds the group {group}, which isn't a number"
            for group in added_groups_of(service)
            if not is_number(group)
        ]
    return problems


def volume_key_problems(configuration: Configuration) -> list[str]:
    """Each key a top-level volume sets beyond its name and whether it is external.

    A driver, or the local driver's driver_opts, could make a named volume a bind of any path on
    the host, Docker's socket's folder among them, past the bind rule, which reads only binds.
    """
    return [
        f"the volume {volume} sets {key}, which no rule here reads"
        for volume, settings in (configuration.get("volumes") or {}).items()
        for key in settings or {}
        if key not in VOLUME_KEYS_READ
    ]


def root_group_problems(configuration: Configuration) -> list[str]:
    """Each service under no profile that runs in root's group, in `user:` or in `group_add`.

    The live check reads only the services still running, which a one-shot step such as migrate no
    longer is, and the profiled rule names a service under a profile itself.
    """
    return [
        f"{name} runs in the root group"
        for name, service in configuration["services"].items()
        if not service.get("profiles") and any(is_root(group) for group in groups_of(service))
    ]


def setting_from_variable_problems(written: Configuration) -> list[str]:
    """Each setting of a service's user, group, powers, limits or mounts given through a variable.

    It reads the file as written, since a developer's own infra/deploy/.env could set such a
    variable to root, privileged or the host's, though CI's throwaway values pass.
    """
    return [
        f"{name} sets {setting} through a variable, which a developer's own .env could change"
        for name, service in written["services"].items()
        for setting in SETTINGS_WITHOUT_VARIABLES
        if setting in service and VARIABLE.search(json.dumps(service[setting]))
    ]


def published_port_problems(configuration: Configuration) -> list[str]:
    """Each published port that binds anything but 127.0.0.1.

    Compose resolves a port to its long form, with a ``host_ip``, but leaves one that holds a
    variable as written, so a port is either a mapping or the string from the file.
    """
    problems = []
    for name, service in configuration["services"].items():
        for port in service.get("ports", []):
            if isinstance(port, str):
                if not port.startswith(f"{LOOPBACK}:"):
                    problems.append(f"{name} publishes {port}, not on a written {LOOPBACK}")
            elif port.get("host_ip") != LOOPBACK:
                problems.append(
                    f"{name} publishes {port.get('published')}:{port.get('target')} on "
                    f"{port.get('host_ip') or 'every interface'}, not {LOOPBACK}"
                )
    return problems


def security_options(service: Configuration) -> set[str]:
    """A service's security_opt, with Docker's ``key=value`` spelling read as ``key:value``."""
    return {str(option).replace("=", ":") for option in service.get("security_opt", [])}


def exposes_docker_socket(source: str) -> bool:
    """Whether a bind mount's source is Docker's socket or a folder above it, such as /var/run."""
    folder = source.rstrip("/")
    return any(socket == folder or socket.startswith(f"{folder}/") for socket in DOCKER_SOCKETS)


def exposes_env_file(source: str) -> bool:
    """Whether a bind mount's source or a build's context is infra/deploy/.env or holds it."""
    mounted = os.path.normcase(os.path.abspath(source))
    held = [ENV_FILE, *ENV_FILE.parents]
    return any(mounted == os.path.normcase(str(path)) for path in held)


def host_access_problems(configuration: Configuration) -> list[str]:
    """Each setting that would hand a container the host, root's powers on it, or a password."""
    problems = []
    for name, service in configuration["services"].items():
        for key in HOST_NAMESPACES:
            if service.get(key) == "host":
                problems.append(f"{name} shares the host's {key}")
            elif str(service.get(key, "")).startswith(SHARED_NAMESPACE_PREFIXES):
                problems.append(f"{name} shares the {key} of {service[key]}")
        if service.get("privileged"):
            problems.append(f"{name} runs privileged")
        if service.get("cap_add"):
            problems.append(f"{name} adds capabilities {service['cap_add']}")
        if service.get("devices"):
            problems.append(f"{name} adds devices")
        problems += [
            f"{name} runs {option}"
            for option in sorted(security_options(service) - {NO_NEW_PRIVILEGES})
        ]
        if is_root(user_of(service)):
            problems.append(f"{name} runs as root")
        for volume in service.get("volumes", []):
            source = str(volume.get("source", ""))
            if volume.get("type") == "bind" and exposes_docker_socket(source):
                problems.append(f"{name} mounts Docker's socket")
            if volume.get("type") == "bind" and exposes_env_file(source):
                problems.append(f"{name} mounts infra/deploy/.env")
    return problems


def hooks_of(service: Configuration) -> list[tuple[str, Configuration]]:
    """Each command a service runs beside its main process, with its kind.

    Those are its lifecycle hooks, and the exec of each Compose Watch rule that holds a command:
    Compose writes an exec with no command into every rule of the resolved file, which runs nothing.
    """
    hooks = [(kind, hook) for kind in LIFECYCLE_HOOKS for hook in service.get(kind) or []]
    for rule in (service.get("develop") or {}).get("watch") or []:
        command = rule.get("exec") or {}
        if command.get("command") is not None:
            hooks.append((WATCH_EXEC, command))
    return hooks


def is_numeric_non_root_pair(user: str) -> bool:
    """Whether a `user:` is written `<uid>:<gid>`, both numbers and neither of them 0."""
    uid, _, gid = user.partition(":")
    return all(is_number(part) and not is_root(part) for part in (uid, gid))


def hook_problems(configuration: Configuration) -> list[str]:
    """Each hook that runs privileged, or not as a numeric non-root `<uid>:<gid>`.

    A hook runs in its service's container, where the live checks never see it run, so a hook is
    held to a profiled service's rule (ADR-019, ADR-156). One that names no user runs as its
    container's, which a service may leave to its image, root in many. Run on the file as written
    too, where a user or a flag given through a variable shows, since a developer's own
    infra/deploy/.env could set it to root's or to true; Compose writes a literal flag there as
    text, so the resolved file judges that.
    """
    problems = []
    for name, service in configuration["services"].items():
        for kind, hook in hooks_of(service):
            if not is_numeric_non_root_pair(str(hook.get("user", ""))):
                problems.append(
                    f"{name} runs a {kind} hook not as a numeric non-root `<uid>:<gid>` user"
                )
            privileged = hook.get("privileged", False)
            if privileged is True:
                problems.append(f"{name} runs a {kind} hook privileged")
            elif isinstance(privileged, str) and VARIABLE.search(privileged):
                problems.append(f"{name} sets a {kind} hook's privileged flag through a variable")
    return problems


def user_of(service: Configuration) -> str:
    """The user part of a service's `user:`, before any group: a name, a number, or empty."""
    return str(service.get("user", "")).split(":")[0]


def primary_group_of(service: Configuration) -> str | None:
    """The part of a service's `user:` after the colon, or None when it names no group."""
    user = str(service.get("user", ""))
    return user.split(":", 1)[1] if ":" in user else None


def added_groups_of(service: Configuration) -> list[str]:
    """The groups a service's `group_add` adds, as written: names or numbers."""
    return [str(group) for group in service.get("group_add", [])]


def groups_of(service: Configuration) -> list[str]:
    """The groups a service runs in: the part of `user:` after the colon, and `group_add`."""
    primary = primary_group_of(service)
    return ([] if primary is None else [primary]) + added_groups_of(service)


def is_number(identifier: str) -> bool:
    """Whether a user or group is written as a number, in ASCII digits as Docker reads one."""
    return identifier.isascii() and identifier.isdigit()


def is_root(identifier: str) -> bool:
    """Whether a user or group is root's, by name or by a number however written, such as `00`."""
    return identifier == ROOT_NAME or (is_number(identifier) and int(identifier) == 0)


def hardening_problems(configuration: Configuration) -> list[str]:
    """Each service that may gain a privilege, keeps a capability, or may leave a crash dump.

    A capability counts whether it is its image's or ours. A dump holds the service's memory,
    customers' data and its own secrets included, so the limit is one number, soft and hard alike:
    under a higher hard limit, a process could raise its own (ADR-226).
    """
    problems = []
    for name, service in configuration["services"].items():
        if NO_NEW_PRIVILEGES not in security_options(service):
            problems.append(f"{name} lacks {NO_NEW_PRIVILEGES}")
        if ALL_CAPABILITIES not in service.get("cap_drop", []):
            problems.append(f"{name} keeps its capabilities: take *hardening")
        if (service.get("ulimits") or {}).get("core") != NO_CRASH_DUMP:
            problems.append(
                f"{name} may leave a crash dump of its memory: take *hardening, which sets "
                f"ulimits: core: {NO_CRASH_DUMP}"
            )
    return problems


def credential_problems(
    resolved: Configuration, written: Configuration, secret_values: Mapping[str, str]
) -> list[str]:
    """Each service that holds a secret not its own, or reads an env file. Names keys alone.

    Args:
        resolved: the file as Compose resolves it, where each secret's throwaway value shows.
        written: the file as written, the only one that still names an env_file.
        secret_values: each secret's key and the throwaway value it was given.

    Returns:
        One problem per service and secret, env file, or Compose secret or config: Compose keeps a
        secret's or a config's value at the top of the file, apart from the services that read it,
        so the holder rule can't follow it.
    """
    problems = [
        f"{name} reads an env file"
        for name, service in written["services"].items()
        if service.get("env_file")
    ]
    problems += [
        f"the file declares Compose {kind}, which the holder rule can't follow"
        for kind in ("secrets", "configs")
        if resolved.get(kind)
    ]
    for name, service in resolved["services"].items():
        text = json.dumps(service)
        for key, value in secret_values.items():
            if name not in SECRET_HOLDERS[key] and value in text:
                problems.append(f"{name} holds {key}")
    return problems


def start_order_problems(configuration: Configuration) -> list[str]:
    """Each wait that START_ORDER names and the file lacks."""
    problems = []
    for service, dependency, condition in START_ORDER:
        waits = configuration["services"][service].get("depends_on", {}).get(dependency, {})
        if waits.get("condition") != condition:
            problems.append(f"{service} does not wait for {dependency} to be {condition}")
    return problems


def never_started_service_problems(configuration: Configuration) -> list[str]:
    """Each service under profiles none of which `just dev` starts, so that it would never run."""
    return [
        f"{name} is under the {', '.join(profiles)} profile{'s' if len(profiles) > 1 else ''},"
        " which just dev doesn't start"
        for name, service in configuration["services"].items()
        if (profiles := service.get("profiles", [])) and DEV_PROFILES.isdisjoint(profiles)
    ]


def profiled_service_problems(configuration: Configuration) -> list[str]:
    """Each service under a profile that may run as root or in root's group, or keep a capability.

    The live checks start no service under a profile, so the static rules are all that hold one to
    ADR-019 and ADR-156: it runs as `user: "<uid>:<gid>"`, both numbers and neither of them 0, and
    adds no group but by a non-zero number. A user or group given by name could still be root's
    inside the image, so only a number counts, and a bare uid isn't enough: Docker takes its groups
    from the image's /etc/passwd and /etc/group, and gives one they lack group 0 (ADR-167). Run on
    the file as written too, where a user or group given through a variable isn't a number, since a
    developer's own infra/deploy/.env could set that variable to 0.
    """
    problems = []
    for name, service in configuration["services"].items():
        if not service.get("profiles"):
            continue
        user = user_of(service)
        if not is_number(user) or is_root(user):
            problems.append(f"{name} is under a profile but sets no numeric non-root user")
        primary = primary_group_of(service)
        if primary is None or not is_number(primary):
            problems.append(
                f"{name} is under a profile but names no numeric group, so Docker may run it in the"
                " root group"
            )
        problems += [
            f"{name} is under a profile but adds the group {group}, which isn't a number, so it may"
            " be the root group inside its image"
            for group in added_groups_of(service)
            if not is_number(group)
        ]
        if any(is_root(group) for group in groups_of(service)):
            problems.append(f"{name} is under a profile but runs in the root group")
        if ALL_CAPABILITIES not in service.get("cap_drop", []):
            problems.append(f"{name} is under a profile but keeps its capabilities")
    return problems


def volume_lost_on_reset_problems(configuration: Configuration) -> list[str]:
    """Each volume but the database's that `just db-reset` would delete with it.

    That is any other named volume the file creates, and any anonymous one a service mounts:
    `down --volumes` removes both, and leaves an external volume, which the file only uses. An
    anonymous volume that an image declares with `VOLUME` shows in neither, so the file's rules ask
    a service to mount its own folder over it.
    """
    problems = [
        f"the file declares the named volume {name}, which just db-reset would delete"
        for name, volume in configuration.get("volumes", {}).items()
        if name not in NAMED_VOLUMES and not volume.get("external")
    ]
    problems += [
        f"{name} mounts an anonymous volume at {volume.get('target')}, which just db-reset would"
        " delete"
        for name, service in configuration["services"].items()
        for volume in service.get("volumes", [])
        if volume.get("type") == "volume" and not volume.get("source")
    ]
    return problems


def database_volume_problems(configuration: Configuration) -> list[str]:
    """Each way to the database's files but its own service's mount (ADR-145).

    That is another service mounting the volume, another key, external or not, that names the
    same volume Compose resolves the database's to, and any service that takes another one's
    volumes through `volumes_from`.
    """
    volumes = configuration.get("volumes", {})
    database = volumes.get(DATABASE_VOLUME, {}).get("name")
    problems = [
        f"the file names the database's volume again, as {key}"
        for key, volume in volumes.items()
        if key != DATABASE_VOLUME and database and volume.get("name") == database
    ]
    problems += [
        f"{name} mounts the database's volume, which only {DATABASE_SERVICE} may"
        for name, service in configuration["services"].items()
        for volume in service.get("volumes", [])
        if volume.get("source") == DATABASE_VOLUME and name != DATABASE_SERVICE
    ]
    problems += [
        f"{name} takes another container's volumes through volumes_from"
        for name, service in configuration["services"].items()
        if service.get("volumes_from")
    ]
    return problems


def variables_read(compose_text: str) -> dict[str, bool]:
    """Each key the file interpolates, and whether every place that reads it gives a default.

    Comment lines read nothing.
    """
    defaults: dict[str, bool] = {}
    for line in compose_text.splitlines():
        if line.lstrip().startswith("#"):
            continue
        for match in VARIABLE.finditer(line):
            key = match.group("braced") or match.group("bare")
            has_default = match.group("operator") in DEFAULT_OPERATORS
            defaults[key] = defaults.get(key, True) and has_default
    return defaults


def passed_through_keys(written: Configuration) -> set[str]:
    """Each key a service takes from the environment as it is: ``- KEY``, or ``KEY:`` bare."""
    keys: set[str] = set()
    for service in written["services"].values():
        environment = service.get("environment") or {}
        if isinstance(environment, list):
            keys.update(entry for entry in environment if "=" not in entry)
        else:
            keys.update(key for key, value in environment.items() if value is None)
    return keys


def environment_keys_read(compose_text: str, written: Configuration) -> dict[str, bool]:
    """Each key the file reads from the environment, and whether it always has a default."""
    keys = variables_read(compose_text)
    for key in passed_through_keys(written):
        keys[key] = False
    return keys


def unlisted_key_problems(keys: Mapping[str, bool], env_example_text: str) -> list[str]:
    """Each key the file reads that .env.example does not list."""
    listed = set(LISTED_KEY.findall(env_example_text))
    return [f".env.example does not list {key}" for key in sorted(set(keys) - listed)]


def unmapped_secret_problems(keys: Mapping[str, bool]) -> list[str]:
    """Each key the file reads with no default, a secret, that SECRET_HOLDERS doesn't map."""
    return [
        f"{key} is read with no default, so it is a secret: name the services that may hold it in "
        "SECRET_HOLDERS"
        for key, has_default in sorted(keys.items())
        if not has_default and key not in SECRET_HOLDERS
    ]


def postgres_tag_problems(configuration: Configuration, testcontainers_text: str) -> list[str]:
    """The stack's PostgreSQL tag when it is not the tests'.

    Args:
        configuration: the file as Compose resolves it.
        testcontainers_text: TestcontainersConfiguration.java, which names the tests' PostgreSQL.

    Returns:
        The problem when the two differ, so a bump of one copy fails until the other follows.
    """
    problems = []
    stack_postgres = configuration["services"]["postgres"].get("image")
    tests_postgres = TESTS_POSTGRES_TAG.search(testcontainers_text)
    if tests_postgres is None or tests_postgres.group("image") != stack_postgres:
        found = tests_postgres.group("image") if tests_postgres else "no POSTGRES_IMAGE"
        problems.append(
            f"the stack runs {stack_postgres} but the tests {found}: bump both together"
        )
    return problems


def wiremock_tag_problems(configuration: Configuration, pom_text: str) -> list[str]:
    """The stack's WireMock image when it is not the core's test WireMock's version.

    Dependabot bumps the pom's wiremock.version alone, so without this check the tests would run the
    stubs on one version and the fake Esri on another.

    Args:
        configuration: the file as Compose resolves it.
        pom_text: the core's pom.xml, which names the tests' WireMock.

    Returns:
        The problem when the two differ, or when either is missing.
    """
    stack_wiremock = configuration["services"].get("wiremock", {}).get("image")
    tests_wiremock = POM_WIREMOCK_VERSION.search(pom_text)
    expected = f"{WIREMOCK_IMAGE}:{tests_wiremock.group('version')}" if tests_wiremock else None
    if expected is None or stack_wiremock != expected:
        found = expected or "no wiremock.version"
        runs = f"runs {stack_wiremock}" if stack_wiremock else "has no wiremock service"
        return [f"the stack {runs} but the tests {found}: bump both together"]
    return []


def environment_variable_name(property_key: str) -> str:
    """The environment variable Spring Boot binds to a property, `a.b-c` to `A_BC`.

    Dots become underscores, dashes are dropped, and the rest is upper case.
    """
    return property_key.replace(".", "_").replace("-", "").upper()


def core_default_problems(written: Configuration, core_properties_text: str) -> list[str]:
    """Each default the core's environment gives that the core's application.properties sets apart.

    Compose always passes such a variable, so a core under `just dev` never reads the file's own
    value, and a change to one copy alone would leave the stack and the tests apart (ADR-187
    decision 7). A DISPATCHFLOW_SOLVE_, DISPATCHFLOW_OPTIMIZER_GRACE or DISPATCHFLOW_OSRM_TIMEOUT
    variable with a default that binds no property there is named too: it would bind nothing, as one
    spelled with the property's dashes as underscores does.

    Args:
        written: the file as written, which still shows each variable's default.
        core_properties_text: the core's application.properties.

    Returns:
        The problems, one for each variable, in the order of their names.
    """
    properties = {
        environment_variable_name(found.group("key")): (
            found.group("key"),
            found.group("value").strip(),
        )
        for found in PROPERTY_LINE.finditer(core_properties_text)
    }
    environment = written["services"].get("core", {}).get("environment") or {}
    if isinstance(environment, list):
        environment = dict(entry.split("=", 1) for entry in environment if "=" in entry)
    problems = []
    for name, value in sorted(environment.items()):
        defaulted = DEFAULTED_VARIABLE.match(value or "")
        if defaulted is None or defaulted.group("key") != name:
            continue
        bound = properties.get(name)
        if bound is None:
            if name.startswith(COPIED_SETTINGS_PREFIXES):
                problems.append(f"core's {name} binds no property of application.properties")
            continue
        key, setting = bound
        default = defaulted.group("default")
        if default != setting:
            problems.append(
                f"core's {name} defaults to {default} but application.properties sets "
                f"{key}={setting}: change both together"
            )
    return problems


def toolchain_pin_problems(
    mise_text: str, dockerfile_text: str, frontend_package_text: str, optimizer_dockerfile_text: str
) -> list[str]:
    """Each copy of a mise.toml pin that another file repeats and that differs from it.

    Dependabot can't read mise.toml, so it bumps a copy alone, and this names the pair until the
    other follows (ADR-182).

    Args:
        mise_text: mise.toml, which pins every toolchain for the laptops and CI.
        dockerfile_text: the web app's Dockerfile.dev, whose base image is Node's major.
        frontend_package_text: src/frontend/package.json, whose packageManager names pnpm.
        optimizer_dockerfile_text: the optimizer's Dockerfile, which copies uv from its image.

    Returns:
        One problem per pair that differs or whose copy can't be read.
    """
    try:
        tools = tomllib.loads(mise_text).get("tools", {})
    except tomllib.TOMLDecodeError:
        return ["mise.toml is not TOML, so its pins can't be checked"]
    if not isinstance(tools, dict):
        return ["mise.toml's tools are no table, so its pins can't be checked"]
    problems = []
    node = NODE_BASE_MAJOR.search(dockerfile_text)
    pinned_node = MISE_NODE_MAJOR.match(str(tools.get("node", "")))
    if node is None or pinned_node is None or node.group("major") != pinned_node.group("major"):
        problems.append("Dockerfile.dev's Node major differs from mise.toml's: bump both together")
    try:
        package_manager = json.loads(frontend_package_text).get("packageManager")
    except json.JSONDecodeError:
        problems.append(
            "src/frontend/package.json is not JSON, so its packageManager can't be checked"
        )
    else:
        if package_manager != f"pnpm@{tools.get('pnpm')}":
            problems.append(
                "src/frontend/package.json's packageManager names another pnpm than mise.toml's:"
                " bump both together"
            )
    uv = UV_COPIED.search(optimizer_dockerfile_text)
    if uv is None or uv.group("version") != tools.get("uv"):
        problems.append(
            "the optimizer's Dockerfile copies another uv than mise.toml's: bump both together"
        )
    return problems


def data_image_pin_problems(configuration: Configuration, justfile_text: str) -> list[str]:
    """Each data service whose image differs from the justfile's pin of it.

    Args:
        configuration: the file as Compose resolves it.
        justfile_text: the root justfile, whose `just data` steps run caddy_image's shell and
            osrm_image's preparation.

    Returns:
        One problem per service whose two copies differ, so a bump of one fails until the other
        follows, and one per service the stack lacks.
    """
    problems = []
    for service, variable in DATA_IMAGE_PINS:
        pinned = re.search(rf'^{variable} := "(?P<image>[^"]+)"', justfile_text, re.MULTILINE)
        found = pinned.group("image") if pinned else f"no {variable}"
        if service not in configuration["services"]:
            problems.append(
                f"the stack has no {service} service, which runs the justfile's {variable}, {found}"
            )
            continue
        stack_image = configuration["services"][service].get("image")
        if pinned is None or stack_image != found:
            problems.append(
                f"the {service} service runs {stack_image} but the justfile's {variable} is "
                f"{found}: bump both together"
            )
    return problems


def osrm_test_image_problems(justfile_text: str, osrm_test_text: str) -> list[str]:
    """The OSRM image the core's adapter tests start, when it is not the justfile's osrm_image.

    The tests prepare and serve their hand-written map with the image that prepared the stack's road
    network, so a bump of one copy fails until they follow, digest pins included (ADR-047).

    Args:
        justfile_text: the root justfile, which pins osrm_image.
        osrm_test_text: TestRoadsOsrm.java, which names the OSRM tests' image.

    Returns:
        The problem when the two differ.
    """
    pinned = re.search(r'^osrm_image := "(?P<image>[^"]+)"', justfile_text, re.MULTILINE)
    tested = TESTS_OSRM_IMAGE.search(osrm_test_text)
    if pinned is not None and tested is not None and tested.group("image") == pinned.group("image"):
        return []
    found = tested.group("image") if tested else "no OSRM_IMAGE"
    expected = pinned.group("image") if pinned else "no osrm_image"
    return [
        f"TestRoadsOsrm starts {found} but the justfile's osrm_image is {expected}: "
        "bump both together"
    ]


def osrm_log_problems(written: Configuration) -> list[str]:
    """The osrm service when OSRM may log more than its errors (NFR-19, ADR-224).

    OSRM warns of a request it fails on with the request's whole address, which holds every
    coordinate of a call by GET. It takes a level it doesn't know as INFO, without a word, so the
    level must be ERROR as written here. A shell or an entrypoint around OSRM can swallow the
    option, so the service must run OSRM directly.

    Args:
        written: the file as written, since a developer's own .env could set a variable's level.

    Returns:
        The one problem, or none when the stack has no osrm service, which data_image_pin_problems
        names.
    """
    if "osrm" not in written["services"]:
        return []
    service = written["services"]["osrm"]
    command = service.get("command") or []
    runs_osrm_directly = not service.get("entrypoint") and command[:1] == [OSRM_SERVER]
    if runs_osrm_directly and OSRM_LOGS_ONLY_ERRORS in itertools.pairwise(command):
        return []
    return [
        "osrm may log a failed request's coordinates: it must set no entrypoint, and its command "
        f"must be a list that starts with {OSRM_SERVER} and holds "
        f"{', '.join(OSRM_LOGS_ONLY_ERRORS)}"
    ]


def caddyfile_problems(caddyfile_text: str) -> list[str]:
    """Each way the tiles service's Caddyfile would let a file it serves be read as a page.

    The files reach the browser on the web app's own origin, where a page could call /api/
    (ADR-148), so every answer needs nosniff and a policy that sandboxes it, and the binary files,
    which Caddy gives no type, need one of their own.

    Args:
        caddyfile_text: infra/deploy/tiles/Caddyfile.

    Returns:
        One problem per missing header, per binary path with no type of its own, and for a listing.
    """
    text = CADDY_COMMENT.sub("", caddyfile_text)
    every_answer = "\n".join(
        [match.group("body") for match in CADDY_HEADER_BLOCK.finditer(text)]
        + [match.group("body") for match in CADDY_HEADER_LINE.finditer(text)]
    )
    problems = []
    if not CADDY_NOSNIFF.search(every_answer):
        problems.append(
            "the tiles Caddyfile sets no X-Content-Type-Options nosniff on every answer"
        )
    if not CADDY_SANDBOX_POLICY.search(every_answer):
        problems.append(
            "the tiles Caddyfile sets no Content-Security-Policy with sandbox on every answer"
        )
    matchers = {
        match.group("name"): match.group("paths").split()
        for match in CADDY_PATH_MATCHER.finditer(text)
    }
    typed = {
        path
        for match in CADDY_BINARY_TYPE.finditer(text)
        for path in matchers.get(match.group("name"), [])
    }
    problems += [
        f"the tiles Caddyfile gives {path} no Content-Type application/octet-stream"
        for path in TILES_BINARY_PATHS
        if path not in typed
    ]
    if CADDY_BROWSE.search(text):
        problems.append("the tiles Caddyfile lists folders with browse")
    return problems


def env_file_in_build_problems(configuration: Configuration) -> list[str]:
    """Each image whose build context holds infra/deploy/.env, unless its ignore file keeps it out.

    BuildKit reads ``<dockerfile>.dockerignore`` beside the Dockerfile in place of the context's own
    .dockerignore, and the root has none, so for a context at infra/deploy/ or above it that file
    alone keeps every dev password out of the image.

    Args:
        configuration: the file as Compose resolves it, with each build's context an absolute path.

    Returns:
        One problem per such service with no ignore file of its own, and one per way its ignore
        file may let the .env file in.
    """
    problems = []
    for name, service in configuration["services"].items():
        build = service.get("build")
        if not build:
            continue
        problems += [
            f"{name}'s additional context {context} holds infra/deploy/.env, which no ignore file "
            "filters: name a folder that doesn't hold it"
            for context, source in additional_contexts(build).items()
            if exposes_env_file(source)
        ]
        if not exposes_env_file(str(build["context"])):
            continue
        ignore_name = f"{build.get('dockerfile') or DEFAULT_DOCKERFILE}{IGNORE_FILE_SUFFIX}"
        ignore_file = Path(build["context"]) / ignore_name
        if not ignore_file.is_file():
            problems.append(
                f"{name} builds from a context that holds infra/deploy/.env, but has no "
                f"{ignore_name} beside its Dockerfile: write one that starts with "
                f"{IGNORE_EVERYTHING}"
            )
            continue
        env_file = Path(os.path.relpath(ENV_FILE, build["context"])).as_posix()
        problems += [
            f"{name}'s {ignore_name} {problem}"
            for problem in dockerignore_problems(read(ignore_file), env_file)
        ]
    return problems


def additional_contexts(build: dict[str, Any]) -> dict[str, str]:
    """A build's named contexts, which Compose writes as a mapping or as ``name=path`` entries.

    BuildKit sends a named context whole: no ignore file filters it, so one that holds
    infra/deploy/.env would carry every dev password into the build. The build allow-list refuses
    named contexts today (ADR-167); this stays so that allowing them again keeps .env out.
    """
    named = build.get("additional_contexts") or {}
    if isinstance(named, dict):
        return {str(name): str(source) for name, source in named.items()}
    return dict(str(entry).split("=", 1) for entry in named)


def dockerignore_problems(ignore_text: str, env_file: str) -> list[str]:
    """Each way an ignore file may let infra/deploy/.env into the build context.

    It must ignore everything first, let back in nothing that is the .env file or a folder holding
    it, and ignore every .env file again after its last re-include, so a folder let back in brings
    none. A re-include is matched as Docker cleans it, and with fnmatch, whose ``*`` also crosses
    a ``/``. Docker's Go patterns also read ``[^...]`` classes and backslash escapes, which
    fnmatch doesn't, so such a re-include can go unnamed: the ``**/.env*`` the rule requires after
    the last re-include is what keeps the file out whatever the re-includes match. A UTF-8
    byte-order mark is dropped first, as Docker drops it.

    Args:
        ignore_text: the ignore file.
        env_file: infra/deploy/.env's path relative to the build context, with ``/`` separators.

    Returns:
        Each problem, worded to follow the ignore file's name.
    """
    patterns = [
        line.strip()
        for line in ignore_text.removeprefix(BYTE_ORDER_MARK).splitlines()
        if line.strip() and not line.lstrip().startswith("#")
    ]
    parts = env_file.split("/")
    held = ["/".join(parts[: depth + 1]) for depth in range(len(parts))]
    problems = []
    if not patterns or patterns[0] != IGNORE_EVERYTHING:
        problems.append(
            f"does not start with {IGNORE_EVERYTHING}: make {IGNORE_EVERYTHING} its first pattern"
        )
    re_includes = [index for index, pattern in enumerate(patterns) if pattern.startswith("!")]
    for index in re_includes:
        cleaned = posixpath.normpath(patterns[index][1:].strip().lstrip("/"))
        if cleaned == "." or any(fnmatch.fnmatchcase(path, cleaned) for path in held):
            problems.append(
                f"lets {patterns[index]} back in, and infra/deploy/.env with it: let in only "
                "folders that don't hold it"
            )
    last_re_include = max(re_includes, default=-1)
    if EVERY_ENV_FILE not in patterns[last_re_include + 1 :]:
        problems.append(
            f"has no {EVERY_ENV_FILE} after its last ! pattern: add it there, so no folder let "
            "back in brings a .env file"
        )
    return problems


def tests_postgres_command(testcontainers_text: str) -> list[str] | None:
    """The tests' PostgreSQL command, without their own fsync=off, or None when it isn't written."""
    written = TESTS_POSTGRES_COMMAND.search(testcontainers_text)
    if written is None:
        return None
    command = JAVA_STRING.findall(written.group("body"))
    for index in range(len(command) - 1):
        if tuple(command[index : index + 2]) == TESTS_ONLY_OPTION:
            return command[:index] + command[index + 2 :]
    return command


def postgres_command_problems(configuration: Configuration, testcontainers_text: str) -> list[str]:
    """The stack's PostgreSQL command when it differs from the tests' (ADR-152 decision 2)."""
    stack = configuration["services"]["postgres"].get("command")
    tests = tests_postgres_command(testcontainers_text)
    if tests is None or stack != tests:
        return [
            "the stack's postgres command differs from TestcontainersConfiguration's "
            "POSTGRES_COMMAND: change both together"
        ]
    return []


def check_live_stack(environment: dict[str, str]) -> int:
    """Starts the stack in its own project, checks it, and removes it whatever happened.

    Returns:
        0 when the stack was removed, 1 when the removal failed; a failed check raises instead.
    """
    remove_leftover_check_projects(environment)
    project = f"{PROJECT_PREFIX}-{secrets.token_hex(4)}"
    configuration = read_compose_configuration(environment, interpolate=True)
    with tempfile.TemporaryDirectory() as folder:
        override = Path(folder) / "compose.check.yaml"
        override.write_text(build_compose_override(configuration, project), encoding="utf-8")
        stack = LiveStack(project, override, environment)
        try:
            stack.start()
            stack.check_no_process_runs_as_root_or_in_its_group()
            stack.check_crash_dumps_are_disabled()
            stack.check_migrate_succeeded()
            stack.check_postgres_settings()
            stack.check_core_connects_as_app_role()
            stack.check_core_runs_in_israels_zone()
            stack.check_proxy_keeps_the_browsers_headers()
            stack.check_dev_server_answers_no_other_origin()
            say(
                "ok: the stack starts healthy, as no root and with no crash dump, and migrate, the "
                "roles, the settings and the proxy check out"
            )
        finally:
            removed = remove_project(project, environment)
    return 0 if removed else 1


def build_compose_override(configuration: Configuration, project: str) -> str:
    """An override that drops every published port and tags the core's image with the project."""
    lines = ["services:"]
    for name, service in configuration["services"].items():
        settings = []
        if service.get("ports"):
            settings.append("    ports: !reset []")
        if name in CORE_IMAGE_SERVICES:
            settings.append(f"    image: {CORE_IMAGE}:{project}")
        if settings:
            lines += [f"  {name}:", *settings]
    return "\n".join(lines) + "\n"


def finished_check_projects(listing: list[dict[str, Any]]) -> list[str]:
    """The check projects in ``docker compose ls --all`` whose containers have all stopped.

    A project still running, or being created, may be another worktree's check, so it stays.
    """
    finished = []
    for project in listing:
        name = str(project.get("Name", ""))
        states = {
            match.group("state") for match in PROJECT_STATE.finditer(project.get("Status", ""))
        }
        if name.startswith(f"{PROJECT_PREFIX}-") and states and states <= FINISHED_STATES:
            finished.append(name)
    return finished


def parse_user_or_group_ids(status_text: str, kind: str) -> list[str]:
    """The real, effective, saved and file-system ids of a process.

    Args:
        status_text: its /proc/<pid>/status.
        kind: ``Uid`` or ``Gid``.

    Raises:
        CheckFailedError: when the status names none, so the root check can't pass unchecked.
    """
    found = STATUS_IDS[kind].search(status_text)
    if found is None:
        raise CheckFailedError(f"a process's status names no {kind}")
    return found.group("ids").split()


def parse_all_group_ids(status_text: str) -> list[str]:
    """The four group ids of a process, then the groups added to them, from its /proc/<pid>/status.

    Raises:
        CheckFailedError: when the status names no Gid or no Groups, so the group check can't pass
            unchecked.
    """
    ids = parse_user_or_group_ids(status_text, "Gid")
    added = STATUS_GROUPS.search(status_text)
    if added is None:
        raise CheckFailedError("a process's status names no Groups")
    return [*ids, *added.group("groups").split()]


def root_process_problems(who: str, status_text: str) -> list[str]:
    """Whether a process runs as root, or in root's group, by any of its ids.

    Args:
        who: the process, as a problem names it, such as "core's main process".
        status_text: its /proc/<pid>/status.

    Returns:
        The problems found, none when each user and group id is another's (ADR-019, ADR-156).
    """
    problems = []
    if any(is_root(uid) for uid in parse_user_or_group_ids(status_text, "Uid")):
        problems.append(f"{who} runs as root")
    if any(is_root(group) for group in parse_all_group_ids(status_text)):
        problems.append(f"{who} runs in the root group")
    return problems


def crash_dump_problems(name: str, limits_text: str, command_lines: str) -> list[str]:
    """What a crash of any process of a service would leave of its memory (ADR-226).

    The file's limit is only where a process starts: it may lower its own to 0, at which the kernel
    hands the dump over again. Every process counts, since a service with `init: true` runs its
    program under Docker's own, but for the steps in which Docker is still starting one.

    Args:
        name: the service.
        limits_text: what READ_EVERY_LIMIT prints in it.
        command_lines: what READ_EVERY_COMMAND_LINE prints in it.

    Returns:
        The problems found, none when neither a dump nor Java's own report would be written.

    Raises:
        CheckFailedError: when the limits name no core-file size.
    """
    limits = {
        match["soft"]
        for match in CORE_FILE_LIMIT.finditer(limits_text)
        if not match["process"].startswith(DOCKER_STEP_PREFIX)
    }
    if not limits:
        raise CheckFailedError(f"{name}'s limits name no core file size")
    problems = [
        f"a process of {name} has a core-file limit of {limit} and not {NO_CRASH_DUMP}, so a crash "
        "may leave a dump of its memory"
        for limit in sorted(limits - {str(NO_CRASH_DUMP)})
    ]
    commands = [line.split("\0") for line in command_lines.splitlines()]
    if any(
        posixpath.basename(program) == JAVA and NO_JAVA_CRASH_REPORT not in arguments
        for program, *arguments in commands
    ):
        problems.append(
            f"{name}'s Java writes a crash report, which quotes its memory: start it with "
            f"{NO_JAVA_CRASH_REPORT}"
        )
    return problems


def proxy_problems(answers: Iterable[tuple[dict[str, str], int, int]]) -> list[str]:
    """Each call through the proxy whose status isn't the one the core must answer.

    Args:
        answers: each call's headers, the status the core must answer, and the status it did.

    Returns:
        One problem per call that answered otherwise.
    """
    return [
        f"through the web proxy, a call to {PROBE_PATH} with {headers} answered {status}, "
        f"not {expected}"
        for headers, expected, status in answers
        if status != expected
    ]


def remove_leftover_check_projects(environment: dict[str, str]) -> None:
    """Removes what a killed earlier check left, once every container of its project has stopped."""
    result = run(
        ["docker", "compose", "ls", "--all", "--format", "json"],
        environment,
    )
    if result.returncode != 0:
        raise CheckFailedError(f"docker compose ls failed: {result.stderr.strip()}")
    for project in finished_check_projects(parse_json_lines(result.stdout)):
        say(f"removing {project}, which an interrupted check left behind")
        if not remove_project(project, environment):
            raise CheckFailedError(f"could not remove {project}, which an earlier check left")


def remove_project(project: str, environment: dict[str, str]) -> bool:
    """Removes a check project's containers, network, volume and images; says so when it can't.

    ``--rmi local`` removes the images the project built, the core's own tag among them in the
    Compose this was checked with; the tag is removed by name only if one still exists.
    """
    removals = [
        run(
            build_compose_command(
                "down", "--volumes", "--remove-orphans", "--rmi", "local", project=project
            ),
            environment,
        )
    ]
    core_image = f"{CORE_IMAGE}:{project}"
    if run(["docker", "image", "inspect", core_image], environment).returncode == 0:
        removals.append(run(["docker", "image", "rm", core_image], environment))
    failed = [result for result in removals if result.returncode != 0]
    for result in failed:
        print(f"FAILED to remove {project}: {result.stderr.strip()}", file=sys.stderr, flush=True)
    return not failed


class LiveStack:
    """compose.dev.yaml started under the check's own project name, with no port on the host."""

    def __init__(self, project: str, override: Path, environment: dict[str, str]) -> None:
        """Names the stack; nothing starts until ``start``."""
        self.project = project
        self.override = override
        self.environment = environment

    def build_compose_command(self, *arguments: str) -> list[str]:
        """A docker compose command line against this project."""
        return build_compose_command("-f", str(self.override), *arguments, project=self.project)

    def run_or_fail(self, command: list[str], what: str) -> str:
        """Runs a command that must succeed, and returns what it printed."""
        result = run(command, self.environment)
        if result.returncode != 0:
            raise CheckFailedError(f"{what} failed: {result.stderr.strip()}")
        return result.stdout

    def start(self) -> None:
        """Builds the images and waits for each service under no profile: healthy, or done."""
        say(f"starting the stack as {self.project}; the first build takes several minutes")
        result = subprocess.run(
            self.build_compose_command(
                "up", "--build", "--wait", "--wait-timeout", str(WAIT_SECONDS)
            ),
            env=self.environment,
            check=False,
        )
        if result.returncode != 0:
            raise CheckFailedError(f"the stack did not start healthy:\n{self.logs()}")

    def running_services(self) -> list[str]:
        """The services with a running container, which leaves out the finished migrate step."""
        services = parse_json_lines(
            self.run_or_fail(
                self.build_compose_command("ps", "--format", "json"), "docker compose ps"
            )
        )
        return [str(service["Service"]) for service in services]

    def check_no_process_runs_as_root_or_in_its_group(self) -> None:
        """Each running service's main process, and what it execs, runs outside root and its group.

        Each of its real, effective, saved and file-system ids counts, and each group added to it
        (ADR-019, ADR-156). It reads them inside the container's own namespace, so a daemon that
        remaps users can't hide root. A health check, or a ``docker compose exec``, runs as the
        container's user, which an entrypoint that drops only its main process to another user
        leaves root, so it reads an exec's own ids too (ADR-169). An image whose user has no line
        in its /etc/passwd runs in group 0, which the user alone doesn't show (ADR-167).
        """
        problems: list[str] = []
        for name in self.running_services():
            status = self.run_or_fail(
                self.build_compose_command("exec", "-T", name, "cat", "/proc/1/status"),
                f"reading {name}'s user and groups",
            )
            problems += root_process_problems(f"{name}'s main process", status)
            exec_status = self.run_or_fail(
                self.build_compose_command("exec", "-T", name, "cat", "/proc/self/status"),
                f"reading what an exec in {name} runs as",
            )
            problems += root_process_problems(f"a health check or exec in {name}", exec_status)
        if problems:
            raise CheckFailedError("; ".join(problems))

    def check_crash_dumps_are_disabled(self) -> None:
        """No process of a running service would leave a copy of its memory (ADR-226)."""
        problems: list[str] = []
        for name in self.running_services():
            limits, command_lines = (
                self.run_or_fail(
                    self.build_compose_command("exec", "-T", name, "sh", "-c", script),
                    f"reading {name}'s processes",
                )
                for script in (READ_EVERY_LIMIT, READ_EVERY_COMMAND_LINE)
            )
            problems += crash_dump_problems(name, limits, command_lines)
        if problems:
            raise CheckFailedError("; ".join(problems))

    def check_migrate_succeeded(self) -> None:
        """The one-shot migrate step ran to its end and exited 0."""
        output = self.run_or_fail(
            self.build_compose_command("ps", "--all", "--format", "json", "migrate"),
            "docker compose ps",
        )
        containers = parse_json_lines(output)
        if len(containers) != 1 or containers[0].get("ExitCode") != 0:
            raise CheckFailedError(f"the migrate step did not exit 0: {output.strip()}")

    def query(self, sql: str) -> str:
        """Runs one query as the superuser, inside the postgres container."""
        return self.run_or_fail(
            self.build_compose_command(
                "exec",
                "-T",
                "postgres",
                "psql",
                "-U",
                "postgres",
                "-d",
                "dispatchflow",
                "-tA",
                "-c",
                sql,
            ),
            "psql",
        ).strip()

    def check_postgres_settings(self) -> None:
        """#250's settings reach the server from the postgres service's command line."""
        for setting, expected in SERVER_SETTINGS.items():
            actual = self.query(f"SHOW {setting}")
            if actual != expected:
                raise CheckFailedError(f"the server's {setting} is {actual!r}, not {expected!r}")

    def check_core_connects_as_app_role(self) -> None:
        """Every Java connection is app's: migrate's are closed, and the core's pool is open."""
        roles = self.query(
            "SELECT string_agg(DISTINCT usename, ',') FROM pg_catalog.pg_stat_activity "
            f"WHERE application_name = '{JDBC_APPLICATION_NAME}'"
        )
        if not roles:
            raise CheckFailedError(
                f"no connection is named {JDBC_APPLICATION_NAME!r}: "
                "did the core set an application_name?"
            )
        if roles != "app":
            raise CheckFailedError(f"the core's connections are {roles!r}, not only 'app'")

    def check_core_runs_in_israels_zone(self) -> None:
        """The core's image starts its JVM in Asia/Jerusalem (ADR-088, #250)."""
        result = subprocess.run(
            self.build_compose_command("exec", "-T", "core", "cat", "/proc/1/cmdline"),
            env=self.environment,
            capture_output=True,
            check=False,
        )
        if result.returncode != 0:
            raise CheckFailedError(
                f"reading the core's command line failed: {result.stderr.decode().strip()}"
            )
        if JVM_ZONE_FLAG not in result.stdout.split(b"\0"):
            raise CheckFailedError(
                "the core's JVM does not start with -Duser.timezone=Asia/Jerusalem"
            )

    def send_through_dev_server(self, method: str, headers: dict[str, str]) -> dict[str, Any]:
        """Sends one request through the web container's dev server, and reads its answer."""
        output = self.run_or_fail(
            self.build_compose_command(
                "exec",
                "-T",
                "web",
                "node",
                "-e",
                PROXY_PROBE,
                method,
                PROBE_PATH,
                json.dumps(headers),
            ),
            "the web container's probe",
        )
        answer: dict[str, Any] = json.loads(output)
        return answer

    def check_proxy_keeps_the_browsers_headers(self) -> None:
        """The proxy passes Host and Sec-Fetch-Site on as the browser sent them (ADR-148).

        A same-origin call from a loopback host is signed in. A same-site one is refused, which a
        dropped Sec-Fetch-Site would let through, and so is one whose Host is another name, which
        a proxy that set its own Host would turn into a loopback one.
        """
        answers = [
            (headers, expected, int(self.send_through_dev_server("GET", headers)["status"]))
            for headers, expected in PROXY_CALLS
        ]
        problems = proxy_problems(answers)
        if problems:
            raise CheckFailedError("; ".join(problems))

    def check_dev_server_answers_no_other_origin(self) -> None:
        """Neither a preflight nor a call from another localhost port is let through by CORS."""
        preflight = {"origin": OTHER_ORIGIN, "access-control-request-method": "POST"}
        for method, headers in (("OPTIONS", preflight), ("GET", {"origin": OTHER_ORIGIN})):
            allowed = self.send_through_dev_server(method, headers)["allowOrigin"]
            if allowed is not None:
                raise CheckFailedError(
                    f"the dev server lets {OTHER_ORIGIN} read a {method} answer ({allowed})"
                )

    def logs(self) -> str:
        """The last lines of every service's log, for a failure's message."""
        result = run(
            self.build_compose_command("logs", "--no-color", "--tail", str(LOG_LINES_ON_FAILURE)),
            self.environment,
        )
        return result.stdout + result.stderr


def parse_json_lines(output: str) -> list[dict[str, Any]]:
    """Reads ``--format json`` output: one object per line, or one array, by Compose's version."""
    text = output.strip()
    if not text:
        return []
    if text.startswith("["):
        parsed: list[dict[str, Any]] = json.loads(text)
        return parsed
    return [json.loads(line) for line in text.splitlines() if line.strip()]


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
