# ADR-232: The map's worker loads from our own origin, so the policy's `worker-src` is `'self'`

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

[ADR-069] set the web app's Content Security Policy ([NFR-55]) with `worker-src blob:`, copied from
the retired plan's sketch, which gave no reason for it. [#174][ISSUE-174] then drew the map with
MapLibre GL JS, which reads its tiles in a web worker. [#187][ISSUE-187] asks for proof in a real
browser that the map draws under the policy.

It doesn't. MapLibre 6 starts its worker from a file. `loadMapLibre.ts` gives it the one Vite emits on
our own origin, and `worker-src blob:` allows no file. In Chromium 159, with MapLibre 6.23.1, on the
production build:

| Policy | Violations | The map |
|---|---|---|
| `worker-src blob:` | one, `worker-src`, for `/assets/maplibre-gl-worker-….js` | flat grey, with its buttons and credits |
| `worker-src 'self'` | none, of any directive | drawn |

MapLibre's documentation, read on 29 December 2026 at 6.23.1, asks for the same. *CSP Directives* in its
introduction lists `worker-src 'self'` and `img-src data: blob: 'self'`. Its v5-to-v6 guide says: "If
you self-host the worker file (any bundler setup), the worker URL is same-origin and `blob:` is not
required". It starts a worker from a `blob:` URL only when the file is on another origin, which
[NFR-209] rules out for us.

[ADR-069]'s *Revisit when* says that if the web app can't render under the policy without weakening it,
the fix is recorded in a new ADR. This is that record.

## Decision

Decided on 2026-11-23, and shown to work on 2026-12-29. This amends [ADR-069]'s policy.

1. **`worker-src` is `'self'`, in place of `blob:`.** Nothing in the app starts a worker from a `blob:`
   URL, so `blob:` goes (least privilege). The rest of the policy stands, `img-src`'s `blob:` included,
   which MapLibre asks for. It reads:

   ```text
   default-src 'self'; img-src 'self' blob: data:; connect-src 'self' <GlitchTip address>;
   worker-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'; object-src 'none'
   ```

2. **A browser test holds the policy, and runs in `just check` and in CI.** The policy is a security
   control, so a regression must block the merge. `tests/e2e/map/map-under-csp.spec.ts` runs the
   production build in Chromium, through Playwright ([TS §17]): the map draws with no violation, every
   request stays on our origin, both credits show, and the old policy is still caught. It also compares
   the policy it tests with the one `vite preview` sends, with the page and with the worker's file.
3. **The test needs no stack.** It answers the map's tiles from a committed file of one tile and the
   core's calls itself, so it runs apart from the end-to-end flows, which need the Compose stack.
4. **`e2e` is the eleventh required check** on `dev` and `main`. This amends [ADR-135] and [ADR-015].

## Consequences

- **Easy:** the map draws in a production build. Before, it drew only on the dev server, which sends no
  policy.
- **Easy:** an upgrade of MapLibre, Mantine or Vite that breaks the policy fails a pull request.
- **Hard:** the policy is written in two places, `vite.config.ts` and the test. The test compares them.
  Caddy's configuration will be a third before the pilot, and nothing compares that one yet.
- **Cost:** Playwright and its headless Chromium, about 290 MB on each laptop, downloaded by `just setup`,
  and one more CI job on every pull request. Only the headless browser is installed, so a test can't be
  watched as it runs.
- **Risk:** a worker started from a file obeys the policy sent with that file, not the page's, where a
  `blob:` worker took the page's. So every response of the web app must carry the policy, not only the
  HTML, or code in the worker could send what the map shows to any host. A browser test checks the
  worker's file.
- **Risk:** the test covers the planning screen with no plan. A screen that needs another directive is
  caught only once a test opens it.

## Alternatives considered

- **`worker-src 'self' blob:`.** Rejected: wider than anything needs. MapLibre asks for it only when its
  files come from another origin.
- **Keep `blob:` alone.** Rejected: it blocks the map's worker, as the table shows.
- **Start the worker from a `blob:` URL ourselves,** to keep the policy. Rejected: more code, for a policy
  that lets a page run any text it builds as a worker.

## Revisit when

- MapLibre, or another library we adopt, needs a worker from a `blob:` URL.
- The browser test shows another directive blocking the map.
- Caddy serves the web app, before the pilot: its policy must be this one, on every response, the
  worker's file included, and a test must read both from Caddy.

[ADR-015]: ADR-015-ci-one-workflow-one-job-per-component.md
[ADR-069]: ADR-069-sign-in-and-transport-security.md
[ADR-135]: ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ISSUE-174]: https://github.com/NaimElijah/DispatchFlow/issues/174
[ISSUE-187]: https://github.com/NaimElijah/DispatchFlow/issues/187
[NFR-55]: ../requirements/requirements.md#nfr-55
[NFR-209]: ../requirements/requirements.md#nfr-209
[TS §17]: ../architecture/tech_stack.md#17-testing
