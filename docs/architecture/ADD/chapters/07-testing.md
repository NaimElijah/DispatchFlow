# 7. Testing

## 7.1 How the whole system is tested

Table 7.1 lists the levels of testing that run today. Every command is a `just` recipe, a
named script at the root of the repository.

**Table 7.1.** Test levels that run today. `Built in the Alpha`

| Level | What it proves | Tool | Command |
|---|---|---|---|
| Unit | One class or function keeps its rules, with no database | JUnit, pytest, Hypothesis, Vitest, Jest | `just core-check`, `optimizer-check`, `research-check`, `web-check`, `mobile-check` |
| Architecture | Dependencies point the right way | ArchUnit, Spring Modulith, import-linter | `just core-check`, `optimizer-check` |
| Integration | The API, the SQL and the migrations work on a real database | JUnit, Testcontainers, WireMock | `just core-check` |
| Contract | Both sides of an API follow its written description (OpenAPI) | Redocly CLI, tests on its examples | `just contracts-check`, `core-check`, `optimizer-check` |
| Browser | The built web app works in a real browser | Playwright with Chromium | `just e2e-check` |
| Stack | The development system, but for map files and road routing, starts with one command and is healthy | Our own checker, Docker Compose | `just infra-check` |

A test's name says its case: Given a situation, When an action happens, Then a result
follows. An example is `GivenAQueuedJob_WhenItsSearchStarts_ThenJobNotBuildingMatrix`.

The integration tests use a real PostgreSQL in a container, a throwaway, isolated process.
The road-routing service is also real in its own tests, on a small map that we wrote by
hand. We replace what we cannot control or repeat. In the core's tests, stubs (programs
that give prepared answers) stand in for the geocoder and the optimizer. In the web app's
tests a fake answers for the core. The checks never call the real geocoder, which is paid.

Continuous integration, a server that runs the checks on every proposed change, uses these
same commands. Our rule is that a code change joins the shared branch only when they pass. It also audits the
dependencies for known vulnerabilities and scans for secrets.

These levels are decided and do not run yet: load tests, fault injection (breaking a
service on purpose), a security scan of the code and the running app, an automated
accessibility checker, a restore drill from the backups, and the usability rounds with
people. `Designed, not built yet`

## 7.2 Tests by subsystem

Tables 7.2 to 7.5 show tests chosen for an invariant (a rule that must always hold), a
failure and a boundary. The optimizer also checks that its validator, the code that judges
every plan against the business rules, accepts the best known solutions of the public
Solomon routing benchmark.

**Table 7.2.** Tests of the core. `Built in the Alpha`

| Test | Steps | Expected result | Actual result |
|---|---|---|---|
| Invariant: an order is not both served and dropped | 1. Take a running solve job. 2. Give it a result that routes one order and also drops it. | The job refuses with `OrderAlreadyInPlan`, stays unchanged and raises no event | Passed |
| Failure: one bad row in an import | 1. Upload a file with two good rows and one bad weight. 2. Confirm the preview. | Two orders are stored and two address lookups queued. The bad row is listed with its reason | Passed |
| Boundary: the solve time limit | 1. Open a plan. 2. Request a solve with 4 s or 61 s. 3. Repeat with 5 s or 60 s. | 4 and 61 are refused as too small and too large. 5 and 60 are accepted and stored | Passed |

<!-- verify: SolveJobTest#GivenADailySolutionServingAnOrderTwice_WhenTheJobSucceeds_ThenOrderAlreadyInPlan -->
<!-- verify: OrderImportControllerIT#GivenAFileWithOneBadRow_WhenConfirmed_Then200TheGoodRowsAreImportedAndTheBadRowIsListed -->
<!-- verify: PlanControllerIT#GivenALimitOf4Or61_WhenRequestSolve_Then400TooSmallOrTooLarge -->
<!-- verify: PlanControllerIT#GivenALimitOf5Or60_WhenRequestSolve_Then202AndTheJobHasThatLimit -->

**Table 7.3.** Tests of the optimizer. `Built in the Alpha`

| Test | Steps | Expected result | Actual result |
|---|---|---|---|
| Invariant: the validator catches broken rules | 1. Build crafted plans that each break known rules. 2. Validate each one. | Each is rejected and names exactly those rules. Another test fails if a rule has no such crafted plan | Passed |
| Failure: a search that hangs | 1. Start a solver process with a stand-in search. 2. Send a job that never ends. 3. Send a normal job. | The first call fails as overrun. The process is killed, and its replacement answers | Passed |
| Boundary: a load at a vehicle's capacity | 1. Solve 0.1 + 0.2 kg for a 0.3 kg vehicle. 2. Solve 1.001 kg for a 1 kg vehicle. | The first is served, despite binary rounding. The second is dropped for capacity | Passed |

<!-- verify: test_violation_catalogue#test_given_a_crafted_violation_when_validated_then_exactly_its_rules_reported -->
<!-- verify: test_violation_catalogue#test_given_the_catalogue_when_listed_then_every_daily_rule_has_a_case -->
<!-- verify: test_lanes#test_given_a_job_past_its_deadline_when_it_passes_then_it_overran_and_a_new_worker_takes_the_next -->
<!-- verify: test_solver#test_given_a_load_exactly_on_capacity_when_solved_then_served -->
<!-- verify: test_solver#test_given_a_load_a_gram_over_capacity_when_solved_then_dropped_for_capacity -->

**Table 7.4.** Tests of the web app, with a fake core. `Built in the Alpha`

| Test | Steps | Expected result | Actual result |
|---|---|---|---|
| Invariant: one solve at a time from a screen | 1. Open a draft plan. 2. Press *Plan routes* twice at once. | One request is sent. The button shows that it is busy | Passed |
| Failure: the connection drops | 1. Upload a file. 2. Confirm while the connection fails. 3. Press *Try again*. | The preview stays, and the second try reports 59 imported orders | Passed |
| Boundary: a preview lasts one hour | 1. Upload a file. 2. Move the test clock to 59 minutes. 3. Let one minute pass. | "One minute left", then "expired". Confirm is gone and upload is offered | Passed |

<!-- verify: RequestSolve.test#GivenTwoPressesWithNoPause_WhenSolving_ThenOneSolveIsSentAndTheButtonSaysItIsBusy -->
<!-- verify: ConfirmStep.test#GivenALostConnection_WhenConfirmed_ThenThePreviewStaysAndTryAgainSendsItAgain -->
<!-- verify: ConfirmStep.test#GivenOneMinuteLeft_WhenAMinutePasses_ThenTheScreenSaysThePreviewExpired -->

The browser tests run the production build of the web app and answer its calls themselves.
They cover the map and placing a location, not a whole day of work.

**Table 7.5.** Browser tests. `Built in the Alpha`

| Test | Steps | Expected result | Actual result |
|---|---|---|---|
| Keyboard only: place a location | 1. Open a customer with no location. 2. Choose on the map, press an arrow key, use the centre, save. | One save is sent with the new point, and the security policy is not violated | Passed |
| Invariant: nothing is asked of another site | 1. Serve the app under its Content Security Policy. 2. Open the planning screen. | The map is drawn, and every request goes to our own server | Passed |
| Failure: a refused save on a laptop screen | 1. Use a 1366×650 window and a long list. 2. Click a point and save. The server refuses it. | *Save* and *Cancel* stay in sight, and the map does not move | Passed |

<!-- verify: place-location.spec#GivenOnlyTheKeyboard_WhenPlacingALocation_ThenThePutCarriesTheMapCentre -->
<!-- verify: map-under-csp.spec#GivenTheProductionBuildUnderThePolicy_WhenTheMapLoads_ThenEveryRequestStaysOnOurOrigin -->
<!-- verify: place-location.spec#GivenALongListOnALaptop_WhenTheSaveIsRefused_ThenSaveAndCancelStayInSightAndTheMapStays -->

Table 7.6 gives the totals of the runs of 31 December 2026 and 1 January 2027, on commit `472633ca`, on a laptop
with 4 cores and 16 GB of memory. The research suite tests the generator of synthetic days and the script that
loads one.

**Table 7.6.** Totals of the test suites. `Built in the Alpha`

| Suite | Tests | Passed | Failed |
|---|---|---|---|
| Core, unit and architecture | 7,097 | 7,097 | 0 |
| Core, integration | 1,622 | 1,622 | 0 |
| Optimizer | 1,243 | 1,243 | 0 |
| Web app and its shared packages | 1,924 | 1,924 | 0 (*) |
| Browser | 18 | 18 | 0 |
| Phone app (only its heading exists) | 1 | 1 | 0 |
| Research | 322 | 322 | 0 |

Five of the web app's tests check that our setup reports a careless test, and pass when it does. (*) One web test is unstable: a page's second calendar sometimes opens too late for it. It failed in the first of
our two full runs and in 3 of 7 runs alone, and the table shows the second full run.

**The whole system.** No automated test drives all the parts together yet; the planned one plays the demo's script in a
browser. Table 7.7 gives two runs made by hand on the same laptop: the demo's day through the screens, with an
imitation of the geocoder, and three synthetic days of full size through the optimizer.

**Table 7.7.** Two runs of the system by hand. `Built in the Alpha`

| Test | Steps | Expected result | Actual result |
|---|---|---|---|
| The demo's day, with 60 orders and 5 vehicles | 1. Import the file, in which one row has a bad priority. 2. Confirm. 3. Open the plan and press *Plan routes*. | 59 orders are imported and the bad row is named. The one order heavier than any vehicle is dropped | 59 imported, row 15 named. 58 planned on 5 routes, 81.3 km, every rule kept. 1 dropped |
| A full-size day, the ARD's third success criterion | Solve 200 orders with 15 vehicles, on Be'er Sheva's real road times, with a limit of 45 s and then of 60 s. Repeat for three days | Every order is planned within the limit, and no rule is broken | All 200 planned on each day, in at most 44.8 s. With 60 s the distance and the driving time were the same |

We can't say yet how good these routes are: the comparison with a simple plan isn't built. The ARD's fourth criterion,
how often the geocoder finds an address, was measured once with the real service, whose terms don't let us publish
the figures.

## 7.3 The non-functional requirements of the ARD

The ARD has 41 non-functional requirements. Tables 7.8 to 7.11 hold 36 of them. The other 5
depend on the server and are in Table 7.12. The ARD measures speed on a day of
200 stops and 15 routes, at the 95th percentile (95 of 100 samples are at least this fast),
over at least 100 samples. In the status column, the label says whether the part under test
exists.

**Table 7.8.** Performance.

| ID | Demand | How we test it | Status |
|---|---|---|---|
| NFR-06 | A solve ends within its limit: 5 to 60 s, 60 by default (the ARD said 45) | Limits outside the range are refused. A process past limit plus grace is stopped. A full-size day: Table 7.7 | `Built in the Alpha` `PlanningValuesTest`, `PlanControllerIT`, `test_lanes` |
| NFR-57 | Travel times for 200 stops within 5 s | Time the road-routing service's table 100 times, for 216 places: the 200 stops, and room for the depots | `Built in the Alpha` Met on our laptop, for Be'er Sheva: 0.36 s at the 95th percentile. To repeat on the server, for all of Israel |
| NFR-10, NFR-59 | Under 1% of requests fail; 95% of those that do not solve answer in 500 ms | k6, a load tool, 10 minutes: 15 phones (a position per 30 s, a report per 2 min), 5 web sessions (live stream, a reload per minute). Fail: server error or over 2 s | `Designed, not built yet` Needs reports and the live stream |
| NFR-07 | Re-optimization preview in 30 s | Time request to screen over 100 simulated disruptions | `Designed, not built yet` |
| NFR-08 | Checks after a manual edit in 500 ms | Playwright times edit to warning | `Designed, not built yet` |
| NFR-09, NFR-180 | Reports on the map in 5 s; alerts in 30 s, or 60 s after a phone reconnects | k6 compares send and receive times on the event stream; checklist on a real phone | `Designed, not built yet` |
| NFR-61 | Phone shows the last route in 3 s, even offline | Time the app's opening on a real phone, online and offline | `Designed, not built yet` |

**Table 7.9.** Reliability.

| ID | Demand | How we test it | Status |
|---|---|---|---|
| NFR-12 | A queued solve survives a restart | Kill the core while one solve runs and one waits, start it again, follow the waiting one | `Built in the Alpha` Met in part: it survives and is taken at once, but fails if the optimizer is still searching for the killed one |
| NFR-12 | A solve cut off by a restart fails cleanly | Kill the core during a solve, restart, expect *interrupted* | `Designed, not built yet` |
| NFR-64 | An acknowledged report survives a crash | Kill a service just after the answer, then read the report | `Designed, not built yet` |
| NFR-65 | A resent report counts once | Send one report twice, expect one outcome | `Designed, not built yet` Domain rule: `DeliveryReportsTest` |
| NFR-42 | Work goes on if optimizer, road routing or geocoder is down | Toxiproxy, a fault tool, cuts each one; then publish, report, hand over, cancel | `Designed, not built yet` Today only a failed solve: `RunSolveJobTest` |
| NFR-189, NFR-190 | An SMS outage blocks nothing; a message is dropped after 15 minutes and sent at most once | WireMock makes the provider fail, stall and answer twice | `Designed, not built yet` Domain rule: `StopMessagesSendingTest` |

**Table 7.10.** Safety and security.

| ID | Demand | How we test it | Status |
|---|---|---|---|
| NFR-01 | Every request needs a token; roles are checked | Call every operation with no token and with each role | `Designed, not built yet` A stand-in signs in every call today. Role table: `CapabilityMatrixTest` |
| NFR-86 | A token lasts 15 minutes; revoking ends access at once | With a test clock, call at 14 and 16 minutes, and after revoking | `Designed, not built yet` Session rules: `SessionLifecycleTest` |
| NFR-35 | 10 failed sign-ins per 15 minutes; no account lock | The 11th is refused; another source address still gets in | `Designed, not built yet` |
| NFR-36 | Salted hashes; 8 characters; no common password | Read the stored value; try 7 characters and a common password | `Designed, not built yet` Domain rule: `NewPasswordTest` |
| NFR-38 | Proofs only for permitted roles | Fetch a proof as each role and signed out | `Designed, not built yet` |
| NFR-39 | Phone storage is encrypted; office users' data is not stored | Checklist: inspect phone and browser storage, then sign out | `Designed, not built yet` |
| NFR-30 | Location only while a route is in progress | Drive a test route; check what is stored before, during and after | `Designed, not built yet` Domain rule: `RouteRunTest` |
| NFR-19 | No personal data in logs | Log marked values, assert that no line holds them | `Built in the Alpha` `LogScrubberTest`, `test_logs`, `test_trace` |
| NFR-192 | Only signed calls from the SMS provider | Send no, a wrong and a right signature | `Designed, not built yet` |
| NFR-193 | Messages are kept for 90 days | Move the clock past 90 days, run the purge, look | `Designed, not built yet` |

**Table 7.11.** Portability, usability and availability.

| ID | Demand | How we test it | Status |
|---|---|---|---|
| NFR-16 | Server side starts with one Compose command | `just infra-check`: Linux only, without map tiles and road routing | `Built in the Alpha` Test runs today |
| NFR-15, NFR-132 | Both apps serve all roles; phone app on iOS and Android, one codebase | One script per role on each app and system | `Designed, not built yet` |
| NFR-67 | Current and previous Chrome and Edge, 1366×768 up; Firefox and Safari best effort | Run the demo script by hand in each; automated tests use Chromium only | `Built in the Alpha` Test planned |
| NFR-27 | Every screen in Hebrew, right to left, and English | Both languages hold the same text keys; screens are tested in Hebrew | `Built in the Alpha` Web only: `resources.test.ts`, `PlanningScreen.test.tsx` |
| NFR-69 | Errors say what happened and what to do, without codes | Each refusal code has a text and a next step in both languages | `Built in the Alpha` Web only: `problems.test.ts`, `ProblemMessage.test.tsx` |
| NFR-46 | WCAG 2.2 level AA, the web accessibility standard | Today: colour contrast, keyboard use. Planned: axe (automated checker) and a screen-reader audit | `Built in the Alpha` Part: `themeContrast.test.ts`, `place-location.spec.ts` |
| NFR-79 | Dispatcher and driver guides, Hebrew and English | A new user plans a day after reading the guide | `Designed, not built yet` |
| NFR-45, NFR-71 | Phone: no action while driving, thumb reach, contrast 7:1, targets 48 dp, large fonts | Measure contrast and targets; device checklist at the largest font | `Designed, not built yet` |
| NFR-66 | Without map tiles, routes and stops are still listed, with a notice | Block the tiles in a browser test; look for the lists and the notice | `Designed, not built yet` The notice is missing |

[Hosting part: the requirements that depend on the server](../hosting-aws/nfr-tests.md)

Of the 36, six have a test or checker that runs today, some for only part of the demand. Two
are measured for this document, and 28 are plans; eight of those already have a test of the rule behind them.

Our testing is weakest between the parts: no automated test drives the web app, the core,
the optimizer and road routing together. No load test, fault test, security scan or
accessibility checker runs, and no study round with users has run yet. If the core is killed
during a solve, nothing in the code ends that job yet, so its plan stays in the solving state.
