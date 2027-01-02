# DispatchFlow - Architecture Decision Records

One file per decision, named `ADR-NNN-short-kebab-title.md`. Records are append-only. To change
course, add a new ADR and mark the old one `Superseded by ADR-NNN`. How to write one is in
[`../CLAUDE.md`](../CLAUDE.md#adrs).

| ADR | Decision | Status |
|---|---|---|
| **Architecture** | | |
| [ADR-001](ADR-001-domain-driven-design-with-hexagonal-architecture.md) | Domain-driven design, with every service built as ports and adapters | Accepted; amended by ADR-040 and ADR-126 |
| [ADR-002](ADR-002-core-backend-and-separate-optimization-service.md) | A Java core backend and a separate Python optimization service | Accepted; amended by ADR-038 |
| [ADR-003](ADR-003-dispatcher-console-and-driver-app.md) | Two clients: a React web app and a React Native phone app | Superseded by ADR-035 |
| [ADR-004](ADR-004-pluggable-solver-port.md) | Every solver behind one solver port | Accepted; extended by ADR-029; amended by ADR-044 |
| [ADR-005](ADR-005-or-tools-first-research-solver-for-re-optimization.md) | OR-Tools first, with our own solver as a measured research track aimed at re-optimization | Accepted; extended by ADR-029 and ADR-184; amended by ADR-091 |
| [ADR-006](ADR-006-versioned-openapi-contracts.md) | Every API between components is a versioned OpenAPI contract, written first | Accepted; extended by ADR-026 and ADR-043; amended by ADR-037, ADR-123, ADR-159, ADR-197 and ADR-223 |
| [ADR-007](ADR-007-postgresql-with-flyway-migrations.md) | PostgreSQL is the system of record, and Flyway migrations own its schema | Superseded by ADR-041 |
| [ADR-024](ADR-024-one-delivery-company-no-multi-tenancy.md) | DispatchFlow serves one delivery company, with no multi-tenancy | Accepted |
| [ADR-026](ADR-026-server-sent-events-and-push-for-live-updates.md) | Live updates use server-sent events and push, and clients act through HTTP POST | Accepted; extended by ADR-035, ADR-083 and ADR-202 |
| [ADR-202](ADR-202-the-web-app-polls-a-solve-until-the-event-stream-is-built.md) | The web app polls a solve until the event stream is built | Accepted; amended by ADR-229 |
| [ADR-229](ADR-229-the-flagged-addresses-page-polls-the-geocoding-backlog.md) | The flagged-addresses page polls the geocoding backlog | Accepted |
| [ADR-029](ADR-029-solver-objective-and-re-optimization-rules.md) | How both solvers trade drops, moved stops, lateness and travel time | Accepted; extended by ADR-032, ADR-048, ADR-049, ADR-053, ADR-091 and ADR-121 |
| [ADR-030](ADR-030-admin-issued-credentials-and-token-revocation.md) | Admins issue drivers' credentials, and a revoked access token is refused at once | Superseded by ADR-036 |
| [ADR-031](ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md) | Messages to recipients go by SMS through an Israeli provider, from a two-way virtual number | Accepted |
| [ADR-108](ADR-108-messaging-appends-opt-ins-holds-its-fixed-wording-and-cuts-comments-to-500-characters.md) | Messaging appends opt-ins to the opt-out history, holds its fixed wording, and cuts comments to 500 characters | Accepted; extended by ADR-121; amended by ADR-117 |
| [ADR-117](ADR-117-each-outgoing-message-keeps-the-phone-it-goes-to.md) | Each outgoing message keeps the phone it goes to, and the opt-out word is read from a reply's first 500 code points | Accepted |
| [ADR-032](ADR-032-leave-at-door-windows-are-preferences.md) | A leave-at-door order's time window is a preference, priced into the objective | Accepted; extended by ADR-048; amended by ADR-100 and ADR-188 |
| [ADR-035](ADR-035-both-apps-serve-every-role.md) | Both apps serve Admins, Dispatchers and Drivers | Accepted; extended by ADR-076 and ADR-083; amended by ADR-037, ADR-039 and ADR-123 |
| [ADR-036](ADR-036-one-account-per-person-signed-in-by-email.md) | Each person has one account, signed in with their email, holding one or more roles | Accepted; extended by ADR-069 and ADR-239; amended by ADR-045 |
| [ADR-040](ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md) | The core is a Spring Modulith monolith with one module per bounded context, checked in CI | Accepted; extended by ADR-097, ADR-118, ADR-120, ADR-130, ADR-140 and ADR-166; amended by ADR-126, ADR-166 and ADR-238 |
| [ADR-118](ADR-118-a-domain-package-above-30-files-splits-by-aggregate.md) | A domain package above 30 files splits into one package per aggregate, over a root that holds the module's error | Accepted; extended by ADR-166; amended by ADR-120, ADR-125 and ADR-177 |
| [ADR-125](ADR-125-a-folder-above-20-files-splits-wherever-a-group-of-four-can-move.md) | A source folder above 20 files splits wherever a group of four files can move | Accepted; extended by ADR-126, ADR-129, ADR-130 and ADR-204; amended by ADR-166 and ADR-177 |
| [ADR-177](ADR-177-the-plan-package-stays-whole-past-30-files-because-the-language-binds-its-aggregates.md) | `planning.domain.plan` stays one package past 30 files, because the language binds its three aggregates | Accepted |
| [ADR-097](ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md) | The shared kernel also holds the building blocks every module's domain uses | Accepted; extended by ADR-106, ADR-111, ADR-128, ADR-181 and ADR-215; amended by ADR-126 |
| [ADR-106](ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md) | Free text is normalized and capped by one kernel rule, and personal values carry a marker | Accepted; extended by ADR-111; amended by ADR-215 and ADR-228 |
| [ADR-111](ADR-111-attempt-is-a-shared-kernel-value-and-names-and-addresses-drop-invisible-fillers.md) | Attempt is a shared-kernel value, and names and addresses drop invisible fillers | Accepted |
| [ADR-215](ADR-215-the-use-case-names-the-field-whose-text-or-phone-was-refused.md) | The use case names the field whose text or phone was refused | Accepted |
| [ADR-119](ADR-119-the-application-layer-is-declared-ahead-as-signatures-whose-bodies-throw.md) | The application layer is declared ahead of its milestones, as signatures whose bodies throw | Accepted; extended by ADR-130; amended by ADR-121, ADR-129, ADR-132, ADR-187 and ADR-203 |
| [ADR-120](ADR-120-the-application-layer-takes-an-actor-and-a-call-context-and-reads-through-query-ports.md) | The application layer takes an Actor and a CallContext, keeps its shared ports in shared.application, and reads through query ports | Accepted; extended by ADR-125, ADR-130, ADR-131, ADR-140, ADR-166 and ADR-242; amended by ADR-121 and ADR-190 |
| [ADR-121](ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md) | The application skeleton's review settles its seams, its conflicts, its retention and its scoring inputs | Accepted; extended by ADR-131, ADR-136, ADR-140, ADR-187 and ADR-214; amended by ADR-126, ADR-132, ADR-139 and ADR-190 |
| [ADR-174](ADR-174-the-types-once-named-standing-are-named-for-what-they-answer.md) | The types once named standing are named for what they answer | Accepted; amended by ADR-242 |
| [ADR-242](ADR-242-a-functions-name-says-what-it-does-with-one-verb-for-one-action.md) | A function's name says what it does, with one verb for one action | Accepted |
| [ADR-041](ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md) | Each module owns a PostgreSQL schema, read and written through jOOQ by a role that owns no table | Accepted; extended by ADR-166; amended by ADR-126, ADR-127 and ADR-145 |
| [ADR-126](ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md) | JPA replaces jOOQ in the core, and the domain classes carry their own mapping | Accepted; extended by ADR-130, ADR-162 and ADR-166; extended and amended by ADR-178; amended by ADR-127, ADR-128, ADR-181 and ADR-190 |
| [ADR-127](ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md) | How the 20 aggregates are mapped, and where their stored state is tested | Accepted; extended by ADR-128, ADR-145, ADR-162, ADR-180 and ADR-204; extended and amended by ADR-178; amended by ADR-172, ADR-228 and ADR-231 |
| [ADR-128](ADR-128-the-persistence-rules-the-mapping-settled-after-adr-127.md) | The persistence rules the JPA mapping settled after ADR-127 | Accepted; extended by ADR-181 |
| [ADR-180](ADR-180-a-test-holds-each-enum-check-to-its-enum-and-the-shared-lists-stay-copies.md) | A test holds each enum's CHECK to its enum, and the shared lists stay copies | Accepted; extended by ADR-181 and ADR-183 |
| [ADR-181](ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md) | Each personal column is marked, and the data inventory lists it | Accepted; extended by ADR-183 |
| [ADR-204](ADR-204-an-adapter-table-is-mapped-by-an-entity-with-a-natural-key-and-no-version.md) | An adapter table is mapped by an entity with a natural key and no version | Accepted |
| [ADR-190](ADR-190-the-migration-creates-the-one-company-profile-and-company-not-set-up-is-dropped.md) | The migration creates the one company profile, and `CompanyNotSetUp` is dropped | Accepted |
| [ADR-178](ADR-178-a-read-adapter-rebuilds-a-stored-value-through-the-code-that-rebuilds-it-on-load.md) | A read adapter rebuilds a stored value through the code that rebuilds it on load | Accepted; amended by ADR-179 |
| [ADR-129](ADR-129-transactions-start-only-in-the-service-layer.md) | Transactions start only in the service layer | Accepted; extended by ADR-178 and ADR-179; extended and amended by ADR-149; amended by ADR-204 |
| [ADR-179](ADR-179-a-read-only-transaction-may-ask-for-repeatable-read-where-its-reads-must-agree.md) | A read-only transaction may ask for REPEATABLE READ where its reads must agree | Accepted |
| [ADR-136](ADR-136-the-core-waits-two-seconds-for-a-lock-and-a-lock-it-cannot-get-is-retried.md) | The core waits at most 2 seconds for a lock, and a call that can't get one is retried | Accepted; extended by ADR-145; amended by ADR-140 |
| [ADR-145](ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md) | The migrate command runs Flyway as the owner, and the core connects as app with only what its adapters run | Accepted; extended by ADR-151; amended by ADR-146 |
| [ADR-146](ADR-146-the-jar-takes-only-options-but-for-its-command-and-the-roles-guards-cover-every-object-and-log.md) | The jar takes only options but for its command, and the roles' guards cover every object and log | Accepted; extended by ADR-151; amended by ADR-162 |
| [ADR-130](ADR-130-every-folder-is-declared-ahead-empty-and-documented.md) | Every folder the design draws is declared ahead, empty and documented | Accepted; extended by ADR-140 and ADR-166; amended by ADR-131, ADR-132, ADR-133 and ADR-173 |
| [ADR-131](ADR-131-the-declared-structures-review-tightens-its-rules-and-fills-its-gaps.md) | The declared structure's review tightens its rules and fills its gaps | Accepted; extended by ADR-140 and ADR-164; amended by ADR-173 and ADR-199 |
| [ADR-132](ADR-132-unbuilt-bodies-say-to-be-implemented.md) | Unbuilt bodies say "To Be Implemented." and name no milestone | Accepted |
| [ADR-133](ADR-133-a-startup-step-is-a-job-and-access-declares-one.md) | A step that runs once at startup is a `job` adapter, and Access declares one | Accepted; extended by ADR-147 and ADR-187 |
| [ADR-140](ADR-140-the-app-wide-web-package-sits-above-the-modules.md) | The app-wide `web` package sits above the modules, and what they need from it sits beside the kernel | Accepted; extended by ADR-147, ADR-148, ADR-155, ADR-157, ADR-160, ADR-162, ADR-165, ADR-166, ADR-170, ADR-187 and ADR-212; amended by ADR-142, ADR-147, ADR-148, ADR-150, ADR-164, ADR-166, ADR-187 and ADR-203 |
| [ADR-142](ADR-142-the-call-wrappers-retry-its-400s-and-its-error-endpoint-as-162-built-them.md) | The call wrapper's retry, its 400s and its error endpoint, as #162 built them | Accepted; amended by ADR-149 and ADR-170 |
| [ADR-147](ADR-147-the-stand-in-condition-sits-in-the-root-package-and-a-refused-access-token-answers-one-code.md) | The stand-in condition sits in the root package, a deployed environment is told by a marker and three keys, and a refused access token answers one code | Accepted; amended by ADR-148 and ADR-149 |
| [ADR-148](ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md) | The stand-in serves only its own origin, every unsigned call under `/api/v1` answers 401, and the guard outlives the session | Accepted; extended by ADR-160 |
| [ADR-149](ADR-149-the-use-case-records-its-refusal-after-the-rollback-and-the-audit-purge-counts-its-year-back-from-now.md) | The use case records its refusal after the rollback, and the audit purge counts its year back from now | Accepted; extended and amended by ADR-150 |
| [ADR-150](ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md) | One Audit helper records the refusals a use case sees, and the contract's handler records a changing call it refuses | Accepted; amended by ADR-190 and ADR-223 |
| [ADR-164](ADR-164-both-services-log-one-json-shape-with-the-trace-id-and-local-runs-read-as-text.md) | Both services log one JSON shape carrying the trace ID, the core masks named personal fields, and local runs read as text | Accepted; extended by ADR-187; amended by ADR-165 and ADR-170 |
| [ADR-165](ADR-165-every-log-line-is-written-whole-one-level-reaches-every-logger-and-the-scrubber-covers-the-cores-names.md) | Every log line is written whole, one level and the warnings reach every logger, and the scrubber covers the core's names | Accepted; extended by ADR-181 |
| [ADR-166](ADR-166-spring-modulith-verifies-the-modules-through-named-interfaces-and-a-kernel-job-retries-the-event-registry.md) | Spring Modulith verifies the modules through named interfaces, and a kernel job retries the event registry | Accepted; amended by ADR-168 |
| [ADR-168](ADR-168-every-layer-of-a-module-keeps-to-the-spi-its-arrows-name-and-the-registry-job-is-tested-as-scheduled.md) | Every layer of a module keeps to the `spi` its arrows name, and the registry's job is tested as scheduled | Accepted |
| [ADR-170](ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md) | Spring MVC's exceptions are logged by their types and stack traces, never by their messages | Accepted; amended by ADR-171 and ADR-187 |
| [ADR-171](ADR-171-tomcats-and-springs-lines-that-quote-a-request-are-held-off-by-tested-levels.md) | Tomcat's and Spring's lines that quote a request are held off by levels of their own, each one tested | Accepted |
| [ADR-043](ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md) | Code is generated from both contracts on both sides, and errors are RFC 9457 Problem Details | Accepted; extended by ADR-068, ADR-073, ADR-087, ADR-094, ADR-140, ADR-161 and ADR-195; amended by ADR-123, ADR-153, ADR-160 and ADR-221 |
| [ADR-094](ADR-094-each-pull-requests-contract-check-compares-against-its-base-branch.md) | Each pull request's contract check compares against its base branch | Accepted; amended by ADR-197 and ADR-223 |
| [ADR-155](ADR-155-the-client-api-keeps-instants-and-local-times-apart-and-sends-a-list-that-may-grow-as-a-string.md) | The client API keeps instants and local times apart, and sends a list that may grow as a string | Accepted; extended by ADR-161 |
| [ADR-157](ADR-157-an-if-match-is-exactly-one-strong-tag-the-core-sent-and-the-proxy-leaves-the-apis-tags-alone.md) | An `If-Match` is exactly one strong tag the core sent, and the proxy leaves the API's tags alone | Accepted |
| [ADR-159](ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md) | A contract change goes with its provider and the consumers that call what it changes | Accepted; amended by ADR-197, ADR-221 and ADR-223 |
| [ADR-197](ADR-197-an-operation-may-reach-dev-with-its-consumer-before-its-provider-when-both-sides-reviewed-it-and-the-consumer-fails-safe.md) | An operation may reach `dev` with its consumer before its provider, when both sides reviewed it and the consumer fails safe | Accepted |
| [ADR-160](ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md) | The core's generated interfaces take a `Dto` suffix, leave absent fields out, and are served under a literal `/api/v1` prefix | Accepted; amended by ADR-162 and ADR-166 |
| [ADR-161](ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md) | The apps' client is generated before every check and never committed, from openapi-typescript and openapi-fetch pinned after their freeze | Accepted; extended by ADR-162; amended by ADR-162 and ADR-243 |
| [ADR-217](ADR-217-the-client-types-each-answer-from-the-contract-so-a-list-stays-a-list.md) | The apps' client types each answer from the contract itself, so a list stays a list | Accepted |
| [ADR-218](ADR-218-an-order-imports-audit-record-names-its-import-alone.md) | An order import's audit record names its import alone | Accepted |
| [ADR-220](ADR-220-a-roster-changes-audit-record-names-the-roster.md) | A roster change's audit record names the roster | Accepted |
| [ADR-195](ADR-195-the-optimizers-models-are-generated-before-every-check-and-in-its-image-never-committed.md) | The optimizer's models are generated before every check and in its image, never committed | Accepted; extends ADR-043 |
| [ADR-196](ADR-196-the-optimizer-answers-through-its-response-models-without-orjson.md) | The optimizer answers through its response models, without orjson | Accepted |
| [ADR-162](ADR-162-the-client-guards-its-final-request-the-schema-draft-starts-without-the-use-cases-and-the-pool-pins-read-committed.md) | The client guards its final request, the schema draft starts without the use cases, a race's record names its record, and the pool pins READ COMMITTED | Accepted; extended by ADR-178, ADR-179 and ADR-187; amended by ADR-217 and ADR-220 |
| [ADR-044](ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md) | The solver port takes a start, a budget and a seed, and `Problem` alone judges a solution | Accepted; extended by ADR-050 and ADR-099; extended and amended by ADR-184; amended by ADR-105, ADR-120 and ADR-121 |
| [ADR-184](ADR-184-the-or-tools-solver-takes-a-time-limit-or-a-solution-limit-and-refuses-an-iteration-limit.md) | The OR-Tools solver takes a time limit or a solution limit, and refuses an iteration limit | Accepted; amended by ADR-194 |
| [ADR-194](ADR-194-with-drops-the-or-tools-search-also-stops-after-10000-failures-without-a-new-solution.md) | With drops, the OR-Tools search also stops after 10,000 failures without a new solution | Accepted; amends ADR-184 |
| [ADR-045](ADR-045-generation-counters-revoke-tokens.md) | Generation counters on the user and the session revoke tokens | Accepted; extended by ADR-131; amended by ADR-104 |
| [ADR-048](ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md) | Travel times come from time-of-day buckets and a buffer, with no live traffic | Accepted; amended by ADR-098 and ADR-188 |
| [ADR-098](ADR-098-the-validator-works-in-double-precision-with-a-tolerance.md) | The validator works in double precision, compares limits within 1e-6, and rounds only product travel times | Accepted |
| [ADR-099](ADR-099-a-route-may-carry-the-starts-its-solver-claims.md) | A route may carry the service starts its solver claims, and the validator checks them | Accepted |
| [ADR-188](ADR-188-the-alphas-or-tools-solver-treats-every-time-window-as-hard.md) | The Alpha's OR-Tools solver treats every time window as hard | Accepted |
| [ADR-049](ADR-049-drop-penalty-unit-k-scaled-by-priority.md) | An order's drop penalty is K times 6 minus its priority, with K = 5L + 2T + F + 1 | Accepted; amended by ADR-100 and ADR-105 |
| [ADR-100](ADR-100-k-covers-door-windows-outside-a-shift-and-no-vehicle-is-a-drop-reason.md) | K's L covers door windows outside a shift, and *no vehicle available* is a drop reason | Accepted; amended by ADR-105 |
| [ADR-050](ADR-050-re-optimization-conventions-live-only-in-the-python-problem-factory.md) | Re-optimization conventions live only in the Python problem factory | Accepted; extended by ADR-105 |
| [ADR-105](ADR-105-a-re-optimizations-problem-carries-its-conventions-and-only-a-vehicle-that-is-out-has-no-driver.md) | A re-optimization's problem carries its conventions, and only a vehicle that is out has no driver | Accepted; amended by ADR-112 and ADR-113 |
| [ADR-113](ADR-113-route-stability-is-its-own-cost-the-rules-read-a-problem-through-a-protocol-and-untimed-outputs-are-documented.md) | Route stability is a cost of its own, the rules read a problem through a protocol, and untimed and past-the-day outputs are documented | Accepted |
| [ADR-051](ADR-051-one-solver-worker-per-lane-killed-30-seconds-past-its-limit.md) | Each lane has one solver worker process, killed 30 seconds past its limit | Accepted; extended by ADR-131 and ADR-187; amended by ADR-199 |
| [ADR-199](ADR-199-a-lanes-backstop-covers-every-budget-a-busy-lane-answers-503-and-readiness-waits-for-the-worker.md) | A lane's backstop covers every budget, a lane that can't take a job answers 503, and readiness waits for the worker | Accepted; amends ADR-051 and ADR-131 |
| [ADR-187](ADR-187-one-virtual-thread-per-lane-polls-the-solve-queue-and-a-defect-fails-its-job.md) | One virtual thread per lane polls the solve queue, and a defect fails its job at once | Accepted; extended by ADR-213; amended by ADR-198 and ADR-214 |
| [ADR-234](ADR-234-a-solve-searches-for-60-seconds-and-the-screen-asks-for-no-limit.md) | A solve searches for 60 seconds by default, and the planning screen asks for no limit | Accepted |
| [ADR-213](ADR-213-a-geocoding-run-claims-at-most-20-requests-and-the-scheduler-has-two-threads.md) | A geocoding run claims at most 20 requests, and the scheduler has two threads | Accepted |
| [ADR-193](ADR-193-the-optimizer-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-so-no-route-overflows-its-solver.md) | The optimizer refuses a travel factor above 5 and a buffer above 100%, so no route overflows its solver | Accepted |
| [ADR-198](ADR-198-the-core-refuses-a-travel-factor-above-5-and-a-buffer-above-100-percent-and-a-failed-search-keeps-its-stats-without-a-replay-count.md) | The core refuses a travel factor above 5 and a buffer above 100%, and a failed search keeps its stats without a replay count | Accepted; amended by ADR-201 |
| [ADR-052](ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md) | Each plan stores the travel-time matrix and the values it was solved with | Accepted; amended by ADR-121 and ADR-231 |
| [ADR-231](ADR-231-a-plans-matrix-is-deflated-and-found-by-a-sha-256-of-its-locations.md) | A plan's matrix is compressed with the JDK's Deflater and found by a SHA-256 of its locations | Accepted |
| [ADR-053](ADR-053-plan-lifecycle-publishing-stability-drop-reasons-and-abandoned-plans.md) | A plan follows one lifecycle that ends in completed, cancelled or abandoned, and every drop has a reason | Accepted; amended by ADR-100 and ADR-101 |
| [ADR-101](ADR-101-completed-plans-take-late-outcomes-as-revisions-and-routes-keep-an-index.md) | A completed plan takes late outcomes as revisions, a hand-over takes an optional check, and each route keeps an index from 1 to 30 | Accepted; amended by ADR-112, ADR-126, ADR-198 and ADR-234 |
| [ADR-112](ADR-112-a-re-optimization-keeps-every-order-and-route-a-solve-that-breaks-a-lock-fails-and-publishing-clears-locks.md) | A re-optimization keeps every order and route, a solve that breaks a lock fails, and publishing clears locks | Accepted |
| [ADR-054](ADR-054-publishing-re-checks-every-route-against-the-current-fleet.md) | Publishing re-checks every route against the current fleet and orders | Accepted |
| [ADR-055](ADR-055-accepting-a-re-optimization-checks-the-vehicles-it-keeps-driving.md) | Accepting a re-optimization checks the vehicles it keeps driving | Accepted |
| [ADR-056](ADR-056-accepting-a-re-optimization-checks-changes-recorded-since-its-basis.md) | Accepting a re-optimization re-checks every change recorded since its preview | Accepted |
| [ADR-057](ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md) | Concurrent changes to a plan use optimistic locking, and one re-optimization runs at a time | Accepted; extended by ADR-153 and ADR-157; amended by ADR-121 and ADR-140 |
| [ADR-058](ADR-058-routes-changed-while-the-optimizer-is-down-are-checked-when-it-returns.md) | A route changed while the optimizer is down is marked not yet checked, and checked when it returns | Accepted |
| [ADR-059](ADR-059-plan-revisions-are-stored-as-rows.md) | Each published plan revision is stored as rows, one per stop | Accepted; extended by ADR-121 |
| [ADR-060](ADR-060-hard-limits-on-fleet-and-plan-size.md) | The system refuses a sixteenth vehicle and a date's 201st order | Accepted |
| [ADR-061](ADR-061-capacity-is-weight-and-volume.md) | A vehicle's capacity is a weight in kilograms and a volume in litres, both required and positive | Accepted |
| [ADR-062](ADR-062-fleet-checks-the-driver-role-when-it-reads.md) | Fleet asks Access for the Driver role each time it reads a driver, and keeps no copy | Accepted |
| [ADR-103](ADR-103-fleet-normalizes-plates-keeps-one-pair-of-depot-hours-holds-no-vehicle-in-weekly-shifts-and-retires-and-anonymizes-drivers-through-events.md) | Fleet normalizes plates, keeps one pair of depot hours, holds no vehicle in weekly shifts, and retires and anonymizes drivers through events | Accepted |
| [ADR-063](ADR-063-a-transaction-changes-one-aggregate-and-every-rule-has-one-owner.md) | A transaction changes one existing aggregate, and every business rule has exactly one owner | Accepted; extended by ADR-129 |
| [ADR-064](ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md) | Events exist only where they earn their place, and Spring Modulith's registry delivers them | Accepted; extended by ADR-129 and ADR-166; amended by ADR-101, ADR-103, ADR-104, ADR-107 and ADR-115 |
| [ADR-065](ADR-065-facts-outrank-intent.md) | Facts outrank intent: an accepted report stands, the plan is corrected, and a person is told | Accepted; amended by ADR-121 |
| [ADR-066](ADR-066-every-asynchronous-step-has-a-watcher.md) | Every asynchronous step that crosses a commit has a watcher | Accepted |
| [ADR-067](ADR-067-live-arrivals-propagate-delay-along-stored-legs-when-asked.md) | Live arrival times propagate delay along the stored legs, and are computed when asked | Accepted |
| [ADR-073](ADR-073-runtime-contract-validation.md) | A request that breaks its contract is refused by validation generated from the contract | Accepted; extended by ADR-140 and ADR-212 |
| [ADR-212](ADR-212-a-requests-value-is-read-only-in-the-form-the-contract-gives-it.md) | A request's value is read only in the form the contract gives it | Accepted; amended by ADR-223 |
| [ADR-235](ADR-235-a-client-api-list-is-paged-by-offset-and-says-whether-more-follow.md) | A client API list is paged by offset, and says whether more follow | Accepted; amended by ADR-237 |
| [ADR-237](ADR-237-the-list-of-every-order-is-one-read-by-post-paged-by-offset-with-no-new-index.md) | The list of every order is one read by `POST`, paged by offset, with no new index | Accepted |
| [ADR-082](ADR-082-supported-phone-app-versions.md) | The server supports the current and the previous phone app version, and an older one still drains its queue | Accepted; extended by ADR-140; amended by ADR-094 |
| [ADR-083](ADR-083-admins-and-dispatchers-get-alerts-by-stream-and-push-in-the-phone-app.md) | Admins and Dispatchers get alerts in the phone app by event stream while it is open and by push in the background | Accepted |
| [ADR-084](ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md) | Both apps draw maps with MapLibre, from self-hosted Protomaps tiles | Accepted; amended by ADR-158 and ADR-189 |
| [ADR-158](ADR-158-the-alphas-tiles-come-from-a-pinned-protomaps-build-checked-by-hash.md) | The Alpha's tiles come from a pinned Protomaps build, checked by hash, until the monthly refresh keeps its own cut | Accepted |
| [ADR-185](ADR-185-the-alphas-road-network-comes-from-a-pinned-geofabrik-extract-clipped-by-our-own-osmium-image.md) | The Alpha's road network comes from a pinned Geofabrik extract, checked by hash and clipped by our own osmium image | Accepted |
| [ADR-189](ADR-189-maplibre-draws-hebrew-itself-and-the-web-map-loads-no-right-to-left-plugin.md) | MapLibre draws Hebrew itself, and the web map loads no right-to-left plugin | Accepted |
| [ADR-085](ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md) | GovMap geocodes addresses, and self-hosted Nominatim replaces it only if GovMap's terms fail | Accepted; amended by ADR-121, ADR-139 and ADR-173 |
| [ADR-086](ADR-086-csv-imports-upload-then-confirm-within-an-hour.md) | An order import is two calls, upload then confirm within an hour, and writes every row or none | Accepted; extended by ADR-102; amended by ADR-139 and ADR-172 |
| [ADR-139](ADR-139-govmap-geocoding-comes-into-the-alpha.md) | GovMap geocoding comes into the Alpha, behind the `Geocoder` port, and the demo reaches the real GovMap | Accepted; amended by ADR-173 |
| [ADR-173](ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md) | Esri ArcGIS geocodes in stored mode, with self-hosted Nominatim as the fallback | Accepted; extended by ADR-204; amended by ADR-200 and ADR-205 |
| [ADR-200](ADR-200-esris-agreement-is-accepted-with-its-conditions-and-a-lookup-asks-esri-for-two-candidates.md) | Esri's agreement is accepted with its conditions, and a lookup asks Esri for two candidates | Accepted; amended by ADR-219 |
| [ADR-205](ADR-205-a-door-codes-cut-reaches-its-digits-and-a-marker-stuck-to-its-number-is-cut.md) | A door code's cut reaches its digits, and a marker stuck to its number is cut | Accepted; amended by ADR-244 |
| [ADR-244](ADR-244-a-door-marker-never-takes-another-marker-as-its-detail.md) | A door marker never takes another marker as its detail | Accepted |
| [ADR-219](ADR-219-the-demo-days-esri-stubs-are-generated-at-openstreetmaps-points.md) | The demo day's Esri stubs are generated at OpenStreetMap's points | Accepted; extended by ADR-221 |
| [ADR-102](ADR-102-order-references-are-checked-on-every-move-to-a-date.md) | Order references are checked on every move to a date, and the abbreviation table starts with three | Accepted; extended by ADR-137; amended by ADR-115 and ADR-172 |
| [ADR-137](ADR-137-the-address-abbreviation-table-gains-six-entries.md) | The address abbreviation table gains six entries, and ambiguous ones stay out | Accepted |
| [ADR-115](ADR-115-import-rows-keep-their-own-recipient-put-backs-raise-an-event-and-orders-clamp-a-stepped-back-clock.md) | An import row keeps its own recipient, a put-back onto another date raises `OrderPutBack`, and Orders' commands clamp a clock that stepped back | Accepted |
| [ADR-172](ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md) | An order import writes its valid rows and keeps its rejected rows' numbers and reasons | Accepted; extended by ADR-228 |
| [ADR-228](ADR-228-an-unreadable-import-row-keeps-its-cells-text-to-show-and-for-nothing-else.md) | An unreadable import row keeps its cells' text to show, and for nothing else | Accepted |
| [ADR-230](ADR-230-an-imports-confirmation-is-kept-until-its-end-was-seen.md) | An import's confirmation is kept until its end was seen | Accepted |
| [ADR-087](ADR-087-driver-reports-sync-through-an-idempotent-outbox.md) | Driver reports wait in an outbox on the phone and reach the server with a user-scoped idempotency key | Accepted; extended by ADR-121 and ADR-140 |
| [ADR-107](ADR-107-live-operations-alerts-once-per-key-corrects-a-put-back-by-event-and-treats-a-reschedule-as-a-cancellation.md) | Live Operations alerts once per key, corrects a put-back by event, and treats a reschedule as a cancellation | Accepted; extended by ADR-121; amended by ADR-114 |
| [ADR-114](ADR-114-live-operations-reaches-planning-from-its-own-listener-and-names-every-fact-it-judges.md) | Live Operations reaches Planning from its own listener, and names every fact it judges | Accepted; extended by ADR-121; amended by ADR-218 |
| [ADR-109](ADR-109-reporting-computes-exact-on-time-shares-from-current-facts-and-keeps-no-personal-data.md) | Reporting computes exact on-time shares from current facts and keeps no personal data | Accepted; extended by ADR-112 |
| [ADR-088](ADR-088-israel-local-time-for-every-date-and-schedule.md) | Every date, time window, shift and schedule is Israel local time, held as elapsed seconds in a solve | Accepted; extended by ADR-155; amended by ADR-098 and ADR-201 |
| [ADR-201](ADR-201-a-depots-hours-and-a-travel-time-peak-read-as-the-first-moment-after-a-skipped-hour-and-the-optimizer-client-keeps-the-value-free-stand-in.md) | A depot's hours and a travel-time peak read as the first moment after a skipped hour, and the optimizer client keeps the value-free stand-in | Accepted |
| [ADR-089](ADR-089-interface-languages.md) | Both apps are available in Hebrew, right to left, and in English only | Accepted; extended by ADR-143; amended by ADR-189 |
| [ADR-143](ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md) | The web app's shell declares routes per area, opens in English, and renders no `<style>` element | Accepted; extended by ADR-153; amended by ADR-144 and ADR-216 |
| [ADR-144](ADR-144-the-web-apps-features-stay-apart-and-its-lower-folders-never-import-upward.md) | The web app's features stay apart, its lower folders never import upward, and sign-in stands beside the shell | Accepted; extended by ADR-153 and ADR-161 |
| [ADR-153](ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md) | The web app builds every form, refusal and row list from one set of shared pieces, and its schemas name codes, never messages | Accepted; extended by ADR-162; amended by ADR-154, ADR-161, ADR-215, ADR-216, ADR-222 and ADR-233 |
| [ADR-154](ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md) | The audit of the web app's shared pieces amends how a call fails, how a saved notice closes and how a time range reads | Accepted; amended by ADR-161, ADR-222 and ADR-227 |
| [ADR-222](ADR-222-a-form-that-creates-a-record-never-offers-to-send-it-again-after-a-failure-that-may-have-stored-it.md) | A form that creates a record never offers to send it again after a failure that may have stored it | Accepted |
| [ADR-227](ADR-227-a-form-saves-at-the-version-its-values-were-read-with.md) | A form saves at the version its values were read with, not the newest one the app knows | Accepted |
| [ADR-233](ADR-233-a-tables-row-may-be-a-form-and-its-refusal-shows-under-it.md) | A table's row may be a form, and its refusal shows in a row under it | Accepted |
| [ADR-216](ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md) | The web app takes the exam mockups' design, through one theme, a top bar and shared pieces | Accepted |
| [ADR-090](ADR-090-scope-cuts-for-the-first-release.md) | The first release cuts ten capabilities, and each has its own trigger to reopen | Accepted |
| [ADR-091](ADR-091-study-design-for-the-solver-comparison.md) | The solver comparison follows eleven fixed design choices, and a mutation run checks the validator first | Accepted |
| [ADR-092](ADR-092-the-alns-package-runs-our-solvers-outer-loop.md) | The `alns` package runs our solver's outer loop, and the rest of the solver stays ours | Accepted |
| **Repository, build and delivery** | | |
| [ADR-008](ADR-008-monorepo-layout-under-src.md) | One repository, with the code under `src/backend`, `src/frontend` and `src/research` | Superseded by ADR-037 |
| [ADR-009](ADR-009-just-as-the-single-entry-point.md) | The root `justfile` is the single entry point, and CI runs the same recipes | Accepted; amended by ADR-037, ADR-038, ADR-123 and ADR-182 |
| [ADR-010](ADR-010-toolchain-pins-in-version-files.md) | Toolchain versions are pinned in per-language version files | Superseded by ADR-038 |
| [ADR-011](ADR-011-python-tooling-uv-ruff-mypy-pytest.md) | Python projects use uv, ruff, mypy in strict mode and pytest | Accepted |
| [ADR-012](ADR-012-javascript-tooling-npm-eslint-prettier.md) | Both frontend apps use npm, ESLint and Prettier, with TypeScript held at 6.0 | Superseded by ADR-039 |
| [ADR-013](ADR-013-java-tooling-maven-wrapper-and-spotless.md) | The core backend builds with the Maven wrapper and formats with Spotless and palantir-java-format | Accepted; amended by ADR-038 |
| [ADR-014](ADR-014-real-dependencies-in-containers-for-tests-and-local-runs.md) | Integration tests and local runs use a real PostgreSQL in a container | Superseded by ADR-042 |
| [ADR-015](ADR-015-ci-one-workflow-one-job-per-component.md) | CI is one workflow with one job per component, and Dependabot keeps dependencies current | Accepted; extended by ADR-021; amended by ADR-046, ADR-135, ADR-151, ADR-182, ADR-206 and ADR-232 |
| [ADR-016](ADR-016-dependency-audit-with-osv-scanner.md) | One OSV-Scanner pass audits every lockfile, and an accepted vulnerability expires | Accepted; extended by ADR-023 and ADR-072; amended by ADR-095 and ADR-134 |
| [ADR-023](ADR-023-accept-minimatch-and-glob-advisories.md) | Accept the minimatch and glob advisories in the frontends' tooling until 2027-01-31 | Accepted; extended by ADR-095; amended by ADR-163 |
| [ADR-095](ADR-095-accept-the-zod-and-deepmerge-advisories-until-2027-01-31.md) | Accept the zod and deepmerge advisories in the phone app's tooling until 2027-01-31 | Accepted; amended by ADR-163 and ADR-211 |
| [ADR-163](ADR-163-accept-the-glob-and-minimatch-advisories-and-drop-the-withdrawn-deepmerge-entry.md) | Accept a second glob and a second minimatch advisory in the phone app's tooling until 2027-01-31, and drop the withdrawn deepmerge entry | Accepted; extended by ADR-176, ADR-208 and ADR-241 |
| [ADR-176](ADR-176-accept-a-third-glob-advisory-in-the-phone-apps-tooling-and-take-minimatch-11-0-10.md) | Accept a third glob advisory in the phone app's tooling until 2027-01-31, and take minimatch 11.0.10 | Accepted; extended by ADR-208; amended by ADR-210 |
| [ADR-208](ADR-208-take-spring-boot-4-1-4-and-accept-the-parse5-and-plist-advisories-until-2027-01-31.md) | Take Spring Boot 4.1.4 and accept the parse5 and plist advisories until 2027-01-31 | Accepted; amended by ADR-241 |
| [ADR-209](ADR-209-research-drops-the-matplotlib-that-pyvrp-declares-until-the-study-draws-figures.md) | Research drops the matplotlib that PyVRP declares until the study draws its figures | Accepted |
| [ADR-210](ADR-210-drop-the-third-glob-exception-now-that-its-advisory-no-longer-covers-our-copies.md) | Drop the third glob exception, now that its advisory no longer covers our copies | Accepted |
| [ADR-211](ADR-211-the-phone-apps-lint-tooling-takes-zod-4-6-7-and-the-zod-exception-goes.md) | The phone app's lint tooling takes zod 4.6.7, and the zod exception goes | Accepted |
| [ADR-241](ADR-241-accept-two-more-glob-advisories-and-drop-the-plist-exception.md) | Accept two more glob advisories in the phone app's tooling until 2027-01-31, and drop the plist exception | Accepted |
| [ADR-134](ADR-134-the-audit-resolves-the-cores-pom-from-a-mirror-of-maven-central.md) | The audit resolves the core's pom from Google's mirror of Maven Central | Accepted; extended by ADR-151 |
| [ADR-135](ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md) | The seven CI jobs are required checks on `dev` and `main`, and a pull request needs one approval | Accepted; amended by ADR-138, ADR-151, ADR-182, ADR-206 and ADR-232 |
| [ADR-138](ADR-138-the-admin-bypass-returns-to-always-because-a-pull-request-bypass-refuses-the-promotion.md) | The Admin bypass returns to `always`, because a pull-request bypass refuses the merge from `dev` to `main` | Accepted; extended by ADR-191 |
| [ADR-191](ADR-191-dev-reaches-main-by-a-merge-commit-and-the-root-claude-md-holds-12500-characters.md) | `dev` reaches `main` by a merge commit, so every author's commits count, and the root CLAUDE.md holds up to 12,500 characters | Accepted |
| [ADR-192](ADR-192-the-customer-search-scans-the-table-and-pg-trgm-is-not-adopted.md) | The customer search scans the table, and `pg_trgm` is not adopted | Accepted |
| [ADR-203](ADR-203-a-query-service-is-wired-once-its-first-called-body-is-built.md) | A query or use-case service is wired once its first called body is built | Accepted; amended by ADR-214 |
| [ADR-214](ADR-214-a-class-a-built-use-case-needs-is-wired-before-its-bodies-are-built-and-two-unbuilt-reads-answer-no-entry.md) | A class a built use case's constructor needs is wired before its bodies are built, and the order list's two unbuilt reads answer no entry | Accepted |
| [ADR-037](ADR-037-flat-layout-under-src-with-deploy-and-infra.md) | The code moves to a flat layout under `src/`, with deployment in `deploy/` and Terraform in `infra/` | Superseded by ADR-123 |
| [ADR-123](ADR-123-the-code-keeps-its-grouped-layout-and-three-components-take-new-names.md) | The code keeps its grouped layout, and three components take new names | Accepted; extended by ADR-130 |
| [ADR-038](ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md) | mise pins every toolchain, and the core moves to Java 25 | Accepted; extended by ADR-182 |
| [ADR-039](ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md) | Both apps and the shared TypeScript packages live in one pnpm workspace | Accepted; extended by ADR-130, ADR-141, ADR-143, ADR-161 and ADR-182; amended by ADR-123 |
| [ADR-141](ADR-141-prettiers-settings-live-in-one-file-in-src-frontend.md) | Prettier's settings live in one file in `src/frontend`, for the web app and every workspace package | Accepted |
| [ADR-182](ADR-182-mise-installs-every-toolchain-and-git-hooks-check-each-commit.md) | mise installs every toolchain, git hooks check each commit, and CI scans for secrets | Accepted; amended by ADR-183 and ADR-206 |
| [ADR-183](ADR-183-the-audit-of-adr-180-to-182-tightens-the-hooks-the-title-check-the-secret-scan-and-the-schema-tests.md) | The audit of ADR-180 to ADR-182 tightens the hooks, the title check, the secret scan and the schema tests | Accepted |
| [ADR-243](ADR-243-the-web-packages-share-one-list-of-the-files-outside-every-tsconfig.md) | The web packages share one list of the files outside every tsconfig | Accepted |
| [ADR-206](ADR-206-ci-builds-a-branch-through-its-pull-request-and-scans-every-push-for-secrets.md) | CI builds a branch through its pull request, and scans every push for secrets | Accepted |
| [ADR-042](ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md) | Local runs start their services from `compose.dev.yaml`; tests keep Testcontainers | Accepted; extended by ADR-221; amended by ADR-123, ADR-139, ADR-151 and ADR-173 |
| [ADR-151](ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md) | The dev stack runs the core as a Compose service, and the core checks its database session at startup | Accepted; amended by ADR-152 and ADR-156 |
| [ADR-152](ADR-152-the-session-guard-reads-the-real-login-and-accepts-only-untranslated-messages-and-the-stack-check-checks-what-it-claims.md) | The session guard reads the real login and accepts only untranslated messages, and the stack's check checks what it claims | Accepted; extended by ADR-156, ADR-167 and ADR-182 |
| [ADR-156](ADR-156-just-dev-waits-for-a-healthy-stack-then-watches-and-the-stack-outlives-the-watch.md) | `just dev` waits for a healthy stack, then watches, and the stack outlives the watch | Accepted; extended by ADR-167 |
| [ADR-221](ADR-221-just-seed-loads-a-development-day-through-the-client-api-from-research.md) | `just seed` loads a development day through the client API, from the research project | Accepted |
| [ADR-167](ADR-167-the-stack-check-allows-only-the-compose-keys-a-rule-reads-and-checks-every-id-a-container-runs-as.md) | The stack's check allows only the Compose keys a rule reads, and checks every id a container runs as | Accepted; extended by ADR-169 and ADR-226 |
| [ADR-169](ADR-169-the-stack-check-closes-adr-167s-gaps-and-postgres-runs-as-its-own-user-from-the-start.md) | The stack's check closes ADR-167's gaps, and postgres runs as its own user from the start | Accepted |
| [ADR-224](ADR-224-osrm-logs-only-errors-so-no-customers-coordinates-reach-its-log.md) | OSRM logs only errors, so no customer's coordinates reach its log | Accepted; extended by ADR-226; amended by ADR-225 |
| [ADR-226](ADR-226-a-service-that-crashes-leaves-no-copy-of-its-memory-on-its-host.md) | A service that crashes leaves no copy of its memory on its host | Accepted |
| [ADR-046](ADR-046-renovate-replaces-dependabot-and-targets-dev.md) | Renovate replaces Dependabot and keeps opening updates against `dev` | Accepted; extended by ADR-152 and ADR-182 |
| [ADR-072](ADR-072-images-scanned-by-pinned-trivy-and-secrets-by-gitleaks.md) | A pinned Trivy scans images and Terraform, and Gitleaks scans the full history for secrets | Accepted; extended by ADR-182 |
| [ADR-074](ADR-074-dependency-licences-checked-against-an-allow-list.md) | Dependency licences are checked in CI against an allow-list, and GPL and AGPL services run unmodified | Accepted; amended by ADR-173 |
| [ADR-238](ADR-238-eleven-tools-leave-the-alpha-because-nothing-in-it-uses-them.md) | Eleven tools leave the Alpha, because nothing in it uses them | Accepted |
| [ADR-081](ADR-081-eas-update-for-javascript-only-fixes-during-the-pilot.md) | JavaScript-only fixes reach the phone app through EAS Update during the pilot | Accepted |
| **Project and team** | | |
| [ADR-017](ADR-017-proprietary-licence.md) | Release the code under a proprietary licence, all rights reserved | Accepted |
| [ADR-018](ADR-018-ai-assistant-context-in-the-repository.md) | The AI assistant's context lives in the repository | Accepted; extended by ADR-020, ADR-025, ADR-096 and ADR-124; amended by ADR-037 and ADR-123 |
| [ADR-096](ADR-096-the-root-claude-md-is-agreed-and-no-longer-a-draft.md) | The root CLAUDE.md is agreed, and is no longer a draft | Accepted |
| [ADR-124](ADR-124-a-claude-md-holds-only-what-a-session-would-otherwise-get-wrong.md) | A CLAUDE.md holds only what a session would otherwise get wrong, in the narrowest folder its rule governs | Accepted; amended by ADR-175 and ADR-191 |
| [ADR-175](ADR-175-claude-md-drift-stays-with-review-and-infra-and-github-get-a-claude-md-each.md) | A CLAUDE.md's drift stays with review, and `infra/` and `.github/` get a CLAUDE.md each | Accepted |
| [ADR-020](ADR-020-team-subagents-in-the-repository.md) | Specialised team subagents live in `.claude/agents/`, beside each person's own | Accepted; extended by ADR-022, ADR-033, ADR-124 and ADR-175 |
| [ADR-021](ADR-021-dependabot-targets-dev-and-skips-pinned-majors.md) | Dependabot opens its updates against `dev`, and skips the versions other ADRs pin | Superseded by ADR-046 |
| [ADR-022](ADR-022-personal-subagents-come-before-team-subagents.md) | Each person's own subagents come before the team's | Accepted; extended by ADR-025 and ADR-033 |
| [ADR-025](ADR-025-team-skills-in-the-repository.md) | Team skills live in `.claude/skills/`, and only a person can start them | Accepted; extended by ADR-033 and ADR-034; amended by ADR-122 and ADR-207 |
| [ADR-033](ADR-033-sync-with-dev-reviews-the-merge-on-sonnet.md) | `/sync-with-dev` reviews a merge with df-code-reviewer on Sonnet, and fixes what it finds | Accepted; amended by ADR-122 and ADR-207 |
| [ADR-034](ADR-034-ask-before-merging-changes-to-the-assistant-setup.md) | Both team skills ask before merging a `dev` change to the assistant's setup | Accepted; amended by ADR-182 |
| [ADR-122](ADR-122-the-finish-skill-runs-no-agent-review.md) | The finish skill runs no agent review, and keeps its check for secrets | Accepted; extended by ADR-182; amended by ADR-207 |
| [ADR-207](ADR-207-a-push-runs-the-checks-of-what-it-changes-and-ci-runs-the-rest.md) | A push runs the checks of what it changes, and CI runs the rest | Accepted |
| [ADR-093](ADR-093-the-implementation-plan-is-retired-and-a-roadmap-holds-the-dates.md) | The implementation plan is retired, and a roadmap holds the dates | Accepted; amended by ADR-165 |
| [ADR-080](ADR-080-team-accounts-stand-in-when-there-is-no-company.md) | The team's own accounts stand in when there is no company | Accepted |
| **Deployment** | | |
| [ADR-019](ADR-019-container-images-run-as-non-root.md) | Each service ships as a container image that runs as a non-root user | Accepted; amended by ADR-047 |
| [ADR-027](ADR-027-proof-files-on-the-vm-disk-with-hourly-backups.md) | Proof files stay on the VM's disk, and backups run hourly during operating hours | Accepted |
| [ADR-028](ADR-028-driver-app-through-test-tracks-with-a-device-checklist.md) | The phone app ships through test tracks, and real phones are checked by hand | Accepted; extended by ADR-035 and ADR-081; amended by ADR-080 |
| [ADR-047](ADR-047-images-pinned-by-digest-and-core-on-temurin-25-jre.md) | Images are pinned by digest, and the core runs on the Temurin 25 JRE | Accepted; amended by ADR-123 |
| [ADR-078](ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md) | DispatchFlow runs on one AWS VM in Tel Aviv, built with Terraform and capped at ₪550 a month | Accepted; amended by ADR-173 |
| [ADR-240](ADR-240-the-course-version-runs-on-a-university-vm-and-aws-stays-the-design-for-a-company.md) | The course version runs on a VM the university provides, and AWS stays the design for a company | Proposed; would amend ADR-079 and ADR-080 |
| [ADR-079](ADR-079-client-errors-and-crashes-go-to-self-hosted-glitchtip.md) | Client errors and crashes go to GlitchTip on the VM, through the Sentry SDKs | Accepted |
| **Security and personal data** | | |
| [ADR-068](ADR-068-every-web-handler-is-authorized-by-role-from-the-contract.md) | Every web handler is authorized by role, from the `x-capability` of its contract operation | Accepted; extended by ADR-140; amended by ADR-104 and ADR-120 |
| [ADR-104](ADR-104-the-company-profile-holds-customer-defaults-and-capabilities-follow-the-role-matrix.md) | The company profile holds a new customer's defaults, and capabilities follow the role matrix | Accepted; extended by ADR-121; amended by ADR-116 |
| [ADR-116](ADR-116-only-an-admin-changes-their-own-email.md) | Only an Admin changes their own email | Accepted |
| [ADR-239](ADR-239-a-user-who-never-set-a-password-can-recover-one-and-new-links-are-limited.md) | A user who never set a password can recover one, and new set-password links are limited to 5 an hour | Accepted |
| [ADR-069](ADR-069-sign-in-and-transport-security.md) | Sign-in uses signed access tokens, rotating refresh tokens and Argon2id, over HTTPS through Caddy | Accepted; extended by ADR-121, ADR-140 and ADR-143; amended by ADR-232 |
| [ADR-232](ADR-232-the-map-worker-loads-from-our-own-origin.md) | The map's worker loads from our own origin, so the policy's `worker-src` is `'self'` | Accepted |
| [ADR-070](ADR-070-security-and-accessibility-standards.md) | We self-check against OWASP ASVS 5.0 Level 1 and build to WCAG 2.2 AA, with no separate target for IS 5568 | Accepted; extended by ADR-223 |
| [ADR-223](ADR-223-no-client-api-url-holds-personal-data-so-the-customer-search-is-a-post-that-only-reads.md) | No client API URL holds personal data, so the customer search is a `POST` that only reads | Accepted; extended by ADR-225 and ADR-236; amended by ADR-235 |
| [ADR-225](ADR-225-the-core-asks-osrm-by-post-so-no-address-holds-a-customers-coordinates.md) | The core asks OSRM by `POST`, so no address holds a customer's coordinates | Accepted |
| [ADR-236](ADR-236-a-second-read-by-post-keeps-its-hand-written-reads-only-mark.md) | A second read by `POST` keeps its hand-written `@ReadsOnly` mark | Accepted; extended by ADR-237 |
| [ADR-071](ADR-071-api-rate-limits-in-process-with-bucket4j.md) | API rate limits run in the core's process, with Bucket4j | Accepted; extended by ADR-121 and ADR-239 |
| [ADR-075](ADR-075-retention-deletes-records-and-anonymizes-people-in-place.md) | Retention deletes positions, proofs and messages, and anonymizes customers and drivers in place | Accepted; extended by ADR-121; amended by ADR-102, ADR-131 and ADR-181 |
| [ADR-110](ADR-110-audit-records-hold-only-ids-codes-enums-numbers-and-instants-record-refusals-and-are-kept-a-year.md) | Audit records hold only IDs, codes, enums, numbers and instants, record refusals, and are kept a year | Accepted; extended by ADR-114, ADR-120, ADR-121 and ADR-220; amended by ADR-149 |
| [ADR-076](ADR-076-admin-and-dispatcher-data-stays-in-memory-on-devices.md) | Admin and Dispatcher data stays in memory on devices, and sign-out wipes it | Accepted |
| [ADR-077](ADR-077-push-builds-and-app-stores-are-accepted-exceptions-to-hosting-in-israel.md) | Push, app builds, the app stores and map-app links are accepted exceptions to hosting in Israel, on conditions | Accepted; amended by ADR-173 |
| [ADR-186](ADR-186-the-usability-questionnaire-runs-in-google-forms-and-collects-only-a-participant-code.md) | The usability study's questionnaire runs in Google Forms and collects only a participant's code | Accepted |

> [!NOTE]
> Numbering restarted at ADR-001 on 2026-10-30. ADR-004 and ADR-005 are older (2026-10-27) and
> kept their numbers.

> [!IMPORTANT]
> On 2026-11-13 and 2026-11-14 every proposed and open item in the requirements and the design
> documents was settled. ADR-037 to ADR-047 were accepted then, and
> ADR-048 to ADR-093 record the rest, including every decision the requirements marked
> `ADR pending`. ADR-094 to ADR-096, on 2026-11-14, settle three points that were found still open
> afterwards. ADR-097 to ADR-110, from 2026-11-14, record decisions taken while the domain layer was
> being built. ADR-111 to ADR-118, on 2026-11-15, record the decisions on the review of that
> layer, and the split of its packages. ADR-119 to ADR-121, on 2026-11-15, record the
> application layer's skeleton and its review. ADR-122, on 2026-11-18, drops the finish skill's agent
> review. ADR-123, on 2026-11-22, drops ADR-037's flat tree and renames three components. ADR-124,
> on 2026-11-22, cuts each `CLAUDE.md` to what a session would otherwise get wrong. ADR-125, on
> 2026-11-22, splits a source folder above 20 files wherever four of its files can move. ADR-126, on
> 2026-11-23, replaces jOOQ with JPA in the core and lets the domain classes carry their mapping.
> ADR-127, on 2026-11-23, records how the 20 aggregates are mapped and where their stored state is
> tested.
> ADR-128, on 2026-11-23, records six persistence rules the mapping settled after ADR-127:
> a session's writes, state no entity maps, durations, gaps in stored lists, instants to the
> microsecond, and batch fetching.
> ADR-129, on 2026-11-24, starts every transaction in the service layer: every service is
> transactional, the adapters and listeners never are, and a use case with outside calls holds its
> transaction in a second class.
> ADR-130, on 2026-11-24, declares every folder the design draws, empty and documented: six
> kinds of inbound adapter, a naming rule for the outbound ones, and three rules that keep adapters
> apart and shared ones off the modules.
> ADR-131, on 2026-11-24, settles that structure's review: rule 11 refuses `web`, rule 12 keeps the
> optimizer client in its adapters, every module gets a `cli` for the steps that span them, and a
> revoking server step reaches the serving core.
> ADR-132, on 2026-11-24, drops the milestone number from every unbuilt body: it says "To Be
> Implemented." and names no milestone.
> ADR-133, on 2026-11-24, lets a `job` adapter be a step that runs once at startup, and declares
> Access's `in/job` for the step that stores the seeded accounts.
> ADR-134, on 2026-11-24, has the audit read the core's parent pom from Google's mirror of Maven
> Central, which Central's rate limit had failed, and records that the core's Java dependencies are
> audited.
> ADR-135, on 2026-11-24, makes the seven CI jobs required checks on `dev` and `main` and has a
> pull request wait for one approval.
> ADR-136, on 2026-11-24, has every connection of the core wait at most 2 seconds for a lock, and
> has the retry #162 builds re-run a call whose wait for a lock failed.
> ADR-137, on 2026-11-24, adds six abbreviations to FR-398's table, among them שכ׳ for שכונה, and
> names the ones left out, with the reason for each.
> ADR-138, on 2026-11-24, returns the ruleset's Admin bypass to `always`, because the pull-request
> bypass refused the merge commit from `dev` to `main`.
> ADR-139, on 2026-11-25, brings GovMap geocoding into the Alpha behind the `Geocoder` port, with the
> WireMock fake by default and the real GovMap for the demo, and moves ADR-085's accuracy test with
> it. An order outside the service area now drops in the Alpha, and the core refuses a GovMap mode
> that doesn't fit its profile. Depot geocoding, suggestions while typing and the cache's retention
> stay later.
> ADR-140, on 2026-11-25, places the app-wide `web` package above the modules: rule 13 limits it to
> their `api` and `events`, and rule 14 keeps the call's holders to `web` and the controllers. It
> settles the generated code, the caller, the error statuses, the retry, the trace ID and where the
> use cases become beans.
> ADR-141, on 2026-11-25, moves the web app's `.prettierrc.json` up to `src/frontend`, where the
> web app and every package of the new pnpm workspace read it; the phone app's identical copy stays
> until #147.
> ADR-142, on 2026-11-25, amends ADR-140 with what #162's build and review found: a read-only commit
> doesn't block a retry, a race after a read-write commit answers 500, a 400 lists at most 100
> items, the handlers run module, contract, kernel, unexpected, a last-resort endpoint answers every
> error as a `Problem`, no handler takes a streaming parameter, and the async queue stays unbounded
> until a load test shows it growing.
> ADR-143, on 2026-11-25, settles #163's web app shell: each area declares its own routes in code
> under one layout route, the web app's folders depend one way, `/` opens tomorrow's plan, the app
> opens in English and turns Hebrew only through its Settings page, remembered in one storage key
> until FR-124, shared packages ship their source, the font is Heebo, no error reaches the screen,
> `permissions` holds what each dependency may do, and the app renders no `<style>` element, so
> ADR-069's policy holds unchanged, as the check in Chrome showed.
> ADR-144, on 2026-11-25, amends ADR-143 after a review of the shell: no feature imports another,
> nothing below `src/` imports the modules that assemble the app or its tests, lint enforces both,
> sign-in stands beside the shell with its session in `lib/`, writing HTML into the page fails lint,
> a generated package generates before lint and test, and a missing subject shows the not-found page
> inside the shell.
> ADR-145, on 2026-11-26, builds ADR-041's two roles: the core's own image runs Flyway as the owner
> through a `migrate` command that starts only the data source and Flyway, with the core's 2-second
> lock limit. The owner gets `CREATE` on the database and on `public`, an init script creates both
> roles, `app` gets exactly what each adapter runs, and a test guards the grants. The tests and
> `just core-run` run Flyway in the core's JVM, as the owner.
> ADR-146, on 2026-11-26, amends ADR-145 after a review of the roles: the jar refuses any argument
> but options and a first `migrate`, the init script turns off every setting that would log a
> statement or its parse tree, `DatabaseRolesIT` reads the server's own log and guards every object
> the owner owns, `public`, columns, partitions, sequences and Flyway's history included, Flyway's
> test-only setting never goes into `application-dev.properties`, and an older database runs the
> script itself.
> ADR-147, on 2026-11-26, extends and amends ADR-140 with what #170's stand-in session settled:
> its condition, exactly `dev` or exactly `test`, sits in the root package, which depends on
> nothing below it, as `@StandInOnly` for every stand-in; a deployed environment is told by
> `DISPATCHFLOW_DEPLOYED` and three reserved provider-credential keys; every refused access token
> answers 401 `ACCESS_TOKEN_REFUSED`, `SESSION_REVOKED` included, and that code's Hebrew and English
> text goes to #173; and the access interceptor builds the call's caller, which the call wrapper only
> binds, so `web` depends on `web.security` and never the reverse.
> ADR-148, on 2026-11-26, amends ADR-147 after a review of the stand-in: it serves only a request
> from its own origin or from no browser, reads the `Host` header itself rather than the server
> name forwarded headers rewrite, and runs on an address pinned to the loopback interface; a call
> with no principal to any handler under `/api/v1` answers 401, with a refused record only for an
> operation; only `web.security` builds a `CallContext`, beside the context's own server step; and
> sign-in deletes the stand-in session but not its guard, which every other stand-in still needs.
> ADR-149, on 2026-11-26, settles who records a refused attempt and how the audit purge counts its
> year, as #180 builds the audit log: the use case writes the refused record once its `Change` has
> rolled back, naming what the attempt named, so a use case whose transaction can refuse is two
> classes, only a transactional class records a success, and none but two named `Change`s a
> refusal; a record is past its retention once it was made before the same Israel local time a
> year earlier, the earlier instant where the clocks skipped or repeated that time, one cutoff
> that the code and the database's owner-run purge function share, and `app` may run the purge
> alone. It replaces the lazy lookup of the audit log that ADR-142 and ADR-147 left until #180.
> ADR-150, on 2026-11-27, amends ADR-149 after a review of #180: one Audit helper, `Refusals`,
> runs a use case's own checks and `Change` and records the refusal that leaves them, a domain
> refusal or any application refusal the kernel's `ApplicationRefusal` marks, a not-found among
> them; a use case that answers a conflict itself records it; the contract's handler records a
> changing call it refuses before the handler starts; rule 10 also bans the helper in a
> transaction, and lists a `Change` only when no refusal leaves it once recorded, so its commit
> carries the record; and a refusal that is only another exception's cause answers 500.
>
> ADR-151, on 2026-11-27, settles #146 and the parts of #250 that have a home today: one Compose
> file runs PostgreSQL, the migrate step, the core, the optimizer and the web app's dev server on
> a laptop, each service with only its own passwords and every port on `127.0.0.1`; the core runs
> as a Compose service, and Spring Boot's Docker Compose support is not adopted, so `just
> core-run` stays for the IDE; Compose Watch carries edits into the web and optimizer
> containers; the core refuses to start as a superuser, a role with an attribute that passes the
> grants, a member of another role, an owner, or on a server whose messages aren't English; the
> core's JVM runs in Israel's zone; and `just infra-check` checks the file and the running stack,
> in `just check` and CI's `infra` job, the eighth required check.
>
> ADR-152, on 2026-11-27, amends ADR-151 and extends ADR-046 after a review of #146: the guard
> reads the login from `pg_stat_activity`, so a superuser's `SET SESSION AUTHORIZATION` no
> longer passes, and accepts only `lc_messages` `C` or `POSIX`, since a `LANGUAGE` variable
> translates an English locale, and older glibc `C.UTF-8` too; the tests' server runs the
> stack's settings; `DatabaseSessionGuard` checks identity and `DatabaseRolesIT` the grants;
> `just infra-check` reads env files from the file as written, maps every secret to its
> holders, checks hardening, root processes, a rewritten `Host` and the PostgreSQL and Node
> tags, and tests its own rules; the Maven wrapper pins its download's SHA-256; and the local
> run sets its zone in its own `main`.
>
> ADR-153, on 2026-11-27, settles #173's shared pieces, amends ADR-043 until #148 and extends
> ADR-057, ADR-143 and ADR-144: the formatters, the schemas and the refusal texts are packages
> both apps share; a schema names the server's code, never a message, and an empty optional value
> is left out; the web app types the `Problem` by hand, pinned to the contract, until #148; a
> versioned save sends the `ETag` as it came, or `If-None-Match: *` for none, and never resends;
> a refusal shows on its field and the rest in a summary that takes focus; the time of day is
> Mantine's 24-hour picker, and Day.js is only its peer; and @hookform/resolvers and user-event
> come in beside the libraries the tech stack named.
>
> ADR-154, on 2026-11-27, amends ADR-153 after an audit of the merged pieces: Zod never compiles
> code, which ADR-069's policy refuses, and the web app takes it from `@dispatchflow/schemas`; only
> fetch and the answer's body decide that a call failed on the way; reads and writes read their
> answers one way, a failed read never says a change may be stored, and only a read that failed on
> the way is tried again; the form records its resets, field by field, for its time fields; a saved
> notice that offers an action stays until closed, returns focus and names no person; a time range
> reads left to right in both languages; an optional number has its own block; focus on a refusal
> follows reading order, a window's included; a table's default cell writes text only; a screen
> sends the newest version it knows; and the web tests run in New York's zone.
>
> ADR-155, on 2026-11-28, extends ADR-088 and ADR-140 for #149's planning operations: the wire
> keeps instants and local times apart, as the database does, so a moment, and a time a solve
> works out from the elapsed seconds since the date's midnight in Israel, is an RFC 3339
> `date-time` in UTC, while a time a person enters for a date travels as the date and a local
> `HH:mm` both ways, which the core resolves under BR-111, and a problem's `params` keep their
> forms; a list whose values carry fields is a `oneOf` with a `kind`, closed for v1; a list of
> plain values the optimizer decides, or that has grown, is a string with its values listed, as
> `Problem.code` is; and any other is an `enum`.
>
> ADR-156, on 2026-11-28, amends ADR-151 and extends ADR-152 after an audit of #172's recipes:
> `just dev` runs `up --build --wait`, prints where each service listens, then watches with
> `watch --no-up`, so a start that fails fails the command; the stack outlives the watch, so
> Ctrl+C, which just reports as a failed recipe, stops only the watch, and `just dev-down` comes
> after it; every checkout runs the one project and database, which `just db-reset`'s prompt
> says; and a service under the `data` profile sets a numeric non-root user and drops every
> capability outside the root group, and the file creates or mounts no volume but the database's,
> named or anonymous; and no service shares another container's namespace, takes a security
> option but no-new-privileges, or reaches the database's files but postgres itself.
>
> ADR-157, on 2026-11-28, extends ADR-057 and ADR-140: an `If-Match` is exactly one strong tag the
> core sent, so a wildcard, a weak tag or a list answers 400 with a `WRONG_FORMAT` item, where
> RFC 9110 would let `*` and a matching list pass and answer 412 to a weak tag, since `*` would
> let a solve skip the version BR-76 needs and a tag changed on the way would otherwise read as a
> stale plan on every try; and the proxy leaves the API's tags alone: Caddy's `encode` doesn't
> apply to `/api/`, because it appends the encoding to a strong `ETag` and strips it only from
> `If-None-Match`, and every answer carries `no-transform` beside `no-store`.
>
> ADR-158, on 2026-11-28, amends ADR-084 for the Alpha after #152: `just data` cuts the tiles
> from the last build of a basemap version that Protomaps keeps for good, and checks the cut and
> the fonts' archive against SHA-256 pins; the monthly rebuild returns with the monthly refresh of
> the road data, which keeps its own cut in Israel; and the Alpha accepts tiles older than
> NFR-129's 60 days, until the pin passes 120.
>
> ADR-159, on 2026-11-28, amends ADR-006: a contract change goes in the same pull request as its
> provider and each consumer that calls an operation it adds or changes; a consumer that calls none
> changes nothing, but its generated code still builds; and a consumer's generator arrives with
> the first operation it calls, the web app's with #148's second pull request.
>
> ADR-160, on 2026-11-28, extends ADR-140 with what #161's generator settled: the models take the
> suffix `Dto`; only the two `@NullMarked` package-info files of its supporting files are written,
> so no `ApiUtil`; Spring MVC validates the arguments itself, with no `@Validated` on the
> interfaces; the error-only media type stays, and both apps send `Accept: application/json,
> application/problem+json`; the served converter leaves absent values out of every answer; the
> generated operations sit under a literal `/api/v1` prefix, amending ADR-043, since Spring 7's
> version parser read `/api/1` and `/api/V1` as `v1` past the access check, which now guards all of
> `/api`, extending ADR-148; a request value only the domain can refuse reaches the use case plain
> and is built inside its recorded attempt; the generator stays at 7.27.0; and `just audit` doesn't
> scan build plugins.
>
> ADR-161, on 2026-11-28, settles ADR-043's open point for the apps, extends ADR-039, ADR-144 and
> ADR-155, and amends ADR-154: `@dispatchflow/api-client` is generated at `just web-setup` and before every check,
> never committed; openapi-typescript 7.13.0 and openapi-fetch 0.17.0 stay, pinned exactly behind
> the package's `createCoreClient`, although their maintainer froze both on 19 September 2026; the
> client names the app and its release on every call and accepts both media types; the problem
> types are generated, and the patterns they can't carry live beside them, pinned to the contract,
> which ends ADR-153's hand-written `Problem`; `fetchFromCore` also fails a success in a media
> type the call didn't accept; only the package talks to the server, and only types come from the
> generated file, so the dev image generates nothing; and ESLint reads the types, refusing a
> `switch` that misses a member of its union.
>
> ADR-162, on 2026-11-28, follows a post-merge audit of #161, #184 and #148. It amends ADR-146,
> ADR-160 and ADR-161 and extends ADR-126, ADR-127, ADR-140, ADR-153 and ADR-161: the apps' client
> wraps the app's fetch and guards the final request, refusing one outside `/api/v1/`, with a `;`
> in its path, redirected or sent `no-cors`, setting the app's headers over the call's, and
> keeping the problem type in every `Accept`; the web app's lint covers every source file and more
> senders, and refuses a path that isn't a literal, with the content security policy as the
> control; a versioned save's headers follow the view's `ETag`; the schema draft is a command of
> its own that starts only JPA, and its profile no longer turns the session guard off; a race's
> refused record names its record through a name table in `web`; every connection pins READ
> COMMITTED through its login options, and an advisory lock comes before any row lock it guards;
> Dependabot sends the generator plugin alone; and the first upload's pull request changes how the
> client is generated.
>
> ADR-163, on 2026-12-01, amends ADR-023 and ADR-095 after five advisories turned the audit red:
> a second glob advisory and a second minimatch advisory in the phone app's tooling are accepted
> until 2027-01-31, because no caller passes glob 13 an `ignore` pattern and no pattern embeds
> outside text; the first glob entry now covers only glob 10.5.0 and the caller that remains; the
> withdrawn deepmerge advisory leaves the ignore list; and the lockfiles take every fix their
> declared ranges allow: cross-spawn, ws, terser and glob 13.0.7.
>
> ADR-164, on 2026-12-01, brings structlog into the Alpha and adopts pydantic-settings, so both
> services write the same ECS fields, `traceId` first. It amends ADR-140: `web` also holds the
> scrubber, registered so no setting can remove it, which masks every JSON log member whose name
> is on its list or ends in one of seven stems. It extends ADR-131 with a contract that keeps the
> solver worker from importing `http`. Neither service's application layer logs. The optimizer
> clears the trace ID when a request starts, so uvicorn's line for a crashed request keeps it.
> `just core-run` and `just optimizer-run` show text and write JSON to `logs/`, and the reloader's
> own lines stay text in development.
>
> ADR-165, on 2026-12-02, closes the gaps a review found after ADR-164 merged. A line the
> optimizer can't write is replaced by one holding no field's value, instead of the standard
> library's report of every field on stderr; NaN and infinity are written as text in both
> services; `DISPATCHFLOW_LOG_LEVEL` reaches uvicorn's loggers; a Python warning becomes a log line
> naming its category and place in fields, never its text; a validation error never writes its
> input or a client's unknown key, as a line's error, a field, a message or an argument. The
> scrubber gains the names the core's code gives personal values and masks a flat format's dotted
> key, and its claim is narrowed: no setting removes it, but a text console or file, or a logging
> configuration of one's own, goes around it. The core's 400 line writes a client's own key by the
> object holding it, which extends ADR-140. It amends ADR-093's log converter, which ADR-164
> replaced unsaid.
>
> ADR-166, on 2026-12-02, brings Spring Modulith 2.1.3 into the core with #145. `verify()` runs in a
> plain unit test, so an adapter that reaches into another module fails the build too. Each
> module's `api`, `spi` and `events` are named interfaces, and each module lists what it may use, a
> list a test derives from `ApplicationRules`' graph. The kernel exposes its packages by named
> interfaces, as ADR-120 decided; the generated `api` and `model` packages get hand-written
> `package-info` files, which amends ADR-160, and the kernel stays flat, which amends ADR-125 and
> answers ADR-118's wait. The event registry lives in its own `events` schema from `V13`; Modulith
> republishes at restart, a 2-minute staleness limit marks a stalled publication failed, and a
> kernel job in `adapter/in/schedule` resubmits each failed one every minute, at most 5 times, and
> purges completed ones after 7 days (ADR-064, ADR-130). Moments stays out, so scheduling keeps its
> gate, and event tests take a `Scenario` in the shared integration context rather than booting a
> module alone, which amends ADR-040. Each registry listener names a stable ID of its own, so
> renaming its method or class strands none of its publications; renaming an event class or an ID
> still takes a migration.
>
> ADR-167, on 2026-12-02, closes what an audit after #311 found in the stack's check, measured
> with Docker Compose v5.8.1. The check now allows only the keys a rule reads, of the file, a
> service, a build and a volume, so a `jobs:` entry, a `pre_start` init container, `use_api_socket`,
> a provider or a volume's `driver_opts` fails by name, and so does a key Compose adds later. The
> stack keeps to Compose's default network, reads nothing from outside the repository, binds
> nothing writable, and sets no user, group, power or mount through a variable. Every hook and
> every step another service waits on to finish names a numeric non-root `"<uid>:<gid>"`, so
> `migrate` now does, no service runs in root's group, and the live check reads all four of a main
> process's user and group ids. A step that prepares data runs in `just data`. It extends ADR-152
> and ADR-156.
>
> ADR-168, on 2026-12-02, closes what an audit after #145 found. `ApplicationRules` rule 23 holds
> every class of a module, its adapters included, to the `spi` interfaces its dashed arrows name,
> which Modulith's `"m :: spi"` alone doesn't. A unit test reads the retry job's schedule, the purge
> test reads one clock, the V13 test every default, precision and constraint, and rule 11 refuses a
> listener another bean would inherit. An event's fields or checks change only with a migration of
> its waiting rows. It corrects ADR-166's text: the starter leaves out `jcl-over-slf4j` too, the
> contract packages stay flat by ADR-125's choice rather than Modulith's, a failing listener is
> delivered 6 times, once and then 5 resubmissions, and the lists hold an adapter to the whole
> `spi` package. Dependabot holds Boot at 4.1 and Modulith at 2.1 until January, and Renovate takes
> the hold over if it comes first (ADR-046).
>
> ADR-169, on 2026-12-02, closes the gaps ADR-167 left. The stack keeps to the default network:
> no service sets anything on it or leaves it through `network_mode`, its name is the project's,
> and `just dev` names its project with `-p`. Every service names a logging driver that keeps its
> lines on the laptop, and drops every capability. No line but a comment names `include` or
> `extends`, and no `image` comes through a variable. postgres runs as its image's `postgres` user
> from the start, so its health check no longer runs as root, and the live check now reads the
> user an exec runs as. It extends ADR-167.
>
> ADR-170, on 2026-12-02, keeps Spring MVC's messages off the log lines about a request it failed
> on, since they quote what they failed on: a refused value, or a value of an answer that couldn't
> be written. The contract's handler and the last-resort error endpoint log such an exception as
> a stand-in that keeps every type and stack frame of its chain and no message, and Spring's own
> line for a response already committed is given the same stand-in. The kernel's and the
> unexpected-error handlers still log our own bugs whole. On those lines `error.type` names the
> stand-in. A converter's own failure, such as Jackson's type-definition error, now answers 500
> through the contract's handler, and Spring MVC's quoting lines are held off by levels of their
> own. It extends ADR-140 decision 5 and amends ADR-142 decision 5 and ADR-164 decision 3 (NFR-19).
>
> ADR-171, on 2026-12-02, holds off the lines a client could write at the default levels: Tomcat's
> line for a cookie it can't parse, which quotes the cookie's name and value, and Spring's handler
> of static files, which writes a path it refuses, such as one naming `META-INF`, at WARN. Tomcat's
> loggers are held at INFO, as Spring MVC's are, so neither a raised root level nor Boot's
> `trace=true` switches on what they write below it, every whole cookie header included. Boot's
> mapping of static files stays, since it is what lets the access check answer an unknown `/api`
> path with 401. Every level held for NFR-19 now has a test that reads it, and each held line a test
> over a real Tomcat. It also corrects four points of ADR-170's wording, and so amends it.
>
> ADR-172, on 2026-12-04, makes an order import write its valid rows instead of all or nothing, as
> issue #339 asks. Confirming creates the orders of every row that passes its checks at that moment,
> and leaves every other row out, listed by its row number with its reasons. A confirmation in which
> every row is rejected is refused as `NothingToImport`, which renames `ImportHasErrors`, and its
> preview stays. Of two rows with one reference on a date the first imports, and only a row that
> imports takes a place in its date's limit or claims its reference (BR-137). A row is named by its
> spreadsheet row number, the header being row 1. A confirmed import keeps each rejected row's
> number and reasons, never its cells' text, in `orders.import_rejected_row` (migration `V14`), so
> renaming an error record an import can raise now also needs a migration for that table. An import
> file holds at most 1,000 data rows, and a longer one is refused at upload (NFR-287). A row whose
> every cell is empty is skipped and never listed (FR-415), and a file with a quote mark left open
> or not doubled, or with a line break inside a cell, is refused whole, naming the row (FR-416,
> FR-418). The customer import follows the same rules. It amends ADR-086, ADR-102 and ADR-127.
>
> ADR-173, on 2026-12-04, replaces GovMap with Esri's ArcGIS geocoding in stored mode, behind the
> same `Geocoder` port. The Survey of Israel answered that its address search runs only in the
> browser and that storing its results is not decided. Self-hosted Nominatim becomes the fallback,
> built before the pilot. Esri is the fifth accepted exception to hosting in Israel (NFR-262,
> NFR-288) and is shown with "Powered by Esri" (NFR-289). Esri's answer types map onto the three
> match qualities, and the cache keeps Esri's own type and score. It amends ADR-085, ADR-139,
> ADR-042, ADR-130, ADR-131, ADR-077, ADR-074 and ADR-078.
>
> ADR-174, on 2026-12-05, names the types once called a standing for what they answer. Access's
> `AccountStanding` is deleted, and `Accounts` answers with `isActiveDriver` and
> `activeDriversAmong`. Fleet's `Standing` becomes `ActiveState` and its `DriverStandingFact`
> `DriverStatusFact`; Planning's `DriverStanding` and `VehicleStanding` become `NewDriver` and
> `VehicleAsSolved`; Live Operations' `TrackingStanding` becomes `PositionSender`; Messaging's
> `OptOutStandingView` becomes `OptOutStatusView`; and the three `PlanStanding` enums become
> `PlanStatus`. The accepted ADRs keep the old names, and the ADR maps them. The domain document's
> §17 stops using "standing" for what a type answers.
>
> ADR-175, on 2026-12-06, answers two of ADR-124's triggers. An audit of the 14 `CLAUDE.md` files
> found more than 30 stale facts, lines that describe unbuilt code as built, and misplaced rules, but
> no file over budget, no broken link and no missing recipe, so review stays the check and no script
> joins `just check`. `infra/` and `.github/` get a `CLAUDE.md` each, `df-code-reviewer` reads every
> `CLAUDE.md` above a changed file, and core's test rules and the web app's form-screen rules move to
> the folders they govern.
>
> ADR-176, on 2026-12-06, clears the audit that two advisories of 2026-12-04 turned red. The web
> workspace takes minimatch 11.0.10, inside eslint's range, and the phone app accepts glob's
> GHSA-c6wh-w8c3-cv3g until 2027-01-31: its glob copies are dev-only, none holds the flawed code,
> and their parents accept no fixed release. It extends ADR-163.
>
> ADR-177, on 2026-12-07, answers the triggers of ADR-118 and ADR-125. `planning.domain.plan` holds
> 35 files, and stays one package. Package-private factories bind its three aggregates: only `Plan`
> queues a job, and only a succeeded job creates a proposal (DL §3.5, §4.4). A split would make 10
> types and 16 members public today, and no group of 4 is free. A new trigger, above 40 files,
> replaces both for this package. It amends ADR-118 and ADR-125.
>
> ADR-178, on 2026-12-07, settles how a module's own read adapter rebuilds a value its stored
> forms hold, without loading the aggregate. It selects the stored form in JPQL and calls its
> getter, so one mapping serves both writing and reading, and a sealed state kept in a root's own
> columns gets a public `ofStored`. Each view reads one copy of the data, in one read-only
> REPEATABLE READ transaction. Two throwaway tests on Hibernate 7.4.13 measured the selections and
> the isolation level. Two ArchUnit rules keep each stored form inside its module and closed to
> builders and writers. A third holds each read-only transaction of a service that holds a
> `*Views` port at REPEATABLE READ, and every other transaction at the login's READ COMMITTED.
> Another module's data still comes through its `api` or `spi`. It extends and amends ADR-126
> and ADR-127, and extends ADR-129 and ADR-162.
>
> ADR-179, on 2026-12-07, lets a read-only transaction outside the views ask for REPEATABLE READ
> where its reads must agree, such as a solve request's orders, fleet and settings (#197). The
> ticket that builds the use case decides, on the transaction that opens it. Putting every
> read-only transaction there was rejected: the session check that is to run on every request
> would pay three round trips for two reads that gain nothing. A view still must ask for it, a
> write still names no level, and the test that a connection reads at READ COMMITTED again
> after a REPEATABLE READ transaction lands now. It amends ADR-178, and extends ADR-129 and
> ADR-162.
>
> ADR-180, on 2026-12-09, ties each stored enum to the `*_known` CHECK that lists its names
> (#246). `EnumChecksIT` reads each column's enum from Hibernate's mapping and each CHECK from the
> catalog, and fails when they differ, when a CHECK guards no enum column, or when an enum column
> has none, naming every copy a new constant must reach. A `DOMAIN` per shared list was rejected:
> `validate` refuses a domain column unless 15 to 35 fields name their column type, and the test
> already keeps the copies equal. It extends ADR-127.
>
> ADR-181, on 2026-12-09, builds ADR-075's check of the data inventory (#251). Each attribute that
> maps a personal column carries `@PersonalColumn`, and `data-inventory.md` lists each such column
> with its field, kind, reason, period and readers. `PersonalColumnsIT` fails when the two differ,
> when an attribute of a personal value type is unmarked, or when a column no entity maps isn't
> known; `LogScrubberInventoryTest` holds the scrubber's list to the inventory. Eight fields named
> with generic words are renamed for what they hold. It amends ADR-075 and ADR-126, and extends
> ADR-097, ADR-128, ADR-165 and ADR-180.
>
> ADR-182, on 2026-12-09, builds ADR-038's `mise.toml` (#147). It pins every toolchain exactly,
> with Node.js 26, and `mise.lock` holds each download's checksum. Every `just` recipe runs through
> `mise exec`, and CI installs the same tools through mise's action. lefthook's hooks scan the
> staged changes for secrets, fix their formatting, lint them and check the message; CI checks each
> pull request's title and scans each pushed branch's whole history with Gitleaks. jsx-a11y comes from its fork for
> ESLint 10. It amends ADR-009, ADR-015, ADR-034 and ADR-135, and extends ADR-038, ADR-039,
> ADR-046, ADR-072, ADR-122 and ADR-152.
>
> ADR-183, on 2026-12-09, acts on the audit of ADR-180 to ADR-182. `mise.toml` holds
> `activate_aggressive`, so a `mise exec` typed by hand gets the pinned tools on Windows too. The
> commit hook formats only the staged Java files, and its message check gets git's file whole from
> a script. The title check counts the ` (#N)` GitHub adds, `just secrets` reads what each merge
> adds, and the Windows and macOS job tests each of these on real commits. `EnumChecksIT` holds the
> 180 enum values the schema names outside its `*_known` CHECKs, in CHECKs, partial indexes and a
> default, to their enums, and the schema tests move into `architecture/schema/`. It amends
> ADR-182, and extends ADR-180 and ADR-181.
>
> ADR-184, on 2026-12-09, maps the solver port's budgets onto the OR-Tools solver (#157). A time
> limit becomes OR-Tools' `time_limit` in milliseconds, rounded up; a solution limit becomes its
> `solution_limit`, and `reached` counts the solutions found; an iteration limit is refused, and
> the seed isn't read. The CP-SAT fallback is off, so `reached` replays on every day, and a day
> whose loads the first heuristic can't pack fails at once until drops arrive (#176). A solution limit may never be reached on a hard day, so tests, the regression
> gate and studies use days the search finishes on, and the service relies on the backstop that
> kills a solve past its limit (#189). One test, the adapter's time-limit path, runs under a 0.1 s
> limit and asserts only that the result is accepted and replays under its `reached`. It extends
> ADR-005, and extends and amends ADR-044.
> ADR-185, on 2026-12-09, pins the Alpha's road data after #168. `just data` downloads Geofabrik's
> Israel and Palestine extract of 1 December 2026, checked against its SHA-256, clips it to
> `infra/osrm/beer-sheva.geojson` with osmium-tool from our own image of Debian's package, and
> prepares it with OSRM's image. A failed download or hash names the pin and leaves the served
> files as they were. The pin stays through the Alpha's demos and moves once, to 1 January 2027's
> extract, between 12 and 30 January, since nothing warns at NFR-129's 60 days yet. It changes no
> accepted ADR.
>
> ADR-186, on 2026-12-10, puts the usability study's questionnaire in Google Forms (#151). The
> Hebrew and English forms follow their Markdown text in `docs/research/usability/`, sit on the
> facilitator's own account, hold a participant's code and never a name or an email, and lose their
> responses at the latest 30 days after a round. The consent forms, the only place a name meets a
> code, stay on paper. Google Forms is not a service of the product, so NFR-262's list stays at five,
> and the decision records the pseudonymous answers abroad as a consented, bounded departure for the
> study alone. The round with the company's dispatcher revisits the choice.
>
> ADR-187, on 2026-12-10, builds the daily lane's worker (#197). An `ApplicationRunner` starts one
> virtual thread per lane, which runs `RunSolveJob` in a loop, polls an empty queue every second,
> and stays off under the `test` profile by a property. The claim takes no lane lock, since it
> can only make a lane's count look fuller than it is. A defect fails its job at once as
> *interrupted* and is logged with the job's ID, the cause value-free, through `ValueFreeException`,
> which moves beside `TraceIds`. Breaks are not reserved in the Alpha. The solve path's missing
> adapters get stand-ins, the optimizer's answering *optimizer unavailable*, and the four api
> services the request needs are wired while their bodies still throw. Each job keeps its objective
> and stats. It extends ADR-051, ADR-121, ADR-133 and ADR-162, and amends ADR-140 and ADR-170.
>
> ADR-188, on 2026-12-11, keeps every time window hard in the Alpha's OR-Tools solver (#166),
> leave-at-door orders included: no soft upper bound and no penalty for time outside a window. A
> door order is then served only inside its window, and once drops arrive (#176) one that fits only
> outside it is dropped, reported as *displaced* or *shift*. The validator and `requirements.md` are
> unchanged: BR-119 and BR-121 are Version 1.0's rules, since the ARD puts door orders after the
> Alpha, though its Table A.1 can import one. It amends ADR-032 and ADR-048 for the Alpha only.
>
> ADR-189, on 2026-12-13, amends ADR-084 and ADR-089 after #174: MapLibre 6.22.0 reorders right-to-left
> text itself and deprecates `setRTLTextPlugin`, and `@mapbox/mapbox-gl-rtl-text` 1.0.0 no longer
> ships the script that call loads, so the web map draws Hebrew with MapLibre's built-in code and
> loads no plugin. The rest of both stands.
>
> ADR-190, on 2026-12-13, settles who creates the company's one profile (#182): the migration
> inserts the single row at version 0, so every database has it from the first boot and a read that
> finds none is damaged state, not a refusal. `CompanyNotSetUp` and its 409 are dropped, and
> `Company.profile()` answers `CompanyFacts` rather than an `Optional`. It amends ADR-120 (the error
> list and the profile read), ADR-121 (P31 loses the profile's first save) and ADR-126 (the profile
> no longer takes an empty version before a first save).
>
> ADR-191, on 2026-12-16, gives the reason `dev` reaches `main` by a merge commit and rules out a
> rebase as well as a squash: GitHub's contribution graphs count only commits on the default branch,
> and only a merge commit brings every author's own commits there, each on the date it carries. The
> promotion runs `gh pr merge <N> --merge --admin` and never falls back to a squash. The root
> `CLAUDE.md` may hold 12,500 characters, up from ADR-124's 12,000, to fit the rule.
>
> ADR-193, on 2026-12-11, records the optimizer's half of BR-138 (#371): its domain refuses a factor
> above 5 and a buffer above 100%, as the contract does, so a route's travel can't pass OR-Tools'
> int64 and the adapter needs no guard for it. ADR-198 has the core's half.
>
> ADR-194, on 2026-12-18 with #176, bounds the OR-Tools search once every order can be
> dropped. Guided local search then never ends on a small day under a solution limit above 1, and
> no first solution alone serves every day built around a feasible plan: path cheapest arc missed
> 254 of 2,000. So the search also stops after 10,000 failures without a new solution, counted
> after the first solution and under both budgets, so `reached` still replays it. Tests on small days
> that want every order served send `SolutionLimit(10)`, which served all 2,000. The CP-SAT fallback
> stays off. It amends ADR-184's decisions 1, 2, 5 and 7.
>
> ADR-195, on 2026-12-15, settles ADR-043's open point for the optimizer (#177): its
> Pydantic models are generated by datamodel-code-generator before every check, run and image
> build, from options in its `pyproject.toml`, into a git-ignored module of the HTTP adapter, which
> alone may import them. The image is built from the repository's root, with a gen stage. It extends
> ADR-043.
>
> ADR-196, on 2026-12-15, drops orjson from the optimizer's HTTP adapter: FastAPI 0.168
> deprecates `ORJSONResponse` and serializes a response model with Pydantic directly. It changes no
> accepted ADR.
>
> ADR-197, on 2026-12-18, amends ADR-159 decisions 1 and 2, and ADR-006's and ADR-094's
> major-version rule for an operation no provider serves yet: an operation may reach `dev` with its
> consumer before its provider, when both owners reviewed it and the pull request links that review,
> the consumer fails safe while no provider serves it, and the pull request names the provider's
> ticket still to come. Until a provider serves it, the operation may change in place, and the pull
> request that changes it updates its consumers. The client API can't meet the conditions today. `POST /v1/solve` is the first use (#156, #198; #177 and #189 serve it later), and
> `POST /v1/evaluate` (#194, #216) may follow.
>
> ADR-198, on 2026-12-18, puts BR-138's half that belongs to the core in its domain: `TravelFactor`
> refuses a factor above 5 and `Buffer` a buffer above 100%, which amends ADR-101 point 35's "no
> upper bounds"; the optimizer's half stays with ADR-193 (#371). A search that returned nothing keeps
> its stats without the count that replays it, while a succeeded or rejected solution keeps its
> count, which amends ADR-187 decision 10's "each group is whole" for the stats (#198, V18).
>
> ADR-199, on 2026-12-19, amends ADR-051 (#189): readiness is `GET /health/readiness`, not `/ready`;
> the worker's backstop covers a solution or iteration limit too, at 60 seconds plus the grace; a
> lane that is busy, starting or replacing its worker answers 503; a worker that dies in a solve is
> replaced, and one that can't load is started again after a pause; a body over 2 MiB is refused with
> 413. It also amends ADR-131 decision 3: the worker fills the solver registry, not `create_app()`.
>
> ADR-200, on 2026-12-20, records #342's reading of Esri's agreement and accepts it. Stored
> geocodes may be shown on our own map and kept after the subscription ends, on conditions: they
> are never merged into open-licensed data such as OpenStreetMap's, never published, and shown with
> "Powered by Esri". #175's accuracy figures stay with the team. A lookup asks for two candidates,
> not three, so it costs at most two stored geocodes, and two close candidates at different places
> are ambiguous whatever their types. The account has no second sign-in factor. It amends ADR-173
> decisions 1, 2 and 9 and its cost. Real addresses still wait for Q-42.
>
> ADR-201, on 2026-12-19, follows the audit of #198 and #204. A depot's hour or a travel-time peak's
> that falls in the hour the clock skips is sent to the optimizer as the first moment after it
> (BR-139), which amends ADR-088's conversion of those two; a window chosen for a date, the default
> window (ADR-104) and a usual shift (ADR-103) are refused or skipped as before. It also records that
> ADR-170's trigger was weighed and the value-free stand-in kept, and corrects ADR-198: the contract
> doesn't refuse a value above BR-138's limits yet.
>
> ADR-202, on 2026-12-20, extends ADR-026 (#225): until #193 builds the event stream, the planning
> page reads a solve's progress every 2 seconds until the job ends, and then the plan until it takes
> the result. The time it shows between two answers stops at the limit. Nothing else polls.
>
> ADR-204, on 2026-12-20, settles how an adapter table is mapped (#165): an entity in its module's
> persistence package, its natural key as an `@IdClass`, no version where a lost update is harmless,
> and a package-private `Repository<Entity, Key>`. It extends ADR-127, ADR-173 decision 3 and ADR-125
> decision 1, and amends ADR-129 decisions 3 and 6: the geocode cache writes in Spring Data's own
> transactions, outside any service's, and keeps the first answer stored.
>
> ADR-205, on 2026-12-20, amends ADR-173 decision 1 after PR #428's review found door codes still
> reaching Esri (NFR-288). A code marker is cut up to its first word holding a digit, within 3
> words, and the digit words right after it; an apartment, floor or entrance marker keeps the one
> word after it; `דירה מספר` and its kin are markers; and a marker stuck to its number, such as
> `דירה4`, is cut. The second review corrected it on 2026-12-21, before it reached `dev`: a code
> marker also matches after one or two of the prefix letters ו, ה, ב, ל and ש (`הקוד`, `והקוד`),
> and a code marker stuck to its number takes the digit words after it (`קוד12-34`).
>
> ADR-206, on 2026-12-21, stops CI building each push to a pull request twice, once for the push
> and once for the pull request. `ci.yml` builds a branch through its pull request, and on a push
> only `dev` and `main`; the secret scan moves to `secrets.yml`, which runs on every push to every
> branch and on no pull request. It amends ADR-015's triggers, ADR-182 decision 15 and ADR-135.
>
> ADR-207, on 2026-12-21, ends the full `just check` before each commit and each push. A commit
> runs only the git hooks. A push runs `just secrets` and the checks of what it changes, which a
> table beside the finish skill maps from the changed files, and CI runs the rest. After a red
> check, only what failed or never ran and what the fix touched runs again, and `/sync-with-dev`
> runs no check.
> It amends ADR-025, ADR-033 and ADR-122.
>
> ADR-208, on 2026-12-22, clears the audit that three advisories turned red while #113 changed no
> dependency. The core takes Spring Boot 4.1.4, which brings Tomcat 11.0.30: it fixes the 9.1
> RewriteValve flaw and 18 more that affect 11.0.29, with no `tomcat.version` override for a later
> Boot update to undo. Tomcat's and Spring's request-quoting lines are read again for ADR-171. The
> phone app accepts parse5's GHSA-wp8c-jm64-5g84 and plist's GHSA-rwwr-mcmf-whxp until 2027-01-31:
> parse5 is dev-only, held on 7.x by `jest-environment-jsdom`'s `jsdom` range, and no plist in the
> lockfile holds the flawed `parseBinary`, which only plist 5.0.0 has. It extends ADR-163 and
> ADR-176.
>
> ADR-209, on 2026-12-22, clears a pillow advisory that has no fixed release yet, by removing pillow:
> research leaves out the matplotlib that PyVRP declares, which brings pillow in and which nothing
> uses until the study draws its figures.
>
> ADR-210, on 2026-12-22, removes the phone app's exception for glob's GHSA-c6wh-w8c3-cv3g: its
> range was narrowed to glob 14.0.0 to 14.0.5, which no lockfile holds. It amends ADR-176.
>
> ADR-211, on 2026-12-22, takes zod 4.6.7 in the phone app's lint tooling and removes the exception
> for zod's GHSA-mrhx-c7xc-m3w5: `@expo/cli` no longer installs zod 3, and what still asks for zod
> accepts 4. It amends ADR-095.
>
> ADR-212, on 2026-12-22, has the core read each value of a request only in the contract's form: a
> date with a time, a number for a text or a blank text for a number answers 400 `WRONG_TYPE` where it
> is. It extends ADR-073 and ADR-140 (NFR-56).
>
> ADR-213, on 2026-12-22, has a geocoding run claim at most 20 requests and gives Spring
> Boot's scheduler two threads, so a hanging geocoder never holds up the event registry's retries.
> It extends ADR-187.
>
> ADR-215, on 2026-12-22, has a refused text or phone name its field: the use case that builds the
> value names it through `RuleViolation.inField`, and the answer carries the name as `params.field`,
> which the web app's shared form reads. It extends ADR-097 and amends ADR-106 and ADR-153.
>
> ADR-216, on 2026-12-22, makes the 1 December exam's mockups the web app's design: the colours live
> in one theme file held to WCAG 2.2 AA by a test, a top bar takes the side menu's place, the
> language is switched there and the Settings page goes, each route's colour comes from one function,
> and shared pieces carry the look. A field words its refusal as it renders, since the language can
> change with a form open. It amends ADR-143 and ADR-153.
>
> ADR-217, on 2026-12-22, has the apps' client type each answer from the contract itself: openapi-fetch
> took a read-only list for an object, so every read of a list asserted its type. It amends ADR-162.
>
> ADR-220, on 2026-12-24, has the audit record of a roster change name the roster, so the trail says
> which date was changed. It extends ADR-110 and amends ADR-162.
>
> ADR-221, on 2026-12-24, has `just seed` load a day to plan through the client API, from
> `src/research`: an empty database gets a depot, vehicles, drivers, a roster, customers and orders by
> the rules every record passes. The seed isn't the demo's day. It is a tool that is never deployed, so
> it writes its requests by hand. It extends ADR-042 and ADR-219, and amends ADR-043 and ADR-159.
>
> ADR-222, on 2026-12-24, has a form that creates a record, such as the customer form, never offer
> Try again or Reload after a lost or unexpected answer: nothing stops a second send from storing the
> record twice, so the form says it may already be saved. A busy core keeps Try again. It amends
> ADR-153 and ADR-154.
>
> ADR-223, on 2026-12-25, keeps personal data out of every URL of the client API, since proxies log
> URLs and ASVS 5.0 item 14.2.1 forbids it: `searchCustomers` becomes `POST /customers/search`, with
> its text in the body, and a `POST` marked `@ReadsOnly` leaves no audit record when refused. The
> operation changes in place, since no release has it and nothing calls it. It extends ADR-070 and
> amends ADR-006, ADR-094, ADR-150, ADR-159 and ADR-212 (NFR-19, NFR-23, NFR-40).
>
> ADR-224, on 2026-12-25, has OSRM log only errors: its warning for a request it fails on prints the
> whole address, every customer's coordinates included. `just infra-check` holds the `osrm` service to
> `--verbosity ERROR`. The core's calls stay `GET` for now, and moving them to `POST` is looked at
> again before the pilot.
>
> ADR-225, on 2026-12-25, moves them: the core asks OSRM by `POST`, with the points in the body, so no
> trace, proxy or error message that records an address records a customer. `OsrmRoadSnap` does so now,
> and Planning's calls follow in #221. It extends ADR-223 and amends ADR-224, whose log settings stay
> (NFR-19).
>
> ADR-226, on 2026-12-25, keeps a crashed service's memory off its host: every service of the dev stack
> runs with a core-file limit of 1 byte, since Linux ignores 0 where it hands the dump to a program, as
> under Docker Desktop on Windows, and Java writes no crash report. It extends ADR-167 and
> ADR-224 (NFR-19).
>
> ADR-227, on 2026-12-25, has a form save at the version its values were read with. Sending the newest
> version the screen knows, as ADR-154 had it, lets a read in the background give a form a new version
> beside its old values, and its save would then overwrite someone else's change. It amends ADR-154
> (BR-76).
>
> ADR-228, on 2026-12-27, has a preview's row with a bad cell keep the text of its cells as the file has
> them, the bad one included, so the import screen shows whose row it is and what is wrong. The text is
> only shown, and goes with the preview. It amends ADR-106 and ADR-127 and extends ADR-172 (FR-420).
>
> ADR-229, on 2026-12-28, has the flagged-addresses page poll how many geocoding lookups wait: every 5
> seconds while one may end, and every minute when none waits or the day's limit is reached. It reads
> the list again before it says that none waits. It amends ADR-202, so nothing polls but a solve and
> this count (FR-64, NFR-135).
>
> ADR-230, on 2026-12-28, has the web app keep an import's confirmation in memory until the screen has
> shown its end, and upload nothing while the orders may be in already. Only the core settles a
> confirmation that got no answer, and a preview it calls gone proves nothing (FR-204, NFR-230).
>
> ADR-231, on 2026-12-28, compresses each plan's stored matrix with the JDK's Deflater rather than
> zstd, so no library is added, and finds it again by a SHA-256 of its locations' exact values. The list
> of locations stays a `jsonb` column of the adapter table, which ADR-127's rule on JSON columns,
> written of the aggregates, doesn't cover. It amends ADR-052 and ADR-127 (BR-37).
>
> ADR-232, on 2026-12-29, changes the Content Security Policy's `worker-src` from `blob:` to `'self'`.
> MapLibre starts its worker from a file on our own origin, which `blob:` refused, so the production
> build drew no map. A Playwright test in `tests/e2e` now draws it under the policy, in `just check` and
> in CI, where `e2e` is the eleventh required check. It amends ADR-069, ADR-135 and ADR-015 (NFR-55,
> NFR-209).
>
> ADR-233, on 2026-12-29, lets a table's row be a form: the roster's rows hold fields and a save each,
> with a refusal in a row under the driver's, and none takes the focus from another. It amends ADR-153,
> whose table rows had no form and whose refusals show at the top (FR-54, BR-76).
>
> ADR-234, on 2026-12-29, raises a daily solve's default limit from 45 seconds to 60, the longest
> allowed, which amends ADR-101 point 35. The planning screen no longer asks for a limit (FR-19).
>
> ADR-235, on 2026-12-29, pages the client API's first long list, every customer, by `offset` and
> `limit`, and answers whether more follow. A page may repeat or skip a row while the list changes, so an
> app drops repeats. `GET /customers` is served again, reading only two numbers, which amends ADR-223
> (FR-56).
>
> ADR-236, on 2026-12-29, keeps `@ReadsOnly` hand-written on the second `POST` that only reads,
> `findLikelyDuplicateCustomers` (FR-212), and moves both marks into the contract when ADR-068's
> `@RequiresCapability` is generated. It extends ADR-223, whose first trigger it answers (NFR-23).
>
> ADR-237, on 2026-12-29, lists every order, of every delivery date, through one `POST` read,
> `searchOrders`, paged by offset with no new index, since a new system holds far fewer orders than the
> 230,000 it was timed with. It amends ADR-235, whose paging was by query parameters, and extends ADR-236,
> with `@ReadsOnly` still by hand on this third read by `POST` (FR-421, FR-259).
>
> ADR-238, on 2026-12-29, takes eleven tools the Alpha never used out of it. JaCoCo and pytest-cov come in
> the January break, and Caffeine comes with sign-in. d3-scale with the timeline and the sortable table,
> Apache POI, `@mantine/charts`, `@hebcal/core`, Bruno, `CODEOWNERS` and import-linter in `src/research`
> come in Semester B, and Tabler Icons is dropped. It amends ADR-040 (FR-25, FR-41, FR-80, FR-107, FR-151).
>
> ADR-239, on 2026-12-29, lets a user who never set a password ask for a recovery link, and limits an
> Admin's new set-password links to 5 an hour per account. It extends ADR-036 and ADR-071 (FR-424 to
> FR-426).
>
> ADR-240, on 2026-12-31, is Proposed. If the university approves the VM asked for, it runs the course
> version there, and AWS stays the design for a company. It would amend ADR-079 and ADR-080, and it lists
> what that VM doesn't meet (NFR-28, NFR-74, NFR-128, NFR-229, NFR-251, NFR-266, NFR-273, NFR-278).
>
> ADR-241, on 2027-01-01, clears an audit that 22 new findings turned red. Eighteen take a fixed
> version inside the ranges already declared; the phone app accepts glob's GHSA-ph72-6qx5-m2gq and
> GHSA-w4g8-mp59-hhc3 until 2027-01-31, since Jest takes no fixed glob. The plist exception goes: its
> advisory now covers only plist 5.0.0. It extends ADR-163 and amends ADR-208.
>
> ADR-242, on 2027-01-01, gives one verb to one action in every component, and maps the names that
> accepted ADRs use for the functions #546 renames. It amends ADR-174 and extends ADR-120.
>
> ADR-243, on 2027-01-02, gives the web packages one list of the files no tsconfig includes, so the
> commit hook can lint several packages' files in one run. It amends ADR-161.
>
> ADR-244, on 2027-01-02, cuts a door marker alone when another marker follows it, since the code in
> `כניסה קוד 1234` still reached the geocoder (NFR-288), and adds markers such as `flat no`. It amends
> ADR-205; #595 holds the forms still to decide.
>
> The tech stack's [§22](../architecture/tech_stack.md#22-open-decisions) lists what is still open.
