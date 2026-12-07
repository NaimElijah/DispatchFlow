# GitHub

- Each CI job's name is a required check in the branch ruleset, which GitHub holds, not the
  repository: renaming, adding or removing a job changes the ruleset in the same pull request. A
  renamed or removed job that the ruleset still requires blocks every merge ([ADR-135]).
- A job runs a root `just` recipe through `$JUST`, so CI checks what `just check` checks. Pin every
  action to a full commit SHA with its version in a comment, give each checkout
  `persist-credentials: false` and each job `timeout-minutes`, and keep the workflow's
  `permissions` at `contents: read`, as `workflows/ci.yml` does.
- `UV_VERSION` in `ci.yml` moves together with the `uv` image in the optimizer's Dockerfile and the
  `uv-build` ignore in `dependabot.yml`, since Dependabot sees neither pin (that file's comment).

[ADR-135]: ../docs/ADRs/ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
