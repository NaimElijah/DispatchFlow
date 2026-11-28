# ADR-162: The client guards its final request, the schema draft starts without the use cases, and the pool pins READ COMMITTED

- **Status:** Accepted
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
  FR-72's route export and FR-84's template download will need.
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
  one. NFR-93 says a record holds the records it names.

  A `StaleVersion` carries an aggregate's name, such as `SolveJob`, `Baseline` or
  `FleetRegister`, and a UUID. The audit trail names a record by one of 14 kinds, such as `JOB` or
  `PLAN`. The two vocabularies don't line up, and five aggregates, the settings among them, are
  keyed by no record the trail names.
- **Nothing pinned the isolation level that the advisory locks need.** Each lock is followed by a
  read: the lane's count, the date's plans, a day's orders. Only READ COMMITTED takes a fresh
  snapshot for each statement. Under REPEATABLE READ the count would be stale, and the lane would
  queue a sixth daily job (BR-112). Nothing pinned the lock order either.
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
     `Request`. The wrapper checks a copy, whose URL is the one sent, and does three things:
     - it refuses, before anything is sent, a request whose URL is not under the origin's
       `/api/v1/`, and a `no-cors` request, which a browser sends without `X-App`;
     - it sets the client's own `X-App` and `X-App-Version`, whatever the call or a middleware set;
     - it sets `Accept: application/json, application/problem+json` only when the request names
       no `Accept`.
   - The middleware still refuses a call's own base URL, fetch or path serializer, because a
     call's own fetch would replace the wrapper.
   - The path serializer also refuses an `undefined` or `null` value.
   - `CoreClient` is openapi-fetch's client without `use` and `eject`. The type only keeps honest
     code from reaching for them: the wrapper is the guarantee.
   - **What this amends:**
     - [ADR-161] decision 3, which put the guard in the middleware;
     - [ADR-160] decision 4: the apps send that `Accept` on every call that names none.
   - **What stays open:** a path built by interpolation that stays under `/api/v1/` passes the
     wrapper. Only the generated types, which a cast defeats, stop it.
2. **The lint covers every source file, and the content security policy is the control.**
   - A catch-all block, which comes first, applies the import rules to every file under `src/`.
   - The five senders above join the list.
   - `Reflect.get`, a computed name and `import()` stay out of the lint's reach. The content
     security policy's `connect-src` ([ADR-069]) is what limits where a request goes. This
     extends [ADR-161] decision 5.
3. **A versioned save's headers follow the view's `ETag`.** `preconditionHeaders` and
   `useVersionedSave` are generic over the `ETag`'s type:
   - a `string` gives `{ 'If-Match': string }`, and `null` gives `{ 'If-None-Match': '*' }`;
   - a write whose operation requires `If-Match` names it `string`, so it passes the hook's
     headers to the operation without a cast, and a `null` `ETag` doesn't compile.

   This extends [ADR-153] decision 4.
4. **The schema draft is a command of its own.**
   - `java -jar app.jar schema-draft`, which `just core-schema-draft` runs, starts the data source,
     JPA and the entity scan alone, as `MigrateCommand` starts Flyway alone ([ADR-145]). No use
     case, adapter or stand-in is built, so a port whose adapter exists only under `dev` or
     `test` can't stop it.
   - [ADR-140] decision 10 stays as it is: the whole core still starts only under exactly `dev` or
     `test` until every port has its adapter.
   - The command ships in the jar, as `migrate` does. Run anywhere, it writes a file and connects
     to nothing.
   - This extends [ADR-126] decision 15.
5. **A race's refused record names its record, through a name table that Audit owns.**
   - Audit's API maps an aggregate's name, as `StaleVersion` carries it, to the record the trail
     names:
     - an aggregate keyed by its own ID names its own kind, such as `SolveJob` naming `JOB`;
     - one keyed by another record's ID names that record, as `Baseline` names its `PLAN`,
       `Delivery` and `StopMessages` their `STOP`, `RouteRun` its `ROUTE` and `Driver` its
       `ACCOUNT`;
     - the aggregates with no audited kind are listed as naming nothing.
   - A test fails when an aggregate that can lose a race is in neither list, so a new one can't
     drop its record without anyone noticing.
   - The call wrapper names the mapped record in the race's one refused record. A failed lock
     wait names none, because it carries none.
   - This extends [ADR-140] decision 6.
6. **The core's pool pins READ COMMITTED, and an advisory lock comes first.**
   - `spring.datasource.hikari.transaction-isolation` is `TRANSACTION_READ_COMMITTED`, so neither
     the server's default nor the role's can change the level that "lock, then read" needs.
   - A transaction takes its advisory lock before any row lock of the records the lock guards,
     so two transactions never wait on each other. `docs/architecture/data-model.md` states the
     rule.
   - This extends [ADR-127] decision 9.
7. **Dependabot sends the generator alone, and names only what a manifest names.**
   - The Maven group excludes `openapi-generator-maven-plugin`, so each release comes as a pull
     request of its own, whose generated interfaces are read before it is taken. That makes
     [ADR-160] decision 9 hold.
   - The npm group excludes openapi-typescript and openapi-fetch.
     `openapi-typescript-helpers` moves only with openapi-fetch, and `just audit` watches it.
   - This amends the wording of [ADR-161] decision 2, and its trigger "a new release of any of the
     three".
8. **The first upload's pull request changes how the client is generated.** #224's operation is
   the first with a `format: binary` part. Its pull request generates the types through
   openapi-typescript's Node API, with a `transform` that maps `format: binary` to `Blob`, or
   records in an ADR why not. Nothing changes before an upload exists. This extends [ADR-161]
   decision 1.

## Consequences

- **Easier:**
  - A screen can download a file through the client, and nothing a call does can send it
    elsewhere or drop the app's headers.
  - #225's solve save compiles without a cast.
  - A migration author gets a draft again.
  - An investigator finds a race's refusal by its record.
  - A lane's count can't go stale on another server's settings.
- **Harder:**
  - The client copies each request once.
  - Adding an aggregate means adding a line to Audit's name table, or the test fails.
  - A versioned save that requires `If-Match` names three type arguments, because TypeScript can't
    infer the `ETag`'s type back through the conditional type.

## Alternatives considered

- **Lint and docs only for the client.** Rules for literal paths and per-call middleware would be
  cheaper, but a cast still gets past them, and the `Accept` problem would remain. Rejected.
- **Stand-ins under the schema-draft profile too.** That is one line, but it amends [ADR-140]
  decision 10, and every later stand-in must remember it. Rejected.
- **Typed IDs in `StaleVersion`.** The most type-safe option, but all nine throw sites would
  change, `VersionedSave` among them, which knows only a UUID key. Rejected for the name table.
- **Recording the gap only.** That leaves NFR-93 unmet for every race. Rejected.
- **A root `.dockerignore` that ignores everything.** The core's Dockerfile already needs BuildKit
  (`COPY <<EOF`), and BuildKit reads `Dockerfile.dockerignore`, so a builder that would fall back
  to the root's file can't build the image anyway. Not adopted.
- **A strict UUID converter.** Spring trims a path ID and reads `1-1-1-1-1` as a UUID, so such a
  call answers 404 rather than the contract's 400. No call can reach another record through it.
  Not adopted.
- **`Answer.data` typed as present on every success.** That would hide an empty body on an
  operation that declares one, which [ADR-154] reads as `unexpected`. Not adopted.

## Revisit when

- openapi-fetch is replaced or vendored: the wrapper moves with the client.
- A screen needs a header the wrapper sets, or a call outside `/api/v1/`, such as `/actuator`.
- The audit search (FR-126) shows that a race's record needs more than its one record.
- The core gets a second data source, which must pin its isolation level too.
- #224's pull request, which settles decision 8.

[ADR-069]: ADR-069-sign-in-and-transport-security.md
[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-145]: ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-159]: ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-160]: ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ADR-161]: ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md
