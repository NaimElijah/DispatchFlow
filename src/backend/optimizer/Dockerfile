# Built from the repository's root, so the gen stage sees the contract; Dockerfile.dockerignore
# beside this file lets in only the optimizer and contracts/optimization-api/v1/ (ADR-195).
FROM python:3.14-slim AS base
COPY --from=ghcr.io/astral-sh/uv:0.12.7 /uv /bin/uv
WORKDIR /app
ENV UV_COMPILE_BYTECODE=1 UV_LINK_MODE=copy UV_PYTHON_DOWNLOADS=never
# Dependencies first, in their own layer, so a source change does not reinstall them.
COPY src/backend/optimizer/pyproject.toml src/backend/optimizer/uv.lock ./
RUN uv sync --locked --no-dev --no-install-project
RUN useradd --system --uid 10001 dispatchflow
EXPOSE 8000

# The models generated from the contract, with pyproject.toml's options. This stage alone installs
# the dev group, and no image runs from it, so the generator never ships. It writes where
# `just optimizer-gen` does: the generator wraps at the line length of the pyproject.toml nearest
# its output, so a file outside /app would wrap at 88, not ruff's 100.
FROM base AS gen
RUN uv sync --locked --only-dev --no-install-project
COPY contracts/optimization-api/v1/openapi.yaml /contract/openapi.yaml
RUN uv run --no-sync datamodel-codegen --input /contract/openapi.yaml \
    --output src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py

# The development image, for infra/deploy/compose.dev.yaml alone (ADR-151). Compose Watch writes,
# renames and deletes files in src/ as the container's user, so here dispatchflow owns it.
FROM base AS dev
COPY --chown=dispatchflow src/backend/optimizer/src/ src/
COPY --chown=dispatchflow --from=gen /app/src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py \
    src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py
RUN uv sync --locked --no-dev
USER dispatchflow
CMD ["/app/.venv/bin/uvicorn", "dispatchflow_optimizer.adapters.inbound.http.app:create_app", "--factory", "--host", "0.0.0.0", "--port", "8000"]

# The production image, the default target: root owns the code, so the service can't rewrite it.
FROM base
COPY src/backend/optimizer/src/ src/
COPY --from=gen /app/src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py \
    src/dispatchflow_optimizer/adapters/inbound/http/generated/models.py
RUN uv sync --locked --no-dev
USER dispatchflow
CMD ["/app/.venv/bin/uvicorn", "dispatchflow_optimizer.adapters.inbound.http.app:create_app", "--factory", "--host", "0.0.0.0", "--port", "8000"]
