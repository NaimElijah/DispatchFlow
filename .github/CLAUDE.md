# GitHub

- Each CI job's name is a required check in the branch ruleset, which GitHub holds, not the
  repository: renaming, adding or removing a job changes the ruleset in the same pull request. A
  renamed or removed job that the ruleset still requires blocks every merge ([ADR-135]).
- A job runs a root `just` recipe, so CI checks what `just check` checks, the title's check aside.
  It installs its tools from `mise.toml` through mise's action, naming in `install_args` every tool
  its recipe calls: one it leaves out isn't installed, and the runner's own copy, if any, runs
  silently in its place ([ADR-182]). Pin every action to a full commit SHA with its version in a
  comment, give each checkout `persist-credentials: false` and each job `timeout-minutes`, and keep
  the workflow's `permissions` at `contents: read`, as `workflows/ci.yml` does.
- `MISE_VERSION` repeats in each workflow: move them together, to a release at least 3 days old.
- Dependabot can't read `mise.toml`, so a pin there moves by hand with its copies: uv with the
  optimizer's `uv` image and the `uv-build` ignore in `dependabot.yml`, Node's major with
  `Dockerfile.dev` and `@types/node`, and pnpm with `packageManager`. `just infra-check` holds the
  first copy of each.
- `pr-title.yml` checks a pull request's title, with the ` (#N)` GitHub adds to the squash commit,
  through `just commit-message-check` (ADR-183), and is a required check, so it has no path filter;
  `toolchain.yml` runs the setup and commits through the hooks on Windows and macOS, and isn't, so
  it may have one ([ADR-015]).

[ADR-015]: ../docs/ADRs/ADR-015-ci-one-workflow-one-job-per-component.md
[ADR-135]: ../docs/ADRs/ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-182]: ../docs/ADRs/ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md
