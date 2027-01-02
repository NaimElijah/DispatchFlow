"""The rules of check_dev_stack.py, each fed a configuration that breaks it (ADR-152).

Compose's own output is the input: a resolved configuration is ``config --format json``'s shape,
and a written one ``config --no-interpolate``'s. No test needs Docker; `just infra-check` then runs
the rules against the real file and the running stack.
"""

from __future__ import annotations

import os
import posixpath
import shutil
import signal
import subprocess
import sys
from pathlib import Path, PurePosixPath
from typing import Any

import pytest

if sys.platform == "win32":
    import _winapi

import check_dev_stack as check

SAFE_PORT = {"host_ip": "127.0.0.1", "published": "5173", "target": 5173}
NO_CRASH_DUMP = {"ulimits": {"core": 1}}
HARDENED = {
    "cap_drop": ["ALL"],
    "security_opt": ["no-new-privileges:true"],
    **NO_CRASH_DUMP,
}
STACK_COMMAND = ["postgres", "-c", "lc_messages=C"]
TESTS_AT_18_7 = (
    'DockerImageName WIREMOCK = DockerImageName.parse("wiremock/wiremock:3.13");\n'
    'POSTGRES_IMAGE = DockerImageName.parse("postgres:18.7");\n'
    'POSTGRES_COMMAND = {\n    "postgres",\n    "-c",\n    "fsync=off",\n    "-c",\n'
    '    "lc_messages=C"\n};\n'
)
WEB_ON_NODE_24 = "# syntax\nFROM node:24-slim\n"
MISE_ON_NODE_24 = (
    '[tools]\nnode = "24.15.0"\npnpm = "12.23.0"\nuv = "0.12.7"\njava = "temurin-25"\n'
)
FRONTEND_ON_PNPM_12_23 = '{"name": "dispatchflow-frontend", "packageManager": "pnpm@12.23.0"}'
OPTIMIZER_ON_UV_0_12_7 = (
    "FROM python:3.14-slim AS base\nCOPY --from=ghcr.io/astral-sh/uv:0.12.7 /uv /bin/uv\n"
)
OSRM_IMAGE = "ghcr.io/project-osrm/osrm-backend:26.11.0-debian"
JUSTFILE_ON_PINS = (
    f'pmtiles_image := "p"\ncaddy_image := "caddy:2.11.9-alpine"\nosrm_image := "{OSRM_IMAGE}"\n'
)
OSRM_TEST_ON_PIN = f'OSRM_IMAGE =\n        DockerImageName.parse("{OSRM_IMAGE}");\n'
SAFE_CADDYFILE = """\
{
\tadmin off
}

:8090 {
\t# A comment may say browse or header @binary without counting.
\theader {
\t\tX-Content-Type-Options nosniff
\t\tContent-Security-Policy "default-src 'none'; sandbox"
\t}
\t@binary path *.pmtiles *.pbf
\theader @binary Content-Type application/octet-stream

\trespond /healthz 200

\troot * /srv
\tfile_server
}
"""


SAFE_DOCKERIGNORE = """\
# Only what the image needs enters the context.

*
!src/backend/core/
!contracts/client-api/v1/
src/backend/core/target/
**/.env*
**/*.env
"""
CORE_BUILD = {"context": str(check.REPOSITORY), "dockerfile": "src/backend/core/Dockerfile"}
ENV_FILE_IN_THE_ROOT = "infra/deploy/.env"


def services(**by_name: dict[str, Any]) -> check.Configuration:
    """A configuration holding the given services."""
    return {"services": by_name}


def stack_with_core_environment(**variables: str) -> check.Configuration:
    """A stack whose core takes the given environment, as the file writes it."""
    return services(core={"environment": variables})


CORE_SOLVE_PROPERTIES = (
    "# The solve's configured values.\n"
    "dispatchflow.solve.door-window-rate=5\n"
    "dispatchflow.solve.moved-stop-cost=5m\n"
    "dispatchflow.optimizer.grace=30s\n"
    "dispatchflow.osrm.timeout=10s\n"
)


def test_given_the_properties_defaults_when_the_core_is_checked_then_none_is_named() -> None:
    """A default with no property, the stand-in's account, and a fixed value are left alone."""
    assert (
        check.core_default_problems(
            stack_with_core_environment(
                DISPATCHFLOW_SOLVE_DOORWINDOWRATE="${DISPATCHFLOW_SOLVE_DOORWINDOWRATE:-5}",
                DISPATCHFLOW_SOLVE_MOVEDSTOPCOST="${DISPATCHFLOW_SOLVE_MOVEDSTOPCOST:-5m}",
                DISPATCHFLOW_OPTIMIZER_GRACE="${DISPATCHFLOW_OPTIMIZER_GRACE:-30s}",
                DISPATCHFLOW_OPTIMIZER_BASEURL="${DISPATCHFLOW_OPTIMIZER_BASEURL:-http://optimizer:8000}",
                DISPATCHFLOW_OSRM_TIMEOUT="${DISPATCHFLOW_OSRM_TIMEOUT:-10s}",
                DISPATCHFLOW_OSRM_BASEURL="${DISPATCHFLOW_OSRM_BASEURL:-http://osrm:5000}",
                DISPATCHFLOW_STANDIN_ACCOUNT="${DISPATCHFLOW_STANDIN_ACCOUNT:-dispatcher}",
                SPRING_DATASOURCE_USERNAME="app",
            ),
            CORE_SOLVE_PROPERTIES,
        )
        == []
    )


def test_given_a_default_apart_from_the_properties_when_the_core_is_checked_then_it_is_named() -> (
    None
):
    assert check.core_default_problems(
        stack_with_core_environment(
            DISPATCHFLOW_SOLVE_MOVEDSTOPCOST="${DISPATCHFLOW_SOLVE_MOVEDSTOPCOST:-8m}"
        ),
        CORE_SOLVE_PROPERTIES,
    ) == [
        "core's DISPATCHFLOW_SOLVE_MOVEDSTOPCOST defaults to 8m but application.properties sets "
        "dispatchflow.solve.moved-stop-cost=5m: change both together"
    ]


def test_given_a_solve_variable_no_property_binds_when_the_core_is_checked_then_it_is_named() -> (
    None
):
    """Spelled with the dashes as underscores, it binds door.window.rate, which nothing reads."""
    assert check.core_default_problems(
        stack_with_core_environment(
            DISPATCHFLOW_SOLVE_DOOR_WINDOW_RATE="${DISPATCHFLOW_SOLVE_DOOR_WINDOW_RATE:-5}"
        ),
        CORE_SOLVE_PROPERTIES,
    ) == ["core's DISPATCHFLOW_SOLVE_DOOR_WINDOW_RATE binds no property of application.properties"]


@pytest.mark.parametrize(
    ("name", "default"),
    [
        ("DISPATCHFLOW_OPTIMIZER_GRACE_SECONDS", "30"),
        ("DISPATCHFLOW_OSRM_TIMEOUT_SECONDS", "10"),
    ],
)
def test_given_a_grace_variable_no_property_binds_when_the_core_is_checked_then_it_is_named(
    name: str, default: str
) -> None:
    """A misspelled grace or OSRM timeout binds nothing, so the core silently keeps the value of
    application.properties."""
    assert check.core_default_problems(
        stack_with_core_environment(**{name: f"${{{name}:-{default}}}"}),
        CORE_SOLVE_PROPERTIES,
    ) == [f"core's {name} binds no property of application.properties"]


def test_given_a_grace_apart_from_the_properties_when_the_core_is_checked_then_it_is_named() -> (
    None
):
    assert check.core_default_problems(
        stack_with_core_environment(
            DISPATCHFLOW_OPTIMIZER_GRACE="${DISPATCHFLOW_OPTIMIZER_GRACE:-45s}"
        ),
        CORE_SOLVE_PROPERTIES,
    ) == [
        "core's DISPATCHFLOW_OPTIMIZER_GRACE defaults to 45s but application.properties sets "
        "dispatchflow.optimizer.grace=30s: change both together"
    ]


def postgres_stack(**settings: Any) -> check.Configuration:
    """A stack whose postgres runs the tests' tag and command, with the given settings."""
    return services(postgres={"image": "postgres:18.7", "command": STACK_COMMAND, **settings})


@pytest.mark.parametrize(
    "port",
    [
        {"host_ip": "0.0.0.0", "published": "5173", "target": 5173},
        {"published": "5173", "target": 5173},
        "${WEB_ADDRESS}:5173:5173",
        "5173:5173",
    ],
)
def test_given_a_port_off_the_loopback_when_ports_are_checked_then_it_is_named(
    port: dict[str, Any] | str,
) -> None:
    problems = check.published_port_problems(services(web={"ports": [port]}))

    assert problems
    assert all(problem.startswith("web publishes") for problem in problems)


def test_given_ports_written_on_the_loopback_when_ports_are_checked_then_none_is_named() -> None:
    configuration = services(
        web={"ports": [SAFE_PORT]}, postgres={"ports": ["127.0.0.1:${PORT:-5432}:5432"]}
    )

    assert check.published_port_problems(configuration) == []


@pytest.mark.parametrize(
    ("setting", "named"),
    [
        ({"network_mode": "host"}, "shares the host's network_mode"),
        ({"pid": "host"}, "shares the host's pid"),
        ({"ipc": "host"}, "shares the host's ipc"),
        ({"userns_mode": "host"}, "shares the host's userns_mode"),
        ({"cgroup": "host"}, "shares the host's cgroup"),
        ({"uts": "host"}, "shares the host's uts"),
        ({"network_mode": "service:postgres"}, "shares the network_mode of service:postgres"),
        ({"pid": "container:abc"}, "shares the pid of container:abc"),
        ({"ipc": "service:postgres"}, "shares the ipc of service:postgres"),
        ({"privileged": True}, "runs privileged"),
        ({"cap_add": ["NET_ADMIN"]}, "adds capabilities"),
        ({"devices": [{"source": "/dev/kvm", "target": "/dev/kvm"}]}, "adds devices"),
        ({"security_opt": ["seccomp=unconfined"]}, "runs seccomp:unconfined"),
        ({"security_opt": ["apparmor:unconfined"]}, "runs apparmor:unconfined"),
        ({"security_opt": ["systempaths=unconfined"]}, "runs systempaths:unconfined"),
        ({"security_opt": ["label:disable"]}, "runs label:disable"),
        (
            {"security_opt": ["no-new-privileges:true", "no-new-privileges:false"]},
            "runs no-new-privileges:false",
        ),
        ({"security_opt": ["seccomp=./permissive.json"]}, "runs seccomp:./permissive.json"),
        ({"user": "root"}, "runs as root"),
        ({"user": "0:0"}, "runs as root"),
        ({"user": "00:1000"}, "runs as root"),
        ({"volumes": [{"type": "bind", "source": "/var/run/docker.sock"}]}, "Docker's socket"),
        ({"volumes": [{"type": "bind", "source": "/var/run"}]}, "Docker's socket"),
        ({"volumes": [{"type": "bind", "source": "/run/"}]}, "Docker's socket"),
        ({"volumes": [{"type": "bind", "source": str(check.ENV_FILE)}]}, "infra/deploy/.env"),
        ({"volumes": [{"type": "bind", "source": str(check.DEPLOY)}]}, "infra/deploy/.env"),
    ],
)
def test_given_a_service_with_access_to_the_host_when_checked_then_it_is_named(
    setting: dict[str, Any], named: str
) -> None:
    problems = check.host_access_problems(services(optimizer=setting))

    assert any(named in problem for problem in problems), problems


@pytest.mark.parametrize(
    "setting", [{"ipc": "private"}, {"cgroup": "private"}, {"network_mode": "none"}]
)
def test_given_a_namespace_of_its_own_when_host_access_is_checked_then_none_is_named(
    setting: dict[str, Any],
) -> None:
    assert check.host_access_problems(services(optimizer=setting)) == []


def test_given_a_non_root_confined_service_when_host_access_is_checked_then_none_is_named() -> None:
    service = {
        "user": "10001",
        "security_opt": ["no-new-privileges:true"],
        "volumes": [
            {"type": "bind", "source": str(check.DEPLOY / "postgres" / "initdb")},
            {"type": "volume", "source": "postgres-data"},
        ],
    }

    assert check.host_access_problems(services(web=service)) == []


@pytest.mark.parametrize(
    "source", [{"build": {"context": "."}}, {"image": "wiremock/wiremock:3.13.1"}]
)
def test_given_a_service_keeping_capabilities_when_hardening_is_checked_then_it_is_named(
    source: dict[str, Any],
) -> None:
    """Not only what we build: an image keeps its own capabilities unless the file drops them."""
    service = {**source, "security_opt": ["no-new-privileges:true"], **NO_CRASH_DUMP}

    assert check.hardening_problems(services(web=service)) == [
        "web keeps its capabilities: take *hardening"
    ]


def test_given_a_service_that_may_gain_privileges_when_hardening_is_checked_then_it_is_named() -> (
    None
):
    postgres = {"image": "postgres:18.7", "cap_drop": ["ALL"], **NO_CRASH_DUMP}

    assert check.hardening_problems(services(postgres=postgres)) == [
        "postgres lacks no-new-privileges:true"
    ]


@pytest.mark.parametrize(
    "limits",
    [
        {},
        {"ulimits": None},
        {"ulimits": {"nofile": 1024}},
        {"ulimits": {"core": {}}},  # core: 0, as Compose 5.8.1 resolves it
        {"ulimits": {"core": 0}},
        {"ulimits": {"core": 2}},
        {"ulimits": {"core": -1}},
        {"ulimits": {"core": {"soft": 1, "hard": -1}}},
    ],
)
@pytest.mark.parametrize(
    "source",
    [{"image": OSRM_IMAGE, "profiles": ["data"]}, {"build": {"context": "."}}],
)
def test_given_a_service_that_may_leave_a_crash_dump_when_hardening_is_checked_then_it_is_named(
    source: dict[str, Any], limits: dict[str, Any]
) -> None:
    """Where the kernel hands a dump to a program, a limit of 1 alone stops it, and a process may
    raise its soft limit up to the hard one."""
    service = {
        **source,
        "cap_drop": ["ALL"],
        "security_opt": ["no-new-privileges:true"],
        **limits,
    }

    assert check.hardening_problems(services(osrm=service)) == [
        "osrm may leave a crash dump of its memory: take *hardening, which sets ulimits: core: 1"
    ]


def test_given_hardened_services_when_hardening_is_checked_then_none_is_named() -> None:
    configuration = services(
        web={"build": {"context": "."}, **HARDENED},
        postgres={
            "image": "postgres:18.7",
            "cap_drop": ["ALL"],
            "security_opt": ["no-new-privileges=true"],
            **NO_CRASH_DUMP,
        },
    )

    assert check.hardening_problems(configuration) == []


def test_given_a_service_written_with_an_env_file_when_credentials_are_checked_then_named() -> None:
    """Interpolated, Compose folds an env file into the environment, so only as written it shows."""
    written = services(core={"env_file": [{"path": ".env", "required": False}]})
    resolved = services(core={"environment": {"SPRING_PROFILES_ACTIVE": "dev"}})

    assert check.credential_problems(resolved, written, {}) == ["core reads an env file"]


@pytest.mark.parametrize("kind", ["secrets", "configs"])
def test_given_a_compose_secret_or_config_when_credentials_are_checked_then_it_is_named(
    kind: str,
) -> None:
    """Compose keeps their values at the top of the file, apart from the services that read them."""
    resolved = {**services(core={kind: [{"source": "owner"}]}), kind: {"owner": {"content": "x"}}}

    assert check.credential_problems(resolved, services(core={}), {}) == [
        f"the file declares Compose {kind}, which the holder rule can't follow"
    ]


def test_given_a_secret_in_a_service_not_its_holder_when_checked_then_the_key_alone_is_named() -> (
    None
):
    throwaway = "4f1c0ffee"
    resolved = services(
        migrate={"environment": {"SPRING_DATASOURCE_PASSWORD": throwaway}},
        core={"environment": {"SPRING_DATASOURCE_PASSWORD": throwaway}},
    )
    written = services(migrate={}, core={})

    problems = check.credential_problems(
        resolved, written, {"DISPATCHFLOW_OWNER_PASSWORD": throwaway}
    )

    assert problems == ["core holds DISPATCHFLOW_OWNER_PASSWORD"]
    assert throwaway not in "".join(problems)


@pytest.mark.parametrize(
    ("core_waits", "optimizer_waits", "migrate_waits", "named"),
    [
        (
            "service_started",
            "service_healthy",
            "service_healthy",
            "core does not wait for migrate to be service_completed_successfully",
        ),
        (
            "service_completed_successfully",
            "service_started",
            "service_healthy",
            "core does not wait for optimizer to be service_healthy",
        ),
        (
            "service_completed_successfully",
            "service_healthy",
            "service_started",
            "migrate does not wait for postgres to be service_healthy",
        ),
    ],
)
def test_given_a_wait_too_short_when_the_order_is_checked_then_it_is_named(
    core_waits: str, optimizer_waits: str, migrate_waits: str, named: str
) -> None:
    configuration = services(
        core={
            "depends_on": {
                "migrate": {"condition": core_waits},
                "optimizer": {"condition": optimizer_waits},
            }
        },
        migrate={"depends_on": {"postgres": {"condition": migrate_waits}}},
    )

    assert check.start_order_problems(configuration) == [named]


def test_given_every_way_compose_reads_a_key_when_variables_are_read_then_each_is_found() -> None:
    compose_text = "\n".join(
        [
            "# ${IN_A_COMMENT}",
            "  A: ${WITH_DEFAULT:-x}",
            "  B: ${REQUIRED:?set it}",
            "  C: $BARE_KEY",
            "  D: $$NOT_A_KEY and $$(command)",
            "  E: ${PLAIN}",
            "  F: ${MIXED:-x} ${MIXED}",
            "  G: ${UNSET_DEFAULT-x}",
            "  H: ${REPLACED:+x}",
        ]
    )

    assert check.variables_read(compose_text) == {
        "WITH_DEFAULT": True,
        "REQUIRED": False,
        "BARE_KEY": False,
        "PLAIN": False,
        "MIXED": False,
        "UNSET_DEFAULT": True,
        "REPLACED": False,
    }


def test_given_keys_passed_through_bare_when_keys_are_read_then_they_count_as_secrets() -> None:
    """``- KEY``, or ``KEY:`` with no value, takes the key from the environment as it is."""
    written = services(
        core={"environment": ["SPRING_PROFILES_ACTIVE=dev", "DISPATCHFLOW_LISTED_TOKEN"]},
        optimizer={"environment": {"DISPATCHFLOW_MAPPED_TOKEN": None, "MODE": "fake"}},
    )

    keys = check.environment_keys_read("  A: ${WITH_DEFAULT:-x}", written)

    assert keys == {
        "WITH_DEFAULT": True,
        "DISPATCHFLOW_LISTED_TOKEN": False,
        "DISPATCHFLOW_MAPPED_TOKEN": False,
    }


def test_given_a_key_env_example_does_not_list_when_keys_are_checked_then_it_is_named() -> None:
    keys = {"LISTED": True, "UNLISTED": False}

    assert check.unlisted_key_problems(keys, "LISTED=\n") == [".env.example does not list UNLISTED"]


def test_given_a_new_key_with_no_default_when_secrets_are_checked_then_it_must_be_mapped() -> None:
    problems = check.unmapped_secret_problems(
        {"DISPATCHFLOW_NEW_TOKEN": False, "DISPATCHFLOW_MODE": True}
    )

    assert len(problems) == 1
    assert problems[0].startswith("DISPATCHFLOW_NEW_TOKEN is read with no default")


def test_given_only_mapped_secrets_when_secrets_are_checked_then_none_is_named() -> None:
    keys = {"POSTGRES_PASSWORD": False, "DISPATCHFLOW_APP_PASSWORD": False}

    assert check.unmapped_secret_problems(keys) == []


def test_given_matching_tags_when_tags_are_checked_then_none_is_named() -> None:
    """A container declared above POSTGRES_IMAGE, such as a WireMock, isn't taken for it."""
    assert check.postgres_tag_problems(postgres_stack(), TESTS_AT_18_7) == []


POM_ON_WIREMOCK_3_13_3 = """
<properties>
		<wiremock.version>3.13.3</wiremock.version>
</properties>
"""


def wiremock_stack(image: str) -> check.Configuration:
    """A stack whose fake Esri runs the given image."""
    return services(wiremock={"image": image})


def test_given_the_poms_wiremock_version_when_tags_are_checked_then_none_is_named() -> None:
    assert (
        check.wiremock_tag_problems(
            wiremock_stack("wiremock/wiremock:3.13.3"), POM_ON_WIREMOCK_3_13_3
        )
        == []
    )


def test_given_no_wiremock_service_when_tags_are_checked_then_the_missing_service_is_named() -> (
    None
):
    assert check.wiremock_tag_problems(services(), POM_ON_WIREMOCK_3_13_3) == [
        "the stack has no wiremock service but the tests wiremock/wiremock:3.13.3:"
        " bump both together"
    ]


@pytest.mark.parametrize(
    ("image", "pom", "found"),
    [
        (
            "wiremock/wiremock:3.13.3",
            POM_ON_WIREMOCK_3_13_3.replace("3.13.3", "3.13.4"),
            "wiremock/wiremock:3.13.4",
        ),
        ("wiremock/wiremock:3.13.3-alpine", POM_ON_WIREMOCK_3_13_3, "wiremock/wiremock:3.13.3"),
        ("wiremock/wiremock:3.13.3", "<properties/>", "no wiremock.version"),
    ],
)
def test_given_a_wiremock_tag_the_pom_lacks_when_tags_are_checked_then_it_is_named(
    image: str, pom: str, found: str
) -> None:
    assert check.wiremock_tag_problems(wiremock_stack(image), pom) == [
        f"the stack runs {image} but the tests {found}: bump both together"
    ]


@pytest.mark.parametrize(
    ("tests", "found"),
    [
        (TESTS_AT_18_7.replace("18.7", "18.6"), "postgres:18.6"),
        ('DockerImageName.parse("postgres:18.7");', "no POSTGRES_IMAGE"),
    ],
)
def test_given_a_postgres_tag_the_tests_lack_when_tags_are_checked_then_it_is_named(
    tests: str, found: str
) -> None:
    assert check.postgres_tag_problems(postgres_stack(), tests) == [
        f"the stack runs postgres:18.7 but the tests {found}: bump both together"
    ]


def test_given_the_justfiles_osrm_image_when_the_osrm_test_is_checked_then_none_is_named() -> None:
    assert check.osrm_test_image_problems(JUSTFILE_ON_PINS, OSRM_TEST_ON_PIN) == []


@pytest.mark.parametrize(
    ("justfile", "osrm_test", "problem"),
    [
        (
            JUSTFILE_ON_PINS,
            OSRM_TEST_ON_PIN.replace("26.11.0", "26.10.0"),
            "TestRoadsOsrm starts ghcr.io/project-osrm/osrm-backend:26.10.0-debian but the "
            f"justfile's osrm_image is {OSRM_IMAGE}: bump both together",
        ),
        (
            JUSTFILE_ON_PINS,
            "final class TestRoadsOsrm {}",
            "TestRoadsOsrm starts no OSRM_IMAGE but the justfile's osrm_image is "
            f"{OSRM_IMAGE}: bump both together",
        ),
        (
            JUSTFILE_ON_PINS.replace("osrm_image :=", "# osrm_image :="),
            OSRM_TEST_ON_PIN,
            f"TestRoadsOsrm starts {OSRM_IMAGE} but the justfile's osrm_image is "
            "no osrm_image: bump both together",
        ),
    ],
)
def test_given_an_osrm_image_the_justfile_lacks_when_the_osrm_test_is_checked_then_it_is_named(
    justfile: str, osrm_test: str, problem: str
) -> None:
    assert check.osrm_test_image_problems(justfile, osrm_test) == [problem]


@pytest.mark.parametrize(
    ("mise", "optimizer_dockerfile"),
    [
        (MISE_ON_NODE_24, OPTIMIZER_ON_UV_0_12_7),
        (MISE_ON_NODE_24.replace('"24.15.0"', '"24"'), OPTIMIZER_ON_UV_0_12_7),
        (
            MISE_ON_NODE_24,
            OPTIMIZER_ON_UV_0_12_7.replace("uv:0.12.7 ", "uv:0.12.7@sha256:0123abcd "),
        ),
    ],
)
def test_given_matching_pins_when_the_toolchain_is_checked_then_none_is_named(
    mise: str, optimizer_dockerfile: str
) -> None:
    """A Node pin of its major alone, and a uv image pinned by digest too, still match."""
    assert (
        check.toolchain_pin_problems(
            mise, WEB_ON_NODE_24, FRONTEND_ON_PNPM_12_23, optimizer_dockerfile
        )
        == []
    )


@pytest.mark.parametrize(
    ("mise", "dockerfile"),
    [
        (MISE_ON_NODE_24.replace("24.15.0", "26.14.0"), WEB_ON_NODE_24),
        (MISE_ON_NODE_24, "FROM node-bookworm\n"),
    ],
)
def test_given_a_node_major_apart_from_mise_when_the_toolchain_is_checked_then_it_is_named(
    mise: str, dockerfile: str
) -> None:
    assert check.toolchain_pin_problems(
        mise, dockerfile, FRONTEND_ON_PNPM_12_23, OPTIMIZER_ON_UV_0_12_7
    ) == ["Dockerfile.dev's Node major differs from mise.toml's: bump both together"]


@pytest.mark.parametrize(
    "frontend",
    [FRONTEND_ON_PNPM_12_23.replace("12.23.0", "12.24.0"), '{"name": "dispatchflow-frontend"}'],
)
def test_given_a_pnpm_apart_from_mise_when_the_toolchain_is_checked_then_it_is_named(
    frontend: str,
) -> None:
    assert check.toolchain_pin_problems(
        MISE_ON_NODE_24, WEB_ON_NODE_24, frontend, OPTIMIZER_ON_UV_0_12_7
    ) == [
        "src/frontend/package.json's packageManager names another pnpm than mise.toml's:"
        " bump both together"
    ]


@pytest.mark.parametrize(
    "dockerfile",
    [OPTIMIZER_ON_UV_0_12_7.replace("uv:0.12.7", "uv:0.12.8"), "FROM python:3.14-slim AS base\n"],
)
def test_given_a_uv_apart_from_mise_when_the_toolchain_is_checked_then_it_is_named(
    dockerfile: str,
) -> None:
    assert check.toolchain_pin_problems(
        MISE_ON_NODE_24, WEB_ON_NODE_24, FRONTEND_ON_PNPM_12_23, dockerfile
    ) == ["the optimizer's Dockerfile copies another uv than mise.toml's: bump both together"]


def test_given_a_pin_mise_lacks_when_the_toolchain_is_checked_then_each_pair_is_named() -> None:
    problems = check.toolchain_pin_problems(
        '[tools]\njava = "temurin-25"\n',
        WEB_ON_NODE_24,
        FRONTEND_ON_PNPM_12_23,
        OPTIMIZER_ON_UV_0_12_7,
    )

    assert problems == [
        "Dockerfile.dev's Node major differs from mise.toml's: bump both together",
        "src/frontend/package.json's packageManager names another pnpm than mise.toml's:"
        " bump both together",
        "the optimizer's Dockerfile copies another uv than mise.toml's: bump both together",
    ]


def test_given_a_broken_package_json_when_the_toolchain_is_checked_then_it_is_named() -> None:
    """A merge conflict left in the file is named, not a traceback."""
    assert check.toolchain_pin_problems(
        MISE_ON_NODE_24, WEB_ON_NODE_24, "<<<<<<< HEAD\n{}", OPTIMIZER_ON_UV_0_12_7
    ) == ["src/frontend/package.json is not JSON, so its packageManager can't be checked"]


def test_given_tools_that_are_no_table_when_the_toolchain_is_checked_then_it_is_named() -> None:
    assert check.toolchain_pin_problems(
        "tools = 3\n", WEB_ON_NODE_24, FRONTEND_ON_PNPM_12_23, OPTIMIZER_ON_UV_0_12_7
    ) == ["mise.toml's tools are no table, so its pins can't be checked"]


def test_given_a_mise_file_that_is_no_toml_when_the_toolchain_is_checked_then_it_is_named() -> None:
    assert check.toolchain_pin_problems(
        "[tools\nnode = 24", WEB_ON_NODE_24, FRONTEND_ON_PNPM_12_23, OPTIMIZER_ON_UV_0_12_7
    ) == ["mise.toml is not TOML, so its pins can't be checked"]


def test_given_the_data_services_on_the_justfiles_pins_when_checked_then_none_is_named() -> None:
    configuration = services(tiles={"image": "caddy:2.11.9-alpine"}, osrm={"image": OSRM_IMAGE})

    assert check.data_image_pin_problems(configuration, JUSTFILE_ON_PINS) == []


@pytest.mark.parametrize(
    ("service", "variable", "image", "justfile_text", "found"),
    [
        ("tiles", "caddy_image", "caddy:2.11.10-alpine", JUSTFILE_ON_PINS, "caddy:2.11.9-alpine"),
        (
            "tiles",
            "caddy_image",
            "caddy:2.11.9-alpine",
            JUSTFILE_ON_PINS.replace("caddy_image", "# gone"),
            "no caddy_image",
        ),
        ("tiles", "caddy_image", None, JUSTFILE_ON_PINS, "caddy:2.11.9-alpine"),
        (
            "osrm",
            "osrm_image",
            OSRM_IMAGE.replace("26.11.0", "26.10.0"),
            JUSTFILE_ON_PINS,
            OSRM_IMAGE,
        ),
        (
            "osrm",
            "osrm_image",
            OSRM_IMAGE,
            JUSTFILE_ON_PINS.replace("osrm_image", "# gone"),
            "no osrm_image",
        ),
        (
            "osrm",
            "osrm_image",
            OSRM_IMAGE,
            JUSTFILE_ON_PINS.replace("osrm_image :=", "# osrm_image :="),
            "no osrm_image",
        ),
        ("osrm", "osrm_image", None, JUSTFILE_ON_PINS, OSRM_IMAGE),
    ],
)
def test_given_a_data_image_apart_from_the_justfiles_pin_when_checked_then_it_is_named(
    service: str, variable: str, image: str | None, justfile_text: str, found: str
) -> None:
    """`just data` runs the justfile's copy, so a bump of one copy alone would go unnoticed."""
    pinned: dict[str, dict[str, Any]] = {
        "tiles": {"image": "caddy:2.11.9-alpine"},
        "osrm": {"image": OSRM_IMAGE},
    }
    configuration = services(**{**pinned, service: {"image": image}})

    assert check.data_image_pin_problems(configuration, justfile_text) == [
        f"the {service} service runs {image} but the justfile's {variable} is {found}: "
        "bump both together"
    ]


def test_given_a_stack_without_the_osrm_service_when_the_data_images_are_checked_then_osrm_is_named() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    configuration = services(tiles={"image": "caddy:2.11.9-alpine"})

    assert check.data_image_pin_problems(configuration, JUSTFILE_ON_PINS) == [
        f"the stack has no osrm service, which runs the justfile's osrm_image, {OSRM_IMAGE}"
    ]


def test_given_both_data_images_apart_from_their_pins_when_checked_then_each_is_named() -> None:
    configuration = services(tiles={"image": "caddy:2.11.10-alpine"}, osrm={"image": "osrm:old"})

    assert check.data_image_pin_problems(configuration, JUSTFILE_ON_PINS) == [
        "the tiles service runs caddy:2.11.10-alpine but the justfile's caddy_image is "
        "caddy:2.11.9-alpine: bump both together",
        f"the osrm service runs osrm:old but the justfile's osrm_image is {OSRM_IMAGE}: "
        "bump both together",
    ]


OSRM_LOGS_MORE = (
    "osrm may log a failed request's coordinates: it must set no entrypoint, and its command must "
    "be a list that starts with osrm-routed and holds --verbosity, ERROR"
)


def osrm_stack(*options: str) -> check.Configuration:
    """A configuration whose osrm service serves the road network with the given options."""
    return services(osrm={"command": ["osrm-routed", *options, "/data/beer-sheva.osrm"]})


def test_given_an_osrm_that_logs_only_errors_when_its_log_is_checked_then_none_is_named() -> None:
    configuration = osrm_stack("--algorithm", "ch", "--verbosity", "ERROR")

    assert check.osrm_log_problems(configuration) == []


@pytest.mark.parametrize(
    "options",
    [
        (),
        ("--verbosity", "WARNING"),
        ("--verbosity", "INFO"),
        ("--verbosity", "ERRORS"),
        ("--verbosity", "${OSRM_VERBOSITY:-ERROR}"),
        ("--algorithm", "ERROR", "--verbosity"),
    ],
)
def test_given_an_osrm_that_logs_more_than_errors_when_its_log_is_checked_then_it_is_named(
    options: tuple[str, ...],
) -> None:
    """OSRM takes a level it doesn't know, such as ERRORS, as INFO, and says nothing."""
    assert check.osrm_log_problems(osrm_stack(*options)) == [OSRM_LOGS_MORE]


@pytest.mark.parametrize(
    "osrm",
    [
        {"image": OSRM_IMAGE},
        {"command": "osrm-routed --verbosity ERROR /data/beer-sheva.osrm"},
        {"command": ["bash", "-c", "exec osrm-routed /data/x.osrm", "--verbosity", "ERROR"]},
        {
            "entrypoint": ["bash", "-c", "exec osrm-routed /data/x.osrm"],
            "command": ["osrm-routed", "--verbosity", "ERROR"],
        },
    ],
)
def test_given_an_osrm_not_run_directly_with_its_level_when_its_log_is_checked_then_it_is_named(
    osrm: dict[str, Any],
) -> None:
    """A shell takes the options after its script as its own arguments, so OSRM never sees them."""
    assert check.osrm_log_problems(services(osrm=osrm)) == [OSRM_LOGS_MORE]


def test_given_a_stack_without_osrm_when_its_log_is_checked_then_none_is_named() -> None:
    """The missing service itself is data_image_pin_problems' to name."""
    assert check.osrm_log_problems(services(tiles={})) == []


def test_given_the_tiles_caddyfile_as_written_when_checked_then_none_is_named() -> None:
    assert check.caddyfile_problems(SAFE_CADDYFILE) == []


@pytest.mark.parametrize(
    ("change", "named"),
    [
        (
            ("\t\tX-Content-Type-Options nosniff\n", ""),
            "the tiles Caddyfile sets no X-Content-Type-Options nosniff on every answer",
        ),
        (("\theader {\n", "\theader @binary {\n"), "on every answer"),
        (("'none'; sandbox", "'none'"), "no Content-Security-Policy with sandbox"),
        (("*.pmtiles *.pbf", "*.pmtiles"), "gives *.pbf no Content-Type"),
        (
            ("\theader @binary Content-Type application/octet-stream\n", ""),
            "gives *.pmtiles no Content-Type application/octet-stream",
        ),
        (("\tfile_server\n", "\tfile_server browse\n"), "lists folders with browse"),
    ],
)
def test_given_a_tiles_caddyfile_that_lets_a_file_read_as_a_page_when_checked_then_it_is_named(
    change: tuple[str, str], named: str
) -> None:
    """The files reach the browser on the web app's own origin, the one /api/ trusts (ADR-148)."""
    caddyfile = SAFE_CADDYFILE.replace(*change)

    problems = check.caddyfile_problems(caddyfile)

    assert any(named in problem for problem in problems), problems


def test_given_the_cores_build_as_compose_writes_it_when_checked_then_none_is_named() -> None:
    """The real Dockerfile.dockerignore, which alone keeps infra/deploy/.env out of the image."""
    assert check.env_file_in_build_problems(services(core={"build": CORE_BUILD})) == []


def test_given_a_root_context_with_no_dockerfile_ignore_file_when_checked_then_it_is_named() -> (
    None
):
    """BuildKit falls back to the root's .dockerignore, which nothing here keeps tight."""
    build = {"context": str(check.REPOSITORY), "dockerfile": "src/frontend/web/Dockerfile.dev"}

    assert check.env_file_in_build_problems(services(web={"build": build})) == [
        "web builds from a context that holds infra/deploy/.env, but has no "
        "src/frontend/web/Dockerfile.dev.dockerignore beside its Dockerfile: write one that "
        "starts with *"
    ]


@pytest.mark.parametrize(
    "build",
    [
        {"context": str(check.REPOSITORY / "src/frontend"), "dockerfile": "web/Dockerfile.dev"},
        {"context": str(check.DEPLOY / "tiles")},
    ],
)
def test_given_a_context_that_cannot_hold_the_env_file_when_checked_then_it_is_left(
    build: dict[str, str],
) -> None:
    assert check.env_file_in_build_problems(services(web={"build": build})) == []


@pytest.mark.parametrize(
    "named",
    [{"tree": str(check.REPOSITORY)}, [f"deploy={check.DEPLOY}"]],
)
def test_given_an_additional_context_that_holds_the_env_file_when_checked_then_it_is_named(
    named: object,
) -> None:
    """No ignore file filters a named context, so one at infra/deploy/ or above sends .env."""
    build = {"context": str(check.REPOSITORY / "src/frontend"), "additional_contexts": named}

    problems = check.env_file_in_build_problems(services(web={"build": build}))

    assert len(problems) == 1, problems
    assert "holds infra/deploy/.env, which no ignore file filters" in problems[0]


def test_given_an_additional_context_beside_the_env_file_when_checked_then_none_is_named() -> None:
    build = {
        "context": str(check.REPOSITORY / "src/frontend"),
        "additional_contexts": {"contract": str(check.REPOSITORY / "contracts/client-api/v1")},
    }

    assert check.env_file_in_build_problems(services(web={"build": build})) == []


def test_given_the_ignore_file_saved_with_a_byte_order_mark_when_checked_then_none_is_named() -> (
    None
):
    """Docker drops a UTF-8 byte-order mark, so the first pattern is still *."""
    assert check.dockerignore_problems("\ufeff" + SAFE_DOCKERIGNORE, ENV_FILE_IN_THE_ROOT) == []


def test_given_the_ignore_file_as_written_when_checked_then_none_is_named() -> None:
    assert check.dockerignore_problems(SAFE_DOCKERIGNORE, ENV_FILE_IN_THE_ROOT) == []


@pytest.mark.parametrize(
    ("change", "named"),
    [
        (("*\n!src", "!src"), "does not start with *: make * its first pattern"),
        (("*\n!src", "**\n!src"), "does not start with *"),
        (("**/.env*\n", ""), "has no **/.env* after its last ! pattern"),
        (("**/*.env\n", "**/*.env\n!src/frontend/\n"), "has no **/.env* after its last ! pattern"),
    ],
)
def test_given_an_ignore_file_that_may_send_the_env_file_when_checked_then_it_is_named(
    change: tuple[str, str], named: str
) -> None:
    ignore_text = SAFE_DOCKERIGNORE.replace(*change)

    problems = check.dockerignore_problems(ignore_text, ENV_FILE_IN_THE_ROOT)

    assert any(named in problem for problem in problems), problems


@pytest.mark.parametrize(
    "pattern",
    [
        "!infra/",
        "!infra/deploy",
        "!infra/deploy/.env",
        "!/infra",
        "!./infra/deploy/",
        "!*",
        "!**",
        "!*/deploy",
        "!infra/*/.env",
        "!.",
        "!/",
    ],
)
def test_given_a_re_include_of_what_holds_the_env_file_when_checked_then_it_is_named(
    pattern: str,
) -> None:
    """A folder let back in brings everything under it, unless a later pattern takes it out."""
    ignore_text = SAFE_DOCKERIGNORE.replace(
        "src/backend/core/target/\n", f"src/backend/core/target/\n{pattern}\n"
    )

    assert check.dockerignore_problems(ignore_text, ENV_FILE_IN_THE_ROOT) == [
        f"lets {pattern} back in, and infra/deploy/.env with it: let in only folders that don't "
        "hold it"
    ]


def test_given_a_context_in_the_env_files_folder_when_checked_then_its_re_include_is_named() -> (
    None
):
    assert check.dockerignore_problems("*\n!.env\n**/.env*\n", ".env") == [
        "lets !.env back in, and infra/deploy/.env with it: let in only folders that don't hold it"
    ]


def test_given_the_tests_command_when_it_is_read_then_their_own_fsync_off_is_left_out() -> None:
    assert check.tests_postgres_command(TESTS_AT_18_7) == STACK_COMMAND


@pytest.mark.parametrize(
    "stack_command",
    [
        [*STACK_COMMAND, "-c", "log_min_duration_statement=0"],
        ["postgres", "-c", "lc_messages=en_US.UTF-8"],
        None,
    ],
)
def test_given_a_stack_command_apart_from_the_tests_when_checked_then_it_is_named(
    stack_command: list[str] | None,
) -> None:
    stack = services(postgres={"image": "postgres:18.7", "command": stack_command})

    assert check.postgres_command_problems(stack, TESTS_AT_18_7) == [
        "the stack's postgres command differs from TestcontainersConfiguration's "
        "POSTGRES_COMMAND: change both together"
    ]


def test_given_the_tests_and_the_stack_on_one_command_when_checked_then_none_is_named() -> None:
    assert check.postgres_command_problems(postgres_stack(), TESTS_AT_18_7) == []


def test_given_tests_with_no_written_command_when_the_command_is_checked_then_it_is_named() -> None:
    assert check.postgres_command_problems(postgres_stack(), "no command here") != []


def test_given_a_service_under_another_profile_when_profiles_are_checked_then_it_is_named() -> None:
    configuration = services(osrm={"profiles": ["osrm"]}, tiles={"profiles": ["data"]})

    assert check.never_started_service_problems(configuration) == [
        "osrm is under the osrm profile, which just dev doesn't start"
    ]


def test_given_a_service_under_two_other_profiles_when_checked_then_both_are_named() -> None:
    configuration = services(tiles={"profiles": ["tiles", "maps"]})

    assert check.never_started_service_problems(configuration) == [
        "tiles is under the tiles, maps profiles, which just dev doesn't start"
    ]


def test_given_services_under_data_or_none_when_profiles_are_checked_then_none_is_named() -> None:
    configuration = services(osrm={"profiles": ["data"]}, core={})

    assert check.never_started_service_problems(configuration) == []


def test_given_a_service_under_data_and_another_profile_when_checked_then_none_is_named() -> None:
    """`--profile data` starts a service that any of its profiles names."""
    configuration = services(tiles={"profiles": ["tiles", "data"]})

    assert check.never_started_service_problems(configuration) == []


NO_NUMERIC_USER = "osrm is under a profile but sets no numeric non-root user"
NO_NUMERIC_GROUP = (
    "osrm is under a profile but names no numeric group, so Docker may run it in the root group"
)
IN_THE_ROOT_GROUP = "osrm is under a profile but runs in the root group"


def group_not_a_number_problem(group: str) -> str:
    """The problem named for a group a profiled service adds that isn't a number."""
    return (
        f"osrm is under a profile but adds the group {group}, which isn't a number, so it may be"
        " the root group inside its image"
    )


@pytest.mark.parametrize(
    ("user", "expected"),
    [
        (None, [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("root", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("0", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("0:1000", [NO_NUMERIC_USER]),
        ("00", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("\u0661\u0660", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("osrm", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
        ("${OSRM_USER:-10001}", [NO_NUMERIC_USER, NO_NUMERIC_GROUP]),
    ],
)
def test_given_a_profiled_service_with_no_numeric_non_root_user_then_it_is_named(
    user: str | None, expected: list[str]
) -> None:
    """A user with no group after a colon names that too: Docker may give it the root group."""
    service: dict[str, Any] = {"profiles": ["data"], **HARDENED}
    if user is not None:
        service["user"] = user

    assert check.profiled_service_problems(services(osrm=service)) == expected


def test_given_a_profiled_service_with_a_bare_numeric_user_when_checked_then_it_is_named() -> None:
    """Docker takes a bare uid's groups from the image's /etc/passwd and /etc/group, and gives one
    they lack group 0 (ADR-167)."""
    service = {"profiles": ["data"], "user": "10001", **HARDENED}

    assert check.profiled_service_problems(services(osrm=service)) == [NO_NUMERIC_GROUP]


def test_given_a_profiled_service_with_a_named_group_when_checked_then_it_is_named() -> None:
    """A group given by name resolves in the image's /etc/group, which may make it root's."""
    service = {"profiles": ["data"], "user": "10001:osrm", **HARDENED}

    assert check.profiled_service_problems(services(osrm=service)) == [NO_NUMERIC_GROUP]


@pytest.mark.parametrize(
    "user", ["10001:", "10001:\u0661\u0660", "10001:${OSRM_GID:-10001}", "10001:10001:x"]
)
def test_given_a_profiled_service_whose_group_is_no_ascii_number_when_checked_then_it_is_named(
    user: str,
) -> None:
    """An empty group, digits Docker doesn't read as a number, a group from a variable, which a
    developer's own infra/deploy/.env could set to 0, as the file as written shows it, or all that
    follows the first colon when it holds another."""
    service = {"profiles": ["data"], "user": user, **HARDENED}

    assert check.profiled_service_problems(services(osrm=service)) == [NO_NUMERIC_GROUP]


@pytest.mark.parametrize(
    ("group_add", "expected"),
    [
        (["osrm"], [group_not_a_number_problem("osrm")]),
        (["١٠"], [group_not_a_number_problem("١٠")]),
        (["10002", "${OSRM_GID:-10002}"], [group_not_a_number_problem("${OSRM_GID:-10002}")]),
    ],
)
def test_given_a_profiled_service_adding_a_group_that_is_no_number_when_checked_then_it_is_named(
    group_add: list[str], expected: list[str]
) -> None:
    """An added group counts as a number only, for the same reason as the user's own group."""
    service = {"profiles": ["data"], "user": "10001:10001", "group_add": group_add, **HARDENED}

    assert check.profiled_service_problems(services(osrm=service)) == expected


@pytest.mark.parametrize("group_add", [["10002"], [10002]])
def test_given_a_profiled_service_adding_groups_by_number_when_checked_then_none_is_named(
    group_add: list[Any],
) -> None:
    """Compose writes an unquoted number in group_add as a JSON number in the file as written."""
    service = {"profiles": ["data"], "user": "10001:10001", "group_add": group_add, **HARDENED}

    assert check.profiled_service_problems(services(osrm=service)) == []


@pytest.mark.parametrize("dropped", [None, ["NET_RAW"]])
def test_given_a_profiled_service_keeping_capabilities_when_checked_then_it_is_named(
    dropped: list[str] | None,
) -> None:
    service: dict[str, Any] = {"profiles": ["data"], "user": "10001:10001"}
    if dropped is not None:
        service["cap_drop"] = dropped

    assert check.profiled_service_problems(services(osrm=service)) == [
        "osrm is under a profile but keeps its capabilities"
    ]


@pytest.mark.parametrize(
    ("setting", "expected"),
    [
        ({"user": "10001:0"}, [IN_THE_ROOT_GROUP]),
        ({"user": "10001:00"}, [IN_THE_ROOT_GROUP]),
        ({"user": "10001:root"}, [NO_NUMERIC_GROUP, IN_THE_ROOT_GROUP]),
        ({"user": "10001", "group_add": ["0"]}, [NO_NUMERIC_GROUP, IN_THE_ROOT_GROUP]),
        (
            {"user": "10001:10001", "group_add": ["root"]},
            [group_not_a_number_problem("root"), IN_THE_ROOT_GROUP],
        ),
    ],
)
def test_given_a_profiled_service_in_the_root_group_when_checked_then_it_is_named(
    setting: dict[str, Any], expected: list[str]
) -> None:
    """Root's group is named however it is written, beside any group not given as a number."""
    service = {"profiles": ["data"], **HARDENED, **setting}

    assert check.profiled_service_problems(services(osrm=service)) == expected


def test_given_a_hardened_non_root_profiled_service_when_checked_then_none_is_named() -> None:
    configuration = services(osrm={"profiles": ["data"], "user": "10001:10001", **HARDENED})

    assert check.profiled_service_problems(configuration) == []


@pytest.mark.parametrize("profiles", [None, []])
def test_given_a_service_under_no_profile_when_profiled_services_are_checked_then_it_is_left(
    profiles: list[str] | None,
) -> None:
    """The live checks start such a service, and check its user themselves."""
    service: dict[str, Any] = {"image": "postgres:18.7"}
    if profiles is not None:
        service["profiles"] = profiles

    assert check.profiled_service_problems(services(postgres=service)) == []


@pytest.mark.parametrize("key", ["jobs", "models"])
def test_given_a_top_level_key_no_rule_reads_when_checked_then_it_is_named(key: str) -> None:
    """Compose 5.8 runs a job on a `run` or on a schedule, which no live check makes, and the rules
    on containers read services alone: a job could run as root and privileged unchecked."""
    configuration = {**services(core={}), key: {"prepare": {"image": "osrm/osrm-backend"}}}

    assert check.top_level_key_problems(configuration) == [
        f"the file declares Compose {key}, which no rule here reads"
    ]


def test_given_the_keys_the_rules_read_and_extensions_when_checked_then_none_is_named() -> None:
    """Compose secrets and configs are refused by the holder rule, for a reason of their own."""
    configuration = {
        "name": "dispatchflow",
        **services(core={}),
        "networks": {"default": {}},
        "volumes": {"postgres-data": {}},
        "secrets": {"owner": {}},
        "configs": {"caddy": {}},
        "x-hardening": {"cap_drop": ["ALL"]},
    }

    assert check.top_level_key_problems(configuration) == []


@pytest.mark.parametrize(
    ("key", "value"),
    [
        ("pre_start", [{"image": "busybox", "command": ["id"]}]),
        ("use_api_socket", True),
        ("provider", {"type": "model", "options": {"model": "ai/smollm2"}}),
        ("device_cgroup_rules", ["b *:* rwm"]),
        ("gpus", "all"),
        ("deploy", {"resources": {"reservations": {"devices": [{"capabilities": ["gpu"]}]}}}),
    ],
)
def test_given_a_service_key_no_rule_reads_when_checked_then_it_is_named(
    key: str, value: Any
) -> None:
    """An init container, the Docker API, a program on the host or a device would pass every rule
    that names a key, so a key no rule reads is refused itself."""
    assert check.service_key_problems(services(web={"image": "node", key: value})) == [
        f"web sets {key}, which no rule here reads"
    ]


# The keys the real file's services hold as Compose 5.8.1 resolves it, entrypoint and networks
# written in by Compose itself, and those a rule judges.
KEYS_OF_THE_REAL_FILE = [
    "build",
    "cap_drop",
    "command",
    "depends_on",
    "develop",
    "entrypoint",
    "environment",
    "healthcheck",
    "image",
    "init",
    "logging",
    "networks",
    "ports",
    "profiles",
    "restart",
    "security_opt",
    "ulimits",
    "user",
    "volumes",
]
KEYS_A_RULE_JUDGES = [
    "cap_add",
    "devices",
    "env_file",
    "group_add",
    "post_start",
    "pre_stop",
    "privileged",
    "volumes_from",
    *check.HOST_NAMESPACES,
]


def test_given_the_keys_the_file_uses_and_the_rules_judge_when_checked_then_none_is_named() -> None:
    service = {key: None for key in KEYS_OF_THE_REAL_FILE + KEYS_A_RULE_JUDGES}

    assert check.service_key_problems(services(web=service)) == []


@pytest.mark.parametrize(
    ("key", "value"), [("driver", "local"), ("driver_opts", {"type": "none", "o": "bind"})]
)
def test_given_a_volume_set_past_its_name_when_checked_then_it_is_named(
    key: str, value: Any
) -> None:
    """The local driver's options can make a named volume a bind of any host path, which the bind
    rule, reading only binds, would never see."""
    configuration = {
        **services(postgres={}),
        "volumes": {"postgres-data": {"name": "x", key: value}},
    }

    assert check.volume_key_problems(configuration) == [
        f"the volume postgres-data sets {key}, which no rule here reads"
    ]


@pytest.mark.parametrize(
    "volumes", [None, {"postgres-data": {"name": "dispatchflow_postgres-data"}}, {"cache": None}]
)
def test_given_volumes_named_alone_when_checked_then_none_is_named(
    volumes: dict[str, Any] | None,
) -> None:
    configuration = services(postgres={})
    if volumes is not None:
        configuration["volumes"] = volumes

    assert check.volume_key_problems(configuration) == []


@pytest.mark.parametrize(
    "key", ["privileged", "entitlements", "network", "ssh", "additional_contexts"]
)
def test_given_a_build_key_no_rule_reads_when_checked_then_it_is_named(key: str) -> None:
    """Each would grant the build's steps the host's network, privilege or the SSH agent."""
    service = {"build": {"context": ".", key: True}}

    assert check.build_key_problems(services(core=service)) == [
        f"core's build sets {key}, which no rule here reads"
    ]


def test_given_a_build_of_the_keys_the_rules_read_when_checked_then_none_is_named() -> None:
    build = {"context": ".", "dockerfile": "Dockerfile", "target": "run"}

    assert check.build_key_problems(services(core={"build": build}, postgres={})) == []


def test_given_a_network_beside_the_default_when_checked_then_it_is_named() -> None:
    """An external network named host, or a macvlan one, puts a service past the loopback."""
    configuration = {
        **services(web={"networks": {"hostnet": None}}),
        "networks": {"default": {"name": "dispatchflow_default"}, "hostnet": {"name": "host"}},
    }

    assert check.network_problems(configuration) == [
        "the file declares the network hostnet, beside Compose's default one"
    ]


@pytest.mark.parametrize(
    ("key", "value"),
    [("external", True), ("driver", "macvlan"), ("driver_opts", {"parent": "eth0"})],
)
def test_given_a_default_network_set_past_its_name_when_checked_then_it_is_named(
    key: str, value: Any
) -> None:
    configuration = {**services(web={}), "networks": {"default": {"name": "host", key: value}}}

    assert check.network_problems(configuration) == [
        f"the default network sets {key}, which no rule here reads"
    ]


@pytest.mark.parametrize(
    ("key", "value"),
    [("aliases", ["postgres"]), ("ipv4_address", "172.30.0.9"), ("driver_opts", {"x": "y"})],
)
def test_given_a_service_set_on_the_default_network_when_checked_then_it_is_named(
    key: str, value: Any
) -> None:
    """An alias could answer for postgres, taking the owner's password; no rule reads the rest."""
    configuration = services(web={"networks": {"default": {key: value}}})

    assert check.network_problems(configuration) == [
        f"web sets {key} on the default network, which no rule here reads"
    ]


@pytest.mark.parametrize("network_name", ["someoneelse_default", "${DISPATCHFLOW_NETWORK:-x}"])
def test_given_a_default_network_named_past_the_project_when_checked_then_it_is_named(
    network_name: str,
) -> None:
    """Compose joins a network that already exists under the name, another project's included."""
    configuration = {
        "name": "dispatchflow",
        **services(web={}),
        "networks": {"default": {"name": network_name}},
    }

    assert check.network_problems(configuration) == [
        f"the default network is named {network_name}, not dispatchflow_default, so it may join"
        " another project's"
    ]


@pytest.mark.parametrize("mode", ["bridge", "someoneelse_default", "host", "service:postgres"])
def test_given_a_service_leaving_the_default_network_by_its_mode_when_checked_then_it_is_named(
    mode: str,
) -> None:
    """bridge puts it on the laptop's docker0, where every other container reaches it."""
    configuration = services(web={"network_mode": mode})

    assert check.network_problems(configuration) == [
        f"web sets network_mode {mode}, off Compose's default network"
    ]


def test_given_a_service_on_no_network_when_checked_then_none_is_named() -> None:
    assert check.network_problems(services(web={"network_mode": "none"})) == []


def test_given_the_file_when_resolved_for_the_static_checks_then_it_is_under_their_own_project(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """A default network whose name the file fixes keeps it under any project, so only under a
    project not the file's own does the fixed name show as one past it."""
    commands: list[list[str]] = []

    def fake_run(
        command: list[str], environment: dict[str, str]
    ) -> subprocess.CompletedProcess[str]:
        commands.append(command)
        return subprocess.CompletedProcess(command, 0, stdout='{"services": {}}', stderr="")

    monkeypatch.setattr(check, "run", fake_run)

    check.read_compose_configuration({}, interpolate=False)

    assert ["-p", check.STATIC_PROJECT] in [commands[0][i : i + 2] for i in range(len(commands[0]))]
    assert check.STATIC_PROJECT != check.DEV_PROJECT


@pytest.mark.parametrize(
    ("justfile_text", "expected"),
    [
        (JUSTFILE_ON_PINS, ["the root justfile sets no dev_stack, the command `just dev` runs"]),
        (
            'dev_stack := "docker compose -f infra/deploy/compose.dev.yaml --profile data"\n',
            [
                "the root justfile's dev_stack names no -p dispatchflow, so a COMPOSE_PROJECT_NAME"
                " in infra/deploy/.env could move `just dev` onto another project's network"
            ],
        ),
        (
            'dev_stack := "docker compose -p dispatchflow2 -f infra/deploy/compose.dev.yaml"\n',
            [
                "the root justfile's dev_stack names no -p dispatchflow, so a COMPOSE_PROJECT_NAME"
                " in infra/deploy/.env could move `just dev` onto another project's network"
            ],
        ),
        (
            'dev_stack := "docker compose -p dispatchflow -f infra/deploy/compose.dev.yaml"\n',
            [],
        ),
    ],
)
def test_given_the_justfiles_dev_stack_when_checked_then_only_one_naming_the_project_passes(
    justfile_text: str, expected: list[str]
) -> None:
    """Without -p, a COMPOSE_PROJECT_NAME in a developer's .env names the project, and so its
    network."""
    assert check.just_dev_project_name_problems(justfile_text) == expected


@pytest.mark.parametrize(
    "networks", [None, {"default": {"name": "dispatchflow_default", "ipam": {}}}]
)
def test_given_only_composes_default_network_when_checked_then_none_is_named(
    networks: dict[str, Any] | None,
) -> None:
    configuration = {"name": "dispatchflow", **services(web={"networks": {"default": None}})}
    if networks is not None:
        configuration["networks"] = networks

    assert check.network_problems(configuration) == []


@pytest.mark.parametrize("driver", ["gelf", "syslog", "fluentd", "awslogs", "splunk"])
def test_given_a_logging_driver_that_may_send_lines_off_the_laptop_when_checked_then_named(
    driver: str,
) -> None:
    """Company and personal data stay in Israel (NFR-209), and a log line may carry either."""
    service = {"logging": {"driver": driver, "options": {"gelf-address": "udp://10.0.0.1:12201"}}}

    assert check.logging_problems(services(web=service)) == [
        f"web logs through the {driver} driver, which may send its lines off the laptop"
    ]


@pytest.mark.parametrize(
    "logging", [None, {}, {"driver": ""}, {"options": {"gelf-address": "udp://10.0.0.1:12201"}}]
)
def test_given_a_service_that_names_no_logging_driver_when_checked_then_it_is_named(
    logging: dict[str, Any] | None,
) -> None:
    """With none named, Docker uses the daemon's default, which a laptop's daemon.json may set."""
    service: dict[str, Any] = {}
    if logging is not None:
        service["logging"] = logging

    assert check.logging_problems(services(web=service)) == [
        "web names no logging driver, so the daemon's default applies, which may send its lines"
        " off the laptop: take *logging"
    ]


@pytest.mark.parametrize("driver", ["json-file", "local", "none"])
def test_given_a_logging_driver_that_keeps_lines_on_the_laptop_when_checked_then_none_is_named(
    driver: str,
) -> None:
    service = {"logging": {"driver": driver}}

    assert check.logging_problems(services(web=service)) == []


@pytest.mark.parametrize(
    ("text", "key"),
    [
        ("include:\n  - https://example.com/compose.yaml\nservices: {}\n", "include"),
        ("name: d\n# the parts\ninclude:\n  - x.yaml\n", "include"),
        ('"include":\n  - x.yaml\nservices: {}\n', "include"),
        ("{include: [x.yaml], services: {}}\n", "include"),
        ("  include:\n    - x.yaml\n  services: {}\n", "include"),
        ("\ufeffinclude:\n  - x.yaml\n", "include"),
        ("x-parts: &parts\n  include:\n    - x.yaml\n<<: *parts\nservices: {}\n", "include"),
        ("? include\n: [x.yaml]\n", "include"),
        (
            "services:\n  web:\n    extends:\n      file: other.yaml\n      service: web\n",
            "extends",
        ),
        ("services:\n  web: {extends: {file: o.yaml, service: web}}\n", "extends"),
        ('services:\n  web:\n    "extends":\n      file: o.yaml\n', "extends"),
    ],
)
def test_given_a_file_that_brings_in_another_when_checked_then_it_is_named(
    text: str, key: str
) -> None:
    """Compose resolves include and extends before the check reads the file, and a remote file can
    change after CI read it, in any spelling YAML allows for the key."""
    assert check.included_file_problems(text) == [
        f"the file names Compose's {key} outside a comment, which may bring in a file the check"
        " never reads as written"
    ]


@pytest.mark.parametrize(
    "text",
    [
        '"incl\\u0075de":\n  - x.yaml\n',
        '"incl\\x75de":\n  - x.yaml\n',
        '"incl\\U00000075de":\n  - x.yaml\n',
        '"incl\\\nude":\n  - x.yaml\n',
    ],
)
def test_given_a_file_that_may_spell_a_key_through_an_escape_when_checked_then_it_is_named(
    text: str,
) -> None:
    """Inside double quotes, YAML reads each of these as include."""
    assert check.included_file_problems(text) == [
        "the file writes a \\x, \\u or \\U escape, or ends a line with \\, outside a comment,"
        " which could spell include or extends: write the characters themselves"
    ]


def test_given_a_file_that_only_mentions_include_in_a_comment_when_checked_then_none_is_named() -> (
    None
):
    text = (
        "# Nothing here may include: another file, or extends: a service.\nservices:\n"
        "  # nor this one's extends: \\u0069\n  web: {}\n"
    )

    assert check.included_file_problems(text) == []


@pytest.mark.parametrize(
    "source",
    [
        "//var/run/docker.sock",
        "/var//run/docker.sock",
        "/var/run/./docker.sock",
        "/run/host-services/ssh-auth.sock",
        "/proc",
        str(check.REPOSITORY) + "-sibling",
    ],
)
def test_given_a_bind_mount_from_outside_the_repository_when_checked_then_it_is_named(
    source: str,
) -> None:
    """Docker's socket spelled another way, the SSH agent or the host's /proc, which no rule that
    names a path can foresee, and a folder whose name only starts like the repository's."""
    service = {"volumes": [{"type": "bind", "source": source, "target": "/mnt", "read_only": True}]}

    assert check.bind_mount_problems(services(web=service)) == [
        f"web mounts {source}, outside the repository"
    ]


def link_folder(link: Path, target: Path) -> None:
    """Makes ``link`` a link to the folder ``target``.

    A symbolic link needs a privilege on Windows, a junction doesn't; both point elsewhere.
    """
    if sys.platform == "win32":
        _winapi.CreateJunction(str(target), str(link))
    else:
        link.symlink_to(target, target_is_directory=True)


@pytest.mark.parametrize(
    ("source", "is_outside"),
    [
        ("/repository/data/tiles", False),
        ("/repository/..\\..\\elsewhere", True),
        ("/repository/C:\\Users\\someone", True),
    ],
)
def test_given_a_windows_path_when_checked_by_linuxs_rules_then_it_is_outside(
    monkeypatch: pytest.MonkeyPatch, source: str, is_outside: bool
) -> None:
    """Linux reads ``..\\..`` as one odd name in the repository; a Windows laptop follows it out."""
    monkeypatch.setattr(os, "path", posixpath)
    monkeypatch.setattr(os, "sep", "/")
    monkeypatch.setattr(check, "REPOSITORY", PurePosixPath("/repository"))
    bind = {"type": "bind", "source": source, "target": "/mnt", "read_only": True}
    rule = {"path": source, "action": "sync", "target": "/w"}

    problems = check.bind_mount_problems(services(web={"volumes": [bind]}))
    problems += check.watch_rule_problems(services(web={"develop": {"watch": [rule]}}))

    assert problems == (
        [
            f"web mounts {source}, outside the repository",
            f"web watches {source}, outside the repository",
        ]
        if is_outside
        else []
    )


@pytest.mark.parametrize("source", ["data/tiles", "data\\tiles"])
def test_given_a_bind_mount_whose_source_is_not_absolute_when_checked_then_it_is_named(
    source: str,
) -> None:
    """Compose writes each local source as an absolute path. On CI's Linux one that isn't may be a
    folder on a Windows drive."""
    service = {"volumes": [{"type": "bind", "source": source, "target": "/mnt", "read_only": True}]}

    assert check.bind_mount_problems(services(web=service)) == [
        f"web mounts {source}, outside the repository"
    ]


def test_given_a_link_in_the_repository_to_a_folder_outside_when_checked_then_it_is_named(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    """A link committed in the repository reads as inside it, so the rule follows it."""
    repository = tmp_path / "repository"
    outside = tmp_path / "outside"
    repository.mkdir()
    outside.mkdir()
    link = repository / "data"
    link_folder(link, outside)
    monkeypatch.setattr(check, "REPOSITORY", repository)
    service = {
        "volumes": [
            {"type": "bind", "source": str(link / "tiles"), "target": "/srv", "read_only": True}
        ]
    }

    assert check.bind_mount_problems(services(web=service)) == [
        f"web mounts {link / 'tiles'}, outside the repository"
    ]


@pytest.mark.parametrize("read_only", [None, False])
def test_given_a_bind_mount_a_container_may_write_when_checked_then_it_is_named(
    read_only: bool | None,
) -> None:
    """A container that writes the repository could change .git/hooks, which the host then runs."""
    source = str(check.REPOSITORY / ".git")
    volume: dict[str, Any] = {"type": "bind", "source": source, "target": "/git"}
    if read_only is not None:
        volume["read_only"] = read_only

    assert check.bind_mount_problems(services(web={"volumes": [volume]})) == [
        f"web mounts {source} writable"
    ]


@pytest.mark.parametrize(
    "context",
    [
        str(check.REPOSITORY.parent / "elsewhere"),
        "https://github.com/x/y.git#main",
        "git@github.com:org/repo.git#main",
        "github.com/docker/compose",
    ],
)
def test_given_a_build_context_outside_the_repository_when_checked_then_it_is_named(
    context: str,
) -> None:
    """A build reads its whole context, and a remote one can change after CI checked it."""
    assert check.build_outside_repository_problems(
        services(core={"build": {"context": context}})
    ) == [f"core builds from {context}, outside the repository"]


@pytest.mark.parametrize(
    "dockerfile",
    [
        "../elsewhere/Dockerfile",
        str(check.REPOSITORY.parent / "elsewhere" / "Dockerfile"),
        "C:\\Users\\someone\\Dockerfile",
        "..\\..\\elsewhere\\Dockerfile",
        "src/backend/core/NoSuchDockerfile",
    ],
)
def test_given_a_dockerfile_that_is_no_file_of_the_repository_when_checked_then_it_is_named(
    dockerfile: str,
) -> None:
    """Compose takes a Dockerfile from outside the build's context, by a relative or a full path.

    A Windows path reads on CI's Linux as a name inside the context, where no such file is.
    """
    build = {"context": str(check.REPOSITORY), "dockerfile": dockerfile}

    assert check.build_outside_repository_problems(services(core={"build": build})) == [
        f"core builds with {dockerfile}, which is no file of the repository"
    ]


def test_given_a_dockerfile_behind_a_link_out_of_the_repository_when_checked_then_it_is_named(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    """The file is there and its path reads as inside, so only following the link finds it."""
    repository = tmp_path / "repository"
    outside = tmp_path / "outside"
    repository.mkdir()
    outside.mkdir()
    (outside / "Dockerfile").write_text("FROM scratch\n", encoding="utf-8")
    link_folder(repository / "images", outside)
    monkeypatch.setattr(check, "REPOSITORY", repository)
    build = {"context": str(repository), "dockerfile": "images/Dockerfile"}

    assert check.build_outside_repository_problems(services(core={"build": build})) == [
        "core builds with images/Dockerfile, which is no file of the repository"
    ]


def test_given_builds_in_the_repository_when_checked_then_none_is_named() -> None:
    core = {"context": str(check.REPOSITORY), "dockerfile": "src/backend/core/Dockerfile"}
    frontend = str(check.REPOSITORY / "src" / "frontend")
    configuration = services(
        core={"build": core},
        web={"build": {"context": frontend, "dockerfile": "web/Dockerfile.dev"}},
        optimizer={"build": {"context": str(check.REPOSITORY / "src/backend/optimizer")}},
        # Outside its context, but still in the repository.
        migrate={"build": {"context": frontend, "dockerfile": "../backend/core/Dockerfile"}},
        postgres={"image": "postgres:18.7"},
    )

    assert check.build_outside_repository_problems(configuration) == []


@pytest.mark.parametrize("path", [str(check.REPOSITORY.parent / "elsewhere"), "/root/.ssh"])
def test_given_a_watch_rule_outside_the_repository_when_checked_then_it_is_named(path: str) -> None:
    """A rule copies what it watches into the container."""
    service = {"develop": {"watch": [{"path": path, "action": "sync", "target": "/w"}]}}

    assert check.watch_rule_problems(services(web=service)) == [
        f"web watches {path}, outside the repository"
    ]


def test_given_a_watch_rule_with_initial_sync_when_checked_then_it_is_named() -> None:
    """It copies even what its ignore rules leave out (ADR-152)."""
    path = str(check.REPOSITORY / "src")
    rule = {"path": path, "action": "sync", "target": "/w", "initial_sync": True}

    assert check.watch_rule_problems(services(web={"develop": {"watch": [rule]}})) == [
        f"web syncs {path} with initial_sync"
    ]


def test_given_watch_rules_inside_the_repository_when_checked_then_none_is_named() -> None:
    rules = [
        {"path": str(check.REPOSITORY / "src"), "action": "sync", "target": "/w"},
        {"path": str(check.REPOSITORY / "uv.lock"), "action": "rebuild"},
    ]

    assert check.watch_rule_problems(services(web={"develop": {"watch": rules}}, postgres={})) == []


CORE_WAITING_TO_FINISH = {
    "depends_on": {"migrate": {"condition": "service_completed_successfully"}}
}


@pytest.mark.parametrize("user", [None, "10001", "0:0", "10001:0", "${MIGRATE_USER:-10001:10001}"])
def test_given_a_step_another_waits_to_finish_not_as_a_numeric_pair_then_it_is_named(
    user: str | None,
) -> None:
    """It has exited before the live check reads any process, as migrate has."""
    migrate = {} if user is None else {"user": user}

    assert check.run_once_service_problems(
        services(migrate=migrate, core=CORE_WAITING_TO_FINISH)
    ) == [
        "migrate runs once, which no live check reads, but not as a numeric non-root `<uid>:<gid>`"
    ]


@pytest.mark.parametrize("group_add", [["wheel"], ["${MIGRATE_GROUP:-10002}"]])
def test_given_a_step_another_waits_to_finish_adding_a_named_group_when_checked_then_it_is_named(
    group_add: list[str],
) -> None:
    """A name resolves in the image's /etc/group, which may make it root's, as for a profiled
    service."""
    migrate = {"user": "10001:10001", "group_add": group_add}

    assert check.run_once_service_problems(
        services(migrate=migrate, core=CORE_WAITING_TO_FINISH)
    ) == [f"migrate runs once but adds the group {group_add[0]}, which isn't a number"]


def test_given_steps_waited_on_healthy_or_as_a_numeric_pair_when_checked_then_none_is_named() -> (
    None
):
    """A service waited on until healthy keeps running, so the live check reads it."""
    configuration = services(
        postgres={},
        migrate={
            "user": "10001:10001",
            "depends_on": {"postgres": {"condition": "service_healthy"}},
        },
        core=CORE_WAITING_TO_FINISH,
    )

    assert check.run_once_service_problems(configuration) == []


def test_given_bind_mounts_inside_the_repository_when_checked_then_none_is_named() -> None:
    """The stack's own mounts, its ignored data folder among them, and named volumes."""
    volumes = [
        {"type": "bind", "source": str(check.DEPLOY / "postgres" / "initdb"), "read_only": True},
        {"type": "bind", "source": str(check.REPOSITORY / "data" / "tiles"), "read_only": True},
        {"type": "bind", "source": str(check.REPOSITORY), "read_only": True},
        {"type": "volume", "source": "postgres-data", "target": "/var/lib/postgresql"},
    ]

    assert check.bind_mount_problems(services(web={"volumes": volumes})) == []


@pytest.mark.parametrize(
    "setting",
    [{"user": "10001:0"}, {"user": "10001:root"}, {"group_add": ["0"]}, {"group_add": [0]}],
)
def test_given_a_service_under_no_profile_in_the_root_group_when_checked_then_it_is_named(
    setting: dict[str, Any],
) -> None:
    """A one-shot step such as migrate has exited before the live check reads any group."""
    assert check.root_group_problems(services(migrate=setting)) == [
        "migrate runs in the root group"
    ]


def test_given_a_profiled_service_in_the_root_group_when_groups_are_checked_then_it_is_left() -> (
    None
):
    """The profiled rule names it, with the reason a profile gives."""
    service = {"profiles": ["data"], "user": "10001:0"}

    assert check.root_group_problems(services(osrm=service)) == []


@pytest.mark.parametrize("setting", [{}, {"user": "10001:10001", "group_add": ["10002"]}])
def test_given_a_service_outside_the_root_group_when_checked_then_none_is_named(
    setting: dict[str, Any],
) -> None:
    assert check.root_group_problems(services(core=setting)) == []


@pytest.mark.parametrize(
    ("setting", "value"),
    [
        ("privileged", "${CORE_PRIVILEGED:-false}"),
        ("user", "${CORE_USER:-10001:10001}"),
        ("group_add", ["${CORE_GROUP}"]),
        ("cap_add", ["${CORE_CAPABILITY:-CHOWN}"]),
        ("network_mode", "${CORE_NETWORK:-bridge}"),
        ("volumes", [{"type": "bind", "source": "${CORE_FOLDER}", "target": "/x"}]),
        ("cap_drop", ["${CORE_DROP:-ALL}"]),
        ("security_opt", ["${CORE_OPTION:-no-new-privileges:true}"]),
        ("ulimits", {"core": "${CORE_DUMP_LIMIT:-1}"}),
        ("devices", ["${CORE_DEVICE}"]),
        ("pid", "${CORE_PID:-}"),
        ("ipc", "${CORE_IPC:-}"),
        ("userns_mode", "${CORE_USERNS:-}"),
        ("cgroup", "${CORE_CGROUP:-}"),
        ("uts", "${CORE_UTS:-}"),
        ("build", {"context": "${CORE_CONTEXT:-../..}"}),
        ("develop", {"watch": [{"path": "${CORE_WATCHED:-./src}", "action": "sync"}]}),
        ("image", "${CORE_IMAGE:-dispatchflow-core:dev}"),
        ("logging", {"driver": "${CORE_LOG_DRIVER:-json-file}"}),
    ],
)
def test_given_a_security_setting_through_a_variable_when_checked_then_it_is_named(
    setting: str, value: Any
) -> None:
    """CI's throwaway values pass, but a developer's own .env could set it to root's or to the
    host's."""
    assert check.setting_from_variable_problems(services(core={setting: value})) == [
        f"core sets {setting} through a variable, which a developer's own .env could change"
    ]


def test_given_security_settings_written_outright_when_checked_then_none_is_named() -> None:
    """A literal dollar, written $$, is no variable."""
    service = {
        "user": "10001:10001",
        "privileged": False,
        "environment": {"DISPATCHFLOW_DB_URL": "${DISPATCHFLOW_DB_URL:-jdbc:postgresql://x}"},
        "command": ["sh", "-c", "echo $$HOME"],
        "security_opt": ["no-new-privileges:true"],
    }

    assert check.setting_from_variable_problems(services(core=service)) == []


def service_with_hooks(kind: str, *hooks: dict[str, Any]) -> dict[str, Any]:
    """A service running the given hooks: lifecycle hooks, or Compose Watch rules' execs."""
    if kind == check.WATCH_EXEC:
        rules = [{"path": "./src", "action": "sync+exec", "exec": hook} for hook in hooks]
        quiet = {"path": "./docs", "action": "sync", "exec": {"command": None}}
        return {"develop": {"watch": [quiet, *rules]}}
    return {kind: list(hooks)}


HOOK_KINDS = ["post_start", "pre_stop", "develop.watch exec"]
PAIR = "10001:10001"


def hook_user_problem(kind: str) -> str:
    """The problem named for a hook of the given kind not run as a numeric non-root pair."""
    return f"web runs a {kind} hook not as a numeric non-root `<uid>:<gid>` user"


@pytest.mark.parametrize("kind", HOOK_KINDS)
@pytest.mark.parametrize(
    "user",
    [None, "root", "0", "0:10001", "10001", "10001:0", "10001:osrm", "${HOOK_USER:-10001:10001}"],
)
def test_given_a_hook_not_run_as_a_numeric_non_root_pair_when_checked_then_it_is_named(
    kind: str, user: str | None
) -> None:
    """A hook naming no user runs as its container's user, which a service may leave to its
    image, and the live checks never see a hook run."""
    hook: dict[str, Any] = {"command": ["id"]}
    if user is not None:
        hook["user"] = user
    service = {"user": PAIR, **service_with_hooks(kind, hook)}

    assert check.hook_problems(services(web=service)) == [hook_user_problem(kind)]


@pytest.mark.parametrize("kind", HOOK_KINDS)
@pytest.mark.parametrize(
    ("privileged", "named"),
    [
        (True, "web runs a {kind} hook privileged"),
        (
            "${HOOK_PRIVILEGED:-false}",
            "web sets a {kind} hook's privileged flag through a variable",
        ),
    ],
)
def test_given_a_hook_that_may_run_privileged_when_checked_then_it_is_named(
    kind: str, privileged: Any, named: str
) -> None:
    service = service_with_hooks(kind, {"command": ["id"], "user": PAIR, "privileged": privileged})

    assert check.hook_problems(services(web=service)) == [named.format(kind=kind)]


@pytest.mark.parametrize("kind", HOOK_KINDS)
def test_given_a_hook_as_root_and_privileged_when_checked_then_both_are_named(kind: str) -> None:
    service = service_with_hooks(kind, {"command": ["id"], "user": "0", "privileged": True})

    assert check.hook_problems(services(web=service)) == [
        hook_user_problem(kind),
        f"web runs a {kind} hook privileged",
    ]


@pytest.mark.parametrize("kind", HOOK_KINDS)
def test_given_a_bad_hook_after_a_harmless_one_when_checked_then_it_is_named(kind: str) -> None:
    """Every hook counts, not the first of its list alone."""
    service = service_with_hooks(
        kind, {"command": ["id"], "user": PAIR}, {"command": ["id"], "user": "0"}
    )

    assert check.hook_problems(services(web=service)) == [hook_user_problem(kind)]


@pytest.mark.parametrize("kind", HOOK_KINDS)
@pytest.mark.parametrize("privileged", [None, False, "false"])
def test_given_a_hook_run_as_a_numeric_non_root_pair_when_checked_then_none_is_named(
    kind: str, privileged: Any
) -> None:
    """The file as written keeps a literal flag as text; the resolved file judges its value."""
    hook: dict[str, Any] = {"command": ["id"], "user": PAIR}
    if privileged is not None:
        hook["privileged"] = privileged

    assert check.hook_problems(services(web=service_with_hooks(kind, hook))) == []


@pytest.mark.parametrize("develop", [None, {}, {"watch": None}])
def test_given_a_service_with_no_watch_rule_when_hooks_are_checked_then_none_is_named(
    develop: dict[str, Any] | None,
) -> None:
    """Compose writes an empty develop: as null in the file as written."""
    service = {"develop": develop, "post_start": None}

    assert check.hook_problems(services(web=service)) == []


@pytest.mark.parametrize("exec_", [None, {"command": None}])
def test_given_a_watch_rule_that_only_syncs_when_hooks_are_checked_then_none_is_named(
    exec_: dict[str, Any] | None,
) -> None:
    """The resolved file gives every rule an exec with no command, which runs nothing."""
    rule: dict[str, Any] = {"path": "./src", "action": "sync", "target": "/src"}
    if exec_ is not None:
        rule["exec"] = exec_
    service = {"develop": {"watch": [rule]}}

    assert check.hook_problems(services(web=service)) == []


def test_given_a_named_volume_beside_the_databases_when_volumes_are_checked_then_it_is_named() -> (
    None
):
    configuration: check.Configuration = {
        "services": {},
        "volumes": {"postgres-data": {}, "osrm-data": {}},
    }

    assert check.volume_lost_on_reset_problems(configuration) == [
        "the file declares the named volume osrm-data, which just db-reset would delete"
    ]


def test_given_only_the_databases_volume_when_volumes_are_checked_then_none_is_named() -> None:
    configuration: check.Configuration = {
        "services": {"postgres": {"volumes": [{"type": "volume", "source": "postgres-data"}]}},
        "volumes": {"postgres-data": {}},
    }

    assert check.volume_lost_on_reset_problems(configuration) == []


def test_given_an_external_volume_when_volumes_are_checked_then_none_is_named() -> None:
    """`down --volumes` leaves a volume the file only uses."""
    configuration: check.Configuration = {
        "services": {},
        "volumes": {"postgres-data": {}, "tiles-cache": {"name": "tiles", "external": True}},
    }

    assert check.volume_lost_on_reset_problems(configuration) == []


def test_given_another_service_mounting_the_databases_volume_when_checked_then_it_is_named() -> (
    None
):
    configuration: check.Configuration = {
        "services": {
            "postgres": {"volumes": [{"type": "volume", "source": "postgres-data"}]},
            "osrm": {"volumes": [{"type": "volume", "source": "postgres-data"}]},
        },
        "volumes": {"postgres-data": {"name": "dispatchflow_postgres-data"}},
    }

    assert check.database_volume_problems(configuration) == [
        "osrm mounts the database's volume, which only postgres may"
    ]


def test_given_another_key_naming_the_databases_volume_when_checked_then_it_is_named() -> None:
    """An external key is exempt from the db-reset rule, so it could reach the database's files."""
    configuration: check.Configuration = {
        "services": {},
        "volumes": {
            "postgres-data": {"name": "dispatchflow_postgres-data"},
            "tiles-cache": {"name": "dispatchflow_postgres-data", "external": True},
        },
    }

    assert check.database_volume_problems(configuration) == [
        "the file names the database's volume again, as tiles-cache"
    ]


def test_given_a_service_taking_volumes_from_another_when_checked_then_it_is_named() -> None:
    configuration: check.Configuration = {
        "services": {
            "postgres": {"volumes": [{"type": "volume", "source": "postgres-data"}]},
            "backup": {"volumes_from": ["postgres"]},
        },
        "volumes": {"postgres-data": {"name": "dispatchflow_postgres-data"}},
    }

    assert check.database_volume_problems(configuration) == [
        "backup takes another container's volumes through volumes_from"
    ]


def test_given_only_postgres_mounting_the_databases_volume_when_checked_then_none_is_named() -> (
    None
):
    configuration: check.Configuration = {
        "services": {"postgres": {"volumes": [{"type": "volume", "source": "postgres-data"}]}},
        "volumes": {
            "postgres-data": {"name": "dispatchflow_postgres-data"},
            "tiles-cache": {"name": "tiles", "external": True},
        },
    }

    assert check.database_volume_problems(configuration) == []


def test_given_no_volume_at_all_when_volumes_are_checked_then_none_is_named() -> None:
    assert check.volume_lost_on_reset_problems({"services": {}}) == []


def test_given_a_service_mounting_an_anonymous_volume_when_checked_then_it_is_named() -> None:
    """Compose resolves a bare `- /data` to a volume with no source."""
    service = {
        "volumes": [
            {"type": "volume", "target": "/data", "volume": {}},
            {"type": "bind", "source": "/srv/osrm", "target": "/srv"},
            {"type": "tmpfs", "target": "/tmp"},
        ]
    }

    assert check.volume_lost_on_reset_problems(services(osrm=service)) == [
        "osrm mounts an anonymous volume at /data, which just db-reset would delete"
    ]


def test_given_a_stack_breaking_every_rule_when_checked_statically_then_each_rule_is_named() -> (
    None
):
    """Each rule is wired in and reads the configuration it must: env files only as written."""
    throwaway = "0wnerpa55"
    resolved = {
        "services": {
            "postgres": {
                "image": "postgres:18.6",
                "command": ["postgres"],
                "develop": {
                    "watch": [
                        {
                            "path": str(check.REPOSITORY / "x"),
                            "action": "sync",
                            "initial_sync": True,
                        },
                        {"path": str(check.REPOSITORY.parent / "elsewhere"), "action": "sync"},
                    ]
                },
                **HARDENED,
            },
            "seed": {
                "image": "alpine:3",
                "build": {"context": "git@github.com:org/repo.git#main"},
                "logging": {"driver": "gelf"},
                "networks": {"default": {"aliases": ["postgres"]}},
                "network_mode": "bridge",
                **HARDENED,
            },
            "migrate": {
                "build": {"context": str(check.REPOSITORY), "dockerfile": "Dockerfile.missing"},
                "depends_on": {
                    "postgres": {"condition": "service_healthy"},
                    "seed": {"condition": "service_completed_successfully"},
                },
                "volumes": [{"type": "volume", "target": "/cache", "volume": {}}],
                "post_start": [{"command": ["id"], "user": "0"}],
                "user": "10001:0",
                **HARDENED,
            },
            "core": {
                "ports": [{"published": "8080", "target": 8080}],
                "privileged": True,
                "build": {"context": ".", "network": "host"},
                "use_api_socket": True,
                "environment": {"SPRING_DATASOURCE_PASSWORD": throwaway},
                "depends_on": {"migrate": {"condition": "service_started"}},
                "volumes": [
                    {"type": "volume", "source": "postgres-data"},
                    {"type": "bind", "source": "/run/host-services/ssh-auth.sock"},
                ],
            },
            "osrm": {
                "profiles": ["osrm"],
                "user": "10001",
                "security_opt": ["no-new-privileges:true"],
                # Right here and missing as written, so only a rule that reads the latter names it.
                "command": ["osrm-routed", "--verbosity", "ERROR"],
            },
            "tiles": {
                "image": "caddy:2.11.10-alpine",
                "profiles": ["data"],
                "user": "65534:65534",
                **HARDENED,
            },
        },
        "secrets": {"owner": {"environment": "DISPATCHFLOW_OWNER_PASSWORD"}},
        "volumes": {"postgres-data": {"driver_opts": {"o": "bind"}}, "osrm-data": {}},
        "name": "dispatchflow",
        "networks": {"default": {"name": "elsewhere_default"}, "hostnet": {"name": "host"}},
        "jobs": {"osrm-prepare": {"image": "osrm/osrm-backend", "triggers": {"manual": True}}},
    }
    written = {
        **services(
            postgres={},
            migrate={},
            core={
                "env_file": [{"path": ".env"}],
                "environment": [
                    "DISPATCHFLOW_NEW_TOKEN",
                    "DISPATCHFLOW_SOLVE_LATENESSRATE=${DISPATCHFLOW_SOLVE_LATENESSRATE:-8}",
                ],
                "privileged": "${CORE_PRIVILEGED:-false}",
            },
            osrm={"profiles": ["osrm"], "user": "${OSRM_USER:-10001}", **HARDENED},
            web={
                "pre_stop": [{"command": ["id"], "user": "${HOOK_USER:-10001:10001}"}],
                "pre_start": [{"image": "busybox", "user": "0"}],
            },
        ),
        "models": {"smollm": {"model": "ai/smollm2"}},
        "name": "dispatchflow",
        "networks": {"default": {"name": "${DISPATCHFLOW_NETWORK:-dispatchflow_default}"}},
    }
    sources = check.Sources(
        compose_text="include:\n  - other.yaml\n  P: ${POSTGRES_PASSWORD:?x}\n",
        env_example_text="POSTGRES_PASSWORD=\n",
        testcontainers_text=TESTS_AT_18_7,
        dockerfile_text=WEB_ON_NODE_24,
        mise_text=MISE_ON_NODE_24.replace("24.15.0", "26.14.0"),
        frontend_package_text=FRONTEND_ON_PNPM_12_23.replace("12.23.0", "12.24.0"),
        optimizer_dockerfile_text=OPTIMIZER_ON_UV_0_12_7.replace("uv:0.12.7", "uv:0.12.8"),
        justfile_text=JUSTFILE_ON_PINS,
        caddyfile_text=SAFE_CADDYFILE.replace("file_server\n", "file_server browse\n"),
        core_properties_text="dispatchflow.solve.lateness-rate=5\n",
        core_pom_text=POM_ON_WIREMOCK_3_13_3.replace("3.13.3", "3.13.4"),
        osrm_test_text=OSRM_TEST_ON_PIN.replace("26.11.0", "26.10.0"),
    )

    problems = " | ".join(
        check.static_problems(
            resolved, written, sources, {"DISPATCHFLOW_OWNER_PASSWORD": throwaway}
        )
    )

    for named in [
        "core publishes 8080:8080 on every interface",
        "core runs privileged",
        "core lacks no-new-privileges:true",
        "core keeps its capabilities",
        "core reads an env file",
        "the file declares Compose secrets",
        "core holds DISPATCHFLOW_OWNER_PASSWORD",
        "core does not wait for migrate",
        ".env.example does not list DISPATCHFLOW_NEW_TOKEN",
        "DISPATCHFLOW_NEW_TOKEN is read with no default",
        "the stack runs postgres:18.6 but the tests postgres:18.7",
        "core's DISPATCHFLOW_SOLVE_LATENESSRATE defaults to 8 but application.properties sets",
        "Dockerfile.dev's Node major differs",
        "packageManager names another pnpm",
        "copies another uv than mise.toml's",
        "the tiles service runs caddy:2.11.10-alpine",
        "TestRoadsOsrm starts ghcr.io/project-osrm/osrm-backend:26.10.0-debian",
        "osrm may log a failed request's coordinates",
        "the tiles Caddyfile lists folders with browse",
        "the stack's postgres command differs",
        "osrm is under the osrm profile",
        "osrm is under a profile but keeps its capabilities",
        "osrm is under a profile but sets no numeric non-root user",
        "osrm is under a profile but names no numeric group",
        "the named volume osrm-data",
        "migrate mounts an anonymous volume at /cache",
        "core mounts the database's volume",
        "migrate builds from a context that holds infra/deploy/.env",
        "the file declares Compose jobs, which no rule here reads",
        "the file declares Compose models, which no rule here reads",
        "migrate runs a post_start hook not as a numeric non-root",
        "web runs a pre_stop hook not as a numeric non-root",
        "core sets use_api_socket, which no rule here reads",
        "web sets pre_start, which no rule here reads",
        "the volume postgres-data sets driver_opts, which no rule here reads",
        "postgres syncs",
        "postgres watches",
        "seed builds from git@github.com:org/repo.git#main, outside the repository",
        "seed logs through the gelf driver",
        "seed sets aliases on the default network",
        "seed sets network_mode bridge, off Compose's default network",
        "the root justfile sets no dev_stack",
        "the default network is named elsewhere_default, not dispatchflow_default",
        "the default network is named ${DISPATCHFLOW_NETWORK:-dispatchflow_default}, not",
        "the file names Compose's include outside a comment",
        "seed runs once, which no live check reads",
        "core mounts /run/host-services/ssh-auth.sock writable",
        "core's build sets network, which no rule here reads",
        "the file declares the network hostnet",
        "core mounts /run/host-services/ssh-auth.sock, outside the repository",
        "migrate runs in the root group",
        "core sets privileged through a variable",
        "the stack has no wiremock service but the tests wiremock/wiremock:3.13.4",
    ]:
        assert named in problems, named


def test_given_a_developers_own_settings_when_the_environment_is_made_then_it_matches_ci() -> None:
    inherited = {
        "PATH": "/usr/bin",
        "COMPOSE_PROFILES": "osrm",
        "DISPATCHFLOW_STANDIN_ACCOUNT": "admin",
        "POSTGRES_PASSWORD": "the developer's own",
    }

    environment = check.throwaway_environment(
        inherited, "POSTGRES_PASSWORD=\nDISPATCHFLOW_STANDIN_ACCOUNT=\n"
    )

    assert environment["PATH"] == "/usr/bin"
    assert "COMPOSE_PROFILES" not in environment
    assert "DISPATCHFLOW_STANDIN_ACCOUNT" not in environment
    secret_values = [environment[key] for key in check.SECRET_HOLDERS]
    assert "the developer's own" not in secret_values
    assert len(set(secret_values)) == len(secret_values)


def test_given_the_configuration_when_the_override_is_written_then_ports_reset_core_tagged() -> (
    None
):
    configuration = services(web={"ports": [SAFE_PORT]}, core={"ports": [SAFE_PORT]}, migrate={})

    override = check.build_compose_override(configuration, "dispatchflow-check-1a2b")

    assert override == (
        "services:\n"
        "  web:\n    ports: !reset []\n"
        "  core:\n    ports: !reset []\n    image: dispatchflow-core:dispatchflow-check-1a2b\n"
        "  migrate:\n    image: dispatchflow-core:dispatchflow-check-1a2b\n"
    )


def test_given_projects_in_every_state_when_the_sweep_picks_then_only_stopped_checks_go() -> None:
    listing = [
        {"Name": "dispatchflow-check-0001", "Status": "exited(5)"},
        {"Name": "dispatchflow-check-0002", "Status": "exited(1), dead(1)"},
        {"Name": "dispatchflow-check-0003", "Status": "running(4), exited(1)"},
        {"Name": "dispatchflow-check-0004", "Status": "created(5)"},
        {"Name": "dispatchflow", "Status": "exited(5)"},
    ]

    assert check.finished_check_projects(listing) == [
        "dispatchflow-check-0001",
        "dispatchflow-check-0002",
    ]


@pytest.mark.parametrize(
    ("kind", "expected"), [("Uid", ["1", "2", "3", "4"]), ("Gid", ["5", "6", "7", "8"])]
)
def test_given_a_main_process_status_when_its_ids_are_read_then_all_four_are_returned(
    kind: str, expected: list[str]
) -> None:
    """The kernel writes the real, effective, saved and file-system ids, in that order."""
    status = "Name:\tnode\nPid:\t1\nUid:\t1\t2\t3\t4\nGid:\t5\t6\t7\t8\nGroups:\t\n"

    assert check.parse_user_or_group_ids(status, kind) == expected


def test_given_a_status_that_names_no_user_when_read_then_the_root_check_fails() -> None:
    with pytest.raises(check.CheckFailedError, match="names no Uid"):
        check.parse_user_or_group_ids("Name:\tnode\nPid:\t1\n", "Uid")


@pytest.mark.parametrize(
    ("groups_line", "expected"),
    [
        ("Groups:\t", ["10001", "10001", "10001", "10001"]),
        ("Groups:\t70 0 ", ["10001", "10001", "10001", "10001", "70", "0"]),
    ],
)
def test_given_a_main_process_status_when_its_groups_are_read_then_its_ids_and_added_ones_return(
    groups_line: str, expected: list[str]
) -> None:
    """The kernel writes the added groups space-separated, after a tab, and none as nothing."""
    status = (
        f"Name:\tpostgres\nUid:\t999\t999\t999\t999\nGid:\t10001\t10001\t10001\t10001\n"
        f"{groups_line}\nNSpid:\t1\n"
    )

    assert check.parse_all_group_ids(status) == expected


AS_ROOT = "core's main process runs as root"
IN_THE_ROOT_GROUP_LIVE = "core's main process runs in the root group"
OTHERS = "10001\t10001\t10001\t10001"


@pytest.mark.parametrize(
    ("uid", "gid", "groups", "expected"),
    [
        ("0\t10001\t10001\t10001", OTHERS, "", [AS_ROOT]),
        ("10001\t0\t10001\t10001", OTHERS, "", [AS_ROOT]),
        ("10001\t10001\t0\t10001", OTHERS, "", [AS_ROOT]),
        ("10001\t10001\t10001\t0", OTHERS, "", [AS_ROOT]),
        (OTHERS, "0\t10001\t10001\t10001", "", [IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, "10001\t0\t10001\t10001", "", [IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, "10001\t10001\t0\t10001", "", [IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, "10001\t10001\t10001\t0", "", [IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, OTHERS, "70 0", [IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, OTHERS, "00", [IN_THE_ROOT_GROUP_LIVE]),
        ("0\t0\t0\t0", "0\t0\t0\t0", "0", [AS_ROOT, IN_THE_ROOT_GROUP_LIVE]),
        (OTHERS, OTHERS, "", []),
        (OTHERS, OTHERS, "10001 70", []),
    ],
)
def test_given_a_main_process_status_when_judged_then_root_and_its_group_are_named(
    uid: str, gid: str, groups: str, expected: list[str]
) -> None:
    """A real or saved id of 0 counts as an effective one: the process can take it back with no
    privilege. A file-system id of 0 counts too: it opens root's files. An image whose user has no
    /etc/passwd line runs in group 0."""
    status = f"Name:\tcore\nUid:\t{uid}\nGid:\t{gid}\nGroups:\t{groups}\n"

    assert check.root_process_problems("core's main process", status) == expected


AS_POSTGRES = "Name:\tcat\nUid:\t999\t999\t999\t999\nGid:\t999\t999\t999\t999\nGroups:\t999\n"
AS_ROOT_STATUS = "Name:\tcat\nUid:\t0\t0\t0\t0\nGid:\t0\t0\t0\t0\nGroups:\t0\n"


def live_stack_with_statuses(
    monkeypatch: pytest.MonkeyPatch, main_status: str, exec_status: str
) -> check.LiveStack:
    """A live stack whose one service is postgres, and whose docker answers with these statuses."""
    statuses = {"/proc/1/status": main_status, "/proc/self/status": exec_status}

    def fake_run(
        command: list[str], environment: dict[str, str]
    ) -> subprocess.CompletedProcess[str]:
        output = '{"Service": "postgres"}\n' if "ps" in command else statuses[command[-1]]
        return subprocess.CompletedProcess(command, 0, stdout=output, stderr="")

    monkeypatch.setattr(check, "run", fake_run)
    return check.LiveStack(f"{check.PROJECT_PREFIX}-test", Path("compose.check.yaml"), {})


def test_given_a_container_whose_exec_runs_as_root_when_read_live_then_the_check_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """A health check runs as the container's user, as an exec does: postgres started as root
    dropped only its main process to the postgres user, so the check reads an exec's own ids."""
    stack = live_stack_with_statuses(monkeypatch, AS_POSTGRES, AS_ROOT_STATUS)

    with pytest.raises(check.CheckFailedError) as failure:
        stack.check_no_process_runs_as_root_or_in_its_group()

    assert str(failure.value) == (
        "a health check or exec in postgres runs as root; a health check or exec in postgres runs"
        " in the root group"
    )


def test_given_a_container_whose_main_process_runs_as_root_when_read_live_then_it_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    stack = live_stack_with_statuses(monkeypatch, AS_ROOT_STATUS, AS_POSTGRES)

    with pytest.raises(check.CheckFailedError, match="^postgres's main process runs as root;"):
        stack.check_no_process_runs_as_root_or_in_its_group()


def test_given_a_container_running_as_its_own_user_when_read_live_then_the_check_passes(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    stack = live_stack_with_statuses(monkeypatch, AS_POSTGRES, AS_POSTGRES)

    stack.check_no_process_runs_as_root_or_in_its_group()


def process_limits_text(soft: str, hard: str = "1", process: str = "postgres") -> str:
    """A process's name, then its /proc/<pid>/limits up to the line after the core-file limit's."""
    return (
        f"{process}\n"
        "Limit                     Soft Limit           Hard Limit           Units     \n"
        "Max cpu time              unlimited            unlimited            seconds   \n"
        "Max file size             unlimited            unlimited            bytes     \n"
        "Max data size             unlimited            unlimited            bytes     \n"
        "Max stack size            8388608              unlimited            bytes     \n"
        f"Max core file size        {soft:<20} {hard:<20} bytes     \n"
        "Max open files            1048576              1048576              files     \n"
    )


@pytest.mark.parametrize("soft", ["0", "unlimited", "1024"])
def test_given_a_process_whose_limit_is_not_1_when_read_live_then_it_is_named(soft: str) -> None:
    """A process may lower its own limit to 0, which the file never shows."""
    under_docker_init = process_limits_text("1") + process_limits_text(soft)

    assert check.crash_dump_problems("optimizer", under_docker_init, "/sbin/docker-init\0\n") == [
        f"a process of optimizer has a core-file limit of {soft} and not 1, so a crash may leave a "
        "dump of its memory"
    ]


@pytest.mark.parametrize("starting", ["runc:[1:CHILD]", "runc:[2:INIT]"])
def test_given_a_process_docker_is_still_starting_when_read_live_then_it_is_not_named(
    starting: str,
) -> None:
    """Docker's own step shows in the container before it takes the service's limits, each time a
    health check or an exec starts, so the check failed now and then on a stack that was right."""
    limits = (
        process_limits_text("1")
        + process_limits_text("unlimited", "unlimited", starting)
        + process_limits_text("1")
    )

    assert check.crash_dump_problems("postgres", limits, "postgres\0\n") == []


@pytest.mark.parametrize("process", ["runc-exporter", "my-runc:[1]"])
def test_given_a_process_only_named_like_dockers_when_read_live_then_it_is_named(
    process: str,
) -> None:
    limits = process_limits_text("1") + process_limits_text("0", process=process)

    assert check.crash_dump_problems("postgres", limits, "postgres\0\n") == [
        "a process of postgres has a core-file limit of 0 and not 1, so a crash may leave a dump "
        "of its memory"
    ]


def test_given_a_process_that_ended_while_read_when_read_live_then_the_next_is_named() -> None:
    ended = "runc:[2:INIT]\n"

    assert check.crash_dump_problems(
        "postgres", ended + process_limits_text("0"), "postgres\0\n"
    ) == [
        "a process of postgres has a core-file limit of 0 and not 1, so a crash may leave a dump "
        "of its memory"
    ]


@pytest.mark.skipif(shutil.which("sh") is None, reason="the line runs in a service's own shell")
@pytest.mark.parametrize(
    ("processes", "limits_named"),
    [
        ({"1": ("postgres", "1"), "20": ("runc:[2:INIT]", "unlimited")}, []),
        ({"1": ("postgres", "0"), "20": ("runc:[2:INIT]", "unlimited")}, ["0"]),
        ({"1": ("postgres", "1"), "20": ("runc:[2:INIT]", "0"), "30": ("postgres", "2")}, ["2"]),
        ({"1": ("postgres", "1"), "20": ("pg_isready", None)}, []),
    ],
    ids=["docker's step", "the main process", "one after docker's step", "the last one ended"],
)
def test_given_a_containers_processes_when_their_limits_are_read_then_each_has_its_own_name(
    tmp_path: Path, processes: dict[str, tuple[str, str | None]], limits_named: list[str]
) -> None:
    """Runs the shell line itself, since a name read after its limits, or not at all, would bring
    the failure back, or hide a real one."""
    for pid, (name, soft) in processes.items():
        folder = tmp_path / pid
        folder.mkdir()
        (folder / "comm").write_text(f"{name}\n", encoding="utf-8", newline="\n")
        if soft is not None:
            limits = process_limits_text(soft).removeprefix("postgres\n")
            (folder / "limits").write_text(limits, encoding="utf-8", newline="\n")
    line = check.READ_EVERY_LIMIT.replace("/proc", ".")

    read = subprocess.run(
        ["sh", "-c", line], cwd=tmp_path, capture_output=True, encoding="utf-8", check=True
    )

    assert check.crash_dump_problems("postgres", read.stdout, "postgres\0\n") == [
        f"a process of postgres has a core-file limit of {soft} and not 1, so a crash may leave a "
        "dump of its memory"
        for soft in limits_named
    ]


@pytest.mark.parametrize("java", ["java", "/opt/java/openjdk/bin/java"])
def test_given_a_java_process_that_writes_crash_reports_when_read_live_then_it_is_named(
    java: str,
) -> None:
    under_docker_init = f"/sbin/docker-init\0--\0{java}\0\n{java}\0-jar\0/app/app.jar\0\n"

    assert check.crash_dump_problems("core", process_limits_text("1"), under_docker_init) == [
        "core's Java writes a crash report, which quotes its memory: start it with "
        "-XX:ErrorFile=/dev/null"
    ]


@pytest.mark.parametrize(
    "command_lines",
    [
        "java\0-XX:ErrorFile=/dev/null\0-jar\0/app/app.jar\0\n",
        "postgres\0-c\0lc_messages=C\0\npostgres: checkpointer \0\n",
        "grep\0java\0\n\n",
    ],
)
def test_given_processes_that_leave_nothing_when_read_live_then_none_is_named(
    command_lines: str,
) -> None:
    assert check.crash_dump_problems("core", process_limits_text("1") * 2, command_lines) == []


def test_given_limits_that_name_no_core_file_size_when_read_live_then_the_check_fails() -> None:
    with pytest.raises(check.CheckFailedError, match="postgres's limits name no core file size"):
        check.crash_dump_problems("postgres", "Max open files  1  1  files\n", "postgres\0")


def test_given_a_running_service_that_would_leave_a_dump_when_checked_live_then_the_check_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    def fake_run(
        command: list[str], environment: dict[str, str]
    ) -> subprocess.CompletedProcess[str]:
        outputs = {
            "json": '{"Service": "postgres"}\n',
            check.READ_EVERY_LIMIT: process_limits_text("1") + process_limits_text("0"),
            check.READ_EVERY_COMMAND_LINE: "postgres\0\n",
        }
        return subprocess.CompletedProcess(command, 0, outputs[command[-1]], "")

    monkeypatch.setattr(check, "run", fake_run)
    stack = check.LiveStack("dispatchflow-check-x", Path("compose.check.yaml"), {})

    with pytest.raises(
        check.CheckFailedError, match="^a process of postgres has a core-file limit of 0"
    ):
        stack.check_crash_dumps_are_disabled()


@pytest.mark.parametrize(
    ("status", "missing"),
    [
        ("Name:\tnode\nUid:\t1\t1\t1\t1\nGroups:\t1\n", "Gid"),
        ("Name:\tnode\nUid:\t1\t1\t1\t1\nGid:\t1\t1\t1\t1\n", "Groups"),
    ],
)
def test_given_a_status_that_names_no_groups_when_read_then_the_group_check_fails(
    status: str, missing: str
) -> None:
    with pytest.raises(check.CheckFailedError, match=f"names no {missing}"):
        check.parse_all_group_ids(status)


def test_given_a_proxy_that_sets_its_own_host_when_its_answers_are_judged_then_it_is_named() -> (
    None
):
    rewritten = {"sec-fetch-site": "same-origin", "host": check.OTHER_LOOPBACK_NAME}
    answers = [
        ({"sec-fetch-site": "same-origin"}, check.SIGNED_IN_UNKNOWN_PATH, 404),
        (rewritten, check.NOT_SIGNED_IN, 404),
    ]

    problems = check.proxy_problems(answers)

    assert len(problems) == 1
    assert check.OTHER_LOOPBACK_NAME in problems[0]
    assert problems[0].endswith("answered 404, not 401")


def test_given_a_proxy_that_passes_the_headers_on_when_its_answers_are_judged_then_none() -> None:
    answers = [(headers, expected, expected) for headers, expected in check.PROXY_CALLS]

    assert check.proxy_problems(answers) == []


def test_given_a_run_ended_by_sigterm_when_the_signal_arrives_then_it_exits_through_finally() -> (
    None
):
    with pytest.raises(SystemExit) as ended:
        check.exit_on_signal(signal.SIGTERM, None)

    assert ended.value.code == check.SIGNAL_EXIT_BASE + signal.SIGTERM


def test_given_a_source_file_that_moved_when_read_then_the_failure_names_it(
    tmp_path: Path,
) -> None:
    with pytest.raises(check.CheckFailedError, match="is gone"):
        check.read(tmp_path / "TestcontainersConfiguration.java")


@pytest.mark.parametrize(
    "output",
    ['[{"Service": "migrate"}]', '{"Service": "migrate"}\n'],
)
def test_given_either_json_shape_compose_prints_when_parsed_then_the_object_is_read(
    output: str,
) -> None:
    assert check.parse_json_lines(output) == [{"Service": "migrate"}]
