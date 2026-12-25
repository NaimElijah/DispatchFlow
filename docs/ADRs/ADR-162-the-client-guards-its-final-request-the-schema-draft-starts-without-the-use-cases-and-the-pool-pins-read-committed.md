# ADR-162: The client guards its final request, the schema draft starts without the use cases, a race's record names its record, and the pool pins READ COMMITTED

- **Status:** Accepted; extended by ADR-178, ADR-179 and ADR-187; amended by ADR-217
  and ADR-220
- **Date:** 2026-11-28

## Context

#312 and #313 brought the first two client-API operations, the core's generator and the apps'
client ([ADR-159], [ADR-160], [ADR-161]). A post-merge audit checked them in four ways:
- fresh reviews;
- a run of the dev stack, calling both operations;
- the web checks;
- mutation runs.

Every issue's *Done when* held, but the audit found these:

- **The client's guard ran too early.** [ADR-161] decision 3 had the client's middleware refuse a
  call that brought its own base URL, fetch or path serializer. openapi-fetch 0.17.0 runs a call's
  own middleware after the client's, and lets a call bring its own `Request`. A path built by
  interpolation skips the path serializer altogether. Probes showed all three:
  - a request sent to another origin;
  - a request sent without `X-App`;
  - a request sent to `/e2e/reset/solves`.

  The middleware also set `Accept` on every call, so no call could ask for `text/csv`, which
  [FR-72]'s route export and [FR-84]'s template download will need.
- **The lint left gaps.**
  - The web app's import rules named only the folders that exist today, so a new folder, or a
    root file, could import `fetchFromCore` or the test helpers.
  - The list of senders lacked `Worker`, `SharedWorker`, `WebTransport`, `RTCPeerConnection` and
    `fetchLater`.
- **A versioned save didn't type-check.** `preconditionHeaders` returned a record of strings, which
  `requestSolve`'s required `If-Match` doesn't accept, so #225's solve save would need a cast that
  also hides a missing `ETag`.
- **`just core-schema-draft` stopped starting.**
  - The cause: `PlanningConfiguration` now builds `OpenPlan` and `RequestSolve`, whose
    `LiveUpdates` has only a stand-in. A stand-in exists only under exactly `dev` or `test`
    ([ADR-140] decision 10).
  - The symptom: the draft's profile started the whole context, so it failed with "APPLICATION
    FAILED TO START", although Hibernate had already written the file.
- **A race's refused record named nothing.** [ADR-140] decision 6 has the call wrapper write the
  one refused record of a race it answers. It wrote no record, although the `StaleVersion` names
  one. [NFR-93] says a record holds the records it names.

  A `StaleVersion` carries an aggregate's name, such as `SolveJob`, `Baseline` or
  `FleetRegister`, and a UUID. The audit trail names a record by one of 14 kinds, such as `JOB` or
  `PLAN`. The two vocabularies don't line up, and five aggregates, the settings among them, are
  keyed by no record the trail names.
- **Nothing pinned the isolation level that the advisory locks need.** Each lock is followed by a
  read: the lane's count, the date's plans, a day's orders. Only READ COMMITTED takes a fresh
  snapshot for each statement. Under REPEATABLE READ the count would be stale, and the lane would
  queue a sixth daily job ([BR-112]). Nothing pinned the lock order either.
- **Dependabot didn't do what two ADRs say.**
  - It bundled the generator plugin with the weekly group, though [ADR-160] decision 9 reads each
    release's generated code first.
  - [ADR-161] decision 2 listed `openapi-typescript-helpers`, which no manifest names, so
    Dependabot never proposes it.
- **An upload has no usable type.** openapi-typescript 7.13.0 writes a `format: binary` property as
  `string`, so #224's upload of a file would need a cast. No upload operation exists yet.

## Decision

Decided on 28 November 2026.

1. **The client guards the request it sends, not the options it was given.**
   - `createCoreClient` wraps the app's fetch, which openapi-fetch calls last, with the final
     `Request`. The wrapper checks a copy, whose URL is the one sent, made with
     `redirect: 'error'`, since the contract has no redirect, and keeping the call's referrer:
     - it refuses, before anything is sent, a request whose URL is not under the origin's
       `/api/v1/`, whose path holds a `;`, which Tomcat strips before it resolves `..`, or that is
       `no-cors`, which a browser sends without `X-App`;
     - it sets the client's own `X-App` and `X-App-Version`, whatever the call or a middleware
       set;
     - it sets `Accept: application/json, application/problem+json` when the call names no
       `Accept`. It appends `application/problem+json` to a call's own `Accept`, such as `text/csv`
       for a file, so a refusal still reads as a problem.
   - The middleware still refuses a call's own base URL, fetch or path serializer, since a call's
     own fetch would replace the wrapper.
   - The middleware and the path serializer refuse a path whose `{name}` has no value, or a value
     that would move the call: a dot segment, an empty value, `undefined`, `null`, an object or a
     list. The middleware reads each value as openapi-fetch does, inherited keys included.
   - The web app's lint refuses a `coreClient` call whose path isn't a string literal, so no path
     is built from input. That is the one move the URL check can't see, as from
     `/plans/../orders/1/cancel` to another operation under `/api/v1/`. The rule matches calls on
     `coreClient` by name, so an alias of it gets past, and review catches that.
   - `CoreClient` is openapi-fetch's client without `use`, `eject` and `request`, whose path the
     literal-path rule can't see. The type only keeps honest code from reaching for them: the
     wrapper is the guarantee.
   - The URL check relies on the platform's `Request` resolving the URL, as browsers and Node do.
     The phone app checks its own when it takes the package ([ADR-161]'s trigger).
   - **What this amends:**
     - [ADR-161] decision 3, which put the guard in the middleware;
     - [ADR-160] decision 4: the apps send that `Accept` on every call that names none, and keep
       the problem type in one that names its own.
2. **The lint covers every source file, and the content security policy is the control.**
   - **The rules:**
     - a catch-all block, which comes first, applies every import rule to every file under
       `src/`, the rule that keeps the app modules out of reach included;
     - the five senders above join the list;
     - a test fails on any source file the lint can't read, such as a `.mts` or a `.jsx`, in a
       dot-folder too.
   - **What it can't see:** `Reflect.get`, a computed name and `import()`. The content security
     policy's `connect-src` ([ADR-069]) is what limits where a request goes.
   - This extends [ADR-161] decision 5.
3. **A versioned save's headers follow the view's `ETag`.** `preconditionHeaders` and
   `useVersionedSave` are generic over the `ETag`'s type:
   - a `string` gives `{ 'If-Match': string }`, and `null` gives `{ 'If-None-Match': '*' }`;
   - a write whose operation requires `If-Match` names it `string`, so it passes the hook's
     headers to the operation without a cast, and a `null` `ETag` doesn't compile.

   This extends [ADR-153] decision 4.
4. **The schema draft is a command of its own.**
   - **What it starts:** the jar's `schema-draft` command, which `just core-schema-draft` passes
     through `spring-boot:run`, starts the data source, JPA and the entity scan alone, as
     `MigrateCommand` starts Flyway alone ([ADR-145]). No use case, adapter or stand-in is built,
     so a port whose adapter exists only under `dev` or `test` can't stop it.
   - **Where it runs:** it ships in the jar, as `migrate` does. In a checkout it writes the draft;
     in the image `/app` isn't writable, so it fails before it connects. It connects to nothing in
     either.
   - **What stays as it is:** [ADR-140] decision 10. The whole core still starts only under exactly
     `dev` or `test` until every port has its adapter.
   - **The session guard:** the `schema-draft` profile no longer turns `DatabaseSessionGuard` off.
     No scanned context runs under it, and a whole core that names it must still be refused an
     owner's or a superuser's credential.
   - **What this amends:** [ADR-146] decision 1. The jar takes a second first word,
     `schema-draft`, and refuses `--schema-draft` as it refuses `--migrate`.
   - This extends [ADR-126] decision 15.
5. **A race's refused record names its record, through a name table in `web`.**
   - **Where the table lives:** beside `CallRetry`, its only user, package-private. [ADR-140]
     makes `web` the one place that knows every module, so Audit's API stays generic.
   - **What it maps:** an aggregate's name, as `StaleVersion` carries it, to the record the trail
     names:
     - an aggregate keyed by its own ID names its own kind, such as `SolveJob` naming `JOB`;
     - one keyed by another record's ID names that record, as `Baseline` names its `PLAN`,
       `Delivery` and `StopMessages` their `STOP`, `RouteRun` its `ROUTE` and `Driver` its
       `ACCOUNT`;
     - the five keyed by no such record, the settings among them, are listed as naming nothing.
   - **What holds it:** the two lists are disjoint, and a test fails when an aggregate root is in
     neither, so a new one can't drop its record without anyone noticing.
   - **What the wrapper writes:** the mapped record, in the race's one refused record.
     - A failed lock wait names none, because it carries none.
     - A name the table doesn't list, which only a hand-written kind could give, is logged at
       ERROR, and the record names nothing. The race keeps its answer and its record.
   - This extends [ADR-140] decision 6.
6. **The core's connections pin READ COMMITTED, and an advisory lock comes first.**
   - **The pin:** `-c default_transaction_isolation=read\ committed` sits in the one options
     string, beside `lock_timeout`, which every pool of the core reads. A login's option outranks
     a role's, a database's and the server's setting, so none of them can change the level that
     "lock, then read" needs, before or after the pool starts.
   - **Why not Hikari's isolation setting:** Hikari reads the server's default once, from its
     first connection, and sets the level only where they differ.
   - **The test:** the integration tests' database runs with REPEATABLE READ as its default, so
     the test fails if the pin goes.
   - **The lock order:** a transaction takes its advisory lock before any row lock of the records
     it guards, so it never deadlocks over an advisory lock. One that takes two keys takes them in
     one fixed order, by key text. `docs/architecture/data-model.md` states the rule.
   - This extends [ADR-127] decision 9.
7. **Dependabot sends the generator alone, and names only what a manifest names.**
   - The Maven group excludes `openapi-generator-maven-plugin`, so each release comes as a pull
     request of its own, whose generated interfaces are read before it is taken. That makes
     [ADR-160] decision 9 hold.
   - The npm group excludes openapi-typescript and openapi-fetch.
     `openapi-typescript-helpers` moves only with openapi-fetch, and `just audit` watches it:
     OSV-Scanner reads all 383 packages of the workspace's two-document lockfile.
   - This amends the wording of [ADR-161] decision 2, and its trigger "a new release of any of the
     three".
8. **The first upload's pull request changes how the client is generated.** #224's operation is
   the first with a `format: binary` part. Its pull request generates the types through
   openapi-typescript's Node API, with a `transform` that maps `format: binary` to `Blob`, or
   records in an ADR why not. Nothing changes before an upload exists. This extends [ADR-161]
   decision 1.

## Consequences

- **Easy:**
  - A screen can download a file through the client, and nothing a call does can send it
    elsewhere or drop the app's headers.
  - #225's solve save compiles without a cast.
  - A migration author gets a draft again.
  - An investigator finds a race's refusal by its record.
  - A lane's count can't go stale on another server's, role's or database's settings.
- **Hard:**
  - The client copies each request once, and a path is always written as a literal.
  - Adding an aggregate means adding a line to `web`'s name table, or the test fails.
  - A versioned save that requires `If-Match` names three type arguments, because TypeScript
    can't infer the `ETag`'s type back through the conditional type.

## Alternatives considered

- **Lint and docs only for the client.** Rules for literal paths and per-call middleware alone
  would be cheaper, but a cast still gets past them, and the `Accept` problem would remain.
  Rejected; the literal-path rule is kept beside the wrapper.
- **Stand-ins under the schema-draft profile too.** That is one line, but it amends [ADR-140]
  decision 10, and every later stand-in must remember it. Rejected.
- **The name table in Audit's API.** Chosen first, then reversed. Audit would hold every module's
  aggregates and how each is keyed, though it depends on no other module, and any module could
  call it in place of the typed `AuditedRecord.of`.
- **Typed IDs in `StaleVersion`.** The most type-safe option, but all nine throw sites would
  change, `VersionedSave` among them, which knows only a UUID key. Rejected for the name table.
- **Failing a race whose aggregate is unlisted.** That turns its 412 into a 500 and drops its
  record, the very gap decision 5 closes. Rejected for the ERROR log.
- **Recording the gap only.** That leaves [NFR-93] unmet for every race. Rejected.
- **Hikari's `transaction-isolation` setting.** It holds only against the default the pool saw on
  its first connection. Rejected for the login option.
- **A root `.dockerignore` that ignores everything.** The core's Dockerfile already needs BuildKit
  (`COPY <<EOF`), and BuildKit reads `Dockerfile.dockerignore`, so a builder that would fall back
  to the root's file can't build the image anyway. Not adopted.
- **A strict UUID converter.** Spring trims a path ID and reads `1-1-1-1-1` as a UUID, so such a
  call answers 404 rather than the contract's 400. No call can reach another record through it.
  Not adopted.
- **`Answer.data` typed as present on every success.** That would hide an empty body on an
  operation that declares one, which [ADR-154] reads as `unexpected`. Not adopted.

## Revisit when

- **The client:**
  - openapi-fetch is replaced or vendored: the wrapper moves with the client;
  - a screen needs a header the wrapper sets, or a call outside `/api/v1/`, such as `/actuator`;
  - the phone app takes the package, and its `Request` must resolve the URL as a browser's does.
- **The lint:** the content security policy's `connect-src` gains an origin, since that is when
  the lint's blind spots start to matter.
- **The versioned save:** TypeScript infers the `ETag`'s type through the conditional type, so the
  third type argument can go.
- **The commands:** a third first-word command arrives. `main` then dispatches through a table of
  commands rather than one `if` each.
- **The name table:**
  - an aggregate is keyed anew, which the completeness test can't see;
  - something outside `web` needs the table;
  - the audit search ([FR-126]) shows that a race's record needs more than its one record.
- **The locks:**
  - the core gets a second data source, which must pin its isolation level too;
  - a transaction takes two advisory keys for the first time, and its test proves the order.
- **The rejections:**
  - an image builds from the repository's root without an ignore file of its own;
  - a path ID reaches a link from outside the apps;
  - most screens need `!` on a success's `data`.
- **The upload:** #224's pull request, which settles decision 8.

[ADR-069]: ADR-069-sign-in-and-transport-security.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-145]: ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[ADR-146]: ADR-146-the-jar-takes-only-options-but-for-its-command-and-the-roles-guards-cover-every-object-and-log.md
[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-159]: ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-160]: ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ADR-161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
[BR-112]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[FR-72]: ../requirements/requirements.md#publishing-and-the-phone-app
[FR-84]: ../requirements/requirements.md#customers-and-orders
[FR-126]: ../requirements/requirements.md#company-users-and-roles
[NFR-93]: ../requirements/requirements.md#nfr-93
