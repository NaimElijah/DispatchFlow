# The 1 December 2026 deck, explained

A study guide to [`DispatchFlow_Meeting_1Dec.pptx`](DispatchFlow_Meeting_1Dec.pptx): every slide, every
term, number and technology on it, why we chose each one, and the questions the mentor is likely to
ask, with answers. It is for the four of us, to read before the oral exam on the ARD and the Alpha
proposal on 1 December 2026.

It is a dated snapshot, like the deck: written on 29 November 2026 against `dev` at `6fbede39`,
updated on 30 November for the revised deck, and never kept current after the exam. The exam is on
the ARD as submitted
([`DispatchFlow_ARD.pdf`](../../requirements/ARD/DispatchFlow_ARD.pdf)); where the repository has
moved on since, the guide says both. Row IDs, ADR statuses and issue states are as of `6fbede39`,
and are not repointed when rows split later. What the 30 November revision added (issue states,
counts) was read that day, on `dev` at `6a80efd7`, whose code is the same.

## Contents

- [How to use this guide](#how-to-use-this-guide) · [Who presents which slide](#who-presents-which-slide) · [How the deck was built](#how-the-deck-was-built)
- [Changed since the ARD](#changed-since-the-ard): read this first
- Part 1, the requirements: slides [1](#slide-1--dispatchflow-title-slide) · [2](#slide-2--today-two-parts) · [3](#slide-3--requirements-ard) · [4](#slide-4--context-one-system-its-people-a-few-outside-services) · [5](#slide-5--your-requests-from-10-november-now-in-the-ard) · [6](#slide-6--similar-systems-and-what-we-add) · [7](#slide-7--goals-plan-the-day-in-minutes-keep-it-valid-all-day) · [8](#slide-8--big-picture-input-processing-output) · [9](#slide-9--actors-and-the-14-use-cases) · [10](#slide-10--sample-input-and-output-ard-appendix-a) · [11](#slide-11--uc-05-loading-the-days-orders) · [12](#slide-12--uc-06-planning-the-day) · [13](#slide-13--uc-08-a-drivers-day-on-the-road) · [14](#slide-14--main-functional-requirements) · [15](#slide-15--main-non-functional-requirements) · [16](#slide-16--risks-and-how-we-handle-them)
- Part 2, the Alpha: slides [17](#slide-17--the-alpha-version) · [18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver) · [19](#slide-19--progress-so-far) · [20](#slide-20--first-gui--the-planning-workspace) · [21](#slide-21--first-gui--loading-the-days-orders) · [22](#slide-22--first-gui--fixing-a-doubtful-address) · [23](#slide-23--first-gui--the-fleet-for-a-date) · [24](#slide-24--first-gui--if-time-allows-the-driver) · [25](#slide-25--first-gui--if-time-allows-reports) · [26](#slide-26--challenges-and-how-we-meet-them) · [27](#slide-27--gantt-to-the-semesters-end) · [28](#slide-28--gantt-to-the-end-of-the-project-june-2027) · [29](#slide-29--what-we-need-from-you-today)
- [Technologies](#technologies) · [Concepts](#concepts) · [Course terms](#course-terms)
- [Open questions for the team](#open-questions-for-the-team)

## How to use this guide

- **Read [Changed since the ARD](#changed-since-the-ard) first.** Those are the places where the
  deck, the ARD and the repository say different things, and where a question can catch us out.
- Each slide has five parts: what is on it, word by word, why we chose it, the speaker notes
  explained, and the questions the mentor may ask, with answers we can say aloud.
- Technologies and cross-cutting ideas are explained once, in [Technologies](#technologies),
  [Concepts](#concepts) and [Course terms](#course-terms). A slide links to them.
- Every fact carries its source in brackets: a section of the ARD (ARD §1.3), a requirement row
  (FR-17), an ADR (ADR-032), a section of `tech_stack.md` (TS §7) or an issue (#134).
- Where no document records why we chose something, the guide says **No recorded reason** and
  leaves an *Open question* line. [Open questions for the team](#open-questions-for-the-team)
  gathers them: settle each one before the exam, because "we don't know why" is the worst answer
  to give.

## Who presents which slide

Presenters follow ticket ownership: whoever owns the work presents its slide. The notes of each
slide name its presenter.

| Slides | Topic | Presenter |
|---|---|---|
| 1–2 | Title, agenda | Naim |
| 3 | Part 1 cover, the problem | Moshe |
| 4–5 | Context, the mentor's four requests | Shai |
| 6 | Similar systems, and what we add | Naim |
| 7 | Goals | Moshe |
| 8 | Big picture | Naim |
| 9–11 | Actors and use cases, sample input and output, UC-05 | Bentzion |
| 12 | UC-06 | Naim |
| 13 | UC-08 | Shai |
| 14 | Main functional requirements | Bentzion |
| 15 | Main non-functional requirements | Moshe |
| 16 | Risks | By risk: R1 the team; R2 Naim; R3, R7 Shai; R6 Bentzion; R4, R5 Moshe |
| 17–18 | Part 2 cover, the Alpha scope | Naim |
| 19–20 | Progress so far, the planning workspace | Naim |
| 21 | Loading the day's orders | Bentzion |
| 22–23 | Fixing a doubtful address, the fleet for a date | Shai |
| 24 | The driver | Bentzion |
| 25 | Reports | Moshe |
| 26 | Challenges | By risk, as slide 16 |
| 27–29 | Both Gantt charts, the ask | Naim |

## How the deck was built

These choices shape the slides themselves, and explain why some slides look sparse. The first group
was decided on 29 November, while the deck was built; the second on 30 November, when the deck was
revised.

| Choice | What it means |
|---|---|
| Short phrases on the slides, the detail in the speaker notes | The mentor prefers slides that are not heavy with text. Everything we need to say is in the notes, and this guide explains the notes. |
| Part 1 follows the ARD's own order | Slide 2's notes give the reason: we can jump to any section the mentor asks about. |
| No slide for the problem itself | The problem slide was dropped in the last revision. The problem statement (ARD §1.1) is in slide 3's notes: say it there. |
| The look of the 10 November deck, the team logo from `docs/brand/` | The title slide, the two part covers and the closing slide are dark, in the logo's navy; the content slides are light. |
| An orange **new** badge on slide 4, "UC-14 added after 10 November" on slide 9 | They mark what entered the ARD because of the mentor's requests on 10 November: the Recipient actor, the SMS provider, and UC-14. |
| A star (★) on slide 18 | It marks the mentor's own requests from 10 November, so the mentor sees where each one lands in the scope. |
| The risk table's Owner column names areas, not people | The areas are Team, Planning, Data and Optimizer. The notes name who presents each risk. |
| The six "First GUI ·" slides are design mockups, and each says so | No planning screen runs end to end yet: that is the Alpha. |
| Both Gantt charts are native PowerPoint shapes | Chosen on 29 November over pictures exported from Mermaid charts. |
| The deck ends on "What we need from you today" | Slide 29's notes: end on the two decisions, and if the mentor changes the scope, write it down in the meeting and update the Gantt the same day. |
| Footer "DispatchFlow · ARD and Alpha · 01/12/2026", and a slide number | The slide numbers let anyone name a slide when asking about it. |

Decided on 30 November:

| Choice | What it means |
|---|---|
| A slide on similar systems (slide 6) | On 10 November the mentor asked what already exists. The slide compares seven systems that do what DispatchFlow does, from the vendors' own pages read on 30 November, with DispatchFlow as the last row. Hebrew and data in Israel are columns, but not ours alone: LionWheel has a ✓ for Hebrew and "mostly" for data in Israel. The last four columns are what none of the seven advertises. Navigation apps and solver libraries are not on it, because they are not similar systems. |
| No time per part | Slide 2 and the two part covers no longer say how long each part takes. |
| Seven risks, not ten, numbered R1 to R7 (slides 16 and 26) | The ARD's R6, R8 and R9 are off the slides, and the seven left are numbered in order. R1 to R5 keep the ARD's numbers; the slides' R6 (privacy law) is the ARD's R7, and the slides' R7 (running costs) is the ARD's R10, widened from SMS to every running cost. Slide 16's notes give this mapping. |
| Challenges grouped as Project, Technical, and Law and money (slide 26) | The seven risks of slide 16, merged into one slide and regrouped. Neither slide names people. |
| No demo slide | The slide with the demo and its five success criteria was removed. Both are still ARD §5.2; slide 18's section here explains them. |
| "Progress so far" shows three blocks done and three in progress, and no counts (slide 19) | Done: the design and architecture, the dev stack and the automated tests. The domain layer, the database mapping and the optimizer core are shown as work in progress. The first API calls, the map tiles and the web shell are not on the slide. |
| No freeze on the semester Gantt (slide 27) | The freeze band and the amber "past the freeze" bars are gone; every planned bar is navy. The legend's green now reads "passed": time already passed. |
| "Show client" on 24 December (slide 27) | It replaces "First solve (R8)": a client walk-through five days before the 29 December hackathon, as slide 29 asks. |

## Changed since the ARD

The deck was built from the ARD (dated 12 November, submitted 15 November), and the repository has
moved on since. In the places below, a slide, its notes, the ARD and the repository say different
things. Each was checked against the files on 29 November. Know these before the exam: the mentor
examines the ARD, but may ask about anything the deck shows.

### Speaker notes to correct before the exam

These notes say something the sources do not support. Say the corrected version.

| Slide | The note says | The sources say | Say instead |
|---|---|---|---|
| 12, 15 | `requirements.md` has "since widened" NFR-06 from 5–45 s to 5–60 s, under ADR-002. | NFR-06 has said 5 to 60 s since the first commit of `requirements.md` on 26 October. No ADR widened it: the ARD narrowed it to 5–45 s (ARD FR-19, NFR-06). The default is 45 s in both (FR-19); it moved from 30 s to 45 s on 11 November to match the ARD (Q-21). The core accepts 5 to 60. | "The ARD commits to a limit between 5 and 45 seconds, 45 by default. Our requirements allow up to 60; the default is 45 either way." |
| 8 | The solver port exists "so our own solver can replace it". | Solvers are registered and chosen by name for each solve (ADR-004). Our own solver runs beside OR-Tools, for the study; OR-Tools stays the product's solver (ADR-005, ARD R5). | "Behind one solver port, so our own solver can run beside OR-Tools, chosen by name for each solve." |
| 12 | FR-63 lists the known problems before a solve. | In the ARD and the repository alike, FR-63 flags doubtful addresses only. The ARD's source for the list of known problems (customers without coordinates, vehicles without drivers, orders larger than every vehicle) is UC-06 step 2. In the repository it is FR-141, FR-230 and FR-231, all Should; it never stops the solve (FR-231). | Cite UC-06 step 2 for the known problems, and FR-63 for the address flags. |
| 11, 14 | FR-10 is "all or nothing, every invalid row listed". | That is true of the ARD's FR-10. In `requirements.md`, FR-10 is only "import from CSV"; every row checked is FR-203, and nothing imported is FR-204. | In the exam, the ARD's FR-10 is right. If asked about the repository, name FR-203 and FR-204. |
| 10 | B-204's reason: "time window, would delay a more important stop" (ARD Table A.2 says the same). | In the system's words (FR-223), *time window* means no vehicle can arrive before the window ends, as in FR-144's example "window ends at 09:00; the earliest arrival is 09:20". An order that fits alone but loses its place to more important orders is *displaced*. B-204 is described as displaced. | In the exam, the ARD's wording stands. If asked which reason the system would give, say *displaced*: "it fits on its own, but serving it would make a more important delivery late." |
| 20 | A dropped order comes with "the fact behind it", citing FR-18. | FR-18 gives the reason. The fact behind it ("weighs 450 kg; the largest vehicle carries 400 kg") is FR-144, a Should. | "FR-18 gives every drop its reason; FR-144 adds the fact behind it." |
| 15 | Every constraint is measured at p95 over at least 100 samples. | The ARD states it once, in §4.1.1 (performance). In the repository, NFR-181 holds the measuring rule and lists only the latency rows (NFR-08, NFR-09, NFR-57 to NFR-61, NFR-109, NFR-180). NFR-06 is a limit, and NFR-29 is measured per month. | Say p95 for the latency cards (30 s, 500 ms, 5 s); the solve limit is a ceiling, and downtime is a monthly share. |
| 16, 26 | R4: "Hourly travel times plus a buffer". | Three travel buckets by time of day, not hours: morning peak 07:00–09:30 and evening peak 15:30–18:30 at a factor of 1.3, off-peak at 1.0, plus a buffer (FR-321, FR-322, ADR-048). The ARD says "by time of day". | "Travel times by time of day, in three travel buckets, plus a safety buffer." |
| 20 | "Hebrew is the default language." | The web app opens in English and switches to Hebrew in its settings; "Hebrew first" was rejected on 25 November (ADR-143). The mockup's language switch in the header was rejected too: language is a setting (ADR-143, FR-124). Every screen exists in both languages (NFR-27). | "Every screen is in Hebrew, right to left, and in English; the language is a setting." |
| 23 | "Or copied from yesterday." | No requirement, ADR or issue records copying a roster. What is planned fills a date from each driver's defaults and weekly shifts (FR-54, FR-189, ADR-103, #226); `FillDayRoster` is declared but not built yet. FR-62 copies orders, not rosters. | "The plan is one button that fills the date from each driver's defaults." |
| 5 | SMS costs NIS 275 to 680 a month with VAT (ARD §4.2.1). | ADR-031 estimated ₪350 to ₪870 before VAT. NFR-254 now says ₪550 to ₪850 with VAT, at 150 deliveries a day. The SMS half of the costs risk's early warning (the slides' R7, the ARD's R10) is a bill above NIS 680 with VAT, and both newer estimates reach above it. Slide 16's notes give both figures. | Quote the ARD's figure if asked about the ARD; know that the later estimate is higher, and that the costs risk's trigger (the slides' R7, the ARD's R10) needs updating. |

### The Alpha scope: the deck and the roadmap disagree

- **Slide 18 and ARD §5.2** put sign-in with three roles, publishing with driver reports and a
  signature as proof, and the summary against the baseline under "If time allows". The five
  tickets agree: #126, #127, #117, #138 and #242 are all marked *(stretch)*.
- **`docs/roadmap.md`** commits the same items: milestone M5 (7–20 December) builds publishing,
  the browser driver screens with a signature, and the daily summary, and the Alpha definition
  (§4.2) ends with the summary.
- **What to say:** the deck is our proposal, and the mentor sets the Alpha's scope at this meeting
  (roadmap §4.2). The Gantt chart (slide 27) is why we propose those items as "if time allows".
  After the meeting the roadmap follows whatever the mentor decides.

### The demo: the ARD and the roadmap disagree

- **No slide shows the demo any more:** the slide with the demo and its five success criteria was
  removed on 30 November. Both are still in ARD §5.2, which the mentor examines; slide 18's
  section here lists them: [The demo and its success criteria](#the-demo-and-its-success-criteria-ard-52-no-longer-on-a-slide).
- **The ARD** demos about 60 orders on 5 vehicles from one depot (#179 agrees).
- **Roadmap §4.3** scripts 200 orders, 12 vehicles, 12 drivers and two depots, and goes on to
  publishing, a driver's reports and the summary. The roadmap was left for a later update.
- "60 orders, 5 vehicles" means 60 orders, planned onto 5 vehicles. The vehicles are entered by
  form; the Alpha imports no vehicles (ARD Table 5.2).

### GovMap: the trigger for the fallback has fired

- **What the deck says:** GovMap geocodes, with Nominatim as the fallback (slide 4); R3's early
  warning fired (slides 16, 26); slide 29 asks whether geocoding stays in the Alpha. The ARD's demo
  criterion 4 tests GovMap on 100 addresses (ARD §5.2).
- **What we found on 27 November (#153):** GovMap's terms forbid commercial use, building a database
  from its content, and combining it with other sources, without MAPI's prior written approval. Its
  documented API runs only in a browser, with a key bound to an approved domain. We wrote to MAPI on
  27 November. No GovMap token has been requested.
- **What the ADRs already decide:** if the terms forbid keeping GovMap's coordinates or showing them
  on our map, self-hosted Nominatim replaces GovMap behind the same port (ADR-085). ADR-139, which
  brought geocoding into the Alpha, says that when #153 finds this, ADR-085's fallback applies and
  a new ADR records the change. That ADR is not on `dev` yet.
- **What to say:** "GovMap's terms, as written, don't let us store or show its results without
  MAPI's approval, which we asked for on 27 November. Our decision already covers this: Nominatim
  replaces GovMap behind the same port. In a test on 992 cleaned addresses it found 81%, but placed
  some confidently in the wrong city, so the adapter checks the city and flags street-level
  matches." Criterion 4 then measures Nominatim's match rate on the same 100 addresses.

### The schedule runs past the hackathon and the demo

- Slide 27 no longer marks a freeze, and every planned bar is navy, but the bars themselves did not
  change. Every lane ends after the 29 December hackathon (Bentzion 30 December, Shai 4 January,
  Naim 16 January, Moshe 19 January), and three bars end after the demo line of 12 January: #123
  the planning screen, #133 route lines on the map and #137 the demo day.
- **"Show client" on 24 December** is a client walk-through, as slide 29 asks ("before 29/12"). By
  the chart, the forms for the fleet, customers and orders (#114, #115, #129), the map (#128),
  dragging a location (#131), OR-Tools solving inside the optimizer (#134) and OSRM travel times
  (#136) end by then. The CSV import (#116, 30 December), geocoding (#130, 4 January), solving from
  the app (#122, 11 January) and the planning screen (#123, 16 January) do not. So on 24 December a
  client sees the data entry and the map, not yet a plan solved in the app.
- The computed first end-to-end solve is about 4 January (#204). Issues #113 and #120 still say
  "before 15 December".
- **What to say:** "At four working days a week, our plan is tight. That is why we ask you to
  confirm a narrow committed scope today, and why we review real dates against the plan on
  12 January (R2)."

### Risks: the deck shows seven of the ARD's ten

- **Off the slides since 30 November:** the ARD's R6 (phones stop tracking), R8 (integration slips)
  and R9 (offline reports lost or doubled). They are still in ARD Table 5.1, which the mentor
  examines; slide 16's section here gives them as the ARD states them.
- **The slides number their seven risks R1 to R7, so two numbers differ from the ARD's.**

  | On the slides | Risk | In ARD Table 5.1 |
  |---|---|---|
  | R1 to R5 | No company, scope, geocoding, arrival times, our solver | R1 to R5 |
  | R6 | Privacy law | R7 |
  | R7 | Costs: SMS, hosting, services | R10, "SMS cost, spam law" |

  Slide 16's notes give the same mapping. If the mentor says "your R6 is not my R6", the answer is
  this table.
- **The costs risk is wider on the slides than in the ARD.** The ARD's R10 is "SMS costs more than
  the company will pay, or the spam law limits the rating request". The slides' R7 is every running
  cost: SMS, hosting and other services, owned by the Team. The spam-law half still stands in ARD
  §4.3.
- **Hosting has grown since the ARD.** ARD §4.2.1 prices a `t3a.large` at about NIS 275 a month
  with VAT. ADR-078 chose a `t3a.xlarge`, about ₪520 to ₪530 a month with VAT, against a ₪550 cap
  (NFR-52) with a budget alert at 90%. Slide 16's notes give the ADR-078 figure.
- **What to say if asked "where are the ARD's R6, R8 and R9?":** "They are in the ARD, Table 5.1,
  with their mitigations and early warnings; the slide shows seven of the ten, numbered in order."
  No document records why these three were dropped: see [The ARD's other three risks](#the-ards-other-three-risks).
- **The ARD's R8 and slide 19 disagree.** The ARD's R8 mitigation in Table 5.1 says "The core's domain
  layer is complete, with its rules tested, and its application layer exists as a skeleton". Slide
  19 shows the domain layer as in progress. The mentor has the ARD open and may set the two side
  by side.
  *Open question — how do we answer if the mentor asks which is true?*

### Technology changes against ARD Table 4.1

| ARD Table 4.1 says | Now | Since |
|---|---|---|
| Java 21 for the core | Java 25 | ADR-038, dated 13 November, two days before the ARD was submitted; the build moved on 22 November (#100) |
| jOOQ for database access | JPA, with the mapping on the domain classes | ADR-126, 23 November. jOOQ was a decision, never code: the core's `pom.xml` has carried JPA since the scaffold of 30 October, so nothing was rewritten |
| npm for the web app | pnpm; the phone app stays on npm until its milestone | ADR-039 |
| A `t3a.large` server, 2 vCPU and 8 GB (ARD §4.2.1) | A `t3a.xlarge`, 4 vCPU and 16 GB | ADR-078 |

Slide 19's notes name only the first two. If asked "what else changed", the last two are the
answer.

### What "done" and "in progress" mean on slide 19

- **Done, the design and architecture:** decided and written down in the repository: the
  requirements (`docs/requirements/requirements.md`), the tech stack
  (`docs/architecture/tech_stack.md`), the domain design
  (`docs/architecture/domain_layer/domain_layer_design.md`), the description of the system as built
  (`docs/architecture/architecture.md`) and 162 ADRs. The ADD, the course's design document, is not
  written yet: it is due on 5 January (#124) and will set this design out. If asked "where is the
  design document?", that is the answer.
- **Done, the dev stack:** `just dev` starts PostgreSQL, the core, the optimizer, the web app and
  the map tiles, after a one-time `.env` and tile download. OSRM and the fake GovMap have not
  joined it yet.
- **Done, the automated tests:** CI runs every part's checks on every pull request, the same checks
  `just check` runs locally.
- **In progress, the domain layer:** the modules and their rules are being built. Spring Modulith
  (ADR-040) is not a dependency yet; architecture tests check the module boundaries today. Every
  adapter for an outside service (GovMap, OSRM, the optimizer, email, SMS, push) is an empty
  package so far.
- **In progress, the database:** the JPA mapping on the domain classes (ADR-126) and the Flyway
  migrations.
- **In progress, the optimizer core:** the validator, the objective and the drop reasons. OR-Tools
  is not yet a dependency, and its adapter is not written (#134).
- **Not on the slide since 30 November:** the first API calls (opening a plan and requesting a
  solve, served from generated code, #312), the map tiles (Be'er Sheva's tiles are built and served
  by our own server, #309, but no map draws them yet) and the web shell (in English and Hebrew,
  ADR-143). If asked, say what they are; they are steps toward the Alpha, not features a user can
  run.
- No planning feature runs end to end yet: that is the Alpha.

### Smaller differences

- Slide 10's column names (`ref`, `kg`, `litres`, `min`, `door`) are the ARD's draft headings. The
  import template's real names were fixed on 14 November (ADR-086), for example `weight_kg`,
  `volume_l`, `service_min`, `leave_at_door`.
- Slide 9's notes say UC-05, UC-06 and UC-08 are detailed next. The ARD details five use cases in
  full: UC-05, UC-06, UC-07, UC-08 and UC-10.
- Slide 18's notes call "customers and orders by form" our one addition. FR-08 and FR-09 were
  already Musts in the ARD's chapter 3; the addition is to the Alpha's Table 5.2, decided on
  23 November (#115).
- Slide 21's notes say the fleet screen is not shown; slide 23 shows it.
- The mockups say "Van" (slide 23) and "pin" (slide 22). Both are on the domain document's list of
  words not used: say *vehicle* and *hand-placed location*.
- Slide 5 presents proof of delivery as the mentor's fourth request of 10 November. PR #44 records all
  four, this one included: it made FR-30 a Must and added FR-367 and FR-368. ADR-031 and ADR-032 record
  only the messages and leave at the door.
- Slide 13's notes cite FR-69 and FR-70 for reports "sent once, in order". That is right against the
  ARD, whose FR-70 says the reports are sent "in order and each only once". The repository has since
  split it: "once" is BR-28 and NFR-65, "in order" is FR-247.
- Goal 4 measures 10 comparable days, but a staged pilot lasts five working days (FR-407).
- The ARD's cover calls the repository private. It has been public since 23 November.
- Goal 5's targets (within 5% at 60 s, within 1% at 5 s) were decided on 4 November but are "not
  yet agreed with the academic advisor" (Q-29, Q-30, ADR-091). Nobody has signed them off yet.

## Slide 1 — DispatchFlow (title slide)

**Presenter:** Naim · **Part:** 1 (opens the whole meeting)

### What is on the slide

Dark navy background, no page number, no footer.

- **Left:** the DispatchFlow logo lockup: an icon (one square node that fans out into three round
  nodes, drawn in orange and white), the word "Dispatch" in white and "Flow" in orange, and the
  small spaced caps "DELIVERY OPTIMIZATION" under it. The lockups are in
  [`docs/brand/`](../../brand/).
- **Right:** a dashed amber line that joins six circles: the first is filled amber, the other five
  are white with an amber rim. Inferred: it is decoration that draws a delivery route (a depot, then
  stops). Nothing in the repo or the notes says what it means, so do not present it as a diagram.
- **Two lines under the logo:** "Daily route planning and live re-planning for delivery fleets" and
  "Oral exam on the ARD · The Alpha version".
- **Bottom:** "Naim Elijah · Shai Manor · Bentzion Hadad · Moshe Klein", and in grey "Project in
  Software Engineering · BGU · 1 December 2026 · Mentor: Avi Segal".

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| DispatchFlow | The product: it plans which vehicle delivers which order, and in what order, and keeps the plan valid during the day. | Notes of slide 1; ARD Abstract |
| Delivery optimization | The logo's descriptor. It is the brand line, not a requirement. | `docs/brand/` lockups |
| Daily route planning | Each day the Dispatcher loads the orders and the system decides which vehicle delivers which order and in what sequence, so that every delivery starts inside its window, no vehicle is overloaded, every route fits its Driver's shift, and driving is as low as possible. | ARD Abstract and §1.3; FR-15 to FR-19 (ARD numbering); UC-06 |
| Live re-planning | During the day, after a disruption (a late Driver, a breakdown, a new order), the Dispatcher asks for a repair of the rest of the day, sees a preview of what changes for each Driver, and accepts or declines it. The domain document's word for this is *re-optimization* (not "re-opt"); the deck and the ARD cover use "re-planning" in plain speech. Only a person starts one, never the system. | ARD Abstract, FR-35, FR-36; UC-10; [domain document §17](../../architecture/domain_layer/domain_layer_design.md#17-ubiquitous-language); ADR-090 (cut: re-optimization without a Dispatcher) |
| Delivery fleets | The customers of the idea: businesses that deliver with their own vehicles and Drivers. The product itself serves **one** company per installation, with at most 15 vehicles and 200 stops a plan. | ARD §1.1, §4.3; [ADR-024](../../ADRs/ADR-024-one-delivery-company-no-multi-tenancy.md); NFR-04, NFR-05; Q-90 |
| Oral exam on the ARD | The 1 December meeting of the course: "Oral exam on the ARD, graded per student (15%)". Each of the four is graded alone, so each must answer on every slide. | [Roadmap §1](../../roadmap.md#1-the-course-calendar) |
| ARD | Application Requirements Document: the document the team submitted by the end of Sun 15 Nov 2026. Its cover is dated 12 November 2026. See [ARD, ADD and ADRs](#ard-add-and-adrs). | Roadmap §1; ARD cover |
| The Alpha version | The first runnable slice of the product (a proof of concept). The course says the team sets it **with the mentor at this meeting**. See [Alpha, Version 1.0 and "if time allows"](#alpha-version-10-and-if-time-allows). | Roadmap §1 and §4.2; ARD §5.2 |
| Naim Elijah · Shai Manor · Bentzion Hadad · Moshe Klein | The four team members, in the order the ARD cover lists them. | ARD cover |
| Project in Software Engineering | The course. Its number on the ARD cover is 373.1.4401, in the Software Engineering Program of the Faculty of Computer and Information Science. | ARD cover |
| BGU | Ben-Gurion University of the Negev. | ARD cover |
| 1 December 2026 | A Tuesday: the oral-exam meeting ("Tue 1 Dec"). | Roadmap §1 |
| Mentor: Avi Segal | The **seminar mentor**. In the ARD he is a stakeholder with the say "Approves" on the requirements; his interest is "course requirements, scope and quality; reviews the requirements from the client's point of view until the company is identified". The ARD's "professional mentor (client)" is the delivery company, not yet identified (risk R1). | ARD cover, Table 1.1, R1 |
| Footer on later slides: "DispatchFlow · ARD and Alpha · 01/12/2026" and a number | The same line and the slide number appear on every content slide. The title slide and the two dividers (slides 3 and 17) have neither. | Slide renders |

### Why we chose this

Nothing here is a design decision. Three choices are worth knowing:

- **The tagline is the ARD's own.** "Daily route planning and live re-planning for delivery fleets"
  is the ARD cover's subtitle and was the title line of the 10 November presentation too. Keeping it
  means the mentor sees the same words he approved the ARD under (ARD cover;
  `docs/presentations/10Nov/`).
- **One meeting, two grades of work.** The syllabus, as the roadmap records it, asks for the oral
  exam on the ARD, "one or two slides per topic: the Alpha version, set with the mentor at this
  meeting; each challenge and how the project solves it; a Gantt chart to the end of the project,
  detailed to the end of the semester" ([roadmap §1](../../roadmap.md#1-the-course-calendar)). The
  syllabus itself is not in the repository; the roadmap is the only record of it.
  `Open question — is the syllabus text available to quote if Avi asks what exactly it requires of the slides?`
- **The Alpha is proposed, not fixed.** [Roadmap §4.2](../../roadmap.md#42-alpha-definition) ends:
  "The mentor sets the final scope on 1 December." ADR-139 even records that GovMap geocoding was
  brought into the Alpha "without waiting for the mentor's scope decision of 1 December"
  ([ADR-139](../../ADRs/ADR-139-govmap-geocoding-comes-into-the-alpha.md)). So Part 2 is a
  proposal for Avi to approve or change.

### The speaker notes, explained

- **"One sentence: DispatchFlow plans which vehicle delivers which order, and in what order, and
  keeps that plan valid during the day."** It matches the ARD Abstract. "Keeps it valid" is the
  validator (goal 1) plus live re-planning (goal 3); see slide 7.
- **"Introduce the four of us."** Names and the order of the ARD cover. The notes of later slides name
  who presents what: Naim (1, 2, 6, 8), Moshe (3, 7), Shai (4, 5).
- **"Today has two parts: the oral exam on the ARD, then the Alpha version."** The two cards of
  slide 2. The notes give no time for either part, and neither does the roadmap, so do not quote
  one. `Open question — how long is the meeting, and how long does each part have? No document in the repository says.`
- **"The ARD we submitted on 15 November is open on the laptop."** The course deadline was the end of
  Sun 15 Nov ([roadmap §1](../../roadmap.md#1-the-course-calendar)). The PDF is committed in the repo
  as `docs/requirements/ARD/DispatchFlow_ARD.pdf` (commit "commit the updated ARD (#87)", 15 Nov
  2026). The ARD cover says 12 November: the cover date is the writing date, 15 November is the
  submission date. Say "submitted on 15 November" and do not correct the cover.

### Questions Avi may ask

**Q:** What do you mean by "live re-planning"? Does the system re-plan by itself?
**A:** No. A Dispatcher marks a vehicle or Driver unavailable, or adds an order, asks for a
re-optimization, sees a preview of what changes for each Driver, and accepts or declines it. A
declined or failed re-optimization changes nothing (FR-35, FR-36, ARD §3.3). Starting one without a
Dispatcher is a deliberate cut ([ADR-090](../../ADRs/ADR-090-scope-cuts-for-the-first-release.md)).

**Q:** Why "delivery fleets" when you build for one company?
**A:** The problem is every small fleet's; the product is built for one company, and that company is
not yet named (risk R1). One installation serves one company, so there is no sign-up and no tenant
isolation ([ADR-024](../../ADRs/ADR-024-one-delivery-company-no-multi-tenancy.md)). A second company
would be a reopening of that ADR.

**Q:** Who is your client, and where is the "professional mentor"?
**A:** The ARD says the delivery company is not yet identified (R1). The team contacts businesses every
week, interviews at least one Dispatcher with a fixed script, and runs a staged pilot on synthetic
data if no company is confirmed (ARD R1, FR-407). R1's early warning is "no interview by the week-7
meeting (01/12/2026)": that is this meeting. `Open question — has any company or dispatcher been interviewed or confirmed since 15 November? Avi will expect an answer to R1 today.`

**Q:** Why is the Alpha not already fixed, if you have started building it?
**A:** The syllabus says the Alpha is set with the mentor at this meeting
([roadmap §1](../../roadmap.md#1-the-course-calendar), [§4.2](../../roadmap.md#42-alpha-definition)).
The team started the walking skeleton from the ARD's §5.2 scope so that the Alpha date (hackathon,
29 December) stays reachable, and treats Part 2 as a proposal that Avi can change.

**Q:** Does the ARD the repo holds match the one you submitted?
**A:** The PDF in `docs/requirements/ARD/` is the submitted one. Since then the repo has moved on in
a few places (for example the solve limit range, the SMS cost estimate, the geocoder); the notes of
slides 4, 5 and 7 say which. `docs/presentations/` keeps dated snapshots only.

---

## Slide 2 — Today: two parts

**Presenter:** Naim · **Part:** 1 and 2 (agenda)

### What is on the slide

Two rounded cards side by side, each with a numbered circle, a title and a list of bullets: six in
card 1, five in card 2. Neither card gives a time. Footer "DispatchFlow · ARD and Alpha ·
01/12/2026" and the number 2.

| | Card 1 (grey-blue card, dark-blue circle "1") | Card 2 (cream card, amber circle "2") |
|---|---|---|
| Title | Requirements (ARD) | The Alpha version |
| Bullets | Context and goals · Your requests from 10 Nov · Similar systems, what we add · Actors and use cases · Requirements · Risks | Alpha scope · Progress so far, first GUI · Challenges · Gantt · Our ask |

Colour carries meaning only as a label: blue is the ARD part, amber is the Alpha part. Amber is also
the accent used for the "new" badges and the step numbers on slides 4 and 5.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Requirements (ARD) | The oral exam proper: the ARD is the subject. | Roadmap §1 |
| Context and goals | ARD §1.1 to §1.3 (problem, context, vision and goals): slides 3, 4, 7, 8. | ARD §1 |
| Your requests from 10 Nov | The four things Avi asked for at the 10 November presentation. It is **not** an ARD section; the deck puts it right after the context because the requests changed the context (a new actor, a new outside service). | Slide 5; ADR-031, ADR-032 |
| Similar systems, what we add | Systems that already do what DispatchFlow does (plan delivery routes for a whole fleet, with time windows), compared in one table, and the four things DispatchFlow adds to them. It is **not** an ARD section either: the ARD's §1.1 says only that "commercial route planners exist, but enterprise planners are often too expensive and too complex for these businesses", and names none. The mentor asked "what already exists" on 10 November; no document in the repo records that request. Slide 6. | Notes of slide 6; ARD §1.1; [slide 6](#slide-6--similar-systems-and-what-we-add) |
| Actors and use cases | ARD §2: Table 2.1 (actors), Table 2.2 and Figure 2.1 (14 use cases). | ARD §2.1, §2.2 |
| Requirements | ARD §3 (functional) and §4 (non-functional). | ARD §3, §4 |
| Risks | ARD §5.1, the risk register (the ARD's R1 to R10). Slide 16 shows seven of the ten, numbered 1 to 7 on the slide: R1 to R5 are the ARD's R1 to R5; the slide's R6 (privacy law) is the ARD's R7; the slide's R7 (running costs) is the ARD's R10. The ARD's R6, R8 and R9 are not on the slide. See the mapping on slide 16. | ARD §5.1, Table 5.1; slide 16 |
| Alpha scope | What the Alpha contains: the narrow slice the team commits to deliver (slide 18). The demo and its five success criteria are no longer a slide; they remain in the ARD. | ARD §5.2; roadmap §4 |
| Progress so far, first GUI | Where the work stands (slide 19) and the first screens (slides 20 to 25). | Roadmap §2.2 (M0) |
| Challenges | "Each challenge and how the project solves it": a syllabus item. | Roadmap §1 |
| Gantt | "A Gantt chart to the end of the project, detailed to the end of the semester": a syllabus item. | Roadmap §1 |
| Our ask | What the team needs from Avi: approval of the Alpha scope. | Roadmap §4.2 |

### Why we chose this

- **Part 1 follows the ARD's own order**, "so we can jump to any section you ask about" (notes). The
  ARD's chapters are 1 Introduction, 2 Usage scenarios, 3 Functional requirements, 4 Non-functional
  requirements, 5 Risks and the Alpha plan; the bullets of card 1 follow that order, with the
  10 November requests and the similar systems inserted after the context. **No recorded reason** for
  putting the similar systems right after the requests. Inferred: the mentor asked for both on
  10 November (notes of slides 5 and 6).
  `Open question — is that the reason the similar systems sit before the use cases?`
- **Part 2 mirrors the syllabus items** for this meeting (the Alpha, the challenges, the Gantt), plus
  "Progress so far" and "Our ask". Source: [roadmap §1](../../roadmap.md#1-the-course-calendar).
- **Each presents the slides of their own tickets** (notes). All four present in Part 1:
  Bentzion has slides 9 to 11 and 14. Each team member is graded alone, so be
  ready to answer on any slide.

### The speaker notes, explained

- **"Part 1 follows the ARD's own order, so we can jump to any section you ask about."** The ARD is
  open on the laptop (slide 1 notes). Know the section numbers: 1.1 problem, 1.2 context, 1.3 vision
  and goals, 1.4 stakeholders, 1.5 software context, 2.1 actors, 2.2 use cases, 2.3 special usage
  considerations, 3 FRs in four groups (3.1 to 3.4), 3.5 the functions over one day, 4 NFRs, 5.1
  risks, 5.2 the Alpha, Appendices A (formats) and B (glossary).
- **"Part 2 is our proposal for the Alpha, which the syllabus says we set with you at this meeting."**
  See slide 1.

### Questions Avi may ask

**Q:** There are 29 slides; how do you get through them?
**A:** Part 1 is six topics and Part 2 five. The notes carry the detail, and the ARD is open for any
section Avi wants to jump to. The deck gives no time for either part, so we do not promise one.
`Open question — how long is the meeting, which slides are skipped or run at speed if time is short, and who decides?`

**Q:** Why are "Your requests from 10 Nov" in Part 1 and not a section of the ARD?
**A:** Because they were the mentor's own requests and they changed the ARD: all four are in the ARD
submitted on 15 November (a new actor, use case UC-14, section 3.3, and the ARD's R10 in its
Table 5.1, SMS cost and the spam law). The slide shows where each landed (notes of slide 5).

**Q:** Why are "Similar systems, what we add" in Part 1, and is it in the ARD?
**A:** It is not an ARD section. The ARD says only that commercial route planners exist, but
enterprise planners are often too expensive and too complex for these businesses (§1.1), and names
none. You asked on 10 November what already exists, so
slide 6 answers it from the vendors' own pages: one table of systems that do what DispatchFlow does,
and what DispatchFlow adds. The detail is in the
[slide 6 section](#slide-6--similar-systems-and-what-we-add).

**Q:** Why do you present in the ARD's order and not the order of the product?
**A:** The exam is on the ARD, so the order of the ARD lets Avi jump to any section. The product's own
order is in ARD §3.5 and Figure 3.2 (one delivery day).

---

## Slide 3 — Requirements (ARD)

**Presenter:** Moshe · **Part:** 1 (divider)

### What is on the slide

A dark navy divider with no footer: the title "Requirements (ARD)", then "Part 1", "Context, your
requests, similar systems, use cases, requirements and risks", and the four names at the bottom. The
slide has no content of its own; its **notes** carry the problem statement of ARD §1.1.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Part 1 | The first of the two parts on slide 2: the oral exam on the ARD. It carries no time. | Slide 2 |
| Context, your requests, similar systems, use cases, requirements and risks | The six bullets of slide 2's card 1, in one line; "goals" is folded into "context". | Slide 2 |

### Why we chose this

A divider is a pacing device: it marks the start of the exam proper and gives Moshe a place to state
the problem before the context slide. No decision to record.

### The speaker notes, explained

The notes are the problem statement of ARD §1.1. Say it in this order.

**1. "Delivery fleets still plan routes by hand, in a spreadsheet or the dispatcher's head."** ARD §1.1:
many fleets plan the last leg "by hand: in a spreadsheet, on a whiteboard, or in the dispatcher's
head". *Last-mile delivery* is "the final leg from a business's depot to its customers' doors, and
usually the costliest part of delivery". The ARD gives no source for "usually the costliest": say it
as the ARD's framing, not as a measured fact. `Open question — is there a source for "last mile is usually the costliest part of delivery"? Avi may ask.`
The 10 November deck gave the examples "pharmacies, florists, bakeries, local couriers"
(`docs/presentations/10Nov/`, slide 2); ARD R1 lists the same kinds of business as the ones the team
contacts.

**2. The three costs of manual planning (ARD §1.1).**

| Cost | What it means in practice |
|---|---|
| Extra kilometres and overtime | Routes built by intuition drive more than an optimized plan would. |
| Missed delivery windows | A customer's promised time is broken, often without anyone noticing in time. |
| It cannot adapt | "When a vehicle breaks down at 10:00, the plan is rebuilt by phone calls and guesswork, and the dispatcher has no view of where the drivers are." |

These three costs are qualitative in the ARD. They become measurable goals on slide 7: goal 2 (time to
plan), goal 3 (time to repair), goal 4 (at least 10% fewer kilometres and driver-hours in a pilot).

**3. "Commercial route planners exist, but enterprise planners are often too expensive and too
complex for these businesses" (ARD §1.1).** The ARD names no product, and the repo holds no
comparison. Slide 6 now gives one, read from the vendors' own pages on 30 November 2026
([slide 6](#slide-6--similar-systems-and-what-we-add)). It only partly supports "too
expensive": Onfleet starts at $619 a month and Bringg sells by quote only, but
the cheapest public prices it lists are low (Routific free up to 100 orders a month, LionWheel from
$29 a month), and the slide argues from four things we add (its last four columns), not from price. So say "the ARD states
the claim; slide 6 shows what exists and what it lacks", not "all of them are too expensive".
DispatchFlow is free to the company, which pays only its own running costs (hosting and, once
messages are on, SMS) (ARD §1.4).

**4. VRPTW and NP-hard.** The formal problem is the Vehicle Routing Problem with Time Windows
(ARD §1.1, glossary): assign customers to vehicles and order each route so that every visit starts
inside its time window and no capacity is exceeded, at minimum cost. Full explanation:
[VRPTW and NP-hard](#vrptw-and-np-hard). In short:

- *NP-hard* means no method is known that finds the best plan quickly for every input, and (unless
  P = NP, which nobody has proved) none exists. As the number of stops grows, the number of possible
  plans grows far faster than any computer can enumerate. This definition is standard theory, not
  from the repo; the ARD's own wording is "no known method finds the best plan quickly for every
  input" (notes).
- It has "decades of research literature and standard benchmark sets (Solomon; Gehring-Homberger)"
  (ARD §1.1): see [Solomon benchmarks](#solomon-benchmarks).
- Real operations add what textbooks skip: capacity in **both weight and volume**, driver shifts,
  priorities between orders, Hebrew addresses that must become coordinates, travel times that vary by
  hour, and a plan that must be **repaired during the day** without reshuffling every route
  (ARD §1.1; ADR-061 for weight and volume; ADR-048 for time-of-day travel times).
- Repairing a plan after a disruption is the *dynamic* variant of the problem and "it is where our
  research will focus" (ARD §1.1; [ADR-005](../../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md)).

**5. "So the solver finds a very good plan within a time limit, and a separate validator checks it."**
This is the design consequence, in two parts.

- **A solver with a time limit.** Because the best plan cannot be guaranteed in reasonable time, the
  solve is an *anytime* search: it runs until a limit and returns the best plan it found. The
  Dispatcher sets the limit; default 45 seconds (FR-19; Q-21). The ARD says 5 to 45 seconds
  (NFR-06); the repo's NFR-06 says 5 to 60 seconds. See [Changed since the ARD](#changed-since-the-ard).
  The limit covers the search, not building the travel-time matrix (NFR-06).
- **A separate validator.** A heuristic search can return a plan that breaks a rule, and two solvers
  model some terms differently, so a solver's own report of its result cannot be trusted. One
  independent checker, the *feasibility validator*, judges every solution before it is saved or
  shown, and names the broken rule (ARD §1.3 goal 1; FR-17; BR-15; BR-42;
  [ADR-004](../../ADRs/ADR-004-pluggable-solver-port.md), "One judge"; ADR-044). See
  [The feasibility validator](#the-feasibility-validator).

### Questions Avi may ask

**Q:** Why not compute the optimal plan?
**A:** The problem is NP-hard, so for 200 stops and 15 routes no method guarantees the best plan in the
seconds a Dispatcher can wait (ARD §1.1; NFR-05). The repo records no comparison against an exact
method: ADR-005 compares OR-Tools with our own metaheuristic, not with an exact solver. The standard
answer, general knowledge not from the repo, is that exact methods stop being practical well below
200 stops with windows, capacities and shifts. `Open question — was an exact method (for example a MIP or CP-SAT model) considered, and why was it rejected? No ADR records it.`

**Q:** Then how do you know a plan is "very good"?
**A:** Two ways. Every plan is compared with a simple nearest-neighbour baseline (FR-39), and in the
pilot kilometres and driver-hours must be at least 10% below the company's manual routes (NFR-32). The
research study compares our solver with OR-Tools on the Solomon instances (NFR-24). So "very good" is
measured, not claimed; but the pilot number is a target, not a result yet.

**Q:** Why a separate validator? Is it not double work?
**A:** It is a deliberate second check. It is independent of the algorithm that produced the plan, it
is the same for every solver, so "no solver grades its own work", and it is the single definition of
feasibility reused for manual edits, the publishing re-check and research scoring (BR-42; ADR-044).
It is tested on its own (NFR-80), accepts published best-known Solomon solutions (NFR-167) and rejects
a catalogue of crafted violations (NFR-169).

**Q:** What happens if the solver finds nothing in time?
**A:** If some orders do not fit, the solve still returns a plan and drops lower-priority orders, each
with a reason (FR-18). If a solver fails, the solve fails loudly and names the solver; no other solver
is tried silently ([ADR-004](../../ADRs/ADR-004-pluggable-solver-port.md)). A solution the validator
rejects fails the solve and lists the broken rules (ARD FR-17).

**Q:** The three costs are claims. Where is the evidence that manual planning costs that much?
**A:** Not in the ARD: §1.1 states them as the problem, and no measurement exists yet. The team's
evidence will be the pilot's comparison with the company's manual routes (NFR-32) or, in a staged
pilot, with the baseline plan (NFR-250). Say so plainly.

---

## Slide 4 — Context: one system, its people, a few outside services

**Presenter:** Shai · **Part:** 1

### What is on the slide

A context diagram (ARD Figure 1.1, redrawn): one tall navy box in the middle labelled "DispatchFlow /
one system for one company", with a grey box on each side joined to it by a thin line.

- **Left column, top to bottom:** Admin ("users, settings, the study") · Dispatcher ("web app + phone
  app") · Driver ("web app + phone app") · Recipient ("SMS only, no app", amber badge **new**) ·
  CSV / Excel files ("orders, customers").
- **Right column, top to bottom:** Geocoding: GovMap ("Nominatim as the fallback") · OpenStreetMap +
  OSRM ("Israel road network, travel times") · Map tiles ("Protomaps, served by us") · Waze / Google
  Maps ("navigation hand-off") · Phone notifications ("route alerts") · Email sender ("set-password
  links") · SMS provider ("messages and replies", amber badge **new**).

The lines carry no arrowheads and no labels: the slide shows who and what DispatchFlow exchanges data
with, not the direction. This is a C4 "system context" view (one box, people and outside systems
around it). ARD Figure 1.1 draws the same picture with the data exchanged on each line.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| one system for one company | One installation serves one delivery company. No tenants, no sign-up. | ARD §1.2, §4.3; [ADR-024](../../ADRs/ADR-024-one-delivery-company-no-multi-tenancy.md); see [One company, no multi-tenancy](#one-company-no-multi-tenancy) |
| Admin | The company's owner or office manager: manages users and company settings and can do everything a Dispatcher can. "The study" is the team's solver study, run from a configuration file with an Admin account. | ARD Table 2.1 |
| Dispatcher | Plans and runs the day, usually from the web app on a desktop; also uses the phone app. | ARD Table 2.1; [ADR-035](../../ADRs/ADR-035-both-apps-serve-every-role.md) |
| Driver | On the road with a phone; uses the phone app, and can also open the web app. | ARD Table 2.1 |
| web app + phone app | Both apps serve every role. The phone app is Semester B work (M10): the Alpha is web only. | ADR-035; [roadmap §2.3](../../roadmap.md#23-semester-b-track) |
| Recipient | The person who receives a delivery. Uses no app, gets SMS, can reply with a rating (1 to 10), a comment, or a word that stops the messages. | ARD Table 2.1; FR-49, FR-357, FR-363 |
| **new** (amber badge) | "New since 10 November": the Recipient and the SMS provider were added after the 10 November presentation, because of Avi's request that day. The 10 November context slide showed three users (Admin, Dispatcher, Driver) and no Recipient or SMS provider (`docs/presentations/10Nov/`, slide 3). See "What 'new' means" below. | Notes; ADR-031 |
| CSV / Excel files | Orders and customers arrive by form or as files exported from the company's existing tools. Alpha: UTF-8 CSV only; Excel and Windows-1255 files come at M7. | ARD §1.2; [roadmap §4.1](../../roadmap.md#41-whats-in-what-waits) |
| Geocoding: GovMap | Turns an address into coordinates. Israel's government map service. See [GovMap](#govmap). | ARD §1.2; [ADR-085](../../ADRs/ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md) |
| Nominatim as the fallback | A self-hosted open-source geocoder on OpenStreetMap data, put behind the same `Geocoder` port if GovMap's terms forbid storing or showing its coordinates. See [Nominatim](#nominatim). | ADR-085 |
| OpenStreetMap + OSRM | OpenStreetMap supplies the road network (Geofabrik's Israel extract, refreshed monthly); OSRM computes driving times from it. See [OSRM and OpenStreetMap](#osrm-and-openstreetmap). | ARD §1.2; TS §9 |
| Map tiles: Protomaps, served by us | The pictures the map is drawn from; a Protomaps extract of Israel in one file, served from our own server. See [Protomaps and MapLibre](#protomaps-and-maplibre). | ARD §1.2; [ADR-084](../../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md) |
| Waze / Google Maps: navigation hand-off | DispatchFlow gives a stop's coordinates to the Driver's map app, which does the turn-by-turn. See [Waze and Google Maps](#waze-and-google-maps). | ARD §1.2; FR-28, FR-325 |
| Phone notifications: route alerts | The phone's push service (through Expo) wakes the phone app in the background: "route ready" and "route changed" to Drivers, alerts to Admins and Dispatchers. A push carries no personal data. See [Push notifications](#push-notifications). | ARD Table 2.1; ADR-026, ADR-083; NFR-218 |
| Email sender: set-password links | Delivers the one-time links with which people set and recover a password, plus email-change links and notices to Admins. See [Email sender](#email-sender). | ARD Table 2.1; [ADR-036](../../ADRs/ADR-036-one-account-per-person-signed-in-by-email.md) |
| SMS provider: messages and replies | Sends DispatchFlow's messages to Recipients and passes their replies back. See [SMS provider](#sms-provider). | ARD Table 2.1; [ADR-031](../../ADRs/ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md) |

### Why we chose this

**The shape: one system, people on one side, services on the other.** A context diagram shows the
boundary of the system and everything that crosses it. Putting the people on the left and the
outside services on the right keeps the diagram readable with sixteen boxes. It is the ARD's Figure 1.1
(ARD §1.2).

**Why each thing is outside DispatchFlow.** The ARD says: "Outside services provide what DispatchFlow
does not provide" (ARD §1.2). The pattern is the same for each: building it would be a project of its
own, and a mature service or open dataset already does it. In the architecture each is behind a port
in the core, so a provider can change without touching the domain
([ADR-001](../../ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md);
[DDD and hexagonal architecture](#ddd-and-hexagonal-architecture)).

#### One system for one company

- **Choice:** one deployment serves one delivery company. No organization or tenant entity, no
  company key on any table, no public sign-up (the first Admin is created by a step on the server)
  ([ADR-024](../../ADRs/ADR-024-one-delivery-company-no-multi-tenancy.md)).
- **Reason:** "DispatchFlow is made for a single customer, one delivery company", decided on
  2026-11-03; nothing in the code had a tenant concept yet, so it was the cheapest moment
  (ADR-024 Context). No second customer exists.
- **Alternatives rejected:** keep multi-tenancy for a possible second customer, and keep a company
  key on every table with one company in it. Both lost because every query, test and sign-up flow
  would carry the cost until a second company exists (ADR-024).
- **What it costs:** tenant isolation no longer backs up the role checks, so FR-03, NFR-85 and BR-02
  carry all access control and NFR-176 must prove them; a second company needs its own deployment or a
  migration; the limits of 15 vehicles and 200 stops were set for small businesses (ADR-024).
- **Revisit when:** a second delivery company wants DispatchFlow, or the company's own structure needs
  separation such as branches (ADR-024).

#### What "new" means on two boxes

The two **new** badges mark what came from Avi's four requests of 10 November. ADR-031 and ADR-032
are both dated 2026-11-10; the ARD was updated the same day (`git` history of
`docs/requirements/ARD/DispatchFlow_ARD.pdf`: "update the ARD and the presentations", 10 Nov) and
submitted on 15 November. The Recipient is a new **actor** (ARD Table 2.1, UC-14) and the SMS
provider is a new **outside service**.

Inferred: the badge means "not on the slide you saw on 10 November". By that test the **email
sender** is also new on this slide (the 10 November context slide did not show it) but carries no
badge. It was not new to the requirements: ADR-030 (2026-11-04) already had Admins and Dispatchers
recover passwords by email, and ADR-036 (2026-11-11) extended it to everyone. If Avi asks why only two
boxes are badged, say the badges mark the ones that came from his requests.

#### Geocoding: why GovMap, and why Nominatim behind it

- **Choice:** GovMap through the `Geocoder` port, with self-hosted Nominatim replacing it behind the
  same port only if GovMap's terms fail (ADR-085, decided 2026-11-13; amended by ADR-121 and
  ADR-139).
- **Reasons recorded:** Google forbids showing its results on a non-Google map and limits cached
  coordinates to 30 days; Mapbox's standard results must appear on a Mapbox map and cannot be stored;
  HERE limits storage to 30 days without a paid licence (ADR-085 Context; TS §9). The data must stay
  in Israel (NFR-209) and TS §13 lists GovMap as holding it there. A failed terms check changes one
  adapter and one container, not the domain, because the port stays the same (ADR-085).
- **No recorded reason for GovMap over Nominatim as the first choice.** ADR-085 says "No reason was
  given for preferring GovMap to Nominatim". It records only that self-hosted Nominatim first "needs a
  container and about 2 GB of the VM" and stays as the fallback.
  `Open question — why GovMap first and not self-hosted Nominatim first? (The likely answer is address quality for Hebrew, but no document says so.)`
- **Alternatives rejected:** Google, Mapbox, HERE (terms, above); a test of providers against each
  other, which was planned (Q-02) and dropped when GovMap was chosen, so the accuracy test now measures
  GovMap alone (ADR-085).
- **Revisit when:** GovMap's terms forbid keeping or showing its coordinates; its limit is below 1,000
  lookups a day (NFR-135) or its price does not fit the cap; the accuracy test shows it missing
  addresses that Nominatim would place; GovMap changes its terms (ADR-085).
- **This trigger has fired.** Read this before the exam. Issue #153 (the terms spike, still open)
  found on 2026-11-27 that, as GovMap's terms stand, storing and caching its coordinates and showing
  them on our own map need MAPI's prior written approval, and its documented API runs only in a
  browser with a domain-bound key. MAPI was asked in writing on 2026-11-27. A Proposed ADR that puts
  Nominatim in GovMap's place behind the same port, with GovMap returning only if MAPI approves in
  writing, is waiting for the team's review. A Nominatim test on 992 cleaned addresses from the Bank of Israel's list of 1,114
  public bank branches found 81% and matched the building for 43%. ADR-139 (2026-11-25) had already brought GovMap into the Alpha
  with a WireMock fake by default. The fallback is therefore not hypothetical any more: the ARD's R3
  early warning ("GovMap's terms forbid storing or showing its coordinates") has occurred.
  `Open question — what is the current decision on GovMap versus Nominatim, and has MAPI answered? Say it before Avi asks.`

#### OSRM and OpenStreetMap over a paid routing API

- **Choice:** OSRM 26.x (official image), car profile, contraction hierarchies, on Geofabrik's Israel
  and Palestine OpenStreetMap extract refreshed monthly (TS §9). The `table` call gives the
  travel-time matrix between all stops (NFR-57); `route` gives the shapes for the map (FR-24).
- **Reasons recorded:** "the fastest open-source matrix queries: a 216-point table in well under
  NFR-57's 5 s"; free and current data; one file feeds routing and the service area (TS §9).
- **Alternatives rejected (TS §9):** **Valhalla** (time-dependent and truck costing, but slower
  matrices; reconsider only if vehicle-type road limits, FR-118, are built); **GraphHopper** (its fast
  matrix is part of the paid service, not the open-source engine); **hosted matrix APIs** (Google,
  Mapbox, HERE): "priced per element, about 47,000 per solve, and the data leaves Israel". Inferred
  arithmetic: 216 × 216 = 46,656 elements.
- **Limits you must state:** travel times come from the road network with time-of-day factors and a
  safety buffer, **not live traffic** (ARD §4.3; [ADR-048](../../ADRs/ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md);
  non-goal). Risk R4 is the consequence.
- **No dedicated ADR.** The OSRM choice is recorded in the tech stack (TS §9), not in an ADR.
  `Open question — is an ADR for OSRM wanted before the ADD, given the project rule that tool choices are recorded as ADRs?`
- **Revisit when:** no trigger is recorded except Valhalla's condition above (TS §9).

#### Map tiles: Protomaps, served by us

- **Choice:** both apps draw maps with MapLibre from a Protomaps basemap extract of Israel, one PMTiles
  file served by our own Caddy server; Hebrew labels; fonts self-hosted; OpenStreetMap attribution shown
  ([ADR-084](../../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md), 2026-11-13;
  NFR-18).
- **Reasons:** tiles stay in Israel (NFR-209); "one static file, no tile server, no vendor"; Google's
  and Mapbox's terms tie results to their own maps (ADR-084; TS §9).
- **Alternatives rejected:** Leaflet (DOM markers struggle at 200 stops and 15 routes), OpenLayers (no
  React Native counterpart), Mapbox GL JS (licence and tokens), Google Maps (terms, data leaves
  Israel), `react-native-maps`, OpenMapTiles with `tileserver-gl` (another running service), hosted
  tiles such as MapTiler or Stadia (a vendor, limits, requests leave Israel) (ADR-084).
- **Alpha detail:** in the Alpha, `just data` cuts the tiles from a pinned Protomaps build, checked by
  hash ([ADR-158](../../ADRs/ADR-158-the-alphas-tiles-come-from-a-pinned-protomaps-build-checked-by-hash.md),
  2026-11-28). The Alpha's tiles cover Be'er Sheva only (roadmap §2.2, M3; TS §9).
- **Revisit when:** 30 frames a second is missed at 200 stops and 15 routes; Hebrew labels fail on real
  phones; the map library cannot follow an Expo upgrade; serving the file through Caddy is slow
  (ADR-084).

#### Waze / Google Maps: a navigation hand-off, not in-app turn-by-turn

- **Choice:** one **Navigate** button per stop that opens Waze or Google Maps with the stop's stored
  coordinates, so a corrected location is honoured (FR-28, FR-325; TS §11 gives the two link formats).
- **Reasons:** "Drivers already use them; links need no SDK" (TS §11). The alternative, turn-by-turn
  inside the app, is "a large build for what Waze already does" (TS §11). Providing turn-by-turn is a
  stated non-goal: "Both apps hand off to Waze or Google Maps" (requirements, Non-goals).
- **What it costs:** an accepted exception to hosting in Israel: the link carries the stop's
  coordinates only, never a name, phone or address text, and opens only when the Driver taps Navigate;
  once the map app is open it receives the Driver's live position as the map app's own use of the
  phone's location ([ADR-077](../../ADRs/ADR-077-push-builds-and-app-stores-are-accepted-exceptions-to-hosting-in-israel.md);
  NFR-271). Legal advice (Q-42) must check it before the pilot handles real data.
- **Revisit when:** no trigger is recorded for the non-goal. ADR-077's triggers apply to the exception:
  legal advice forbids it, or the company refuses it.
- **When it is built:** the phone app is Semester B (M10); the Alpha has no Navigate button.

#### Phone notifications: Expo's push service

- **Choice:** Expo's push service reaches phones through APNs and FCM. Admin and Dispatcher alerts
  arrive on the event stream while the app is open and by push in the background
  ([ADR-026](../../ADRs/ADR-026-server-sent-events-and-push-for-live-updates.md),
  [ADR-083](../../ADRs/ADR-083-admins-and-dispatchers-get-alerts-by-stream-and-push-in-the-phone-app.md),
  2026-11-13). A background app has no open connection, so a stream alone cannot reach it (ADR-083).
- **Rule:** a push says only that something changed; the app fetches the details with its own token
  (NFR-218).
- **Cost:** it is one of four accepted exceptions to hosting in Israel, decided 2026-11-14
  (ADR-077). APNs and FCM are outside Israel.
- **Alternative rejected:** calling FCM and APNs directly (two providers to configure; it would not avoid
  the exception because both are outside Israel) (ADR-077; TS §11).
- **Revisit when:** legal advice says tokens may not leave Israel; a feature needs more than "something
  changed" in a payload; the company refuses (ADR-077).

#### Email sender: set-password links

- **Choice:** Amazon SES in `il-central-1` (Tel Aviv region) sends account emails: set-password,
  recovery and email-change links, and notices to Admins. It is the sender because hosting is on AWS in
  Israel, "which keeps them in Israel without a second email provider"
  ([ADR-078](../../ADRs/ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md); TS §13, §15).
- **Why email exists at all:** each person has one account, signed in with their email; a new user gets
  a one-time set-password link that expires after 72 hours, and any user recovers a forgotten password
  through an emailed link that expires within an hour
  ([ADR-036](../../ADRs/ADR-036-one-account-per-person-signed-in-by-email.md); FR-294, FR-386).
  Drivers are included, because a mailbox is a different channel from the phone number that FR-200
  keeps out of recovery (ADR-036).
- **Alternative rejected:** another cloud in Israel (Azure Israel Central, Google Cloud `me-west1`)
  "would need a separate provider" for email (ADR-078).
- **When it is built:** before the pilot (TS §20). The Alpha uses seeded accounts and a local mail catcher
  (TS §5, `compose.dev.yaml`); no real email is sent in the Alpha.

#### SMS provider: messages and replies

- **Choice:** SMS only, through an Israeli provider, from a **two-way virtual number**, so that
  replies reach DispatchFlow ([ADR-031](../../ADRs/ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md),
  2026-11-10). The vendor is not chosen: Q-96 lists the criteria and the choice waits until M12.
- **Reasons:** SMS reaches every phone; an Israeli provider costs about ₪0.02 to ₪0.05 a message; a
  sender shown as a name cannot receive replies and the rating needs replies; email is read too late for
  a 15-minute warning and DispatchFlow holds no email address for customers (ADR-031).
- **Alternatives rejected (ADR-031):** WhatsApp only (waits for the company's own Meta verification,
  every template is approved by Meta, a Recipient without WhatsApp gets nothing; it is cheaper, about
  ₪190 a month); WhatsApp with SMS as fallback (two integrations); both channels with the company
  choosing; SMS through Twilio (16 to 40 times the price); email; a sender shown as the company's name; a
  rating page opened from a link (a public page falls under IS 5568 and links in SMS look like phishing).
- **Revisit when:** the company passes Meta's business verification and asks for WhatsApp; the SMS bill
  passes ₪870 a month before VAT; legal advice says the rating request needs consent (ADR-031).

### The speaker notes, explained

- **"ARD 1.2 and Figure 1.1."** The slide is Figure 1.1 redrawn.
- **"Four kinds of people: Admin, Dispatcher and Driver use the web app and the phone app; the Recipient,
  new since 10 November, uses no app and only gets SMS messages (UC-14)."** The ARD text of §1.2 says
  "used by three kinds of people, sending SMS messages to the people who receive the deliveries";
  Table 2.1 lists the Recipient as an actor. The notes' "four kinds" counts the Recipient as a person.
  Both are right; do not argue about it.
- **"GovMap turns addresses into coordinates, with self-hosted Nominatim behind the same port as the
  fallback."** See above, including the status of #153.
- **"OSRM computes travel times from the OpenStreetMap Israel extract."** Geofabrik's Israel and
  Palestine extract, refreshed monthly; the team is told past 60 days (NFR-129; TS §9). In the Alpha the
  extract is clipped to Be'er Sheva (TS §9, roadmap §2.2).
- **"Map tiles are served from our own server."** ADR-084.
- **"Waze or Google Maps navigate."** The Driver's own phone app does; DispatchFlow only hands over
  the destination.
- **"The phone's notification service delivers alerts."** Expo through APNs and FCM.
- **"An email sender delivers set-password links."** SES.
- **"An SMS provider sends the recipients' messages and passes their replies back."** A two-way
  virtual number; replies come back as authenticated provider calls on an endpoint that takes no access
  token (ADR-031 Consequences; NFR-192).
- **"One installation serves one delivery company."** ADR-024.

Other outside services that are not on the slide, in case Avi asks (TS §13): AWS (EC2, EBS, S3, SSM) for
hosting in `il-central-1`; Route 53, Let's Encrypt, GitHub, Mend's Renovate, Healthchecks.io. And the
four accepted exceptions to hosting in Israel (NFR-209, ADR-077): push, app builds (EAS), app stores
(TestFlight and Google Play) and the Navigate links. See [Data stays in Israel](#data-stays-in-israel).

### Questions Avi may ask

**Q:** Is GovMap allowed to be used the way you use it?
**A:** That is open. Issue #153 found on 2026-11-27 that GovMap's terms forbid storing, caching and
combining its coordinates, and showing them on our own map, without MAPI's written approval, and its
documented API is browser-only. MAPI was asked in writing. ADR-085 and the ARD's R3 already plan for this:
self-hosted Nominatim replaces GovMap behind the same `Geocoder` port. The Alpha runs against a WireMock
fake by default and reaches the real GovMap for the demo (ADR-139), which is exactly what #153 puts in doubt. `Open question — confirm the current state before answering.`

**Q:** Why do you depend on so many outside services for a four-person project?
**A:** Each does a job that would be a project of its own: address data, road routing, map drawing, SMS
delivery, email delivery, push. Each sits behind a port, and the Alpha needs only three of them
(geocoding, OSRM, tiles) (roadmap §4.1; TS §20). SMS, email and push come in Semester B or before the
pilot.

**Q:** Why OSRM and not a paid routing API such as Google's?
**A:** Cost and data. A hosted matrix API is priced per element, about 47,000 elements per 216-point solve,
and the addresses and times would leave Israel. OSRM is free, self-hosted, and the fastest open-source
matrix we compared (TS §9). The price we pay is no live traffic: time-of-day factors plus a buffer
(ADR-048).

**Q:** Why not build turn-by-turn navigation in your app?
**A:** It is "a large build for what Waze already does" (TS §11) and Drivers already use Waze and Google
Maps. It is a stated non-goal. The cost is that coordinates and the Driver's position go to the map app
outside Israel, which is an accepted exception with conditions (ADR-077).

**Q:** Your data must stay in Israel. How can you use Expo, Waze and the app stores?
**A:** Four exceptions were accepted on 2026-11-14 with conditions: payloads carry no personal data,
Navigate carries coordinates only and opens only on the Driver's tap, push tokens are removed at sign-out,
and every one is listed in the data inventory (ADR-077; NFR-217, NFR-218, NFR-271). Legal advice (Q-42)
checks them before real data. Hosting, SES, tiles, routing, GlitchTip and the database are in Israel.

**Q:** Why SMS and not WhatsApp?
**A:** SMS reaches every phone, needs no Meta business verification (which needs a company that is not
identified yet), and can be set up in days; WhatsApp is cheaper but every template needs Meta's approval
and a Recipient without WhatsApp gets nothing. A WhatsApp adapter can be added later behind the same port
(ADR-031).

**Q:** One company only: what if a second company wants it?
**A:** That reopens ADR-024: compare separate deployments with adding a company key to every table.
Separate deployments stay simpler until running them costs more than the migration. The limits of 15
vehicles and 200 stops were also set for small businesses.

**Q:** Why is the Recipient "new" but the email sender is not?
**A:** The badges mark what came from your four requests on 10 November. The email sender was already in
the requirements (ADR-030, 4 November) and became everyone's recovery channel on 11 November (ADR-036).

---

## Slide 5 — Your requests from 10 November, now in the ARD

**Presenter:** Shai · **Part:** 1

### What is on the slide

Four cream cards in a row, each with an amber numbered circle (1 to 4), a bold title, three bullets and a
small grey line of IDs at the bottom of the card. The slide has nothing under the cards: the
pointers into the ARD and the remark that most of this is Version 1.0 work are in its notes only.

| # | Title | Bullets | IDs line |
|---|---|---|---|
| 1 | Messages to recipients | "Out for delivery" · "Arriving in 15 minutes" · Delay, drop or cancel notice | FR-49, FR-351 to FR-354 · ADR-031 |
| 2 | Leave at the door | Marked on the order · Window becomes a preference · Left with a photo | FR-364, FR-366 · ADR-032 |
| 3 | Feedback from recipients | Rating 1–10 by reply · 1–4 alerts the dispatcher · Average in the summary | FR-356, FR-357, FR-362 |
| 4 | Proof of delivery | Every delivery needs one · A photo or a signature · No proof, no "delivered" | FR-30, FR-366 · UC-08 |

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Your requests from 10 November | Avi asked for four things at the 10 November presentation. ADR-031 and ADR-032 each open "Avi Segal, the seminar mentor, asked on 2026-11-10". | ADR-031, ADR-032 Context |
| FR-xxx, UC-xx, ADR-0xx | Requirement IDs, use-case IDs and decision records. See [Requirement IDs and priorities](#requirement-ids-and-priorities). The IDs on the cards are the ARD's numbering; the repo's `requirements.md` keeps them but has split some rows (see below). | ARD §3; requirements.md |
| "Out for delivery" | When the Driver starts the route, each Recipient gets a message with a one-hour arrival window. | ARD FR-351 |
| "Arriving in 15 minutes" | When a stop is about 15 minutes away, its Recipient gets a message. | ARD FR-352 |
| Delay, drop or cancel notice | Once the route has started, the Recipient is told if the expected arrival moves by 30 minutes or more (at most twice per stop in the ARD), or if the order is dropped, moved to another date or cancelled. | ARD FR-353, FR-354 |
| Leave at the door | An order the Recipient allows to be left at the door when nobody is home. A Dispatcher marks it on the order form or in a yes/no column of the file import (FR-364). Domain word: *leave-at-door order*. | FR-364; domain document §17 |
| Window becomes a preference | The delivery window of such an order is not binding: the solver may serve it outside the window, within the Driver's shift and on the order's date, and time outside the window costs 5 times its length in the objective. | [ADR-032](../../ADRs/ADR-032-leave-at-door-windows-are-preferences.md); BR-119, BR-120 |
| Left with a photo | When nobody takes it, the Driver leaves it and marks the stop delivered, recorded as left at the door, with a photo as proof. | ARD FR-366, FR-30; FR-368 |
| Rating 1–10 by reply | The Recipient replies with a whole number from 1 to 10. | FR-357, FR-376 |
| 1–4 alerts the dispatcher | A rating of 1 to 4 raises an alert like an at-risk stop. In the ARD it is part of FR-357; in the repo it is FR-361. | ARD FR-357; FR-361 |
| Average in the summary | The daily summary shows the day's average rating and the share of Recipients who answered, not per route or per Driver. | ARD FR-362 |
| Every delivery needs one | A Driver's *delivered* report needs a proof. | ARD FR-30; FR-367 |
| A photo or a signature | The two kinds of proof, with an optional note. A delivery left at the door needs a photo. | FR-30, FR-368 |
| No proof, no "delivered" | The server refuses a *delivered* report that comes without a proof. A Dispatcher who records or corrects an outcome needs none. | ARD FR-30; FR-367 |
| Version 1.0, Semester B (in the notes only) | The full first release at the end of the course, after the Alpha. Semester B is where most of it is built (M6 to M13). The notes say messages, ratings and leave at the door are Version 1.0 work and none is in the Alpha. See [Alpha, Version 1.0 and "if time allows"](#alpha-version-10-and-if-time-allows). | Notes; ARD glossary; roadmap §2.3 |
| "In the ARD: the Recipient actor (Table 2.1), UC-14, section 3.3 ... risk R10 of Table 5.1" (in the notes only) | Where the four requests landed in the ARD. The notes say "risk R10 of Table 5.1" and "R10 in ARD Table 5.1": that is the **ARD's** R10, on purpose. Slide 16 numbers its risks 1 to 7, and its R7 (running costs) is the ARD's R10, widened from SMS to every running cost; slide 16 has no R10. The ARD's R10 is "SMS costs more than the company will pay, or the spam law limits the rating request". | Notes; ARD Table 5.1; slide 16 |

### Why we chose this

#### 1. Messages to recipients: SMS through an Israeli provider ([ADR-031](../../ADRs/ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md), 2026-11-10)

- **Requirement chain:** Avi asked for a message about 15 minutes before arrival, others at useful
  moments, and a rating request after delivery (ADR-031 Context). It became FR-49 (the messages and the
  two-way number), FR-350 (an Admin turns messages on; they start off), FR-351 (out for delivery), FR-352
  (arriving soon), FR-353 (time changed), FR-354 (dropped, moved or cancelled), FR-355 (missed you),
  FR-356 (delivered), the Recipient actor and UC-14.
- **Decision:** SMS only, from a two-way virtual number, behind ports in `core`; fixed Hebrew wording per
  message type with no links, short enough to fit one 70-character message; off until an Admin turns it
  on, so the demo and the Alpha need no SMS account; only Israeli mobile numbers; at most 1,000 messages
  a day (NFR-196) (ADR-031).
- **Alternatives, reasons, revisit:** see slide 4, "SMS provider".
- **Extending ADRs:** [ADR-108](../../ADRs/ADR-108-messaging-appends-opt-ins-holds-its-fixed-wording-and-cuts-comments-to-500-characters.md)
  (2026-11-14: opt-ins are appended to an opt-out history, the wording is fixed in the domain, the English
  wording approved 2026-11-15, comments cut to 500 characters, messages kept 90 days) and
  [ADR-117](../../ADRs/ADR-117-each-outgoing-message-keeps-the-phone-it-goes-to.md) (2026-11-15: each message
  keeps its phone; the opt-out word is read from the first 500 code points). ADR-117 amends ADR-108.
  ADR-031 itself carries no "extended by" status in the index; these two build on it.
- **Why Version 1.0:** the ARD's §5.2 says the Alpha is a narrow slice that proves the technical core
  (orders, addresses, solve, validator, web app) and lists "SMS messages to recipients" under "Not in
  the Alpha". Messages are milestone M12 (2 weeks, Semester B); the real SMS vendor is chosen against
  Q-96's checklist at M12, with a signed data-processing agreement before real Recipients get messages
  (roadmap §2.3; TS §20: "real SMS" is "before the pilot"). Messages are off by default (FR-350).

#### 2. Leave at the door: the window becomes a preference ([ADR-032](../../ADRs/ADR-032-leave-at-door-windows-are-preferences.md), 2026-11-10)

- **Requirement chain:** Avi asked that an order can be marked to be left at the door. "Nobody needs to be
  home for such an order, so its time window matters less. It was decided on the same day to keep the
  window as a preference rather than drop it, and to serve such a stop when the vehicle arrives." It became
  FR-364 (the mark), FR-365 (the Driver sees it), FR-366 (the Driver may leave it), FR-368 (a photo is its
  proof), FR-369 (never at risk), FR-370 (counted on time only inside its window), BR-119 to BR-122.
- **Decision:** the window is a preference in solves and re-optimizations. The vehicle never waits at a
  door stop. Time outside the window costs 5 times its length in the objective and replaces the lateness
  penalty for that stop. The order is never dropped for its window (its drop penalty exceeds the largest
  window penalty). The validator accepts such a stop outside its window within the Driver's shift and on its
  date (ADR-032).
- **Alternatives rejected:** ignore the window altogether (the customer's preferred time should still
  count); keep the window binding (gives up the freedom in routing); penalise lateness only (a vehicle
  would wait hours outside a door order's window, but it reuses ADR-029's rule and is the fallback if
  two-sided windows prove hard); let the solver choose each door stop's start time (changes the solution
  contract and both solvers) (ADR-032).
- **What it costs:** changes to both solvers, the validator, the baseline, the order form and import and the
  phone app; the penalty is the only brake (a package left at 07:00 for a customer who asked for 17:00 waits
  outside all day); the on-time percentage falls when door orders are served outside their windows
  (ADR-032 Consequences).
- **Revisit when:** door orders in the pilot often land more than an hour outside their windows or
  customers complain; packages left at the door go missing; either solver cannot express the two-sided
  window within the study's time limits (ADR-032).
- **Extending and amending ADRs:** [ADR-048](../../ADRs/ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md)
  extends it (time-of-day travel times: a door stop is re-timed, and OR-Tools can plan a wait before it).
  [ADR-100](../../ADRs/ADR-100-k-covers-door-windows-outside-a-shift-and-no-vehicle-is-a-drop-reason.md)
  amends it (2026-11-14: the drop-penalty unit K must cover a door window that lies wholly outside the
  Driver's shift, or the solver could drop the order, which BR-121 forbids); ADR-105 amends ADR-100. ADR-049
  (K = 5L + 2T + F + 1, scaled by priority) is the formula ADR-100 amends.
- **Why Version 1.0:** the ARD lists "leave-at-door orders" under "Not in the Alpha" (§5.2). Inferred: the
  optimizer's domain layer already models door stops (ADR-100's context says its gaps were found "while
  [the optimizer's domain] was built"); what waits is the order form and file column, the Driver's stop
  and the photo. Note that ARD Table A.1, the draft import format "the Alpha implements", has a `door`
  column.

#### 3. Feedback from recipients: a 1 to 10 rating by reply

- **Requirement chain:** FR-356 (the delivered message says whether it was left at the door and, while
  the rating question's switch is on, asks for a rating); FR-357 (a reply received at most 48 hours after the
  provider accepted the rating request rates the delivery; only the first rating counts); FR-358 (one
  thank-you); FR-359 (one reminder of the format for a reply that is not a rating); FR-360 (other replies
  are kept as comments, 90 days); FR-361 (1 to 4 alerts the Dispatcher); FR-362 (the average in the daily
  summary); FR-375 (an Admin turns the rating question on or off; it starts off); FR-376 (what counts as a
  rating).
- **Why a 1 to 10 scale, the threshold 1 to 4, and 48 hours:** **No recorded reason.** ADR-031 records
  only that the rating is "answered with a number from 1 to 10" as Avi asked.
  `Open question — where do 1 to 4 (alert) and 48 hours (reply window) come from? Were they chosen by the team or suggested by Avi on 10 November?`
- **48 hours appears twice, for different things:** the window in which a reply can rate a delivery
  (FR-357), and the window in which a phone that was messaged gets one confirmation of its opt-out
  (FR-363 in the repo). Do not mix them up.
- **Why not per driver:** the ARD's FR-362 says "but not per route or per driver". The ARD gives no
  reason in the FR itself; FR-109 (a report per Driver) is a Could that waits for legal advice (Q-42).
  `Open question — what is the recorded reason for showing the average only as a daily total?`
- **Why Version 1.0, and why the rating question is off:** it needs the messages (above) and legal advice
  first. See the spam-law paragraph below.

#### 4. Proof of delivery

- **Requirement chain:** FR-30 (the Driver can capture proof: a photo or a signature, with an optional
  note); FR-367 (the server refuses a Driver's *delivered* report without a proof; a Dispatcher's recorded
  or corrected outcome needs none); FR-368 (a stop left at the door needs a photo, because nobody is there
  to sign); UC-08 (the Driver drives the route).
- **Why a proof at all:** it makes *delivered* a checkable fact, and it is what the left-at-the-door case
  rests on. The mentor asked for it on 10 November, as the fourth request (PR #44); no other reason is recorded.
- **Why a signature can come in the Alpha and a photo cannot:** the roadmap says "a signature is the
  cheapest [proof] that works with a mouse", and the Alpha is web only and online (roadmap §4.1, Drivers
  row). A photo needs the phone's camera and file storage on the server (proof files on the VM's disk,
  ADR-027), which come with the phone app (M10). The ARD (§5.2) lists signature proof, publishing and the
  Driver's screens under "if time allows".
- **Contradiction to know:** the ARD says the signature proof is "if time allows"; the roadmap and the tech
  stack now commit it to the Alpha (milestone M5). See [Changed since the ARD](#changed-since-the-ard).

### The speaker notes, explained

Every number and ID in the notes, in order.

- **"SMS reaches every phone, from a two-way virtual number through an Israeli provider (ADR-031)."**
  Slide 4, SMS provider.
- **"About 3,300 deliveries a month at 3.5 messages each costs NIS 275 to 680 a month with VAT (ARD 4.2.1)."**

  | Number | Meaning | Origin |
  |---|---|---|
  | 3,300 deliveries a month | 150 deliveries a day × 22 working days. | ARD §4.2.1 ("about 3,300 deliveries a month (150 a day)"); ADR-031 gives 22 days. An **estimate**: no company data exists. **No recorded basis** for 150 a day. |
  | 3.5 messages each | Average messages per delivery. | ADR-031: "about 3.5 messages a delivery". An **estimate, not a measurement**. **No recorded breakdown.** Inferred: out for delivery, arriving soon and delivered are 3; time-changed (up to 2 per stop), the thank-you and the format reminder make up the rest. `Open question — how was 3.5 derived?` |
  | NIS 0.02 to 0.05 a message | Price of an Israeli SMS provider before VAT. | ADR-031: "prices seen on 2026-11-10, from provider pages and third-party copies of rate cards, not quotes". |
  | NIS 230 to 580 before VAT | 3,300 × 3.5 = 11,550 messages × NIS 0.02 to 0.05 (231 to 578). Inferred arithmetic, matches the ARD. | ARD §4.2.1 |
  | NIS 275 to 680 with VAT | The same with 18% VAT (273 to 682). | ARD §4.2.1; VAT of 18% is stated in ADR-031 |
  | "At most 1,000 messages a day" | A cap, not an estimate. | NFR-196; ARD §4.2.1 |

  **The three SMS cost figures disagree.** ARD §4.2.1: NIS 275 to 680 with VAT. The repo's NFR-254 and
  Q-62 (decided 2026-11-13 and 14): about NIS 550 to 850 a month with VAT. ADR-031 (2026-11-10): NIS 350 to
  870 before VAT, NIS 410 to 1,030 with VAT, because it counts 17,250 **segments** (1.5 segments a message)
  and the ARD counts one segment per message. Neither the ARD nor NFR-254 shows why 550 to 850. The ARD's R10
  early warning is "a monthly SMS bill above NIS 680 with VAT": ADR-031's own estimate
  reaches above it. Also: NIS 275 appears in the ARD as the **hosting** cost with VAT (§4.2.1); it is a
  coincidence, not the SMS lower bound. If Avi asks, give the ARD's figures and say the later estimate is
  higher. `Open question — which SMS estimate do we stand behind on 1 December, and should the ARD figure be corrected?`
- **"Leave at the door: the window becomes a preference priced into the objective, so the solver serves it
  when the vehicle arrives rather than dropping it (ADR-032, FR-364)."** Priced: 5 times the minutes
  outside the window (BR-120). The *objective* is what both solvers minimise: travel time plus drop
  penalties plus window penalties plus the optional fixed vehicle cost (BR-09). See
  [The objective, priorities and drops](#the-objective-priorities-and-drops).
- **"The driver leaves it with a photo (FR-366, FR-30)."** And FR-368 in the repo.
- **"A reply of 1 to 10 within 48 hours rates the delivery; 1 to 4 alerts the dispatcher; the daily summary
  shows the average rating but not per driver (FR-362)."** See card 3 above.
- **"The spam law may treat the rating request as advertising, so it stays off until legal advice (ARD 4.3,
  and R10 in ARD Table 5.1)."** The notes name the table because this is the ARD's R10, and slide 16
  has no R10: it numbers its risks 1 to 7. Slide 16's **R7**, "Costs: SMS, hosting, services", owned
  by the Team, is the ARD's R10 widened to every running cost; its early warning is hosting above its
  cap or SMS above NIS 680 a month, with VAT. Slide 16's R7 keeps the SMS cost half; the spam-law half
  stays in the ARD (§4.3, Table 5.1) and in Q-95. If Avi asks where the spam-law risk is now, point
  to the ARD's Table 5.1.
  - The law is the Communications Law, section 30A, "the spam law": it requires **prior consent for
    advertising messages**. Delivery notices are not advertising; "whether the rating request is needs
    legal advice, so it stays off until then" (ARD §4.3).
  - R10 (ARD Table 5.1): "SMS costs more than the company will pay, or the spam law limits the rating
    request". Likelihood M, impact M. Mitigation: short fixed Hebrew wording within one message; messages
    off until an Admin turns them on; a daily cap; opt-out by reply; legal advice before the rating request
    is turned on. Early warning: a monthly SMS bill above NIS 680 with VAT, or a complaint about a message.
  - Q-95 records the default until legal advice answers (decided 2026-11-10, confirmed 2026-11-13):
    delivery messages need no consent, nobody turns the rating question on (FR-375), and "הסר" or "STOP"
    stops every message. Q-95 notes that no ruling on survey messages was found on 2026-11-10, and that the
    legal points go to Q-42's legal advice before messages reach real Recipients. Nothing here is legal
    advice, and no lawyer has been consulted yet (roadmap §5: a lawyer, "before the pilot handles real data
    (M13)").
- **"A recipient stops all messages by replying STOP (FR-363)."** The first word of the reply, ignoring
  letter case and punctuation, being "הסר", "הסרה", "להסרה" or "STOP" opts the phone out: no further
  messages go to it, and a phone messaged in the last 48 hours gets one confirmation (repo FR-363). The ARD
  says "STOP or its Hebrew equivalent". Opt-outs are kept as an append-only history (ADR-108) and outlive
  other retention periods (ADR-031 Consequences, NFR-202).
- **"In the ARD: the Recipient actor (Table 2.1), UC-14, section 3.3 'Messages to recipients', FR-364, risk
  R10 of Table 5.1."** Where to point in the PDF. The slide itself carries none of these pointers, so
  this sentence is where they are said, and "Table 5.1" tells the listener this is the ARD's R10. The
  slide-16 risk that grew out of it is called R7 on the slide.
- **"Messages, ratings and leave at the door are Version 1.0 work, in Semester B: none is in the Alpha."**
  ARD §5.2 "Not in the Alpha (Version 1.0): the phone app, live tracking and alerts, re-optimization and its
  preview, offline work, photo proofs, push notifications, SMS messages to recipients, leave-at-door orders,
  our own solver, and a pilot at a company". Reason in the ARD: the Alpha is "a narrow, committed slice" so
  that "we can deliver everything we commit to on time"; R2 ("The scope is larger than four people can
  deliver", likelihood H, impact H) names the mitigation (ARD §5.1, §5.2). ADR-090 lists what the first
  release cuts altogether; messages and door orders are not among those cuts.
- **"Proof of delivery: every delivery needs a proof, a photo or a signature with an optional note; the
  server refuses a delivered report without one, and a delivery left at the door needs a photo (FR-30,
  FR-366, UC-08)."** See card 4.
- **"Unlike the other three, a signature as proof can come in the Alpha, with publishing, if time allows;
  photo proofs come in Version 1.0."** ARD §5.2 "If time allows. In this order, and only once the committed
  scope works: sign-in with the three roles; publishing a plan, with each driver seeing their own route and
  reporting stops in the web app, with a signature as proof; and the daily summary with the comparison with
  the nearest-neighbour baseline". The roadmap and tech stack have since planned these as the Alpha's M5
  (roadmap §2.2, §4.1, §4.3 demo script steps 6 to 9; TS §20).

### Questions Avi may ask

**Q:** I asked for four things on 10 November. Which of them can I see working on 29 December?
**A:** None of the first three: messages, leave at the door and ratings are Version 1.0 work in
Semester B, and the Alpha is web only on synthetic data. A signature as proof can come in the Alpha if
time allows, because it is the cheapest proof that works with a mouse; photos come with the phone app. What you can see
today is that all four are in the ARD, with requirement IDs, use cases and ADRs.

**Q:** Where in the ARD are my four requests?
**A:** The Recipient actor is in Table 2.1 and use case UC-14 in §2.2. Section 3.3, "Messages to
recipients", holds the message requirements; FR-364, the leave-at-door mark, is in section 3.1. Proof of delivery is
FR-30, FR-366 and UC-08. The spam-law and SMS-cost risk is the ARD's R10, in Table 5.1 (§4.3 explains the law).
The slide does not list these pointers; the notes do.

**Q:** Why are you not building what I asked for first?
**A:** The Alpha has to prove the path everything depends on, from orders to validated routes, in the four weeks to the
29 December hackathon, for four people who also have other courses (roadmap §1; ARD §5.2). SMS also needs a
vendor, a data-processing agreement and legal advice before real Recipients get a message, none of which
the Alpha can wait for. The design is ready for it: messages sit behind a port, are off by default, and
UC-14 is specified.

**Q:** Can your leave-at-door idea fit into the solver?
**A:** Yes, by design. The window becomes a soft, two-sided penalty of 5 times the time outside it, the
vehicle never waits, the order is never dropped for its window, and the validator accepts the stop outside
its window within the shift (ADR-032, BR-119 to BR-122). The unverified part is how OR-Tools expresses
"serve on arrival, penalise time outside": ADR-032 says that "has not been checked", and ADR-048 later
records how it is re-timed. Both solvers and the validator change.

**Q:** Is it legal to ask customers for a rating by SMS?
**A:** We do not know. The spam law (Communications Law, section 30A) requires consent for advertising.
Delivery notices are not advertising; whether a rating request is, needs legal advice. So the question is
off by default (FR-375), opt-out by reply is built in (FR-363), and legal advice (Q-42, Q-95) comes before
messages reach real Recipients. Nothing in the repo is legal advice.

**Q:** SMS costs: how much, and who pays?
**A:** The company pays its own running costs; DispatchFlow is free (ARD §1.4). The ARD estimates NIS 275 to
680 a month with VAT for about 3,300 deliveries at 3.5 messages. The repo's later estimates are higher (NIS
550 to 850 in NFR-254; NIS 410 to 1,030 in ADR-031, which counts segments). They are estimates, not quotes,
and the company's agreement is still waiting (Q-62). Messages are off until an Admin turns them on, there is
a cap of 1,000 a day, and the risk is the ARD's R10 (SMS cost and the spam law). On slide 16 the
cost half of it is R7, which covers every running cost, SMS included.

**Q:** Why must every delivery have a proof? Is that not too heavy for a Driver?
**A:** It makes *delivered* a checkable fact and covers the left-at-the-door case. The server refuses a
*delivered* report without a proof (FR-367), but a Dispatcher can record an outcome on the Driver's behalf
without one (FR-73). `Open question — was a mandatory proof requested by Avi, and what is the fallback when a phone has no working camera and the stop is a leave-at-door? (FR-368 says a Dispatcher records it.)`

**Q:** Why is a recipient allowed to reply "STOP" in two languages?
**A:** Messages are in Hebrew and the legal norm for opt-out is a simple reply word; FR-363 accepts "הסר",
"הסרה", "להסרה" and "STOP", ignoring case and punctuation. A phone that opted out stays out until a
Dispatcher records an opt-in (ADR-108). The reason for the exact word list is not recorded.

---

## Slide 6 — Similar systems, and what we add

**Presenter:** Naim · **Part:** 1

### What is on the slide

One comparison table under the title, with the footer and the number 6. There is no second panel:
the four things DispatchFlow adds are the last four columns of the table.

- **Eight rows.** Seven are systems that do what DispatchFlow does: plan delivery routes for a whole
  fleet, with time windows. The last row is DispatchFlow, shaded.
- **Nine columns.** The system's name, then eight: Price from · Fleet routes, time windows · Hebrew
  planner · Data in Israel · Re-plans, fewest moves · Separate validator · Baseline comparison ·
  Solver vs. OR-Tools.
- **Under the table, a legend and a footnote.** The legend reads "✓ yes ✗ no – not on their pages
  \* time windows from its $499 plan". The footnote reads "From the vendors' own pages, read on 30 Nov
  2026. None of these systems advertises the last four columns."

| System | Price from | Fleet routes, time windows | Hebrew planner | Data in Israel | Re-plans, fewest moves | Separate validator | Baseline comparison | Solver vs. OR-Tools |
|---|---|---|---|---|---|---|---|---|
| LionWheel (Israel) | $29 a month\* | ✓ | ✓ | mostly | – | – | – | – |
| OptiRoutes | $49 a route a month | ✓ | ✓ | – | ✗ | – | – | – |
| Bringg (Israel) | By quote | ✓ | – | – | – | – | – | – |
| Onfleet | $619 a month | ✓ | – | ✗ | – | – | – | – |
| Routific | Free, then $150 a month | ✓ | ✗ | ✗ | ✗ | – | – | – |
| OptimoRoute | $35.10 a driver a month | ✓ | ✗ | ✗ | ✗ | – | – | – |
| Spoke Dispatch | $125 a month | ✓ | – | ✗ | – | – | – | – |
| **DispatchFlow** (shaded) | No licence fee | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |

Prices are in US dollars, as the vendors list them, and are not converted.

### Word by word

#### The legend: what ✓, ✗, – and "mostly" mean

| Mark | What it means | Source |
|---|---|---|
| ✓ | Yes: the vendor's own pages say the system does it. | Legend; the vendor pages below |
| ✗ | No: the pages say it does not, or show it does something else in its place (see "Re-plans, fewest moves" below). | Legend; the vendor pages below |
| – | **Not on their pages.** We read the vendor's pages and they do not say. | Legend; notes: "a dash means their pages do not say" |
| mostly | LionWheel's own privacy page says its data is "for the most part" in Israel, and that some may be kept abroad. It is neither a clean ✓ nor a ✗. | [LionWheel privacy](https://members.lionwheel.com/privacy-he) |
| \* | LionWheel's $29 a month does not include time windows: they start in its $499 plan (the Enterprise plan on its pricing page). | [LionWheel pricing](https://lionwheel.com/en/pricing) |

**Why a dash is not a "no".** A feature missing from a vendor's page is not proof that the product
lacks it: the page may be marketing, or may not go into detail, and we did not try the products. So a
dash means "we could not confirm", and the slide says "not on their pages", not "no". The same care
is in the footnote: "None of these systems **advertises**" the last four columns. It is a claim about
what the pages say, not about what the products can do.

#### The columns

| Column | What it asks | Source |
|---|---|---|
| System | The seven products that do what DispatchFlow does, and DispatchFlow last. "(Israel)" marks an Israeli company: LionWheel (Tel Aviv) and Bringg. | Notes |
| Price from | The lowest public price, in US dollars. See the price row-by-row below. | Vendor pricing pages |
| Fleet routes, time windows | Does it plan routes for **several vehicles at once**, with delivery time windows? This is the test for being on the slide at all, so every system has ✓. | Notes: "they plan delivery routes for a whole fleet, with time windows" |
| Hebrew planner | Is the **web planner**, the screen a Dispatcher plans on, in Hebrew? A driver app in Hebrew does not count. | Vendor language pages |
| Data in Israel | Does the vendor keep its customers' data in Israel? | Vendor privacy and trust pages |
| Re-plans, fewest moves | After a disruption, does it re-plan the day while moving as few deliveries between drivers as it can, with a preview first? (Our FR-35 to FR-37 and NFR-07.) | Notes; FR-35 to FR-37; NFR-07 |
| Separate validator | Does a checker **separate from the solver** check every plan, a Dispatcher's edits included, and name the broken rule? (Our FR-17.) | Notes; ARD FR-17; BR-15, BR-42 |
| Baseline comparison | Is every plan measured against a simple baseline plan, in kilometres and driver-hours? (Our FR-38, FR-39.) | Notes; FR-38, FR-39 |
| Solver vs. OR-Tools | Has the vendor's own solver been tested against OR-Tools on a public benchmark, and the result published? (Our FR-42, FR-43.) | Notes; FR-42, FR-43; NFR-24 |

The first four columns say what a system is. The last four are the four things the team puts forward as
DispatchFlow's own; the footnote says none of the systems advertises them.

#### The rows, one by one

| System | What it is, and what each cell rests on | Sources |
|---|---|---|
| LionWheel (Israel) | An Israeli delivery-management company in Tel Aviv. **Price:** $29 a month for 50 deliveries; time windows only from the $499 Enterprise plan (the \*). **Routes:** time windows, truck weight, volume, pallets and driver hours. **Hebrew:** yes. **Data:** "mostly" in Israel. **Re-plans:** "–", the pages do not show how it re-plans. The notes add SMS and proof of delivery, which are not columns. It is the closest to us. | [LionWheel optimization](https://lionwheel.com/he/features-he/routes-optimization); [pricing](https://lionwheel.com/en/pricing); [privacy](https://members.lionwheel.com/privacy-he) |
| OptiRoutes | A US company with a Hebrew right-to-left planner and driver app. **Price:** $49 per route a month. **Routes:** yes, including weight, volume and pallets. **Hebrew:** ✓. **Data:** "–", its location was not found. **Re-plans:** ✗, it re-plans the whole day except the routes you lock. | [OptiRoutes](https://optiroutes.com/he); [route planning](https://optiroutes.com/he/features/route-planning) |
| Bringg (Israel) | An Israeli company that sells an enterprise delivery platform. **Price:** no price on the pages we read: by quote. **Routes:** yes, with time windows, weight and volume. **Hebrew:** "–", its driver app is in Hebrew but the web planner was not confirmed. **Data:** "–", not stated. **Re-plans:** "–", only marketing pages. | [Bringg route planner](https://help.bringg.com/docs/adjust-routes-for-planned-orders-with-the-route-planner); [privacy](https://bringg.com/privacy-policy) |
| Onfleet | Last-mile delivery management. **Price:** from $619 a month for 2,500 deliveries. **Hebrew:** "–", the driver app is in Hebrew, the dashboard was not confirmed. **Data:** ✗, AWS US-East. **Re-plans:** "–", only marketing pages. | [Onfleet pricing](https://onfleet.com/pricing); [trust](https://trust.onfleet.com/faq) |
| Routific | Route planner and driver app. **Price:** free up to 100 orders a month, then $150 a month up to 1,000 orders. **Routes:** yes (time windows, capacity, shifts). **Hebrew:** ✗, its app comes in five languages and for the web it suggests Google Translate. **Data:** ✗, the US. **Re-plans:** ✗, it re-optimizes without limit. | [Routific pricing](https://routific.com/pricing); [languages](https://help.routific.com/en/articles/38-is-routific-available-in-my-language); [privacy](https://routific.com/privacy) |
| OptimoRoute | Route and schedule planner. **Price:** $35.10 per driver a month, billed annually (the slide rounds to $35). **Hebrew:** ✗, its driver app and tracking page have Hebrew but its web planner does not. **Data:** ✗, "primarily" the US. **Re-plans:** ✗, you lock routes, then re-optimize. | [OptimoRoute pricing](https://optimoroute.com/pricing); [languages](https://help.optimoroute.com/hc/en-us/articles/28724241546260); [locking](https://help.optimoroute.com/hc/en-us/articles/27804856390420); [privacy](https://optimoroute.com/privacy-policy) |
| Spoke Dispatch | Formerly Circuit for Teams. Courier route planner and driver app. **Price:** $125 a month for 1,000 stops, unlimited drivers. **Hebrew:** "–", its iOS apps list Hebrew, its web planner was not confirmed either way. **Data:** ✗, EU hosting providers. **Re-plans:** "–", its pages mention edits mid-route but not how the rest of the day is re-planned. | [Spoke pricing](https://spoke.com/dispatch/pricing); [route planning](https://spoke.com/dispatch/route-planning); [privacy](https://spoke.com/privacy) |
| DispatchFlow | Our row. See "DispatchFlow's own row" below. | The deck's notes; ARD §5.2; requirements.md |

In the last three columns (validator, baseline, solver vs. OR-Tools) **every vendor cell is "–"**. In
"Re-plans, fewest moves", OptiRoutes, Routific and OptimoRoute have a ✗ and the other four a "–". No
vendor has a ✓ in any of the four. The next section says why these marks hold.

### Why we chose this

No ADR records this slide. The choices below are the notes' own, checked against the vendors' pages.
`Open question — are the choice of these seven systems and of the four columns written anywhere besides the notes? No ADR or requirement row records them.`

**Why the slide exists.** The ARD says only that "commercial route planners exist, but enterprise
planners are often too expensive and too complex for these businesses" (ARD §1.1), and names none. The
slide puts products and what their pages say in place of that bare claim. The notes open with "You
asked on 10 November what already exists"; no document in the repository records that request (the
repository's records of 10 November are the four requests of slide 5).

**Why these seven and not others.** The notes give the test: they are systems that "plan delivery
routes for a whole fleet, with time windows". `No recorded reason` for choosing these seven among the
systems the team read; the slide does not say how the list was drawn. `Open question — what made these seven the list, and not, for example, Route4Me, Upper, Shipday, Tookan, Baldar or MyRouteOnline? The deck does not say.`

**Why Google Maps, Waze and OR-Tools are not on the slide.** The notes say they are "not shown, because
they are not similar systems":

- **Google Maps and Waze** navigate one driver at a time: at most 9 stops in Google Maps, the final
  destination included (desktop and Android), and one stop in Waze. They have no time windows, no
  several vehicles, no capacity ([Google Maps help](https://support.google.com/maps/answer/144339);
  [Waze help](https://support.google.com/waze/answer/6262564)). DispatchFlow uses them: it hands each
  stop's coordinates to them for the turn-by-turn (FR-28; slide 4).
- **OR-Tools** is a solver library, "the engine inside our product", not a product a delivery company
  can use: it has no screens and no driver app. It is the default solver for every daily solve
  and re-optimization (FR-20; [ADR-005](../../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md),
  decision 1). The last column compares our own solver *with* it.

**Why "advertises", and why a dash.** The vendors' pages do not confirm everything, so some cells stay
"–". The slide claims less than "nobody has this".

#### Why each of the last four columns holds against the systems listed

**1. Re-plans, fewest moves, previewed first (FR-35 to FR-37, NFR-07).**

- **The requirements.** The ARD's FR-35: the Dispatcher re-optimizes the remaining stops of a published
  plan after a disruption; "Only a person starts a re-optimization, never the system. Finished stops,
  and stops the driver has reached, stay fixed". FR-36: a preview of what changes for each Driver, which
  the Dispatcher accepts or declines; "a declined or failed re-optimization changes nothing". FR-37:
  "Re-optimization will keep drivers' routes as stable as it can. Goods stay on their vehicle: only
  the stops of a vehicle that is out of service, and new orders, move to another vehicle." The repo's
  FR-37 reads "keeps drivers' existing routes as stable as it can: route stability is part of its
  objective". NFR-07 (the same number in the ARD and the repo): the preview is on screen within 30
  seconds at the 95th percentile, from the Dispatcher's request.
- **"Fewest moves" is a gloss.** The requirement says "as stable as it can". Stability is one penalty
  in the objective beside lateness (BR-56), so it is not a promise of the smallest possible number of
  moves.
- **Why ✗ for three.** OptiRoutes re-plans the whole day except the routes you lock; OptimoRoute: you
  lock routes, then re-optimize; Routific re-optimizes without limit. Their pages describe a different
  method (re-plan everything, or lock whole routes), not moving as few deliveries as possible. So the
  ✗ is our reading of what their pages describe, not a test of the products.
- **Why "–" for four.** For Onfleet and Bringg only marketing pages exist; for LionWheel and Spoke
  the pages do not show how the rest of the day is re-planned. A ✗ would claim too much.
- **Google's API** can keep an existing solution, but it is a building block, not a product, so it
  is not on the slide.
  `Open question — the sources record how the others re-plan, not whether any previews the change: what backs the "previewed first" half beyond "none advertises it"?`

**2. Separate validator (FR-17).**

- **The requirement.** The ARD's FR-17 ends: "Every solution will be checked by the feasibility
  validator before it is saved or shown; a solution the validator rejects fails the solve, which lists
  the broken rules." The repo's FR-17 states the solve only; the validator lives in BR-15 (no solution is
  stored or shown unless the independent validator accepts it), BR-57 (a rejected solution fails the
  solve and lists the violations) and BR-42 (one definition of feasibility, shared by manual-edit
  checks, the publishing re-check, solver acceptance and research scoring). The notes' "a dispatcher's
  edits included" is BR-42's manual-edit check (FR-233, a Should).
- **Why it is separate.** [ADR-004](../../ADRs/ADR-004-pluggable-solver-port.md), "One judge": no
  solver grades its own work. See slide 3, point 5.
- **Why every vendor has "–".** No vendor's pages advertise a separate checker. OptiRoutes marks routes
  that miss time windows, which is a flag, not an independent check of every plan.

**3. Baseline comparison (FR-38, FR-39).**

- **The requirements.** FR-38: a daily summary per route and in total (distance, driving time, stops,
  delivered and failed stops, on-time share, vehicles used, dropped orders). FR-39: "Every plan will
  be compared with a simple nearest-neighbour baseline plan on the same orders and fleet, in
  kilometres, driver-hours and planned on-time share."
- **Why every vendor has "–".** No vendor's pages advertise it. They quote marketing savings instead, for
  example LionWheel's "~30%" (its own pages), which is a claim, not a comparison made on each plan.
- **What it is, and is not.** The baseline is a sanity check on the plan, and it obeys the same rules
  (Q-50; FR-342). It is not the proof of value. The proof is NFR-32: in a pilot, kilometres and
  driver-hours at least 10% below the company's own manual routes on at least 10 comparable days. No
  pilot has run.

**4. Solver vs. OR-Tools (FR-42, FR-43).**

- **The requirements.** FR-42: our own solver, "a Clarke-Wright savings construction, improved by
  Adaptive Large Neighbourhood Search with simulated-annealing acceptance". FR-43: "A benchmark harness
  will run both solvers on the 56 Solomon instances of 100 customers each" (ARD); the repo's FR-43
  names OR-Tools and the DispatchFlow solver and lists the classes C1, C2, R1, R2, RC1 and RC2. NFR-24:
  on average within 5% of OR-Tools' objective at 60 seconds on the same hardware.
- **Why every vendor has "–".** No vendor's pages publish such a comparison. It is unique among these
  products' pages, not in the research literature: do not call it new science.
- **Aim.** Our own solver is a research track aimed at re-optimization, and beating OR-Tools on static
  instances is a non-goal ([ADR-005](../../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md),
  decision 4).

#### The first four columns, and what the slide deliberately does not claim

- **Hebrew planner and Data in Israel are not ours alone.** LionWheel has both (Hebrew, data mostly in
  Israel) and OptiRoutes has a Hebrew right-to-left planner. The columns are on the slide so that the
  table is honest about it: DispatchFlow's ✓ there is not a difference, and the notes say so:
  "Hebrew and data in Israel are not ours alone: LionWheel has both." They are in the table but not in
  the claim.
- **"Every dropped order comes with its reason" is not a column.** DispatchFlow does this (FR-18),
  but OptimoRoute shows a reason for every order it could not schedule
  ([OptimoRoute help](https://help.optimoroute.com/hc/en-us/articles/34082208648468)), Google's API
  returns 13 skip reason codes
  ([Google reference](https://developers.google.com/maps/documentation/route-optimization/reference/rest/v1/SkippedShipment)),
  and OptiRoutes marks routes that miss time windows. The notes say so: "we do not claim it as new".
- **Price is not claimed either.** DispatchFlow is free to the company, but the cheapest public prices
  in the table are low (LionWheel from $29 a month, Routific free up to 100 orders a month), so the slide
  does not claim to be the cheapest. Compare the "Price from" cells with care: they are not the same
  unit (a month, a route a month, a driver a month, a number of stops or deliveries), and LionWheel's
  price excludes time windows.

#### DispatchFlow's own row

The row is ✓ in every column, with the price "No licence fee". The notes say what it is: "Our row
is what the ARD commits to: the Alpha builds the validated OR-Tools solve first; re-planning and our
own solver are Version 1.0, and the baseline is if time allows." So the ticks are the product the ARD
describes, **not what exists today**:

| Column | What backs the ✓ | When it is built |
|---|---|---|
| Price from: No licence fee | DispatchFlow is a course project, offered free; the company pays only its own running costs (hosting and, once messages are on, SMS): ARD §1.4; NFR-52 | Not a build item |
| Fleet routes, time windows | Planning for a date, a background solve, time windows, capacity and shifts (FR-15 to FR-19; UC-06) | The Alpha: the validated OR-Tools solve is the committed scope (slide 18; ARD §5.2). Not running end to end yet (slide 19 notes) |
| Hebrew planner | Every screen in Hebrew, right to left, and English (NFR-27) | **Not recorded for the Alpha.** The notes of slide 20 say Hebrew is the default, right to left, in the design; the mockups are in English. `Open question — is the Hebrew interface in the Alpha's web app, or later?` |
| Data in Israel | Hosting and company data in Israel (NFR-209); one server in Tel Aviv (ADR-078) | The pilot (M13; ADR-078). The Alpha runs locally on a laptop with synthetic data, so nothing is hosted (ARD §5.2). The ✓ carries four accepted exceptions (push, app builds, app stores, Navigate links: ADR-077), and the GovMap question is open (slide 4) |
| Re-plans, fewest moves | FR-35 to FR-37, NFR-07 | Version 1.0 |
| Separate validator | FR-17, BR-15, BR-42 | The Alpha (slide 18: "OR-Tools solve, 45 s, validated") |
| Baseline comparison | FR-38, FR-39 | "If time allows" in the Alpha (slide 18: "Summary vs. baseline") |
| Solver vs. OR-Tools | FR-42, FR-43, NFR-24 | Version 1.0: "Our own solver" (slides 18 and 28) |

OR-Tools itself is not yet a dependency of the optimizer: the `dependencies` list of
`src/backend/optimizer/pyproject.toml` holds `fastapi`, `numpy` and `uvicorn`, and its `ortools` solver
adapter package is an empty placeholder (#134 is the ticket that writes the daily-solve adapter). Say
"we add", never "you can see it on 29 December".

### The speaker notes, explained

- **"You asked on 10 November what already exists. These systems do what DispatchFlow does: they plan
  delivery routes for a whole fleet, with time windows. We read each vendor's own pages on 30 November
  2026; a dash means their pages do not say."** The sources are the vendors' own pages, not reviews, and
  the products were not tried. This sentence is also the legend for "–".
- **"Closest to us: LionWheel, from Tel Aviv, in Hebrew, with time windows, weight and volume, SMS and
  proof of delivery, its data mostly in Israel, from $29 a month (time windows only in its $499
  plan)."** The point of the bracket is that the $29 price does not buy the time windows DispatchFlow's
  core needs. SMS and proof of delivery are not columns of the table: they are said only here.
- **"OptiRoutes, a US company with a Hebrew right-to-left app, $49 per route a month, re-plans the
  whole day except the routes you lock."** The ✗ in its "Re-plans" cell.
- **"Bringg, an Israeli company, sells an enterprise delivery platform, by quote only."**
- **"Onfleet, from $619 a month for 2,500 deliveries, keeps its data in the US."** Its trust page says AWS
  US-East.
- **"Routific (free up to 100 orders a month, $150 up to 1,000) and OptimoRoute ($35.10 per driver a month,
  billed annually) keep their data in the US and have no Hebrew web planner (Routific suggests Google
  Translate); both re-optimize the day or lock routes."** OptimoRoute's data is "primarily" in the US.
  Its driver app and tracking page do have Hebrew; only the web planner does not.
- **"Spoke Dispatch, formerly Circuit for Teams, $125 a month for 1,000 stops, hosts in the EU."**
- **"Not shown, because they are not similar systems: Google Maps and Waze navigate one driver at a time
  (at most 9 stops in Maps, 1 in Waze), and OR-Tools is a solver library, the engine inside our
  product."** See "Why Google Maps, Waze and OR-Tools are not on the slide".
- **"What we add, which none of these systems advertises: ..."** The four points, each with its IDs:
  FR-35 to FR-37 and NFR-07; FR-17; FR-38 and FR-39; FR-42 and FR-43. The wording is "advertises", like
  the footnote: we read pages, we did not try the products.
- **"Our row is what the ARD commits to: the Alpha builds the validated OR-Tools solve first;
  re-planning and our own solver are Version 1.0, and the baseline is if time allows."** See
  "DispatchFlow's own row". ARD §5.2: re-optimization and its preview, and our own solver, are under "Not
  in the Alpha (Version 1.0)"; the comparison with the nearest-neighbour baseline is "if time allows".
- **"Hebrew and data in Israel are not ours alone: LionWheel has both."** See above.
- **"If asked about dropped orders with reasons: OptimoRoute gives reasons too, so we do not claim it as
  new."**
- **"If asked why not LionWheel: DispatchFlow is free to the company, which pays only its own hosting and
  SMS (ARD 1.4), and it adds the last four columns."** ARD §1.4: "DispatchFlow itself is free: it is a
  course project, offered to the delivery company free of charge, and the company pays only its own
  running costs (hosting and, once messages are turned on, SMS)."

### Questions Avi may ask

**Q:** LionWheel is Israeli, in Hebrew, and costs from $29 a month. Why build this when LionWheel exists?
**A:** LionWheel is the closest system, and the slide says so. It covers a lot of our scope, and it has
Hebrew and mostly Israeli data, which we do not claim as ours alone. But its pages do not show the last
four columns: a re-plan that moves as few deliveries as it can with a preview, a separate validator, a
baseline for every plan, or a solver tested against OR-Tools. Its $29 price does not include time
windows, which start at $499. And this is a course project: the company pays no licence, only its own
running costs, and the research core is what sets the project apart (ARD §1.4; ADR-005). We also do not
say LionWheel could not add these.

**Q:** How do you know none of them has a separate validator or a baseline comparison?
**A:** We do not know it. We know that none of the pages we read advertises one, on 30 November 2026. A
page can leave out a feature the product has, and we did not try the products. That is why the slide
says "advertises" and why the cell is a dash, which means "not on their pages", not "no". If you name a
product that has one, we correct the slide.

**Q:** Your row is all ticks, but little is built. Is that fair?
**A:** The row is what the ARD commits to, not what runs today, and the notes say so. The Alpha builds the
validated OR-Tools solve first. Re-planning and our own solver are Version 1.0, and the baseline is "if
time allows" (ARD §5.2; slide 18). No planning feature runs end to end yet (slide 19). The vendors' cells
are what their pages say today; ours is the plan. The slide shows what we add to the product, not what
the Alpha shows. `Open question — should the shaded row say "planned" for the columns that are not in the Alpha, so the ticks do not read as built?`

**Q:** Hebrew and data in Israel are columns, but LionWheel has them too. Why are they there?
**A:** To be honest about what is not ours alone. A delivery company in Israel would ask for both first,
and LionWheel has both, with data "mostly" in Israel. OptiRoutes has Hebrew right to left. We have both
as requirements (NFR-27, NFR-209), but they do not set us apart, so the claim is the last four columns.
The Hebrew interface is not recorded as part of the Alpha, so do not promise it for 29 December.

**Q:** LionWheel gets "mostly" because some of its data may be kept abroad. Does none of yours leave Israel?
**A:** Some does, under four accepted exceptions (NFR-262, ADR-077): Expo's push service, through APNs and
FCM, receives push tokens and a message that something changed, never personal data; app builds and
updates receive the app's code; the app stores hold testers' store accounts; and Navigate hands a stop's
coordinates to Waze or Google Maps, which also receive the driver's live position while navigating. Our ✓
is for where the server and the company's data are hosted, backups included (NFR-209). Name the
exceptions before Avi does. Whether GovMap is hosted in Israel is not verified (see
[Data stays in Israel](#data-stays-in-israel)).

**Q:** What does it cost the company?
**A:** DispatchFlow is free. The company pays its own running costs (ARD §1.4): hosting, capped at NIS 550
a month with VAT (NFR-52; about NIS 520 to 530 estimated, ADR-078), and SMS only once an Admin turns
messages on (NIS 275 to 680 a month in the ARD, NIS 550 to 850 in the later estimate, NFR-254). The
prices in the table are not like for like: LionWheel's is per month for 50 deliveries and excludes time
windows, OptiRoutes charges per route, OptimoRoute per driver. Some of them have lower sticker prices, so
we do not claim to be the cheapest.

**Q:** Why are Google Maps, Waze and OR-Tools not on the slide?
**A:** They are not similar systems. Google Maps and Waze navigate one driver at a time (at most 9 stops,
the destination included, in Google Maps; one in Waze), with no time windows, no capacity and no several
vehicles. OR-Tools is a solver library, the engine inside our product. We still use all three: Waze and
Google Maps for the turn-by-turn (FR-28), OR-Tools for the solve (FR-20).

**Q:** Is OR-Tools a competitor?
**A:** No. It is an engine, not a product: no screens, no driver app, no messages. It is the default
solver inside DispatchFlow. We compare our own solver with it because it is the standard to measure by,
and we aim to come within 5% of it on static instances, not to beat it (NFR-24; ADR-005).

**Q:** Why do you not claim that every dropped order has a reason?
**A:** Because OptimoRoute and Google's API give reasons too. We do it (FR-18), but it is not new.

**Q:** Will I see the four points on 29 December?
**A:** The validator, yes. Re-planning with its preview and our own solver are Version 1.0 work, and the
baseline comparison is "if time allows" (ARD §5.2). The slide says what we add to the product, not what
the Alpha shows.

**Q:** Do Onfleet and Bringg really lack the fewest-moves re-plan?
**A:** We do not know. Their pages are marketing and do not show how they re-plan, so their cells are
dashes, not ✗: "not on their pages", not "they cannot". Only OptiRoutes, OptimoRoute and Routific have a
✗, because their pages describe re-planning the whole day or locking routes.

**Q:** Why ✗ for OptiRoutes, OptimoRoute and Routific and not a dash? Do they not re-plan?
**A:** They do re-plan. The column asks for re-planning that moves as few deliveries as possible, with a
preview, and their pages describe something else: re-planning the whole day except locked routes, or
locking routes and re-optimizing. The ✗ is our reading of those pages. It is the softest mark on the
slide, so say it that way.

**Q:** Why Hebrew "–" for Bringg and Onfleet, when their driver apps are in Hebrew?
**A:** The column is about the planner, the screen a Dispatcher works in. For both, we confirmed a Hebrew
driver app but not the web side, so it is a dash.

**Q:** Why these seven systems?
**A:** They are the ones that plan delivery routes for a whole fleet with time windows, among those the
team read. The deck does not record how the list was chosen. We can say what we read; we cannot say the
list is complete. If asked about Upper or Baldar: Baldar's pages describe no route optimization, and
Upper plans multi-driver routes only from its Professional plan.

---
## Slide 7 — Goals: plan the day in minutes, keep it valid all day

**Presenter:** Moshe · **Part:** 1

### What is on the slide

Five rows, each with a dark-blue numbered circle (1 to 5), a bold goal name and one line of target:

| # | Goal | Target on the slide |
|---|---|---|
| 1 | Feasible plans | A separate validator approves every plan |
| 2 | Fast planning | Orders to a published plan in ≤ 15 minutes |
| 3 | Live recovery | A repair preview within 30 s |
| 4 | Proven value | ≥ 10% fewer km than manual routes |
| 5 | Research result | Our solver within 5% of an established one |

The title is the main goal (ARD §1.3): "to let a delivery business plan each day's delivery routes
automatically, in minutes instead of hours ... and to keep that plan workable when the day goes wrong".
The same five goals are ARD §1.3 goals 1 to 5. The 10 November deck had four goals (it merged proven value
and the research comparison); the ARD of 12 November and this deck split them.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Feasible plans | Every published route respects each customer's time window, the time each delivery takes, each vehicle's weight **and** volume capacity, and each Driver's shift. | ARD §1.3 goal 1 |
| A separate validator | The *feasibility validator*: a checking component independent of the algorithm, the same for every solver; it rejects any plan that breaks a rule and names the rule. See [The feasibility validator](#the-feasibility-validator). | ARD §1.3; FR-17; BR-15; BR-42 |
| Fast planning | A Dispatcher goes from the day's orders to a published plan. | ARD §1.3 goal 2 |
| ≤ 15 minutes | On "a typical day" (ARD) / on a typical pilot day of 100 to 200 orders (repo). | ARD §1.3; NFR-34 |
| Live recovery | After a disruption the Dispatcher sees a proposed repair, which moves as few deliveries between Drivers as it can. | ARD §1.3 goal 3; FR-37 |
| A repair preview | The preview of what a re-optimization would change for each Driver, before it is accepted. | FR-36 |
| within 30 s | 95% of previews are on screen within 30 seconds of the Dispatcher's request. | ARD NFR-07; repo NFR-07 |
| Proven value | Every plan is compared with a simple baseline, and in a pilot the savings are measured against the company's manual routes. | ARD §1.3 goal 4; FR-39 |
| ≥ 10% fewer km | At least 10% fewer driven kilometres **and** driver-hours, on at least 10 comparable days. The slide shortens it to km. | ARD §1.3; NFR-32 |
| manual routes | The company's own routes before DispatchFlow; in a staged pilot (no company) the comparison is with the nearest-neighbour baseline plan. | NFR-32, NFR-250, FR-407 |
| Research result | The research study: our own solver against an established open-source solver. | ARD §1.3 goal 5; FR-42, FR-43 |
| Our solver | The DispatchFlow solver: a Clarke-Wright savings construction improved by Adaptive Large Neighbourhood Search (ALNS) with simulated-annealing acceptance. See [The solver port and our own solver](#the-solver-port-and-our-own-solver). | FR-42 |
| within 5% of an established one | On the Solomon benchmark instances, with equal time limits (60 s), our solver's objective is on average within 5% of OR-Tools'. See [Solomon benchmarks](#solomon-benchmarks) and [OR-Tools](#or-tools). | NFR-24 |
| ≤ , ≥ | At most, at least. | — |

### Why we chose this

**Why five goals, in this order.** The first four are about the product and run from correctness (1) to
speed (2), resilience (3) and value (4); the fifth is the research study, which "binds the research track,
not the product" (requirements, Research success targets). The title says "plan the day in minutes, keep it
valid all day": goals 2 and 1 for "in minutes" and "valid", goal 3 for "all day".

#### The numbers: origin, how they are measured, and whether they are targets or results

All five are **targets** that nothing has measured yet; no pilot day and no benchmark run exists.

| Goal and number | Where it comes from | How it is measured | Status |
|---|---|---|---|
| 1. "every plan" | ARD §1.3 goal 1; BR-15 (no solution is stored or shown unless the validator accepts it) | Validator tested on its own (NFR-80); accepts published best-known Solomon solutions (NFR-167); rejects a catalogue of crafted violations (NFR-169); a mutation run over `Problem.validate` before the first measured study run ([ADR-091](../../ADRs/ADR-091-study-design-for-the-solver-comparison.md) decision 12) | A rule: tested in the Alpha's success criterion 2 (ARD §5.2: "every solution shown passed the validator, and the validator rejects every case in its test catalogue") |
| 2. 15 minutes | ARD §1.3 goal 2; repo NFR-34 ("on a typical pilot day of 100 to 200 orders"; Q-40 refers to it) and NFR-124 (no slower than the Dispatcher's current method). **No recorded reason for 15** rather than 10 or 30. | In the pilot, from orders in hand to a published plan (NFR-34) | A target for the pilot |
| 3. 30 s | ARD NFR-07 (ARD numbering; the repo's NFR-07 is the same row): "95% of re-optimization previews are on screen within 30 seconds of the Dispatcher's request". The number is a requirement; **no recorded reason for 30**. | 95th percentile (p95), from the request to the preview on screen, under simulated disruptions on a realistic day of 200 stops and 15 routes, over at least 100 samples (ARD §4.1.1; repo NFR-07). See [p95 and how we measure](#p95-and-how-we-measure). A re-optimization has a 20-second search limit and fails 30 seconds past it (BR-84) | A target, measured at M9 (roadmap §2.3) |
| 4. 10% | NFR-32; Q-40 resolved 2026-11-13: "X is 10%, a judgment and not a measurement" | On at least 10 comparable pilot days, kilometres and driver-hours at least 10% below the company's manual routes; comparable means the same weekday and order counts within 20% (NFR-248); actuals come from the apps' report times and position traces (NFR-249) | A judgment-based target for the pilot. Also NFR-123: on-time share no lower than manual |
| 4. 10 comparable days | Q-40: "N is 10 comparable days" (resolved 2026-11-13). **No recorded reason for 10.** | As above | A target |
| 5. 5% | Q-29 (resolved 2026-11-04, **not yet agreed with the academic advisor**): N = 5%, a 60-second limit, 10 runs. NFR-24. **No recorded reason for 5%.** | Mean over instances of the gap (ours − OR-Tools) / OR-Tools on the Solomon instances (56 instances of 100 customers, classes C1, C2, R1, R2, RC1, RC2), each solver run 10 times, one at a time on an idle machine, scored by the shared objective (NFR-24, NFR-110, NFR-111, NFR-112, FR-43). Tested as a one-sided non-inferiority test (ADR-091 decision 7) | A target for the study (Semester B, M11) |
| 5. 60 s | NFR-24; ADR-091: "60 seconds is also the static study's limit" (the upper end of the product's solve limit range, NFR-06) | Same time limit for both solvers on the same hardware | A study parameter |
| 5. 5 s and 1% | Q-30 (resolved 2026-11-04, not yet agreed with the advisor): T = 5 seconds, also run at 1, 2, 10, 20 and 30 seconds, over 300 insertions (10 seeded new orders into each of 30 synthetic plans, NFR-182). NFR-117: "on average no worse than OR-Tools, within a margin of 1% of OR-Tools' mean objective **that the advisor confirms**". **No recorded reason for 5 s or 1%.** | Our solver repairs a live plan; OR-Tools is warm-started from it; both get 5 seconds; both scored by the shared objective (NFR-25, NFR-116, NFR-117, NFR-118) | A target for the study; the 1% margin awaits the advisor (roadmap §5) |

`Open question — why 15 minutes, 30 seconds, 10%, 10 days, 5%, 5 seconds and 1%? The documents record the decisions and the dates (Q-40 on 2026-11-13; Q-29 and Q-30 on 2026-11-04), not the reasons. Avi will ask where 5% comes from.`

**Why the product's numbers are separate from the research numbers.** Goals 1 to 4 bind the product and the
pilot; goal 5 binds the research track only. OR-Tools serves the product whatever the study finds, so a
missed target "is a result to report, not a failed release" (requirements, Research success targets;
ADR-005 "Results are reported whether or not our solver wins"; ARD §1.3: "We will report the result honestly
either way"; ARD R5: "The product never depends on it").

**Why "within 5%" and not "better".** ADR-005: "A student team is unlikely to beat [OR-Tools] on standard
static VRPTW in one academic year"; beating OR-Tools on static instances is an explicit **non-goal** and the
static comparison "measures how close we come" (NFR-24; requirements Non-goals). Where ours "can plausibly
win" is live re-optimization, which is why goal 5 has a second test, the 5-second insertion (ADR-005). The
chosen alternatives and what was rejected are in the ADR: OR-Tools only (rejected: removes the research
component), our solver only (rejected: the product would depend on the least predictable component)
([ADR-004](../../ADRs/ADR-004-pluggable-solver-port.md), [ADR-005](../../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md)).

**Revisit when (ADR-005, ADR-091):** if Python cannot reach enough iterations (Q-17), revisit the solver
core's language, not the port; the advisor changes a value, then ADR-091 is amended; the study's design is
confirmed by the advisor before the first measured run.

### The speaker notes, explained

- **"ARD 1.3. Goal 1 is the backbone: the feasibility validator checks time windows, service time, weight and
  volume capacity and shifts for every plan before it is saved or shown, and names the broken rule, so no
  solver grades its own work (FR-17)."** The ARD's FR-17 ends "Every solution will be checked by the
  feasibility validator before it is saved or shown; a solution the validator rejects fails the solve, which
  lists the broken rules." In the repo the same rule is BR-15 and BR-42, and the FR-17 row is shorter.
  *Service time* is the minutes needed at a stop. The validator lives in the optimization
  service as `Problem.validate`, and the core calls it through `evaluate` for publishing re-checks and
  manual edits ([ADR-044](../../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md);
  [ADR-054](../../ADRs/ADR-054-publishing-re-checks-every-route-against-the-current-fleet.md)).
- **"Goal 2: FR-19, NFR-06."** FR-19: the solve limit is set by the Dispatcher, 45 seconds by default.
  NFR-06: the range. **ARD: 5 to 45 seconds. Repo: 5 to 60 seconds**, and ADR-002 says "a solve runs for 5
  to 60 seconds". The repo's NFR-06 has said 5 to 60 since the first commit of 26 October 2026; the ARD
  narrowed it to 45 and the repo's default moved from 30 to 45 on 11 November "to match the ARD" (Q-21).
  Be careful: the 15-minute goal is *not* the solve limit. It is the whole Dispatcher's workflow: import,
  check addresses, solve (up to 45 s), review, publish.
- **"Goal 3: after a disruption, moving as few deliveries between drivers as it can (NFR-07, FR-37)."** FR-37:
  route stability is part of the re-optimization objective. In the ARD, goods stay on their vehicle: only the
  stops of a vehicle that is out of service, and new orders, move to another vehicle (BR-106). ADR-029 sets a
  penalty per moved stop, starting at 5 minutes of travel time (Q-06).
- **"Goal 4: every plan is compared with a simple baseline; in a pilot, kilometres and driver-hours at least
  10% below the company's manual routes on 10 comparable days (in a staged pilot, below the baseline plan)."**
  The *baseline* is a naive nearest-neighbour plan for the same orders and fleet (FR-39). See
  [The nearest-neighbour baseline](#the-nearest-neighbour-baseline). A *staged pilot* is five working days on
  synthetic data with classmates as Drivers and a stand-in Dispatcher, used if no company is confirmed by the
  pilot milestone (FR-407, NFR-250). "Comparable" means the same weekday and an order count within 20%
  (NFR-248). **Note:** a staged pilot has five days, but the 10% target needs at least 10 comparable days.
  The documents do not reconcile this. `Open question — in a staged pilot of five days, how are 10 comparable days reached, or is N reduced?`
- **"Goal 5 is research (FR-42, FR-43): within 5% of an established open-source solver on the Solomon
  benchmarks at 60 s, and no worse within 1% when inserting a live order in 5 s; a missed target is a result
  we report, not a failed release."** "An established open-source solver" is OR-Tools (NFR-24); PyVRP is only a
  benchmark reference in the harness and never serves a solve (ADR-004; FR-51). The live-insertion test is
  NFR-25, NFR-116 to NFR-118. The 1% is a margin of 1% of OR-Tools' mean objective, proposed to the advisor
  and not yet confirmed (ADR-091 decision 7).

### Questions Avi may ask

**Q:** Where do your numbers come from? Why 10%? Why 5%?
**A:** They are targets we fixed before measuring, not results. Q-40 (13 November) calls the 10% "a judgment
and not a measurement", on at least 10 comparable days. The 5%, 60 s, 5 s and the 1% margin were decided on
4 November and are not yet agreed with the academic advisor; ADR-091 says the advisor confirms them before the
first measured run. Inferred, not recorded: fixing them early keeps the study from being tuned to its result.
`Open question — can anyone give the reason for 5% specifically?`

**Q:** What if your solver misses the 5%?
**A:** It is a result we report, not a failed release. OR-Tools runs the product (ADR-005, R5). The ARD
commits to reporting honestly either way (ARD §1.3 goal 5). Beating OR-Tools on static instances is a
stated non-goal; the research aims at live insertion.

**Q:** Why should a Python solver compete with OR-Tools at all?
**A:** It is the research component that sets the project apart; without it the product would be an
OR-Tools integration with a map (ADR-004, ADR-005). Whether Python reaches enough ALNS iterations is an open
risk (Q-17, R5); evidence of 2026-10-10 was about 1,800 iterations in 30 s on a 200-stop day, and the
benchmarks decide.

**Q:** Is 15 minutes for planning realistic, and how will you measure it?
**A:** The solve limit is 45 seconds by default; the rest is import, checking flagged addresses, reviewing and
publishing. We measure it in the pilot (NFR-34) and require it to be no slower than the Dispatcher's current
method (NFR-124). Nothing has been measured yet. The ARD's Alpha demo runs from import to routes on the map in one
scripted session, which is evidence of the flow, not of the 15 minutes.

**Q:** Why a "preview" in 30 seconds and not an automatic repair?
**A:** Only a person starts and applies a re-optimization (FR-35, FR-36); the preview shows what changes for
each Driver so the Dispatcher can accept or decline. Automatic re-optimization without a Dispatcher is a
deliberate cut (ADR-090). The 30 s is measured at p95 from request to preview on screen (NFR-07).

**Q:** Is a mutation-tested validator not overkill for a student project?
**A:** The validator judges every solution of every solver, so a rule it fails to enforce bends every result.
That is why it has its own tests, a crafted violation catalogue and one mutation run before the first measured
study (BR-42; ADR-091 decision 12).

**Q:** What does "proven value" prove if there is no company yet?
**A:** In a staged pilot the comparison is against the nearest-neighbour baseline, and the report says the
pilot was staged (NFR-250). That is weaker evidence than a real company's manual routes, and R1 records it.

---

## Slide 8 — Big picture: input, processing, output

**Presenter:** Naim · **Part:** 1

### What is on the slide

Three cards left to right, joined by two amber chevrons (">") that show the direction of flow: a grey
"Input" card, a navy "DispatchFlow" card, a grey "Output" card. Under them, one bold line: "Admin ·
Dispatcher · Driver: web and phone app · Recipients: SMS".

| Input | DispatchFlow (processing) | Output |
|---|---|---|
| Orders: form or file | Geocode (GovMap) | Routes on a map |
| Fleet and shifts | Travel times (OSRM) | Drops, with reasons |
| Customers, addresses | Background solve | Driver route + Navigate |
| Reports, proofs, GPS | Validator checks | SMS to recipients |
| SMS replies | Pick SMS messages | Summary vs. baseline |

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Orders: form or file | A Dispatcher types an order or imports a CSV (Alpha) or Excel (later) file. Each order has a customer, delivery window, weight, volume, minutes at the stop, priority and whether it may be left at the door. | ARD §1.5; FR-09, FR-10; UC-05 |
| Fleet and shifts | Depots, vehicles (weight and volume capacity, start and end depot), Drivers (shift hours, vehicle) for each date. | ARD §1.5 |
| Customers, addresses | A customer has an address, a usual delivery window, notes and a phone. | ARD §1.5 |
| Reports, proofs, GPS | While the day runs, Drivers' stop reports (arrived, delivered, failed), proofs of delivery and positions every 30 seconds while a route is in progress; the Dispatcher also records disruptions. A position older than 5 minutes or implying over 200 km/h is ignored when re-planning. | ARD §1.5, §2.3; FR-29, FR-30, FR-31 |
| SMS replies | Recipients' ratings, comments and opt-outs. | ARD §1.5; FR-357, FR-360, FR-363 |
| Geocode (GovMap) | Convert addresses to coordinates; flag doubtful matches. See [GovMap](#govmap). | ARD §1.5; FR-12, FR-63; ADR-085 |
| Travel times (OSRM) | Compute travel times between every pair of stops from the road network. See [OSRM and OpenStreetMap](#osrm-and-openstreetmap). | ARD §1.5; NFR-57 |
| Background solve | The solve runs as a background job whose progress the Dispatcher can watch, because it outlasts a request. | FR-16; [ADR-002](../../ADRs/ADR-002-core-backend-and-separate-optimization-service.md) |
| Validator checks | Every solution is checked by the feasibility validator before it is saved or shown, and again when a plan is published. See [The feasibility validator](#the-feasibility-validator). | ARD §1.5; BR-15, BR-21; ADR-054 |
| Pick SMS messages | Decide which SMS message each stop's Recipient is due, and read their replies. See below. | ARD §1.5 ("deciding which SMS message each stop's recipient is due, and reading their replies") |
| Routes on a map | Routes drawn along the roads, with each stop's planned arrival time, on a map, a timeline and a table. | FR-24; ARD §1.5 |
| Drops, with reasons | The orders that could not fit, each with the reason, for example "weighs 450 kg; the largest vehicle carries 400 kg". | FR-18, FR-144; ARD §1.5 |
| Driver route + Navigate | Each Driver's own route on the phone, with a button that opens Waze or Google Maps. | FR-27, FR-28 |
| SMS to recipients | The messages of slide 5. | FR-49, FR-351 to FR-356 |
| Summary vs. baseline | The daily summary (distance, driving time, stops, delivered and failed, on-time share, vehicles used, dropped orders, average rating) against the nearest-neighbour baseline. | FR-38, FR-39, FR-362 |
| Admin · Dispatcher · Driver: web and phone app · Recipients: SMS | Who uses what: three roles use both apps; Recipients use no app. | ADR-035; ARD Table 2.1 |

### Why we chose this

**Input, processing, output.** It is the structure the course's ARD template asks for ("a high-level view of
its inputs, functionality, processing and outputs", ARD §1 intro and §1.5). The slide is ARD §1.5 reduced to
five bullets a column.

#### The core holds every record and is the only part the apps call

- **Choice:** the Java **core** is the system of record, on PostgreSQL, and "the only server the two clients
  talk to"; it serves the versioned client API (`contracts/client-api/v1`) ([ADR-002](../../ADRs/ADR-002-core-backend-and-separate-optimization-service.md);
  ARD glossary "Core backend").
- **Reasons:** it keeps one place for the business rules, access control and the record of the day; the
  phone app and the web app both read through the core (ADR-002; ADR-035). The team knows Java and Spring and
  the ecosystem is mature (ADR-002 Context). See [Java 25](#java-25) and
  [Spring Boot and Spring Modulith](#spring-boot-and-spring-modulith).
- **Structure inside:** a monolith with one module per bounded context, decided as a Spring Modulith
  ([ADR-040](../../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md)); today
  ArchUnit rules check the layers, and Modulith's `verify()` is not added yet. Each module is
  built as ports and adapters ([ADR-001](../../ADRs/ADR-001-domain-driven-design-with-hexagonal-architecture.md)).
  See [DDD and hexagonal architecture](#ddd-and-hexagonal-architecture).
- **Alternatives rejected:** one service per bounded context (three people, one VM, an undecided context map
  at the time; only the optimizer has a reason to run apart) (ADR-002).

#### The optimizer is a separate Python service behind a solver port

- **Choice:** two services that "meet only at a versioned OpenAPI contract"; only the core calls the
  optimizer; the optimizer receives the whole problem in the request and returns a solution, reads no
  database and does not own the plan; a solve is an asynchronous job ([ADR-002](../../ADRs/ADR-002-core-backend-and-separate-optimization-service.md),
  decided 2026-10-30; amended by ADR-038 for Java 25). See [Python and FastAPI](#python-and-fastapi).
- **Reasons (ADR-002 Context):** OR-Tools has its richest ecosystem and documentation in Python; the
  DispatchFlow solver is a research component that iterates on its own schedule, apart from the backend's;
  PyVRP, the benchmark reference, is a Python library; a solve runs for seconds to a minute so it cannot sit
  inside a request.
- **What it costs (ADR-002 Consequences):** two languages and two toolchains; the routing problem has two
  models (one in Java, one in Python) that only the contract keeps in step; the call can fail in ways an
  in-process call cannot, so the core turns each failure into a failed solve; one more deployable to run.
- **Alternatives rejected (ADR-002):** one Java backend calling OR-Tools through Java bindings (ties the
  research work to the backend's release cycle; the plan judges the Python ecosystem richest); an all-Python
  backend (the team chose Java and Spring for familiarity, and the system of record is the larger part of the
  code); running the Python optimizer inside the Java process (needs an embedded runtime and the interface
  would not be the contract); one service per bounded context; one service per solver.
- **Revisit when (ADR-002):** Q-17 shows Python cannot reach enough iterations (then revisit the solver
  core's language; the service boundary stays unless the new language is Java); the research solver is
  dropped (then Java bindings may remove a service); a solver needs a different runtime or must scale alone.

#### Behind one solver port (ADR-004)

- **Choice:** every solver sits behind one `Solver` port inside the optimizer; a solve names the solver; the
  registry has OR-Tools and our solver; PyVRP lives only in the benchmark harness. The port takes a problem, a
  start, a budget and a seed and returns a solution ([ADR-004](../../ADRs/ADR-004-pluggable-solver-port.md),
  2026-10-27; amended by [ADR-044](../../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md)).
  See [The solver port and our own solver](#the-solver-port-and-our-own-solver).
- **Reasons:** "the product must never depend on the research solver succeeding", and the research solver must
  be comparable on equal terms: same input, same time limit, same feasibility rules and same objective. One
  judge (the validator and the shared objective) scores every solver; solvers are never compared on the
  objective they report themselves (ADR-004).
- **Alternatives rejected (ADR-004):** OR-Tools only (removes the research component); our own solver only,
  with OR-Tools as a benchmark (the product would depend on the least predictable component); a `Solver`
  interface in the Java backend (the solvers are Python); one service per solver (duplicates translation,
  validation and the API contract).
- **Revisit when (ADR-004):** a solver needs a different runtime or must scale on its own; a solver cannot
  be expressed through the shared problem and solution without losing what makes it worth having.
- **A wording to correct:** the notes say "behind one solver port, so our own solver can replace it". ADR-004
  and ADR-005 say our solver is added **alongside** OR-Tools and chosen by name; OR-Tools "is the solver the
  product runs on", the default for every solve and re-optimization, and our solver is a research track that
  the product never depends on (R5). It can replace OR-Tools only by a change of the default in the core's
  planning settings, if ADR-005's revisit trigger fires. Say "so that our own solver can be added beside it,
  and compared", not "replace".

#### What "Pick SMS messages" means

It is the Messaging part of the core deciding **which SMS, if any, each stop's Recipient is due right now**.
Each trigger is a rule: when a route starts, each Recipient gets "out for delivery" (FR-351); when a stop's
projected arrival is 15 minutes away or less and its route is in progress, "arriving in about 15 minutes"
(FR-352); when the projection moves 30 minutes or more from the arrival last sent, "time changed" (FR-353,
at most twice per stop); when the order is dropped, moved or cancelled, a change notice (FR-354); when the
stop's first outcome is *failed*, "missed you" (FR-355); when it is *delivered*, a confirmation that, while the
rating switch is on, asks for a rating (FR-356). A message is only added while messages are on, to a phone
that has not opted out and is an Israeli mobile (FR-350, FR-363, FR-378), each type is sent at most once per
stop except "time changed", and a message not accepted by the provider within 15 minutes of its trigger is
dropped so nobody gets a stale message (NFR-190, NFR-191). Sources: ARD §1.5; domain document
(`StopMessages`); [ADR-031](../../ADRs/ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md);
[ADR-108](../../ADRs/ADR-108-messaging-appends-opt-ins-holds-its-fixed-wording-and-cuts-comments-to-500-characters.md).
"Pick" is the deck's plain-language word; the ARD says "deciding which SMS message each stop's recipient is
due". Not in the Alpha.

### The speaker notes, explained

- **"ARD 1.5."** The slide is ARD §1.5 "Software Context": inputs, functionality, processing, outputs, and
  three scenarios (morning planning, breakdown, end of day).
- **"The core service holds every record and is the only part the apps call."** See above. The ARD glossary
  says the same.
- **"The optimization service solves, in Python with OR-Tools, behind one solver port, so our own solver can
  replace it."** See the wording to correct above. OR-Tools: Google's open-source optimization library; its
  routing solver runs the product (ARD glossary; [OR-Tools](#or-tools)).
- **"Every solution passes the same validator before anyone sees it."** BR-15, BR-42.
- **"Inputs in full: orders by form, CSV or Excel, each possibly marked leave-at-door; depots, vehicles,
  drivers and shifts; customers and addresses; drivers' reports, proofs and positions; recipients' SMS
  replies (ratings, comments, opt-outs)."** ARD §1.5 Inputs. Plus road data, which comes from the OpenStreetMap
  extract, and the disruptions the Dispatcher records. In the Alpha, inputs are UTF-8 CSV and forms, synthetic
  data, no phone, no GPS (ARD §4.2.1; roadmap §4.1).
- **"Outputs: routes with arrival times on a map, dropped orders with reasons, each driver's route with a
  Navigate button, SMS messages, and the daily summary against the baseline, with ratings."** ARD §1.5 Outputs.
  Also alerts and the re-optimization preview, which the slide does not list.
- **"The detailed design belongs to the ADD."** The ADD (Application Design Document) is due on
  5 January 2027 as part of iteration 1; it is assembled from the domain document, the tech stack, the ADRs
  and the roadmap ([roadmap §1](../../roadmap.md#1-the-course-calendar); see
  [ARD, ADD and ADRs](#ard-add-and-adrs)).

**What exists today (for "is this built?").** The slide shows the target design. `docs/architecture/architecture.md`
says that today the core and the optimizer each start and answer a health probe, the core's persistence
adapters store every module's aggregates in PostgreSQL, the core serves two operations of the client API
(`openPlan`, `requestSolve`) that no screen calls yet, the optimizer holds the domain (validator, objective,
drop reasons) and a declared application layer that nothing calls, and no solver adapter exists yet. The
roadmap puts the walking skeleton (M0) at 12 to 22 November and the optimizer's daily solves (M1) at 16 November
to 6 December. Say "the skeleton and the domain layer exist; the end-to-end solve is the Alpha's first goal"
(ARD §5.1, the ARD's R8; roadmap §2.2). The ARD's R8 is not a row of slide 16's risk table; see
[slide 16](#slide-16--risks-and-how-we-handle-them).

### Questions Avi may ask

**Q:** Why two services and two languages? Is that not too much for four people?
**A:** It was a trade: OR-Tools' Python ecosystem and the research solver's iteration pace against the cost of
two toolchains (ADR-002). The core and the optimizer meet only at a versioned OpenAPI contract, with code
generated on both sides, so the coupling is one file. The ARD names the integration risk as its R8 (Table 5.1) with
the mitigation: contracts first, the core's domain layer complete, and the Alpha's first goal is one solve flowing
end to end, with the early warning "no end-to-end solve by 15 December". The ARD's R8 is not on slide 16, but it is
still in the ARD. We would revisit if Python cannot reach enough
iterations (Q-17).

**Q:** Why is the validator a separate step and not part of the solver?
**A:** So no solver grades its own work. One definition of feasibility judges OR-Tools, our solver, manual edits
and the publishing re-check, and research scores (BR-42; ADR-004, ADR-044). It runs in the optimizer as
`Problem.validate`; the core calls it for publishing re-checks and manual edits (ADR-054).

**Q:** What happens if the optimizer is down?
**A:** Published routes, Drivers' reports, hand-overs and order cancellations keep working (NFR-42). A route
changed while the optimizer is down is marked not yet checked and is checked when it returns (ADR-058). A
queued solve survives a restart of the core (NFR-12).

**Q:** Why does every app go through the core and never to the optimizer?
**A:** The optimizer has no database and does not own the plan; the core holds every record, enforces the
access rules and records the day. Only the core calls the optimizer (ADR-002). This is the line that keeps
a Driver from reaching another Driver's route (BR-02) in one place.

**Q:** What does "Pick SMS messages" do when a message cannot be sent?
**A:** Everything else keeps working without waiting for the SMS provider (NFR-189). A message
not accepted within 15 minutes of its trigger is dropped, so nobody gets a stale message, and each message is
sent at most once (NFR-190, NFR-191).

**Q:** Where does the data live, and who can see it?
**A:** On one AWS virtual machine in Tel Aviv (`il-central-1`), built with Terraform, capped at NIS 550 a
month with VAT for hosting (ADR-078; NFR-52). The company's data stays in Israel except for four accepted
exceptions (push, app builds, app stores, Navigate links) (ADR-077; NFR-209). In the Alpha everything runs
locally on a laptop (ARD §4.2.1).

**Q:** The Input list shows GPS and phone proofs, yet the Alpha has no phone. Is the slide not misleading?
**A:** The slide is the product's big picture, from ARD §1.5. Part 2 says what the Alpha contains: web only,
synthetic data, no GPS and no photos (ARD §4.2.1, §5.2).

---

## Slide 9 — Actors and the 14 use cases

**Presenter:** Bentzion · **Part:** 1

### What is on the slide

Four columns, left to right, laid out along one delivery day: **Setting up**, **Planning the day**,
**Running the day**, **Measuring results**. Each use case is a grey card with a numbered ring and its name.
Some cards carry a small grey line under the name; that line says who else takes part.

- **Ring colour = the actor who starts the use case.** Legend along the bottom: Admin (grey), Dispatcher
  (dark blue), Driver (orange), Recipient (red), Development team (purple).
- **Setting up:** 01 Set up DispatchFlow (grey, "with the email sender"); 02 Give people access (grey,
  "with the email sender"); 03 Set up the fleet (blue); 04 Keep customers current (blue, "with the geocoder").
- **Planning the day:** 05 Load the day's orders; 06 Plan the day; 07 Publish the plan ("drivers notified");
  all blue.
- **Running the day:** 08 Drive the route (orange); 09 Watch the day (blue); 10 Recover from a disruption
  (blue, "drivers alerted"); 11 Change a route without optimizing (blue); 14 Know when it comes, and rate it
  (red ring, bold name, pale amber card, "with the SMS provider").
- **Measuring results:** 12 Review the day (blue); 13 Compare the solvers (purple).
- Bottom right, in red: "UC-14 added after 10 November".

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Use case (UC-nn) | One goal of one actor, with a main flow and its failures. Each one also becomes an end-to-end test scenario. | ARD §2.2; NFR-83 |
| Admin | The company's owner or office manager. Manages users and company settings, and can do everything a dispatcher can. Uses DispatchFlow a few times a month. | ARD Table 2.1; FR-03 |
| Dispatcher | Plans and runs the day, usually from the web app at a desk. Works under time pressure, mostly in Hebrew. | ARD Table 2.1 |
| Driver | On the road all shift, phone mounted in the vehicle, one-handed, in sunlight, often with weak signal. Gets a route and sends stop reports, proofs and positions. | ARD Table 2.1 |
| Recipient | The person who receives a delivery. Uses no app, gets SMS, may reply with a rating from 1 to 10. | ARD Table 2.1; FR-49 |
| Development team | The four students. They run the solver study (benchmarks and disruption simulation) from a configuration file, and run audited server steps on a written request from a person the company names. | ARD Table 2.1; FR-291, FR-292, FR-346 |
| The small line under a name | Actors that take part without starting the use case: the dashed lines of ARD Figure 2.1. | Deck notes; ARD Figure 2.1 |
| Email sender, geocoder, SMS provider | Outside parties, not people. The email sender delivers set-password and recovery links ([email sender](#email-sender)); the geocoder turns addresses into coordinates ([GovMap](#govmap)); the SMS provider sends messages to recipients and passes replies back ([SMS provider](#sms-provider)). | ARD Table 2.1 |
| Drivers notified / drivers alerted | The Driver is a dashed participant in UC-07 (they get "route ready") and UC-10 (they get "route changed"). The alert reaches the phone app as a push notification ([push notifications](#push-notifications)). | ARD Figure 2.1; ARD Table 2.1 |
| UC-14 added after 10 November | UC-14 did not exist on 10 November: the mentor asked for recipient messages on 2026-11-10 and PR #44 added the use case on 2026-11-11. | PR #44; ADR-031 |

**The five actors on the legend.** Admin, Dispatcher, Driver, Recipient, Development team. ARD Table 2.1 lists
ten actors in all: these five plus five non-human ones (geocoding provider, email sender, phone notification
service, navigation app, SMS provider). The legend shows only the five that *start* a use case.

**The 14 use cases, one line each.** "What it is" follows ARD Table 2.2 and [use-cases.md](../../requirements/use-cases.md).

| UC | Name | Starts it | Also takes part (small line) | What it is | Why it sits in this column |
|---|---|---|---|---|---|
| 01 | Set up DispatchFlow | Admin | Email sender | The Admin receives a set-password link for the account made at installation, sets a password, signs in and sets the company's settings. | Done once, before anything else. use-cases.md calls the whole column "Set up, as needed". |
| 02 | Give people access | Admin | Email sender | The Admin creates users with one or more roles; each gets a set-password link by email. A leaver is deactivated; the last two Admins cannot be demoted. | Same: nobody can plan or drive until people have accounts. |
| 03 | Set up the fleet | Dispatcher | none | Define depots; register vehicles and drivers; set a date's drivers, shifts and vehicles; retire what is no longer used. | A day cannot be planned without vehicles and drivers (UC-06 precondition). Inferred: the per-date roster (FR-54) makes this closer to daily than UC-01 and UC-02, but ARD §3 groups it with Setting up. |
| 04 | Keep customers current | Dispatcher | Geocoder | Create or import customers; check their locations on the map; drag a wrong one. | Orders need customers with coordinates (BR-14), so it comes before loading orders. |
| 05 | Load the day's orders | Dispatcher | none | Import a file, enter orders by form, or copy a previous day. Any invalid row: nothing is imported. | First step of the day itself; UC-06 needs its orders. |
| 06 | Plan the day | Dispatcher | none | Check known problems, solve, review map, timeline and table, edit by hand. | The core of the product: orders in, routes out. |
| 07 | Publish the plan | Dispatcher | Drivers (notified) | Publish; the system re-checks the plan; every driver is alerted and sees their own route. | The hand-off from planning to running: before it, drivers see nothing (BR-41). |
| 08 | Drive the route | Driver | none drawn (Waze or Google Maps takes part, see below) | Load the vehicle, start, navigate, deliver with proof or fail with a reason, finish. | Needs a published plan; happens during the day. |
| 09 | Watch the day | Dispatcher | none | Follow vehicles and stop statuses live; act on alerts. | During the day. |
| 10 | Recover from a disruption | Dispatcher | Drivers (alerted) | Mark a vehicle or driver unavailable or add orders; re-plan; review the preview; accept. | Only when the day goes wrong; needs a published plan with routes in progress. |
| 11 | Change a route without optimizing | Dispatcher | none | Hand a route to another driver, or cancel an order. | During the day; a manual change, no solver. |
| 12 | Review the day | Dispatcher | none | Daily summary and baseline comparison; export. | After the day: it measures what happened. |
| 13 | Compare the solvers | Development team | none | Run the benchmarks and the disruption simulation from a configuration; analyse the results. | ARD §3.4 "Measuring results" holds the solver study. use-cases.md puts it "off to the side" because it is research, not a day's work. |
| 14 | Know when it comes, and rate it | Recipient | SMS provider | The recipient gets "out for delivery", "arriving in about 15 minutes" and "delivered" messages, replies with a rating 1 to 10 and gets a thank-you. | The messages go out while the route is being driven (use-cases.md puts UC-14 "during the day"); the rating comes just after delivery. |

Sources for the rows: ARD Table 2.2; ARD Figure 2.1; [use-cases.md](../../requirements/use-cases.md) ("The day"
diagram); requirements.md use-case table.

### Why we chose this

**Why a column per stage of the delivery day.** The ARD organizes chapter 3 as a hierarchy that follows the
course of a delivery day: setting up, planning, running, measuring (ARD §3, Figure 3.1). The slide reuses that
order so a reader can find every use case without the ARD table. The four columns lay the use cases out
along one delivery day, as the notes say: setting up, planning the day, running the day, measuring results.
This stage-column design was decided on 29 November while the deck was built; ARD chapter 3 groups its
requirements in the same four stages.

**Why an Admin can do everything a dispatcher does (FR-03).** Q-12 (resolved 2026-10-11) decided it: an Admin
does everything a Dispatcher does, plus the company and its users; the permission matrix under FR-03 is the
result, and ADR-068 has the server authorize every handler by role. The ARD profile says the Admin is the
company's owner or office manager. **No recorded reason** why the owner needs the dispatcher's powers.
Inferred: in a small company the owner often covers the dispatcher, and a dispatcher who also drives or an
Admin who also dispatches is the normal case. One account holds several roles (ADR-036; FR-293), so a person
"may do everything any of them allows". The server checks roles on every call (NFR-85).
`Open question — why must an Admin be able to do everything a Dispatcher does (FR-03), rather than only manage users and settings?`

**Why UC-14 was added.** Decided on 2026-11-10 and 2026-11-11: the mentor, Avi Segal, asked on 2026-11-10 for
messages to the people who receive deliveries, with a rating by SMS reply after delivery (ADR-031). PR #44 (merged
2026-11-11) added the Recipient's use case as UC-14, with FR-349 to FR-363 and FR-371 to FR-384, and the ARD was
updated the same day (#50). It is number 14 and not slotted after UC-12 because IDs are never renumbered
(`docs/CLAUDE.md`, Requirements). Alternatives ADR-031 considered: Twilio (about 16 to 40 times as costly, rejected)
and the WhatsApp Business Platform (needs the company's own Meta business verification, and recipients without
WhatsApp would get nothing); the rating question stays off until legal advice answers Q-95. Revisit: ADR-031's
"Revisit when" (for example WhatsApp once a company is verified). See [SMS provider](#sms-provider).

**Why the small line on UC-08 is empty.** ARD Table 2.1 lists the navigation app (Waze or Google Maps) as an
actor, but ARD Figure 2.1 does not draw it and neither does the slide.

**Where the Alpha stands.** The slide shows all 14. The Alpha builds only a slice: UC-05 and UC-06, then a
browser version of UC-07 and UC-08; UC-10 and UC-11 come at M9 and UC-14 at M12 (roadmap §4.1; ARD §5.2).

### The speaker notes, explained

- **"From ARD Table 2.1 and Figure 2.1."** The actor table and the use-case diagram of the ARD (pages 5–6 and 9).
- **"The colour of the ring is the actor who starts the use case; the small line under a name is who else takes
  part (the dashed lines in Figure 2.1)."** In the figure, Admin has solid lines to UC-01 and UC-02; Dispatcher to
  UC-03 to UC-07 and UC-09 to UC-12; Driver to UC-08; Development team to UC-13; Recipient to UC-14. Dashed:
  email sender to UC-01 and UC-02; geocoding provider to UC-04; Driver to UC-07 and UC-10; SMS provider to UC-14.
- **"An Admin can also do everything a dispatcher does (FR-03), and one person may hold several roles."** See above.
- **"UC-05, UC-06 and UC-08 are detailed on the next slides."** The ARD details five (UC-05, 06, 07, 08, 10), "the
  five that carry the product's main path" (ARD §2.2). The deck shows three.
- **"UC-14 is new since 10 November."** See above.
- **"The Development team runs the solver study (UC-13) and the audited server steps."** Audited steps: creating
  or deactivating Admins, exporting data and handling personal-data requests, only on a written request from a
  person the company names (ARD Table 2.1; FR-291, FR-292, FR-346; NFR-49).

### Questions Avi may ask

**Q:** Why is UC-13 (comparing solvers) a use case at all? It is research, not something a user does.
**A:** The study is a deliverable of the course and of the product's evidence: we run both solvers on the same
problems and report the result whatever it is (ARD §3.4; FR-42 to FR-46; R5). We modelled it as a use case with
the Development team as actor so it has a main flow, failures and a test, like the others. use-cases.md keeps it
"off to the side" of the delivery day (use-cases.md, "The day").

**Q:** Fourteen use cases for four people. Is that too much?
**A:** The ARD says so itself: R2, scope larger than four can deliver, is rated H/H (ARD Table 5.1). We answer
with a narrow Alpha (UC-05 and UC-06, then a browser-only UC-07 and UC-08), and everything else is "if time
allows" or Version 1.0 (ARD §5.2; roadmap §4.1). Every use case stays in the document so the product is defined
once, but only a slice is promised.

**Q:** Why can the Admin do everything a dispatcher does? Is that least privilege?
**A:** It is a deliberate rule from Q-12 (2026-10-11): the Admin is the company's owner or office manager, and
one person often does both jobs. The server still checks the role on every call (NFR-85), and a Driver sees only
their own route (BR-02). Least privilege holds per role; an account with two roles gets the union (FR-293).
No further reason is recorded.

**Q:** Why was UC-14 added after the 10 November presentation, and does it change the plan?
**A:** You asked for recipient messages and ratings on 10 November. We added UC-14 on 11 November with its rows
(PR #44) and every new row is a Must, which raised the Must count from 166 of 341 functional rows to 208 of 379
that day (PR #44 body). It is outside the Alpha: UC-14 comes at M12 (roadmap §4.1), and it adds to risk R2.

**Q:** Which use cases does the Alpha actually run?
**A:** The Alpha is local, web-only and on synthetic data: import, solve, view, publish, a driver in a browser
reporting with a signature, and the summary (roadmap §4.2). Re-optimization (UC-10), hand-over (UC-11) and
messages (UC-14) are not in it (ARD §5.2, "Not in the Alpha").

**Q:** Why is "Set up the fleet" in the first column if drivers' shifts change every day?
**A:** Depots, vehicles and drivers are set up once and retired when no longer used; the per-date roster (FR-54)
is the part that changes daily. The ARD groups all of UC-03 with setting up. Inferred; no document records why
the roster was not split out.

---

## Slide 10 — Sample input and output (ARD Appendix A)

**Presenter:** Bentzion · **Part:** 1

### What is on the slide

Two tables. **Input: the import file**, with 4 rows (B-201 to B-204); the B-203 row has a pale amber background
(its door value is "yes"). **Output: one route, and what was dropped**, with 5 rows (sequence 0 to 4). Under it
an amber bar: "Dropped: B-204 · time window, would delay a more important stop". Both tables have dark blue
header rows.

### Word by word

**Input columns** (ARD Table A.1 has more columns: customer name, phone and date; the slide shows eight).

| Column | What it means | Example | Source |
|---|---|---|---|
| ref | The order's reference from an outside system; must be unique on a delivery date. | B-201 | FR-85, FR-211; ARD Table A.1 |
| address | The customer's address. A row names its customer by address; the system matches it on normalized address text. | Derech Hebron 60, Be'er Sheva | FR-205, FR-310, FR-398 |
| window | The delivery window, from-to (two columns, from and to, in the ARD). An arrival must start inside it, except for a leave-at-door order. | 08:00–09:00 | FR-17; BR-35; BR-119 |
| kg | Weight demand, positive, in kilograms. | 15 | BR-50 |
| litres | Volume demand, positive, in litres. | 30 | BR-50 |
| min | Minutes needed at the stop (service time), positive. | 5 | BR-35 |
| priority | 1 to 5; **1 is the highest**, a blank means 3. | 2 | BR-53; ARD Appendix A |
| door | "yes" if the order may be left at the door; blank means no. | no | FR-364 |

Hidden columns (in the ARD): `name`, `phone` (create a new customer if the address matches none), `date` (the
delivery date, 10/11/2026 in the ARD). The deck notes say so.

**Priority: 2, 3 and 5.** A **higher number is less important**. BR-53: "a whole number from 1, the highest, to
5, and a row without one gets 3". FR-09: "priority (1 to 5)"; ARD FR-09: "from 1 (highest) to 5". The number sets
what dropping the order costs: BR-54 and BR-126 make a drop cost K × (6 − priority), so priority 1 costs
5 units, 2 costs 4, 3 costs 3, 5 costs 1 (ADR-049). So B-201 (2) is important, B-202 and B-203 (3) are the
default, and B-204 (5) is the cheapest to drop. The slide never states the scale: say it aloud.
See [the objective, priorities and drops](#the-objective-priorities-and-drops).

**Output cells.**

| Cell | What it means |
|---|---|
| Seq. 0 to 4 | Order on the route: 0 is leaving the depot, 4 is the return to the depot. Routes start and end at depots (BR-40). |
| Arrival | Planned arrival time at the stop (ETA), in [Israel local time](#israel-local-time). |
| Stop | Order reference and address; "(door)" marks a leave-at-door order. |
| Window | The order's delivery window; "—" for the depot. |
| Load after (kg) | Weight still on the vehicle after serving that stop. |
| Depot, leave 07:30, 80 | The vehicle leaves loaded with 80 kg. |

**Arithmetic check (done for this guide).**

| Check | Working | Result |
|---|---|---|
| Load at departure = sum of served weights | 15 + 40 + 25 = 80 | Consistent |
| Load after stop 1 | 80 − 15 = 65 | Consistent |
| Load after stop 2 | 65 − 40 = 25 | Consistent |
| Load after stop 3 | 25 − 25 = 0 | Consistent |
| B-204's 10 kg | Not loaded, as it is dropped | Consistent |
| Arrival inside window, stop 1 | 08:05 in 08:00–09:00 | Inside |
| Arrival inside window, stop 2 | 08:40 in 08:30–10:30 | Inside |
| Arrival inside window, stop 3 | 09:25 in 09:00–11:00 | Inside |
| Time chain | leave 07:30; drive 35 min → 08:05; serve 5 → 08:10; drive 30 → 08:40; serve 8 → 08:48; drive 37 → 09:25; serve 5 → 09:30; drive 25 → 09:55 | Consistent: 127 min driving + 18 min service = 145 min = 07:30 to 09:55 |

So the example is **internally consistent**. Limits of the check:

- The slide gives no vehicle capacity, so "capacity respected" cannot be checked. Volume served is 30 + 90 + 60 =
  180 litres, not shown in the output.
- The leg times (35, 30, 37, 25 minutes) are illustrative. Inferred: they look long for stops this close in
  Be'er Sheva and Omer, so do not defend them as realistic.
- The drop reason cannot be verified from the data: no travel-time matrix is given. The reason as written in the ARD is
  "no van reaches Lehavim by 09:30 without delaying a more important stop". After serving B-203 the vehicle leaves at
  09:30, so it could not be in Lehavim by 09:30 on this route, which matches the wording; whether another order
  of stops would work is not shown.
- **Door order.** B-203 is a leave-at-door order, so its window is only a preference (BR-119) and an arrival
  outside it costs 5 × the minutes outside (BR-120). On this route it arrives inside its window anyway.

**"Illustrative data, not measured."** The numbers were invented for the ARD to show the shape of an input and an
output. ARD Table A.2's caption says "illustrative values, not measured results". Nothing here comes from a
solve. No performance target has been measured yet either (Q-86: "None has been measured yet").

### Why we chose this

**Why the import file looks like this.** The columns are the named columns of a downloadable template (FR-309,
FR-84); the ARD calls Table A.1 "the draft the Alpha implements". The deck keeps eight columns so the table fits.
ADR-086 (2026-11-14) later fixed the real template names: `customer_name`, `address`, `phone`, `date`,
`window_start`, `window_end`, `weight_kg`, `volume_l`, `service_min`, `priority`, `leave_at_door`, `reference`
and more, in Hebrew or English. So the slide's `ref`, `window`, `kg`, `litres`, `min` and `door` are the ARD's
draft headings, not the final ones.

**Why a row names its customer by address.** One import file, no customer ID needed: a row matches a customer on
normalized address text, creates one from its name and phone if none matches, and a row with several matches is
rejected (FR-205, FR-310 to FR-312; ADR-086). Alternative rejected: matching on raw address text, because
abbreviation and spelling variants would then create duplicates (ADR-086).

**Why B-204 is dropped, and why a drop and not a failure.** When not every order fits, the solve still returns a
plan, prefers to drop lower-priority orders and lists every drop with its reason (FR-18, ARD FR-18). The reason
categories are *capacity*, *time window*, *shift*, *displaced*, *missing location*, *no vehicle available* (FR-223),
and each comes with the fact behind it in plain language (FR-144), for example "window ends at 09:00; the earliest
arrival is 09:20". B-204 has the lowest priority (5), the shortest window (30 minutes) and sits in Lehavim, away
from the others. A drop costs more than any detour plus a late door stop (BR-126, ADR-049), so the solver would rather make B-203, a door order whose window is only a preference, late than drop B-204. The drop holds only if serving B-204 would break a hard window or a shift. The dispatcher can put it back
for another day (FR-75, a Should). Alternative the objective could have used: serve everything and accept lateness.
Rejected: a solve keeps windows hard, except for leave-at-door orders (ADR-029, ADR-032), so the choice is
between serving on time and dropping.

**Why the priority scale runs 1 = highest.** Recorded in BR-53 and the ARD's Appendix A; **no recorded reason**
for choosing 1-as-highest over 5-as-highest. `Open question — why is 1 the highest priority?`

### The speaker notes, explained

- **"A row names its customer by address; a row that matches no customer creates one from its name and phone."**
  FR-205, FR-311. The row is rejected if it has no name or phone (FR-311).
- **"Any invalid row rejects the whole file and lists every reason (FR-10)."** The ARD's FR-10 holds both. In the
  repo FR-10 is just "import from CSV"; the rules are FR-203 (every row validated and reported) and FR-204 (any
  rejected row imports nothing). See slide 11.
- **"The door column marks an order that may be left at the door (FR-364)."** The column accepts yes, no, כן, לא;
  blank means no (FR-364).
- **"B-204 ... serving it would make a more important delivery late, so the plan drops the lowest-priority
  order and says why (FR-18)."** Above.
- **"The dispatcher can put it back for another day."** FR-75 (a failed or dropped order is put back, today or on
  another date) and FR-315 (change an order's date). FR-75 is a Should and is not in the Alpha.
- **"The route here is Vehicle 1 with Driver A."** ARD Table A.2 says "Van 1 / Driver A". The ubiquitous
  language says *vehicle*, not "van" (domain document §17).
- **"ARD Tables A.1 and A.2 also carry ... date, ... status."** The ARD's output table has a Status column
  ("pending" for each stop, "—" for the depot leave) and the input has name, phone and date.

### Questions Avi may ask

**Q:** Which number is more important, priority 2 or priority 5?
**A:** Priority 2. One is the highest and five the lowest; a blank means three (BR-53). Dropping an order costs
proportionally to 6 minus its priority (BR-54, BR-126), so B-204, priority 5, is the cheapest to drop.

**Q:** Are these numbers real?
**A:** No. They are illustrative data, labelled so in the ARD (Table A.2: "illustrative values, not measured
results"). We have no measured solve results yet (Q-86). The first real numbers come from the Alpha's demo day.

**Q:** Why is B-204 dropped and not served?
**A:** It has the lowest priority, a 30-minute window and a location away from the others. The plan serves the
other three inside their windows and drops B-204. The ARD calls the reason "time window"; the system would say *displaced*: it fits
alone, but serving it would make a more important delivery late (FR-18, FR-223). We cannot show the travel times behind that claim on the slide.

**Q:** B-203 may be left at the door, so its window is only a preference. Why not visit B-204 first and B-203 late?
**A:** It could be cheaper, and the solver weighs exactly that: late service of a door order costs 5 times the
minutes outside its window (BR-120), while B-204's drop costs 1 unit of K (BR-126). The slide's data do not
include travel times, so we cannot say which the solver would choose; the example shows the shape, not a decision.
(Inferred from BR-119, BR-120 and BR-126; not tested.)

**Q:** Check your arithmetic: does the load add up and are the arrivals inside the windows?
**A:** Yes. 80 kg leaves the depot, 15 + 40 + 25 are delivered, so the load goes 65, 25, 0. Arrivals 08:05, 08:40
and 09:25 are inside their windows. The route takes 145 minutes: 127 driving and 18 service.

**Q:** Why does one wrong row reject the whole file?
**A:** All or nothing, so a half-loaded day cannot slip through and the dispatcher sees every problem at once
(FR-204; ADR-086 "Easy"). Importing the valid rows and reporting the rest was considered on 2026-10-10 and
rejected (Q-10).

**Q:** Why do the column names on the slide differ from the real template?
**A:** The slide shows the ARD's draft format. ADR-086 (2026-11-14) fixed the real names, for example
`weight_kg` and `service_min`. The meaning of each column did not change.

---

## Slide 11 — UC-05: loading the day's orders

**Presenter:** Bentzion · **Part:** 1

### What is on the slide

Left: five numbered blue circles, one per step. Right: an amber box "If it goes wrong" with three bullets.

1. Downloads the import template
2. Uploads the orders as a CSV file
3. Every row is checked
4. Each row matched to a customer
5. Confirms; addresses geocoded

If it goes wrong: Bad row: nothing imported, all errors listed · Unknown customer: created, flagged · Not
confirmed in an hour: expires.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Import template | A downloadable file with the fixed, named columns. | FR-84 (Should), FR-309 |
| CSV file | Comma-separated text, UTF-8 (Windows-1255 with a confirmed preview). Excel (.xlsx) is also a Must (FR-138) but is not in the Alpha. | FR-10, FR-61, FR-313; roadmap §4.1 |
| Every row is checked | Valid date that has not passed, valid window, positive weight, volume and service minutes. | ARD UC-05 step 3; BR-116, BR-35, BR-50 |
| Matched to a customer | On normalized address text; exactly one match; none creates one; several rejects the row. | FR-60, FR-310 to FR-312, FR-398 |
| Confirms | The second call of a two-call import: upload gives a preview, confirm writes everything. | ADR-086 |
| Addresses geocoded | New addresses converted to coordinates after the import is committed. | FR-12; ADR-086 |
| Nothing imported, all errors listed | All or nothing. | FR-203, FR-204 |
| Created, flagged | A new customer made from the row's name and phone, flagged for a location check. | FR-311 |
| Expires | A preview not confirmed within one hour expires and its rows are deleted. | FR-399; ADR-086 |

### Why we chose this

Each step and failure, mapped to the rows:

| Slide item | ARD step | Rows in the repo |
|---|---|---|
| 1 Download template | 1 | FR-84 |
| 2 Upload CSV | 2 | FR-10, FR-309; FR-61, FR-209, FR-313, FR-314 (encoding) |
| 3 Every row checked | 3 | FR-203; BR-35, BR-50, BR-116; FR-377 (phone) |
| 4 Matched to a customer | 4 | FR-205, FR-60, FR-310, FR-398, FR-311, FR-312 |
| 5 Confirms; geocoded | 5 | FR-204 (all or nothing on confirm); FR-12, FR-63 flag doubtful matches, FR-14 move a wrong location |
| Bad row | 3a/4a | FR-203, FR-204, FR-213 |
| Unknown customer | 4 | FR-311 |
| Not confirmed in an hour | 5b | FR-399, ADR-086 |
| More than 200 orders (notes) | 5a | BR-101, NFR-05, ADR-060 |
| Form or copy (notes) | 1a | FR-09, FR-62 (Should) |
| Leave at the door (notes) | step 2 | FR-364 |

**All or nothing.** A file with any rejected row imports nothing (FR-204). ADR-086 (2026-11-14) records the
benefit: the dispatcher sees every problem at once, and nothing is half imported. The alternative, importing the
valid rows and reporting the rest, was rejected on 2026-10-10 (Q-10) and the ADR gives no further reason.
Inferred: a half-loaded day could be planned unnoticed with orders missing. Cost: a dispatcher must fix and
re-upload the whole file; confirm re-validates, so a clean file is checked twice (ADR-086 "Hard"). Revisit when:
two imports in a row are rejected for ambiguous or duplicate customers the normalization caused, or a pilot
dispatcher loses a preview to the expiry (ADR-086 "Revisit when").

**Two calls: upload, then confirm within an hour (ADR-086).** Why two calls: one call that uploads and writes
cannot show a Windows-1255 file's decoded Hebrew for confirmation first (FR-313). Why an hour: a preview holds
customers' names, phones and entrance codes, so it must not live forever; the alternative "a preview with no
expiry" was rejected for that reason (ADR-086). **No recorded reason** for 60 minutes as the length, only that it
was decided on 2026-11-14. `Open question — why one hour and not 30 minutes or the end of the day?` Revisit:
a pilot dispatcher loses a preview; lengthen the hour or keep rows until end of day (ADR-086).

**More than 200 orders on a date is refused.** The limit is 200 stops a plan (NFR-05); an order beyond the date's
limit is refused and the message names the limit (BR-101; ADR-060, "a limit is a refusal, not a warning"). Why:
every performance target is stated and measured at 15 vehicles and 200 stops, so the limit makes them hold by
construction (ADR-060). Q-90 settled on 2026-11-04 that the limits are final for this company; **no recorded
reason** for 200 in particular beyond the company size assumption. The ARD writes the limit as "200 orders" in UC-05
and "200 stops" in NFR-05: ADR-060 counts a date's uncancelled orders, failed ones included (BR-113). Cost: a
201st order must move to another date. Revisit when: a company has more than 15 vehicles or 200 orders a day
(ADR-060). `Open question — where does 200 come from (a real company's day, a guess)?`

**Why geocoding comes after the confirm.** The import commits first and a geocode request row is written for each
new customer, so a slow geocoder never holds up an import (ADR-086, ADR-085). Until a match arrives, the order
drops as *missing location* (roadmap §4.1; BR-14). See [GovMap](#govmap) and [Nominatim](#nominatim).

**Why CSV first.** Excel, Windows-1255 and geocoding at scale come later; the Alpha builds the UTF-8 CSV path and
the row checks (ADR-086; roadmap §4.1). The demo file is ours (roadmap).

### The speaker notes, explained

- **FR-10, FR-08, FR-09, FR-12, FR-63, FR-14, FR-364.** FR-10 CSV import (all or nothing and the listing are FR-204
  and FR-203 in the repo); FR-08 customers; FR-09 order form; FR-12 addresses to coordinates; FR-63 flags missing,
  partial or ambiguous matches; FR-14 drag a wrong location; FR-364 mark leave at the door.
- **"A row matching no customer creates one from its name and phone, flagged for a location check."** FR-311; the
  rule says "pin check", the domain language says *location*.
- **"Upload, then confirm within an hour (ADR-086)."** Above.
- **"(5a)" and "(1a)".** These are the ARD's alternative labels. In repo use-cases.md the numbering differs (its 5a is
  "no name or phone").
- **"Result: the date's orders exist and wait to be planned."** The use case's postcondition.

### Questions Avi may ask

**Q:** Why reject the whole file for one bad row? That seems harsh for a 200-row file.
**A:** Because a partly imported day is worse: orders silently missing from the plan. The preview lists every bad
row with its reason at once, so one fix and one re-upload is enough (FR-203, FR-204; ADR-086).

**Q:** Why must the dispatcher confirm within an hour?
**A:** The preview holds names, phones and entrance codes, so it must expire and be deleted (ADR-086,
FR-399). The ADR does not say why the limit is exactly one hour; we can lengthen it if a pilot dispatcher loses a
preview.

**Q:** What happens with the 201st order?
**A:** It is refused and the message names the limit (BR-101, ADR-060). Targets are measured at 200 stops and
15 vehicles, so the limit keeps them true. The dispatcher moves the order to another date.

**Q:** What if the geocoder is down or GovMap does not allow us to store coordinates?
**A:** The import still commits; geocoding runs afterwards from a queue, and orders without coordinates are
dropped as *missing location* until placed (ADR-086; BR-14). On 2026-11-27 the team found GovMap's terms bar
storing and showing its coordinates without written approval (#153), so self-hosted Nominatim is the fallback
ADR-085 planned. See slide 16, R3.

**Q:** The ARD says CSV or Excel. Why does the slide say only CSV?
**A:** The Alpha builds only the UTF-8 CSV path. Excel (FR-138, a Must) and Windows-1255 follow in M7 (roadmap
§4.1).

**Q:** How does a row find its customer if two customers share an address?
**A:** A row matching several customers is rejected and lists them (FR-312). Matching uses normalized address text
(FR-310, FR-398): the abbreviation table starts with three entries (ADR-086, ADR-102), and ADR-137 adds six more.

---

## Slide 12 — UC-06: planning the day

**Presenter:** Naim · **Part:** 1

### What is on the slide

Same layout as slide 11. Steps: 1 Opens the plan for the date · 2 Sees known problems first · 3 Solves in the
background, ≤ 45 s · 4 The validator accepts the plan · 5 Routes on a map; drops with reasons. If it goes wrong:
Solve fails: told why, solves again · Order doesn't fit: dropped, with reason · Broken rule: publishing blocked.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Plan for the date | The intent for one delivery date: routes and dropped orders. | Domain document §17 |
| Known problems | Things that will likely drop an order or fail a solve: customers without coordinates, vehicles without drivers, drivers without vehicles, orders heavier or larger than every vehicle, windows outside every shift. The pre-flight check. It does not stop the solve. | ARD UC-06 step 2; FR-141, FR-230, FR-231 (Should) |
| Solves in the background | The dispatcher sees progress and is not blocked. A solve cannot sit inside a request (ADR-002). | FR-16; ADR-002 |
| ≤ 45 s | The solve's time limit: configurable, 45 by default. It covers the search, not building the travel-time matrix. | FR-19; NFR-06 |
| The validator | The independent feasibility checker; no plan is stored or shown as feasible unless it accepts. See [the feasibility validator](#the-feasibility-validator). | BR-15, BR-42 |
| Drops with reasons | Orders the plan leaves unserved, each with its reason and the fact behind it. | FR-18, FR-144, FR-223 |
| Broken rule: publishing blocked | A manual edit that breaks a rule is kept and flagged; a plan with a violation cannot be published. | ARD UC-06 7a; BR-17, FR-234 |

### Why we chose this

| Slide item | ARD step | Rows (repo) |
|---|---|---|
| 1 Opens the plan | 1 | FR-15, BR-118 (no past plans) |
| 2 Known problems | 2 | FR-141, FR-230, FR-231 (Should); not FR-63, see below |
| 3 Background, ≤ 45 s | 3, 4 | FR-16, FR-19, NFR-06, FR-90 (travel times by time of day) |
| 4 Validator accepts | 5 | BR-15, BR-42; ARD FR-17 |
| 5 Map, drops | 6 | FR-24, FR-149, FR-18, FR-144, FR-223 |
| Solve fails | 4a, 5a | FR-65, FR-225; BR-32 |
| Doesn't fit | 6a | FR-18 |
| Broken rule | 7a | FR-233, FR-234, BR-17 |
| Leave at door (notes) | 6 | FR-364, BR-119 to BR-121, ADR-032 |

**Why a background solve with a time limit.** A solve runs 5 to 60 seconds, so it cannot sit inside a request
(ADR-002). The limit exists because routing is [NP-hard](#vrptw-and-np-hard): more time gives a better solution but
there is no point where it is "done". The solve returns the best found within the limit (FR-19). **No recorded
reason** for 45 s as the default: Q-21 records that the default was 30 seconds and changed to 45 on 2026-11-11 "to
match the ARD", and the ARD's Alpha criterion is that a 200-stop, 15-vehicle day solves "within a 45-second limit"
(ARD §5.2). `Open question — why 45 s as the default and as the maximum in the ARD? What did 30 s fail to do?`
The core does not trust a solve to stop: one that has not returned within 30 seconds past its limit fails (BR-32,
ADR-051).

**5 to 45 s versus 5 to 60 s.** The ARD says 5 to 45. The repo's NFR-06, the code (`SolveLimit.java`, "5 to 60
whole seconds") and the client contract (`minimum: 5`, `maximum: 60`) say 5 to 60. The default is 45 either way.
The deck notes say requirements.md "has since widened" the range under ADR-002; the history does not show a
widening: NFR-06 said 5 to 60 in the first commit of requirements.md (2026-10-26), and ADR-002 (2026-10-30) only
mentions "5 to 60 seconds" as context. See [Changed since the ARD](#changed-since-the-ard).

**Why the validator accepts every plan.** One definition of feasibility: manual-edit checks, the publishing
re-check, solver acceptance and research scoring all use the same validator, so no solver's own check is the
final word (BR-42, BR-15). Alternative: let each solver check itself. Rejected because two solvers (OR-Tools
and our own) must be scored by one judge (ADR-044, ADR-029). See [the solver port and our own
solver](#the-solver-port-and-our-own-solver). Cost: a solution the validator rejects fails the solve and lists the
broken rules (ARD 5a), so a solver bug is visible, not hidden.

**Why an order is dropped rather than the solve failing.** FR-18: when not every order fits, the solve still
returns a plan, preferring to drop lower-priority orders. Drop cost is K × (6 − priority) (BR-126, ADR-049); see
[the objective, priorities and drops](#the-objective-priorities-and-drops). A leave-at-door order is never dropped
because of its window (BR-121, ADR-032), only served outside it at a cost.

**Why "publishing blocked" for a broken rule.** A route with a violation must not reach a driver (BR-17). The
dispatcher may drag a stop by hand; arrival times are recalculated at once, no optimization runs, and broken
rules are flagged (FR-23, FR-233, FR-234; all Should). In the Alpha, manual edits are in only "if M4 finishes
early" (roadmap §4.1).

### The speaker notes, explained

- **"FR-15 (plan for a date), FR-63 (known problems: ...)".** In both the ARD and the repo FR-63 is "flag every
  address whose match is missing, partial or ambiguous...". The list of known problems is FR-141, FR-230 and FR-231
  in the repo, all Should, and has no FR row in the ARD. See [Changed since the ARD](#changed-since-the-ard).
- **"FR-16 and FR-19 (background solve, 5 to 45 s, 45 by default)".** FR-16 background; FR-19 limit and default.
- **"FR-17 (windows, capacity, shifts; every solution approved by the validator)".** ARD FR-17 holds the rule; the
  repo splits it: FR-17 plus the business rules, and BR-15 and BR-42 for the validator.
- **"FR-24 (routes on a map)".** Routes drawn along the roads, with their stops.
- **"FR-18 (dropped orders with reasons)", "FR-364".** See above.
- **"Routes are shown on a map, a timeline and a table."** ARD UC-06 step 6; FR-24, FR-149, FR-25.
- **"If the validator rejects a solution, the solve fails and lists the broken rules."** ARD 5a; FR-65 lists
  "validator rejection" among failure reasons.
- **"If asked about the limit: ... widened it to 5 to 60 s (NFR-06, ADR-002), still 45 by default."** See above.

### Questions Avi may ask

**Q:** Is the solve done in 45 seconds?
**A:** 45 seconds is the limit on the search, not a promise of total time. NFR-06 says the limit covers the search,
not building the travel-time matrix, which has its own target of 5 seconds (NFR-57). A solve that overruns by
30 seconds fails (BR-32).

**Q:** The ARD says 5 to 45 seconds. The repo says 5 to 60. Which is it?
**A:** The ARD as submitted says 5 to 45; the current requirements row (NFR-06), the code and the contract say 5 to
60. The default is 45 in both. We did not record why they differ, and no decision to align the ARD is recorded (see [ARD, ADD and
ADRs](#ard-add-and-adrs)).

**Q:** What if no solution is found in time?
**A:** The solve fails with a reason ("no solution within the limit" is one of the listed reasons) and the
dispatcher is told without a reload and can solve again (FR-65, FR-225).

**Q:** Why do you need a separate validator? The solver already respects the rules.
**A:** The solver is the thing we are testing. A solver can have a bug or a different reading of a rule; one
independent validator judges every solution from both solvers, the manual edits and the publishing re-check
(BR-42, ADR-044). It rejects every case in its catalogue of crafted violations (ARD §5.2, criterion 2).

**Q:** What does "known problems first" stop?
**A:** Nothing. It lists likely causes of drops or a failed solve; it does not stop the solve and a clean check
does not promise that no order drops (FR-231). It is a Should (FR-141), so it is not in the ARD's list of main
requirements.

**Q:** Can the dispatcher publish a plan with an order dropped?
**A:** Yes. A dropped order is not a violation: every order must be served or dropped before publishing (BR-22), and
only a violation of time window, capacity or shift blocks publishing (BR-17).

---

## Slide 13 — UC-08: a driver's day on the road

**Presenter:** Shai · **Part:** 1

### What is on the slide

Five numbered steps and the "If it goes wrong" box. Steps: 1 Loads the vehicle, last stop first · 2 Starts the
route; location shared · 3 Navigate: Waze or Google Maps · 4 Delivered, with photo or signature · 5 Finishes the
route. If it goes wrong: Can't deliver: failed, with a reason · No signal: reports sent later · Route changed: the
app alerts.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Loads the vehicle, last stop first | The loading list shows the route's orders in reverse stop order, so the first stop's goods are loaded last. | ARD UC-08 step 1; FR-153 (Should) |
| Starts the route; location shared | The driver starts the route (not started, in progress, finished). While it is in progress, and only then, the phone app reports the location every 30 seconds, also in the background. | FR-68, FR-244, FR-31 |
| Navigate: Waze or Google Maps | One Navigate button deep-links to the stop in [Waze or Google Maps](#waze-and-google-maps), using the stop's stored coordinates. | FR-28, FR-325 |
| Delivered, with photo or signature | A proof for every delivery; the server refuses a driver's *delivered* report without one. | FR-30, FR-367 |
| Failed, with a reason | A reason from a fixed list. | FR-29, FR-242 |
| Reports sent later | Without a connection the driver still starts, finishes and reports; reports queue with their time and are sent once, in order, when the connection returns. See [idempotency keys and offline reports](#idempotency-keys-and-offline-reports). | FR-70, FR-245 to FR-248; ADR-087 |
| Route changed: the app alerts | After a re-optimization is applied, the app alerts the driver, even in the background, and shows added, removed and reordered stops. | FR-71, FR-249, FR-32 |

### Why we chose this

| Slide item | ARD step | Rows |
|---|---|---|
| 1 Loads, last stop first | 1 | FR-153 (Should); FR-27 today's route |
| 2 Starts; location | 2 | FR-68, FR-31, NFR-30 |
| 3 Navigate | 3 | FR-28 |
| 4 Delivered with proof | 3 | FR-29, FR-30, FR-367 |
| 5 Finishes | 4 | FR-68, FR-156 (Could) |
| Can't deliver | 3a | FR-29, FR-242 |
| No signal | 3b | FR-69, FR-70, FR-245 to FR-248; BR-28 |
| Route changed | 3d | FR-71, FR-249, FR-97 (Should) |
| Left at the door (notes) | 3e | FR-366, FR-368, ADR-032 |

**Load the vehicle last stop first.** The loading list orders goods in reverse stop order (FR-153). **No
recorded reason** in the documents. Inferred: the first stop's goods end up nearest the door, so the driver does
not unload the vehicle to reach them. It is a Should and has no FR in the ARD's chapter 3.
`Open question — why does the loading list run in reverse stop order, and is it only in UC-08 text and FR-153?`
It also fits "goods stay on their vehicle" (FR-37): a re-plan only moves stops of a vehicle out of service, and
new orders.

**Location every 30 seconds, only while the route is in progress.**
- *Only while on route:* privacy. Israeli law (Protection of Privacy Law, Amendment 13) applies to tracking
  employees' locations (ARD §4.3), so location is collected only between start and finish (NFR-30), and the app
  shows when it is collected (ARD NFR-30; NFR-149 for Android's notification). Location also stops one hour after
  shift end on a route nobody finished (FR-328), at a hand-over and when the driver is marked unavailable (NFR-30).
  This is mitigation of risk R6, privacy law, on slide 16 (the ARD's R7).
- *Background:* the phone is mounted and locked while driving; tracking must survive that. This is the hard part
  on phones: Android's `timeInterval` works, on iOS the task throttles (tech_stack.md, Background location), and
  it is the ARD's risk R6 (Table 5.1), which is not on slide 16; see
  [slide 16](#slide-16--risks-and-how-we-handle-them).
- *30 seconds:* **no recorded reason** for the interval. It is the cadence the load test uses (NFR-10, NFR-237) and the
  live map target (NFR-09, 5 s after the server receives it) rests on it.
  `Open question — why 30 seconds for a position (battery, bandwidth, map freshness)?`
- Alternative rejected: vehicle telematics or trackers; positions come only from the apps (ADR-090). Revisit when
  the company's vehicles already carry trackers.

**Reports sent once, in order.** The driver's phone writes every report to an outbox first, with a UUID as an
idempotency key; the server stores `(user, key)` and returns the first answer to a repeat (BR-28, ADR-087). Order:
a per-route sequence number so reports of one route are sent in the order they were made (FR-247). Why: a
connection can drop halfway and the same report would otherwise be applied twice or arrive after the stop moved
(ADR-087 context; the ARD's R9). Alternatives and cost: ADR-087 records the design as decided on 2026-11-13; cost is an
encrypted store on the phone and a `request_key` table on the server. Revisit when: a pilot report is applied
twice, or an unchanged body is refused as `IDEMPOTENCY_KEY_REUSED`, or queued reports are not sent within 60
seconds of reconnecting (ADR-087). See [idempotency keys and offline reports](#idempotency-keys-and-offline-reports).

**Proof of every delivery.** FR-30 was a Should with optional proof; the mentor asked for proof on 10 November and
it became a Must (PR #44). The server refuses a driver's *delivered* report with no proof (FR-367). A photo is taken
inside the app, never from the gallery, re-encoded with metadata stripped (NFR-204, NFR-205). A stop left at the door
needs a photo, because nobody is there to sign (FR-368).

**Only a dispatcher can correct an outcome.** "Outcomes are final for drivers": once *delivered* or *failed* is
recorded a driver cannot change it; a dispatcher can correct it with a reason and the original stays in the
history (BR-18, FR-333, FR-73). Why: facts outrank intent; the first outcome wins and a contradicting report is
refused, which keeps the record consistent when reports arrive late and out of order (ADR-065, ADR-087). It also
keeps messages to recipients consistent: they follow the first outcome (FR-374).

**Why the Alpha differs from this slide.** The Alpha has browser screens, online only, with a signature as proof;
photos, the offline outbox, background location and the phone app wait for M10 (roadmap §4.1; ARD §5.2). See
[React Native and Expo](#react-native-and-expo).

### The speaker notes, explained

- **FR-27, FR-68, FR-31, FR-28, FR-29, FR-30, FR-366, FR-69, FR-70, FR-71.** Today's route; start and finish; location;
  Navigate; arrived, delivered, failed; proof; leave at the door with a photo; offline route; offline reports;
  route-change alerts. FR-69 and FR-70 are about a route visible and reports queued without a connection.
- **"The app shows added, removed and reordered stops" (FR-71).** Strictly FR-249; the ARD's UC-08 3d. The driver
  confirms they have seen the change (FR-97, Should).
- **"Nobody home at an order that may be left at the door ... (3e)."** FR-366, FR-368.
- **"Postcondition: every stop the driver reached has an outcome; only a dispatcher can correct it, with a reason."**
  BR-18, FR-333.

### Questions Avi may ask

**Q:** Why track location every 30 seconds? Is that not surveillance?
**A:** We collect it only while the driver's route is in progress, and the app shows when it is collected (NFR-30;
ARD §4.3). It stops at finish, at a hand-over and one hour after shift end (FR-328). Law advice is still pending on
tracking employees (Q-42). The 30-second interval has no recorded reason beyond being the cadence the targets use.

**Q:** What if the phone loses its signal in the middle of the route?
**A:** The last route stays visible (FR-69); the driver still starts, finishes and reports stops. Reports are
kept with their time and sent in order once, when the connection returns (FR-70, FR-245 to FR-248; ADR-087). The
idempotency key makes a repeat harmless (BR-28).

**Q:** What if the background location stops working on iOS or on a phone with an aggressive battery saver?
**A:** That is the ARD's risk R6 (Table 5.1); slide 16 does not list it, but the ARD does. We will test on real phones before a pilot build (ADR-028, NFR-140), keep printed routes and
outcomes recorded by the dispatcher as fallbacks (FR-72, FR-73, FR-333), and fall back to a paid library if
the device checklist shows manufacturers kill the task (tech_stack.md). None of it is built in the Alpha.

**Q:** Why can a driver not fix a wrong outcome?
**A:** Because the first outcome wins and the record must be reliable (BR-18, ADR-065). A dispatcher can correct it
with a reason, and the original stays in the history (FR-333).

**Q:** Why require a photo or a signature for every delivery? That slows the driver.
**A:** You asked for it on 10 November (PR #44), and it makes *delivered* a checkable fact. A
signature or a photo is one tap. The server refuses a *delivered* report without one (FR-367), and a stop at the
door needs a photo (FR-368).

**Q:** Why Waze or Google Maps and not our own navigation?
**A:** Turn-by-turn navigation is not our product. One Navigate button hands the stop's coordinates to a map
app the driver already uses (FR-28). Cost: the stop's coordinates and the driver's live position go to Waze or Google
Maps, an accepted exception to hosting in Israel (NFR-262). See [Waze and Google Maps](#waze-and-google-maps).

**Q:** Is this slide in the Alpha?
**A:** Not as drawn. The Alpha's driver is a browser user, online, signing for each delivery. The phone app,
background location and offline work are Version 1.0 (ARD §5.2; roadmap §4.1).

---

## Slide 14 — Main functional requirements

**Presenter:** Bentzion · **Part:** 1

### What is on the slide

A 3 × 3 grid of cards. Each card has a title, a short line and the requirement IDs. The first two rows are grey;
the last row is amber with a small orange badge "your request" on each card.

| Card | Line | IDs |
|---|---|---|
| Import orders | a bad row imports nothing | FR-10 |
| Plan the day | windows, capacity, shifts kept | FR-17 |
| Explain drops | each with its reason | FR-18 |
| Publish | each driver gets their route | FR-26 |
| Watch live | positions and stop status | FR-33 |
| Re-optimize | with a preview first | FR-35, FR-36 |
| Leave at the door (amber) | window becomes a preference | FR-364, FR-366 |
| Inform recipients (amber) | SMS updates and a rating | FR-49, FR-351, FR-357 |
| Proof of delivery (amber) | a photo or a signature | FR-30 |

### Word by word

All 13 IDs are **Must** in requirements.md (checked for this guide). See [requirement IDs and
priorities](#requirement-ids-and-priorities).

| Card | What the row says in the repo | Source |
|---|---|---|
| Import orders | A dispatcher can import a day's orders from a CSV file. (Every row validated and listed: FR-203; any rejected row imports nothing: FR-204.) | FR-10; ADR-086 |
| Plan the day | A solve assigns orders to vehicles, orders the stops, gives each stop a planned ETA, honouring every business rule. | FR-17 |
| Explain drops | When not every order fits, the solve still returns a plan and lists every dropped order with its reason. | FR-18 |
| Publish | A dispatcher can publish a plan; each driver then sees their own route. The ARD adds "after the system re-checks it". | FR-26; BR-21 |
| Watch live | A dispatcher sees, live on the map, each vehicle's latest position and each stop's status. | FR-33 |
| Re-optimize | A dispatcher can re-optimize the remaining stops of a published plan after a disruption (FR-35); before it is applied, sees a preview of what changes for each driver (FR-36). | FR-35, FR-36 |
| Leave at the door | A dispatcher can mark an order "may be left at the door" (FR-364); when nobody takes it, the driver may leave it and mark it delivered, with a photo (FR-366). The window becomes a preference: BR-119 to BR-121. | FR-364, FR-366; ADR-032 |
| Inform recipients | The recipient gets SMS messages about the delivery (FR-49); "out for delivery" when the route starts (FR-351); a reply 1 to 10 within 48 hours rates the delivery (FR-357). | FR-49, FR-351, FR-357; ADR-031 |
| Proof of delivery | A driver can capture proof: a photo or a signature, with an optional note. The server's refusal of a *delivered* report with no proof is FR-367. | FR-30, FR-367 |

**"your request".** The three amber cards come from the mentor's requests of 10 November (PR #44; ADR-031,
ADR-032): leave at the door, messages and ratings, proof of delivery.

### Why we chose this

**What "ARD chapter 3 keeps only the Must requirements" means.** Requirements have a priority by MoSCoW: Must,
Should, Could (requirements.md). A Must is a function "DispatchFlow cannot do without". The ARD's chapter 3 lists
only the Must requirements, as a hierarchy that follows the delivery day (setting up, planning the day, running
the day, measuring results); the complete list, with Should and Could rows, is in the repository under the same IDs
(ARD §3; deck notes). It is a selection, not a ranking: "an ID identifies a requirement and does not imply an
order" (ARD §3). Size now: requirements.md holds 404 functional rows, of which 256 are Must, 99 Should and 49 Could
(counted for this guide on 2026-11-29); the ARD chapter 3 lists about 66 (counted from the ARD text). On 2026-11-11
the Must count was 208 of 379 after PR #44.

**Why these nine.** The six grey cards trace the main path of the product: orders in, routes out, published,
watched, repaired. The three amber ones are the mentor's requests. **No recorded reason** why these nine were
picked from about 66 Musts; the notes only say "main".
`Open question — what rule picked these nine (the demo path, the biggest risks, the mentor's requests)?`
Inferred: they cover the one-day story of ARD Figure 3.2 and the three new requests.

**Why a Must at all, for the amber ones.** All new rows from PR #44 were made Must "(proposed)" together; FR-30 was
raised from Should to Must in the same PR. The trade-off accepted on 11 November: the monthly cap rose from ₪300
to ₪1,200 for SMS and the Must count rose by 42 functional rows, "which adds to risk R2" (PR #44). That cap is now
two caps: hosting at most ₪550 (NFR-52) and SMS paid per message (NFR-254; ADR-078). Risk R7 on slide 16 (costs; the ARD's R10) watches both.

**Why "Re-optimize ... with a preview first".** Only a person starts a re-optimization and applies it, never the
system (FR-35, FR-332; ADR-090 cuts automatic re-optimization), and a declined or failed one changes nothing
(ARD FR-36). The preview lets the dispatcher see what changes for each driver before drivers are disturbed.

### The speaker notes, explained

- **"ARD chapter 3 keeps only the Must requirements, as a hierarchy that follows the delivery day."** See above.
- **"The full list stays in our repository under the same IDs."** requirements.md; IDs are never reused or
  renumbered (`docs/CLAUDE.md`).
- **"The last three cards are your requests from 10 November."** PR #44, ADR-031, ADR-032.
- **"the server refuses a delivered report without one."** FR-367 in the repo; in the ARD it is part of FR-30.

### Questions Avi may ask

**Q:** Why are these nine the "main" ones?
**A:** They are the functions the product cannot do without, in the order of one delivery day: import, plan, explain
drops, publish, watch, re-optimize, plus your three requests. They are Musts; there are about 60 more Musts in the
ARD and 256 in the repository. No document records a stricter selection rule.

**Q:** What does Must mean to you? Is everything a Must?
**A:** A Must is a function DispatchFlow cannot do without (ARD §3). Not everything is a Must: 256 of 404
functional rows are, 99 are Should and 49 Could. But only a slice is promised for the Alpha, and R2 says why.

**Q:** Why is leave at the door a Must? It is a nice-to-have.
**A:** You asked for it on 10 November, and it changes the solver: the window becomes a soft preference priced into
the objective and the order is never dropped for its window (ADR-032, BR-119 to BR-121). We made every new row a
Must at once and accepted the added scope (PR #44). It is not in the Alpha (ARD §5.2).

**Q:** Are the recipient messages legal?
**A:** Delivery notices are not advertising; whether the rating request is under the spam law (Communications Law
section 30A) needs legal advice, so the rating question has its own switch that stays off until then (ARD §4.3;
FR-356, FR-375; Q-95). The messages as a whole are off until an Admin turns them on (FR-350).

**Q:** Why does "Publish" appear without the re-check?
**A:** It is on the card as FR-26. The ARD's FR-26 includes the re-check against the current vehicles, drivers and
orders; in the repo that is BR-21 and ADR-054.

**Q:** Why is the Excel import not on the card, although the ARD makes it a Must?
**A:** The card shows the headline CSV requirement. FR-138 (Excel) is also a Must but waits for M7 (roadmap §4.1).

---

## Slide 15 — Main non-functional requirements

**Presenter:** Moshe · **Part:** 1

### What is on the slide

A 3 × 2 grid of grey cards, each with a big figure, a description and an ID.

| Figure | Description | ID |
|---|---|---|
| ≤ 30 s | re-planning preview, p95 | NFR-07 |
| 5–45 s | configurable daily solve limit | NFR-06 |
| ≤ 500 ms | server answers, p95 | NFR-59 |
| ≤ 5 s | stop updates reach the map, p95 | NFR-09 |
| ≤ 1% | downtime in operating hours | NFR-29 |
| HE + EN | every screen, Hebrew right to left | NFR-27 |

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| NFR | Non-functional requirement: how well, not what. Each is quantified so it can be measured. | ARD chapter 4; [requirement IDs and priorities](#requirement-ids-and-priorities) |
| p95 | The 95th percentile: 95% of samples are at or below the figure. See [p95 and how we measure](#p95-and-how-we-measure). | ARD §4.1.1 |
| Re-planning preview ≤ 30 s | A re-optimization returns its preview within 30 seconds at p95, from the dispatcher's request to the preview on screen. The solver repairs within 20 s (BR-84) so the whole stays within 30 s. | NFR-07; ARD UC-10 step 4 |
| Configurable daily solve limit | The dispatcher sets the limit; the solve finishes within it; the limit covers the search, not building the travel times. | NFR-06; FR-19 |
| Server answers ≤ 500 ms | Reads and writes that do not solve answer within 500 ms at p95, per operation, under the load of NFR-10, except imports and publishing. | NFR-59 (Should) |
| Stop updates reach the map ≤ 5 s | Stop-status and position updates reach the dispatcher's map within 5 s of reaching the server, at p95. | NFR-09 |
| Downtime ≤ 1% | During operating hours the API is down at most 1% of the time, each month: about 8 minutes in a 14-hour day. | NFR-29 |
| HE + EN | Every screen of both apps in Hebrew, laid out right to left, and in English. See [Hebrew, right to left](#hebrew-right-to-left). | NFR-27; ADR-089 |

**Measurement conditions (ARD §4.1.1).** "Every target below will be measured on a realistic full delivery day of
200 stops and 15 routes: on the server, on a mid-range laptop (4 cores, 8 GB) and on a mid-range Android phone
(Galaxy A5x class), at the 95th percentile over at least 100 samples." In the repo, NFR-181 states this for NFR-08,
NFR-09, NFR-57 to NFR-61, NFR-109 and NFR-180; NFR-241 defines "mid-range" (laptop under 4 years old, phone under 3
years old). NFR-07 is stated at "the scale of NFR-04 and NFR-05" (15 vehicles, 200 stops), under simulated
disruptions. NFR-06 is a limit, not a percentile. NFR-29 is measured over each pilot month. None has been measured
yet (Q-86).

### Why we chose this

| NFR | Threshold | Why this number (where recorded) | Revisit |
|---|---|---|---|
| NFR-07 | ≤ 30 s | The solver repairs within 20 s so the whole stays within 30 s (ARD UC-10; BR-84); the preview runs from the request to the preview on screen (Q-58). **No recorded reason** for 30 s itself. | A larger company reopens the limits, and NFR-07 with them (Q-90; ADR-060). |
| NFR-06 | 5–45 s (ARD) or 5–60 s (repo) | Q-21 changed the default from 30 to 45 s on 2026-11-11 to match the ARD. **No recorded reason** for the bounds. | Q-17 (can our Python solver reach enough iterations in the default budget). |
| NFR-59 | ≤ 500 ms | **No recorded reason.** Q-08 (2026-11-04) put numeric targets into NFR-08, NFR-09, NFR-10, NFR-180. | The load test (NFR-10) fails it. |
| NFR-09 | ≤ 5 s | **No recorded reason.** Live updates run over server-sent events (ADR-026). | The load test fails it. |
| NFR-29 | ≤ 1% | About 8 minutes in a 14-hour day (ARD). One VM, no standby (NFR-14, ADR-078), so availability comes from a fast restore and reduced modes (ARD §4.1.6). A restore after losing the VM does not count (NFR-183). | A company needing a standby server. |
| NFR-27 | HE + EN | Israel only; Hebrew addresses (ADR-089). The ADR says "No reason was given for including English beside Hebrew". Arabic and Russian for drivers stay a Could (FR-121; Q-44). | A pilot driver cannot use Hebrew or English; a Hebrew term differs from the company's word (ADR-089). |

`Open question — why 30 s for the preview, 500 ms for server answers and 5 s for stop updates? Which dispatcher need or measurement sets each number?`

**Why p95 and not an average or a maximum.** The ARD fixes "the 95th percentile over at least 100 samples" for all
speed targets. **No recorded reason** for p95 rather than p99. NFR-119 (the solvers' study limit) uses the 99th
percentile inside the optimization service, so both exist. See [p95 and how we measure](#p95-and-how-we-measure).

**Why 200 stops and 15 routes.** The system's hard limits are 15 vehicles and 200 stops a plan (NFR-04, NFR-05) and
the targets are measured at exactly that scale (ADR-060). Q-90 (2026-11-04): final for one company.

**5–45 s versus 5–60 s.** The ARD as submitted says 5 to 45 (ARD §4.1.1, FR-19, UC-06). The repo's NFR-06 says 5 to
60, `SolveLimit.java` enforces 5 to 60 whole seconds, and the client contract allows 5 to 60 (`minimum: 5`,
`maximum: 60`). The default is 45 s in both. The notes say the change was made "under ADR-002"; ADR-002 (2026-10-30)
only states that a solve "runs for 5 to 60 seconds (NFR-06)" as a reason not to run it in a request. See [Changed since the ARD](#changed-since-the-ard).

**The security line in the notes.** "TLS everywhere, roles checked on the server for every operation, data hosted in
Israel (NFR-209)."
- *TLS:* all traffic between the apps and the server is encrypted; an unencrypted request is refused or redirected
  (NFR-26; ADR-069).
- *Roles checked on the server:* NFR-85 (every operation and every event on the stream); ADR-068.
- *Data hosted in Israel:* the server and its data, backups included, in AWS Israel (Tel Aviv), except four
  accepted outside services: the push service, app builds and updates, the app stores, and Navigate's map apps
  (NFR-209, NFR-262; ADR-078). See [data stays in Israel](#data-stays-in-israel).
- Also required: an OWASP ASVS 5.0 Level 1 self-check before the pilot handles real data (NFR-40; ADR-070).

### The speaker notes, explained

- **"ARD chapter 4 states each constraint with a measure, on a realistic day of 200 stops and 15 routes, at the 95th
  percentile over at least 100 samples."** ARD §4.1.1 verbatim.
- **"NFR-59: requests that do not solve answered within 500 ms."** Row text above.
- **"NFR-09: stop reports reach the map within 5 s."** The repo's clock starts when the update reaches the server,
  not when the phone sends it.
- **"If asked about 5 to 45 s ... (ADR-002)."** See above.

### Questions Avi may ask

**Q:** Where does each of these numbers come from? Have you measured anything?
**A:** They are targets, not measurements: "None has been measured yet" (Q-86). They come from the ARD and the
requirements rows. We will measure them with a load test at 200 stops and 15 routes (NFR-10, NFR-181). For 30 s, the
solver repairs within 20 s so the whole stays within 30 s.

**Q:** Why 1% downtime when you run one server with no standby?
**A:** 1% is about 8 minutes in a 14-hour day. We rely on a fast restore from hourly backups (restore within 4
hours), alerts within 10 minutes, and reduced modes with printed routes as the last fallback (ARD §4.1.2, §4.1.6).
A restore after losing the VM is excluded from the 1% (NFR-183). With no standby, one long outage breaks the target
for the month; we accept that for one company (NFR-14).

**Q:** The ARD says 5 to 45 seconds and requirements.md says 5 to 60. Which is right today?
**A:** Today it is 5 to 60 in the requirements row, in the code and in the contract; the default is 45. The ARD as
submitted says 5 to 45. We did not record why they differ.

**Q:** Why is the 500 ms target a Should?
**A:** NFR-59 is marked Should in requirements.md. The ARD's chapter 4 states main constraints without a
Must filter; chapter 3 is the one that keeps only Must. We kept the target because it is cheap to measure under
the load test.

**Q:** Why only Hebrew and English?
**A:** Israel only, Hebrew addresses; Arabic and Russian for drivers are a Could (FR-121) and reopen when the
company's drivers need them (ADR-089, Q-44).

**Q:** How can data be "hosted in Israel" when you use Waze, push services and app stores?
**A:** Four exceptions are accepted and named: the push service (push tokens and "something changed"), app builds
and updates, the app stores, and Navigate's hand-off of a stop's coordinates (NFR-262). Fonts and map tiles are
served from our own host (project rules; ADR-084).

---

## Slide 16 — Risks and how we handle them

**Presenters:** R1 the whole team; R2 Naim; R3 and R7 Shai; R6 Bentzion; R4 and R5 Moshe · **Part:** 1

### What is on the slide

A table with a dark blue header: (ID), Risk, **L / I**, How we handle it, Owner; seven rows, numbered R1 to R7 in
order. The slide numbers its risks 1 to 7. R1 to R5 have the ARD's numbers (ARD Table 5.1); the slide's R6 and R7 do
not: R6 (privacy law) is the ARD's R7, and R7 (costs) is the ARD's R10 (deck notes). The ARD's R6, R8 and R9 are not
on the slide. L / I is likelihood and impact, each H (high), M (medium) or L (low). The ARD's table also has an Early
warning column; the slide replaces it with Owner and puts the early warnings in the speaker notes.

**Two numberings, so say which.** In this section "R6" and "R7" mean the slide's numbers. When the sentence is
about the ARD, it says "the ARD's R7", "the ARD's R10" and so on. This is the mapping, from the notes of slide 16:

| On the slide | Risk | The ARD's number (Table 5.1) |
|---|---|---|
| R1 | No delivery company yet | R1 |
| R2 | Scope too big for four | R2 |
| R3 | Hebrew geocoding, its terms | R3 |
| R4 | Arrival times off | R4 |
| R5 | Our solver too slow | R5 |
| **R6** | Privacy law | **R7** |
| **R7** | Costs: SMS, hosting, services | **R10** (widened from "SMS cost, spam law") |
| not on the slide | Phones stop tracking | R6 |
| not on the slide | Integration slips | R8 |
| not on the slide | Offline reports lost or doubled | R9 |

Sources: deck slide 16 and its notes; ARD Table 5.1 for the ARD's numbers and wording. The ARD's risk names in the last
three rows are shortened to the deck's own words for them.

| ID | Risk | L / I | How we handle it | Owner |
|---|---|---|---|---|
| R1 | No delivery company yet | H / H | Weekly outreach; synthetic days | Team |
| R2 | Scope too big for four | H / H | Narrow Alpha; the rest "if time allows" | Planning |
| R3 | Hebrew geocoding, its terms | M / H | Nominatim fallback; flag and drag | Data |
| R4 | Arrival times off | M / M | Hourly travel times plus a buffer | Optimizer |
| R5 | Our solver too slow | M / M | OR-Tools runs the product | Optimizer |
| R6 | Privacy law | L / H | Location only on route; data in Israel | Data |
| R7 | Costs: SMS, hosting, services | M / M | Hosting cap; SMS capped; lookups cached | Team |

**What changed on 30 November.** The ARD's R6 (phones stop tracking), R8 (integration slips) and R9
(offline reports lost or doubled) are gone from the slide. **The slide's R7 is a different, wider risk than the ARD's
R10:** that one was "SMS cost, spam law" (owner Front end on the deck of 29 November; the ARD names no owners) and the
slide's R7 is "Costs: SMS, hosting, services" (owner Team). The owner areas are now Team,
Planning, Data and Optimizer. The slide now numbers the seven remaining risks 1 to 7 (see the mapping above).

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| L / I | Likelihood and impact, rated High, Medium or Low. | ARD §5.1 |
| Early warning | The event that tells us to act. In the notes. | ARD Table 5.1 |
| Owner | An area, not a person: Planning, Data, Optimizer, or Team ("for the risks we all share"). | Deck notes |
| Synthetic days | Generated delivery days from real Israeli addresses, so development and the study do not depend on a company. | FR-45; ARD R1 |
| Staged pilot | If no company is confirmed by the pilot milestone: five working days on synthetic data, classmates as drivers on their own phones, a stand-in dispatcher. | FR-407; ADR-080 |
| "If time allows" | Planned work not promised. See [Alpha, Version 1.0 and "if time allows"](#alpha-version-10-and-if-time-allows). | ARD §5.2 |
| Flag and drag | A doubtful address match is flagged; the dispatcher drags the location into place; a hand-placed location wins over later lookups. | FR-63, FR-14, BR-13 |
| Costs: SMS, hosting, services | Every running cost the company pays, not only SMS: the server and its backups and email, the SMS bill, and the paid or limited outside services. See [R7 in full](#r7-costs-in-full). | Deck notes; ARD §4.2.1 |
| Hosting cap | Hosting (server, disk, backups, email) costs at most ₪550 a month, VAT included. | NFR-52; ADR-078 |
| SMS capped | Messages are off until an Admin turns them on, and at most 1,000 leave the company a day. | FR-350; NFR-196 |
| Lookups cached | A geocoded address is stored so the same address is not looked up again, and lookups are held to 1,000 a day. | FR-13; NFR-135 |

### Why we chose this

Compared with ARD Table 5.1: all seven L/I ratings on the slide match the ARD, the slide's R7 (the ARD's R10) M / M
included, although R7 is worded wider. The ARD has no Owner column; owners come from the notes. The first column of
the table below gives the slide's number, and the ARD's in brackets where it differs. No document records why each rating is H, M
or L, so the "why" below is **Inferred** unless sourced. `Open question — why is each risk rated as it is, and who chose the owner areas?`

| ID | The risk | Why this rating (Inferred) | Mitigation, in full | Early warning (notes and ARD) | Status on 1 Dec |
|---|---|---|---|---|---|
| R1 | No delivery company is identified, so no real dispatcher has validated the requirements (Q-01). | H/H: no company is found yet and the whole product assumes one; without a company, requirements stay guesses and the pilot cannot run. | Contact delivery businesses (pharmacies, florists, bakeries, couriers) weekly; interview a dispatcher with a fixed script and walk them through the Alpha; synthetic days keep development and the study independent; if no company by the pilot, a staged pilot (FR-407, ADR-080). | No interview by 1 December (week-7 meeting). | **Has fired today**: no interview yet (deck notes). Roadmap §5: "no fixed date; the staged pilot is the fallback". |
| R2 | The scope is larger than four people can deliver. | H/H: 14 use cases and 256 Must functional rows for four people; PR #44 added 42 Musts in one day. | A narrow, committed Alpha (ARD §5.2); product work separated from research; compare actual milestone time with the plan on 12 January and lower the Semester B Musts that no longer fit (Q-63); Could requirements wait for Version 1.0. | An Alpha step finishes more than a week late. | Open. |
| R3 | Hebrew geocoding is inaccurate, or the provider's terms forbid storing or showing its results. | M/H: GovMap was chosen with no accuracy test and unchecked terms (ADR-085); the impact would be wrong addresses or no geocoder. | GovMap chosen; read its terms before geocoding is built; self-hosted Nominatim behind the same `Geocoder` port as fallback (ADR-085); an Alpha test of at least 100 real Be'er Sheva addresses sets what counts as doubtful; flag doubtful matches; dispatcher drags wrong ones and hand-placed ones are kept. | GovMap's terms forbid storing or showing its coordinates, or the test's match rate is low. | **Has fired**: #153 (2026-11-27). See below. |
| R4 | Planned arrival times are wrong without live traffic. | M/M: no live traffic is a non-goal (ADR-048, ADR-090); drift is likely but re-optimization absorbs it. | Travel times by time of day plus a safety buffer, calibrated from real arrivals in a pilot; re-optimization absorbs drift. | Many arrivals more than 15 minutes off their planned time. | Not started: no pilot data. |
| R5 | Our Python solver is too slow or too weak to compete. | M/M: the product does not depend on it, so impact is bounded; Q-17 records about 1,800 iterations in 30 s on a 200-stop day. | The product never depends on it: OR-Tools runs the product (ADR-005). Measure our solver's speed early on benchmark instances, optimize its slowest steps, and report the result whatever it is. | Too few search iterations within the study's 5 s and 60 s limits. | Not started: our solver is in Semester B (M11). |
| R6 (the ARD's R7) | Privacy law blocks tracking drivers or sending addresses to a geocoder. | L/H: the law (Protection of Privacy Law, Amendment 13) applies (ARD §4.3), but the design already limits the exposure; the impact would be severe. | Location only during routes (NFR-30); data hosted in Israel (NFR-209); short retention (ADR-075); no personal data in logs (NFR-19); anonymized research data; legal advice before real data, which includes a staged pilot's classmates (FR-410, Q-42). | Legal advice requires consent or registration we lack. | Open: Q-42 lists the points still to verify. |
| R7 (the ARD's R10) | Running costs outgrow what the company will pay: the server above its cap, SMS above its estimate, paid or limited outside services. | M/M: the ARD's rating, kept. Every figure is an estimate and no bill exists yet (ADR-078); the hosting margin is about ₪20–30 a month. | Hosting capped at ₪550 a month with VAT, with a budget alert at 90% (NFR-52, ADR-078); messages off until an Admin turns them on, at most 1,000 a day (FR-350, NFR-196); geocoding lookups cached and held to 1,000 a day (FR-13, NFR-135); routing, map tiles and the fallback geocoder are open source on our own server (TS §9, §13). Full story under [R7 in full](#r7-costs-in-full). | Hosting above its ₪550 cap, or SMS above ₪680 a month, with VAT. | Not started: no AWS bill exists (ADR-078); SMS is M12; the company's yes to both caps is awaited (Q-62). |

**Which have fired.** *R1* fires today (1 December) if no dispatcher has been interviewed (deck notes).
*R3* fired on 2026-11-27, when the team read GovMap's terms and API documentation (#153, comment of 27 November):
- Without the Survey of Israel's (MAPI's) prior written approval, the terms bar commercial use, keeping or caching
  its coordinates, combining them with our customers and showing them on our own map.
- Its documented API runs only in a browser, with a key bound to a web domain; `localhost` is refused.
- Price and rate limits are not published; the data comes back on the Israeli grid (ITM), not WGS 84; where it is
  processed is not stated. MAPI was asked in writing on 2026-11-27.
- This meets ADR-085's condition for the Nominatim fallback and three of ADR-139's "Revisit when" triggers.
- A Proposed ADR to replace GovMap with Nominatim behind the same port is waiting for team review; it is not yet
  in the repository's ADR index on `dev` (6fbede39). Until then #165, #208 and #209 wait.
- A Nominatim test on the Bank of Israel's bank-branch list (1,114 open branches; the results table covers 992
  addresses): 81% found, 43% matched at the building (median error 33 m), 36% within 100 m; in Be'er Sheva 26 of 29
  found, 5 at the building (#153).

**Why each mitigation (alternatives and revisit).**
- *R1 outreach and synthetic days:* alternatives are waiting for a company (stalls the project) or pausing the
  pilot. The staged pilot is the fallback (FR-407); the team's own accounts stand in (ADR-080). Revisit when a
  company is confirmed (Q-01).
- *R2 narrow Alpha:* alternative is building everything. ADR-090 cuts ten capabilities for the first release;
  each has a trigger to reopen. Q-63's 12 January review lowers Semester B Musts.
- *R3 Nominatim fallback with flag and drag:* alternatives checked in #153: Google (no use with a non-Google map,
  30-day cache limit), Mapbox and HERE (storing needs a paid tier, addresses would leave Israel), Photon (same
  OSM data), Pelias (too much), public Nominatim (bans bulk use). Self-hosted Nominatim costs 2.0 GB of memory
  idle, 3.8 GB disk, and a 17-minute import (#153). Revisit when MAPI approves in writing (ADR-139).
  See [GovMap](#govmap) and [Nominatim](#nominatim).
- *R4 time-of-day factors and a buffer:* ADR-048: three buckets (morning peak 07:00–09:30, evening peak
  15:30–18:30, off-peak) with factors 1.3, 1.3 and 1.0 and a 10% buffer; solvers plan on the upper bound (FR-321,
  FR-322). The slide says "hourly"; the design is buckets, not hours. Revisit when M1 finds the upper bound costs a
  vehicle, pilot arrivals miss NFR-33, or the company asks for live traffic (ADR-048).
- *R5 OR-Tools runs the product:* ADR-004, ADR-005. Our solver is research, measured against OR-Tools.
  See [OR-Tools](#or-tools) and [the solver port and our own solver](#the-solver-port-and-our-own-solver).
- *R6, privacy law (the ARD's R7):* see slides 13 and 15, [data stays in Israel](#data-stays-in-israel).
- *R7, costs (the ARD's R10):* see the next part.

#### R7, costs, in full

The slide's R7 is the ARD's R10, and it is wider. The ARD's R10 was "SMS costs more than the company will pay, or the
spam law limits the rating request" (ARD Table 5.1). The slide's R7 is "Costs: SMS, hosting, services": every cost the
company pays to run DispatchFlow. DispatchFlow itself is free to the company, which "pays its own running costs" (requirements,
Purpose and scope, Cost; Q-62, decided 2026-11-11), so a cost that outgrows the company's budget is a real risk to the
pilot. The spam-law half of the ARD's R10 is not on the slide; see [the ARD's other three
risks](#the-ards-other-three-risks) for where it stands. The owner is **Team**; **no recorded reason** why this risk
moved from "Front end" to Team. Inferred: the costs span the server, the SMS provider and the outside services, which no
one lane owns. `Open question — why is the owner of R7 (costs) the whole team, and who watches the bill each month?`

- **Hosting, the cap.** Hosting (server, disk, backups and email) costs at most ₪550 a month, VAT included, checked
  against the bills of each pilot month (NFR-52; ADR-078, decided 2026-11-14). The cap was first ₪450 and rose to
  ₪550 once VAT was counted (ADR-078). The company still has to say yes to both caps (Q-62).
- **Hosting, the estimate.** One AWS server in Tel Aviv, a `t3a.xlarge` (4 vCPU, 16 GB): about ₪400 a month for the
  server, ₪440 to ₪450 before VAT in total, **₪520 to ₪530 with VAT** against the ₪550 cap, a margin of about ₪20 to
  ₪30 (ADR-078, "Cost estimate" and Consequences; TS §15, VM size row: about $0.17 an hour, around $125 a month on
  demand). Every figure is an estimate: "The team has not yet seen an AWS bill" (ADR-078). Not itemised: the disk,
  snapshots, backups, email and the encryption key. Not known: whether the estimate allows for surplus CPU-credit
  charges in unlimited-credit mode; the first month's bill tests it (ADR-078).
- **Why the ARD's figure is lower.** The ARD priced a smaller server, a `t3a.large` (2 vCPU, 8 GB): about $73 a
  month with disk and backups, about ₪230, or **about ₪275 with VAT** (ARD §4.2.1). ADR-078 chose the larger,
  16 GB size (the memory limits of the stack add up to about 14 GB) and rejected the 8 GB size ("about $70 a month
  against about $125") because "the 16 GB size fits the cap with VAT, and measured memory, not a guess, should
  decide". The slide's note says the same: "the ARD's NIS 275 was for a smaller server". The ARD's cap was already
  ₪550 (ARD §4.2.1); only the estimate under it differs.
- **Hosting, the alert.** AWS Budgets alerts at 90% of the cap, about ₪495 (ADR-078). The early warning on the slide
  is the cap itself; the alert fires before it.
- **SMS, the switches and the cap.** Messages are off until an Admin turns them on (FR-350); at most 1,000 leave the
  company a day, and past that sending stops until midnight (NFR-196); the wording is short and fixed, within one
  message (FR-349, FR-382); a recipient stops all messages by replying STOP (FR-363).
- **SMS, the estimate.** The ARD: about 3,300 deliveries a month (150 a day) at about 3.5 messages each and ₪0.02 to
  ₪0.05 a message is about ₪230 to ₪580 before VAT, **₪275 to ₪680 with VAT** (ARD §4.2.1). The later estimate:
  **₪550 to ₪850 a month with VAT** at 150 deliveries a day (NFR-254; Q-62). The deck's early warning, ₪680, is the
  top of the ARD's range, so it falls inside the later one: a bill between ₪680 and ₪850 would already trip it.
  ADR-031 (2026-11-10) gave a third figure: ₪350 to ₪870 before VAT, counting 1.5 segments a message. NFR-254 does
  not state its basis, and no document reconciles the three.
  `Open question — what is the basis of NFR-254's ₪550 to ₪850, and should the ₪680 early warning move to match it?`
- **Lookups and services.** Geocoding lookups are cached (FR-13) and held to 1,000 a day (NFR-135; ARD §4.2.1);
  GovMap's price and limits are still unknown (#153). Two accounts cost money: Apple's ($99 a year) and Google Play's
  ($25 once) (ARD §4.2.1).
- **Open source on our own server.** Routing (OSRM), map tiles (Protomaps) and the fallback geocoder (Nominatim) run
  on the same server, so no outside service, and no per-use bill, is involved (TS §9, §13). The cost is memory:
  the plan leaves about 2 GB of the 16 GB for GlitchTip and the operating system, Nominatim needs about 2 GB
  more, and M3's measurement decides whether everything fits (ADR-078, Consequences; ADR-085).
- **Alternatives rejected (ADR-078).** The 8 GB size with OpenObserve (cheaper, rejected for now); non-burstable
  instances (about twice the price for a load that is mostly idle); other clouds and hosted monitoring (data
  leaves Israel or email needs a second provider). **Revisit when:** a pilot month's bill passes ₪550 with VAT
  (then reopen the 8 GB size); M3 shows the stack does not fit in 16 GB; the first Budgets alert fires before the
  month ends; the company declines the cap (ADR-078, Revisit when).
- **Status.** Nothing is measured: no bill exists, and SMS belongs to M12 (roadmap §4.1).

### The speaker notes, explained

- **"The Owner column names areas, not people: Planning, Data, Optimizer, and the Team for the risks we all share."**
  The roadmap's lanes are different: Optimizer, Core, Front end, Integration (roadmap §2.1). Planning is a bounded
  context of the core; "Data" and "Team" are neither. R1 and R7 (costs) are the Team's.
- **"From ARD Table 5.1, numbered 1 to 7 here. R1 to R5 have the ARD's numbers; our R6, privacy law, is the ARD's R7;
  our R7, costs, is the ARD's R10, widened from SMS to every running cost. The ARD's R6 (phones stop tracking), R8
  (integration slips) and R9 (offline reports lost or doubled) are not on the slide."** This is the mapping table
  above. The slide numbers its seven risks in order, so its numbers have no gaps; the ARD's numbers do not match
  from R6 on. The deck dropped the ARD's R6, R8 and R9 on 30 November; see [the ARD's other three
  risks](#the-ards-other-three-risks). For the widening of R7, see [R7, costs, in full](#r7-costs-in-full).
- **"R1 no interview by 1 Dec ... R7 SMS above NIS 680 a month with VAT, or a complaint about a message, and, our addition, hosting above its NIS 550 cap."** The
  ARD's Early warning column, shortened. R7 keeps the ARD's R10 warning ("the monthly SMS bill above NIS 680 with VAT,
  or a complaint about a message", ARD Table 5.1) and adds the hosting cap, which is ours: NFR-52 and ADR-078. The ₪680 is the top of
  the ARD's SMS estimate (NIS 275 to 680 with VAT, ARD §4.2.1); the repo's NFR-254 now estimates ₪550 to ₪850 with
  VAT at 150 deliveries a day, so the trigger falls inside the estimate. See [Changed since the
  ARD](#changed-since-the-ard).
- **"R5 too few iterations within 5 s and 60 s."** The study's limits (NFR-25: 5 seconds for incremental
  re-optimization; ADR-091).
- **"Two have fired or fire now: R1's is today; R3's fired when we read GovMap's terms."** See "Which have fired".
- **"Fuller mitigations: R1 also interviews a dispatcher and runs a staged pilot ...; R5 OR-Tools runs the product; R6
  data hosted in Israel and legal advice before real data; R7 one server in Tel Aviv, about NIS 520 to 530 a month
  with VAT against the NIS 550 cap, with a budget alert at 90% (ADR-078; the ARD's NIS 275 was for a smaller
  server); SMS off until an Admin turns it on and at most 1,000 a day, NIS 275 to 680 a month in the ARD and NIS
  550 to 850 in our later estimate (NFR-254); geocoding lookups cached and held to 1,000 a day; the routing, the
  map tiles and the fallback geocoder are open source on our own server."** ARD Table 5.1 for R1, R5 and the slides' R6 (the ARD's R7); for
  R7 (the ARD's R10), [R7, costs, in full](#r7-costs-in-full) gives each figure and its source.

### The ARD's other three risks

The mentor examines the ARD, and the ARD's Table 5.1 (§5.1) still lists ten risks. The deck dropped **the ARD's R6, R8
and R9 on 30 November**, and the slide's R7 (costs) is wider than the ARD's R10. **No document records why** the three
were dropped. In this table the IDs are the ARD's, not the slide's. Answer from the ARD, which is what Avi has.

| ARD ID | Risk (ARD) | L / I | Mitigation (ARD) | Early warning (ARD) | Where it stands |
|---|---|---|---|---|---|
| R6 | Background location, notifications or app-store review fail on real phones | M / H | Early builds on our iOS and Android phones; TestFlight and Google Play internal testing; printed routes, and outcomes recorded by the dispatcher, as fallbacks | Location stops when the app is in the background | Untested: the phone app is milestone M10 in Semester B, and the Alpha is web-only (roadmap §4.1; ADR-028 sets the test tracks and a device checklist). Android's background timer works, iOS throttles it (tech_stack.md, Background location) |
| R8 | Two programming languages, two services and background jobs make integration slip | M / M | Interfaces agreed first as contracts; the core's domain layer is complete, with its rules tested, and its application layer exists as a skeleton; the Alpha's first goal is one solve flowing end to end | First end-to-end solve not working by 15/12/2026 | Open: the contracts exist (ADR-043); the end-to-end solve is the Alpha's first goal, in milestone M4 (30 Nov to 13 Dec, roadmap §2.2); the OR-Tools solve is #134 |
| R9 | Reports sent without a connection are lost or applied twice | M / M | Every report carries a key so that a repeat takes effect once; reports stay queued on the phone until the server confirms them; tests with a controllable clock and dropped connections | Duplicate or missing outcomes in tests | Not started: the server side is M8 and the phone's outbox is M10 (ADR-087) |

**The ARD's R10 and the spam law.** The ARD's R10 was "SMS costs more than the company will pay, or the spam law limits
the rating request", rated M / M, with the early warning "the monthly SMS bill above NIS 680 with VAT, or a complaint
about a message". The slide's R7 keeps the cost half and widens it to hosting and services. The **spam-law half is
not on slide 16**, but it still stands in the ARD: §4.3 "Messaging law" says the Communications Law (section
30A, the "spam law") requires prior consent for advertising messages, delivery notices are not advertising, and
whether the rating request is advertising needs legal advice, so it stays off until then; Table 5.1's R10 mitigation
lists "legal advice before the rating request is turned on". In the repo the question is open (Q-95), and the rating
question has its own switch, off until an Admin turns it on (FR-356, FR-375).
`Open question — which owner and which early warning now cover the spam-law half, since the slide's R7 does not name it?`

### Questions Avi may ask

**Q:** Which risks have already happened?
**A:** Two. R1: no delivery company and no dispatcher interview by today's meeting. R3: on 27 November we read
GovMap's terms; they bar storing, combining and showing its coordinates without MAPI's written approval, and the
documented API runs only in a browser (#153). We asked MAPI in writing and are moving to self-hosted Nominatim behind
the same port, as ADR-085 planned.

**Q:** R3 was a Medium likelihood. Why did you build on GovMap before reading its terms?
**A:** ADR-085 (13 November) chose GovMap and required the terms check before the code is built. The check ran on 27
November, before any adapter was written; #165, #208 and #209 are waiting. ADR-085 gave no reason for GovMap over
Nominatim, and the ADR records that.

**Q:** How can you do the Alpha's geocoding success criterion (ARD §5.2, criterion 4: match rate of GovMap on 100 addresses) now?
**A:** We cannot as written: no key is available and the API runs only in a browser. Under ADR-085, Nominatim replaces GovMap,
so criterion 4 measures Nominatim's match rate on the same 100 Be'er Sheva addresses. An earlier Nominatim test found 81% of 992 addresses across Israel.

**Q:** R1 is H/H and has fired. What do you do if there is no company by the pilot?
**A:** We run a staged pilot: five working days on synthetic data, classmates as drivers on their own phones, and a
stand-in dispatcher (FR-407, ADR-080), and report that it was staged. The requirements a real dispatcher would
validate stay unvalidated; that is the cost.

**Q:** R2 is also H/H. Why should I believe the Alpha is achievable?
**A:** The Alpha is narrow: UC-05 and UC-06, then a browser UC-07 and UC-08, with OR-Tools, on synthetic data
(ARD §5.2; roadmap §4). Everything else is "if time allows" or Version 1.0 (ADR-090). We compare actual time with
the plan on 12 January and lower Semester B Musts (Q-63). We acknowledge that 256 Must rows for four people is
still a lot.

**Q:** The ARD has risks R6, R8 and R9, and your table does not. Did you drop them?
**A:** The slide shows seven of the ARD's ten. We dropped the ARD's R6, R8 and R9 from the slide on 30 November, and
the ARD still lists them. The risks have not gone: the ARD's R6 (phones stop tracking in the background) waits for the
phone app in Semester B; the ARD's R9 (offline reports lost or doubled) waits for the outbox in Semester B (ADR-087);
the ARD's R8 (integration slips) is the Alpha's first goal, one solve flowing end to end. No document records why we
dropped them from the slide. See [the ARD's other three risks](#the-ards-other-three-risks).

**Q:** Your R6 is not the ARD's R6. Why do the numbers differ?
**A:** The slide numbers its seven risks 1 to 7, in order. R1 to R5 have the ARD's numbers. Our R6, privacy law, is the
ARD's R7, and our R7, costs, is the ARD's R10, widened from SMS cost to every running cost. The ARD's own R6 (phones stop
tracking), R8 (integration slips) and R9 (offline reports lost or doubled) are not on the slide. The mapping is in the
speaker notes of slide 16 (deck notes). The renumbering was decided on 30 November, so that the slide's numbers run 1
to 7 without gaps once three risks were off it. No document records why those three were dropped.

**Q:** R7 says costs. Will hosting stay under your cap?
**A:** We estimate ₪520 to ₪530 a month with VAT against a ₪550 cap, a margin of about ₪20 to ₪30 (ADR-078). It is an
estimate: we have not seen an AWS bill, and the estimate does not itemise the disk, snapshots, backups and email. A
budget alert fires at 90% of the cap, about ₪495. If a pilot month passes ₪550 we reopen the smaller 8 GB server
(ADR-078, Revisit when). The ARD's ₪275 priced that smaller server.

**Q:** Why is R7 wider than the ARD's R10?
**A:** On the slide R7 covers every running cost the company pays, because DispatchFlow is free and the company pays
its own running costs (Q-62). The ARD's R10 was SMS cost and the spam law. No document records the reason for the
change of wording, or of owner (Front end on the deck of 29 November, Team now; the ARD names no owners). The
rating, M / M, is the ARD's.

**Q:** What happened to the spam-law half of the ARD's R10?
**A:** It is still in the ARD (§4.3 and Table 5.1): the rating request may count as advertising under section 30A of
the Communications Law, so it stays off until legal advice (Q-95; FR-375). Delivery notices are not advertising.
Messages as a whole are off until an Admin turns them on (FR-350). The slide's R7 does not name the law.

**Q:** How much will SMS cost, and what is the limit?
**A:** At most 1,000 messages a day (NFR-196). The ARD estimates ₪275 to ₪680 a month with VAT, and the requirements
now estimate ₪550 to ₪850 at 150 deliveries a day (NFR-254). Our early warning is a bill above ₪680. The two
estimates do not agree and the basis of the later one is not recorded. Messages are off by default, and SMS is built
in milestone M12.

**Q:** Why is R6, privacy law, rated Low likelihood?
**A:** The design already limits what the law touches: location only on route, hosting in Israel, short retention,
no personal data in logs. No rationale for L/H is recorded; we list the open legal points in Q-42.

**Q:** What happens to your solver if it is slower than OR-Tools?
**A:** Nothing changes for the product: OR-Tools runs it (ADR-005). The study reports the result whatever it is
(R5). About 1,800 iterations in 30 s on a 200-stop day is the earliest evidence (Q-17), and whether that competes
is for the benchmarks.

---

## Slide 17 — The Alpha version

**Presenter:** Naim · **Part:** 2

### What is on the slide

A cover slide on a dark navy background, like the other part covers. Large white title "The Alpha version". Two lines in pale blue: "Part 2" and "Scope, the first GUI, challenges, and the Gantt". At the bottom, in small pale type, the four presenters: Naim Elijah · Shai Manor · Bentzion Hadad · Moshe Klein. There is no footer and no page number, as on every cover. The cover gives no duration for the part: the minutes the earlier version of this deck printed here were removed on 30 November.

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| The Alpha version | The proof-of-concept release of DispatchFlow: local, web only, on synthetic data. See [Alpha, Version 1.0 and "if time allows"](#alpha-version-10-and-if-time-allows). | ARD §5.2; [roadmap §4.2](../../roadmap.md#42-alpha-definition) |
| Part 2 | The second half of the talk. Slide 2 lists it as: Alpha scope · Progress so far, first GUI · Challenges · Gantt · Our ask. It covers the Alpha scope (slide 18), the progress so far (slide 19), the first GUI (slides 20–25), the challenges (slide 26), the Gantt (slides 27–28) and what we ask (slide 29). | Deck slides 2 and 17 |
| Scope | What the Alpha will and will not contain: the committed scope, the "if time allows" list and Version 1.0 (slide 18). | ARD §5.2 |
| the first GUI | Design mockups of the web app's screens. They are drawings, not the running system. | Slides 20–25, each captioned "Design mockup, not yet the running system" |
| the Gantt | The chart of milestones to the end of the project, detailed to the end of the semester. | [Roadmap §1](../../roadmap.md#1-the-course-calendar), the 1 December row |

### Why we chose this

Nothing here is a design decision. The structure follows what the course asks for at this meeting: "One or two slides per topic: the Alpha version, set with the mentor at this meeting; each challenge and how the project solves it; a Gantt chart to the end of the project, detailed to the end of the semester" ([roadmap §1](../../roadmap.md#1-the-course-calendar)). The roadmap also lists what must exist by 1 December: the Alpha definition and the Gantt chart.

### The speaker notes, explained

"Hand-over point. The syllabus says the Alpha is set with you at this meeting, so this part is our proposal for you to approve or change."

- **The syllabus** is the course syllabus for Semester A 2026–27 that the roadmap cites ([roadmap §1](../../roadmap.md#1-the-course-calendar)). Avi Segal is the seminar mentor (ARD front page).
- **"Our proposal for you to approve or change"** is what slide 29 asks for: "Agree the committed Alpha scope", and if the scope changes, "write it down in the meeting and update the Gantt the same day" (slide 29 notes). Roadmap §4.2 says the same: "The mentor sets the final scope on 1 December."
- **Who presents what.** It is Naim's slide, so Naim opens Part 2 and hands over slide by slide (slide 18 Naim, 19 Naim, 20 Naim, 21 Bentzion, 22 and 23 Shai, 24 Bentzion, 25 Moshe). The cover says nothing about how long the part takes, and nor do the agenda (slide 2) or the notes: do not promise a duration.

### Questions Avi may ask

**Q:** What do you want from me in this part?
**A:** Agree the committed Alpha scope on slide 18, or change it. If you change it, we write it down in the meeting and update the Gantt the same day (slide 29 notes). Roadmap §4.2 already treats your decision as final.

**Q:** Is the Alpha scope in the ARD the one you will build?
**A:** Yes, with one addition: customers and orders by form, decided on 23 November (slide 18 notes). The rest of Table 5.2 is unchanged. Details are under slide 18.

**Q:** The first GUI: is any of it running?
**A:** No screen of the planning workflow runs yet. Every mockup is captioned "Design mockup, not yet the running system". No planning feature runs end to end yet: that is the Alpha. Slide 19 says what is done and what is in progress: done are the design and architecture (decided and documented in the repository: the requirements, the tech stack, the domain design, the architecture description and 162 decision records), the dev stack, which one command starts (`just dev`), and the automated tests that run in every part on every change; in progress are the domain layer, the database mapping and migrations, and the optimizer core (validator, objective, drop reasons). The state of the Alpha issues on 30 November: 16 of the 131 issues of the Alpha plan (#113 to #243) are closed (`gh issue list`, checked 30 November).

---

## Slide 18 — Alpha: a narrow slice we commit to deliver

**Presenter:** Naim · **Part:** 2

### What is on the slide

Three side-by-side rounded cards, with the footer "DispatchFlow · ARD and Alpha · 01/12/2026" and page number 18.

- **Left card, "Committed"** (pale grey-blue, bullets): Fleet by form · Customers and orders by form or CSV · Addresses geocoded, checked · OR-Tools solve, 45 s, validated · Drops with reasons · Routes and arrival times on a map.
- **Middle card, "If time allows"** (pale orange, a different colour from the other two, **numbered** 1 to 3, so the order counts): 1. Sign-in, three roles · 2. Publish; drivers report stops, signature as proof ★ · 3. Summary vs. baseline.
- **Right card, "Version 1.0"** (pale grey-blue, heading in a lighter grey, bullets, so it reads as "later"): Phone app · Live tracking and alerts · Re-optimization · Offline work · Photo proofs ★ · Push notifications · SMS to recipients ★ · Leave-at-door orders ★ · Our own solver · Pilot at a company.
- A footnote at the bottom of the right card: "★ your requests from 10 November".

The three cards have no row-for-row link between them. Colour carries the meaning (orange for the stretch), and the numbers carry the order.

### Word by word

**Committed.** Delivered by the Alpha whatever happens. Source: ARD §5.2 Table 5.2 ("what the Alpha will deliver").

| Item on the slide | What it means | FR rows behind it | Why it is in this column | State in the repo, 29 Nov |
|---|---|---|---|---|
| Fleet by form | One depot, vehicles with weight and volume capacities, drivers with a shift, and each date's roster (who works, which shift, which vehicle), all typed into forms | FR-04 depots, FR-05 vehicles, FR-06 drivers, FR-54 shifts and vehicles for a date (ARD Table 5.2) | The solve needs a fleet to plan with. **No recorded reason** why the fleet is entered by forms and not by file. Issue #179 records the consequence: "Table 5.2 enters the fleet through forms, so `just seed` isn't used for the demo date". `Open question — why does the Alpha enter the fleet by forms and not by CSV (is it only that a fleet is small: 1 depot, 5 vehicles, 5 drivers)?` | Fleet module's domain and tables exist (migration V4). The fleet forms (#129, #207, #217, #218, #226) and the roster operations are open. |
| Customers and orders by form or CSV | A dispatcher creates a customer and places an order through forms, or imports a day's orders from a CSV file, which is checked row by row and imports nothing if any row is invalid | FR-08 customers, FR-09 order form, FR-10 CSV import (and FR-203, FR-204, FR-205, FR-311 behind it) | The orders are the input of the solve. **By CSV** because a day has 60 to 200 orders. **By form** is the addition of 23 November, see below. | Orders module domain and tables exist (V7). The import (#116, #141, #183, #213) and the forms (#115, #203, #212) are open. |
| Addresses geocoded, checked | Every customer address becomes coordinates; a doubtful match is flagged; a wrong location is dragged into place | FR-12 geocode, FR-63 flags, FR-14 drag a location (ARD Table 5.2). Also FR-13 cache, FR-64 retries, FR-216 a flag never blocks the solve, FR-218 place by hand | Risk R3 (Hebrew geocoding) and success criterion 4 need it in the Alpha. The tech stack had put it in Semester B, and ADR-139 (decided on 23 November, accepted 25 November) brought it into the Alpha to match the ARD. | The `Geocoder` port exists. The GovMap adapter (#165) is open. GovMap's terms are open (#153): see criterion 4 in [the demo and its success criteria](#the-demo-and-its-success-criteria-ard-52-no-longer-on-a-slide) below. |
| OR-Tools solve, 45 s, validated | A solve runs in the background on the road travel times, uses [OR-Tools](#or-tools), stops after 45 seconds, and every solution passes the independent [feasibility validator](#the-feasibility-validator) | FR-15 plan a date, FR-16 background, FR-17 assign, order and time the stops, FR-19 time limit (default 45 s), FR-20 OR-Tools is the default solver; BR-15 only validated solutions count | This is the technical core the Alpha exists to prove (ARD §5.2 "Goal"). | The validator and the objective are built in the optimizer's domain. The OR-Tools adapter is an empty module (one docstring line); #166 is open. OSRM travel times (#136, #178, #168) are open. |
| Drops with reasons | When not every order fits, the solve still returns a plan, and each dropped order lists why, with the fact behind it (see [objective, priorities and drops](#the-objective-priorities-and-drops)) | FR-18 dropped orders with reasons; FR-144 the fact behind the reason | A solver that silently loses orders is unusable; the dispatcher needs to know what to do next. | The drop reasons are built in the optimizer (`drops.py`). The dropped-list screen (#234) is open. |
| Routes and arrival times on a map | The web app draws each route along the roads and lists each stop with its planned arrival time | FR-24 routes on a map (ARD Table 5.2 also cites it for the stop list with arrivals) | A plan nobody can see proves nothing; the Alpha is graded as a demo ([roadmap §1](../../roadmap.md#1-the-course-calendar)). | The tiles can be built and served (#309). The map component (#174, #188) is open: `src/frontend/web/src/components/map/` is empty. |

**If time allows.** Started only after the committed scope works, in this order. Source: ARD §5.2, "If time allows. In this order, and only once the committed scope works".

| # | Item | What it means | FR rows | Why this position |
|---|---|---|---|---|
| 1 | Sign-in, three roles | Admin, Dispatcher and Driver sign in with email and password and each uses only what their roles allow | FR-01, FR-02, FR-03 (ARD §5.2 gives no numbers; issue #126 cites FR-03, FR-296) | Inferred: the other two items need to know who the caller is (a driver sees only their own route, FR-26, FR-27). Until it exists the Alpha runs on a stand-in session of a seeded account, which only the `dev` and `test` profiles allow (ADR-147; ADR-121 decision 5; issue #126). **No document records the reason for the order.** `Open question — why is the order sign-in, then publish and drive, then summary?` |
| 2 | Publish; drivers report stops, signature as proof ★ | The dispatcher publishes the plan. Each driver, in the web app in a phone's browser, sees only their route, marks each stop arrived, delivered or failed, and a delivered stop needs a signature, with an optional note | FR-26 publish, FR-27 the driver's route, FR-29 stop outcomes, FR-30 proof (a photo or a signature), FR-367 delivered needs a proof | The demo's second half. Online only (FR-326, ADR-035). A signature is "the cheapest [proof] that works with a mouse" ([roadmap §4.1](../../roadmap.md#41-whats-in-what-waits), Drivers row). |
| 3 | Summary vs. baseline | A daily summary of each plan, compared with a [nearest-neighbour baseline](#the-nearest-neighbour-baseline) on the same orders and fleet | FR-38 summary, FR-39 baseline | Inferred: it needs only a solved plan, so it can come last. The roadmap ends the Alpha with it ([roadmap §4.3](../../roadmap.md#43-demo-script) step 9). |

In the repo each of these is a "stretch" issue: sign-in #126, publishing #127, driver reports with a signature #117, the baseline and summary #138, stops changing colour as reports arrive #242.

**Version 1.0.** Not in the Alpha. The ARD lists the same ten ("Not in the Alpha (Version 1.0)"); the slide omits "and its preview" after re-optimization. The ARD glossary defines Version 1.0 as "the full first release of DispatchFlow at the end of the course, after the Alpha". The roadmap places them in Semester B:

| Item | FR rows | Roadmap milestone |
|---|---|---|
| Phone app | NFR-15, FR-31 (location every 30 s), ADR-035 | M10 |
| Live tracking and alerts | FR-31, FR-33, FR-34 | M8 |
| Re-optimization | FR-35, FR-36, FR-37 | M9 |
| Offline work | FR-69, FR-70 | M8 (idempotent reports) and M10 (the phone's outbox) |
| Photo proofs ★ | FR-30, FR-366, FR-368, NFR-204, NFR-222 | M10 (roadmap §4.1) |
| Push notifications | FR-71, FR-405 | M10 |
| SMS to recipients ★ | FR-49, FR-351 to FR-363; ADR-031 | M12 |
| Leave-at-door orders ★ | FR-364, FR-366, FR-368 to FR-370; ADR-032 | No milestone names it. `Open question — which Semester B milestone builds leave-at-door orders?` (the roadmap does not mention them) |
| Our own solver | FR-42, FR-43, FR-44 | M11 |
| Pilot at a company | FR-47, FR-407 | M13 |

### What the stars mean, and the addition since the ARD

**The stars.** The footnote reads "★ your requests from 10 November". "Your" means Avi Segal's. Two records exist in the repo: ADR-031 ("Avi Segal, the seminar mentor, asked on 2026-11-10 for messages to the people who receive deliveries", so SMS to recipients) and ADR-032 ("asked on 2026-11-10 that an order can be marked to be left at the door"). ADR-032 also ties a photo to leave-at-door (FR-366, FR-368). PR #44 records the fourth request, proof of delivery: it made FR-30 a Must and added FR-367 and FR-368. The ARD settles its form: a photo or a signature for every delivery, and a photo at the door (FR-30, FR-366). The Alpha can offer the signature; photos come with the phone app.

Note that three stars are in the Version 1.0 column, and the mentor's requests are therefore mostly not in the Alpha. The only starred item with any Alpha part is the signature, under "if time allows". Be ready to say that on purpose: the Alpha proves the planning core, and the requests need the phone app, offline work, an SMS provider and the solver changes of ADR-032.

**The one addition since the ARD: customers and orders by form.** The notes say it was "decided on 23 November".

- **What changed exactly.** ARD Table 5.2 listed "Customers and orders imported from a CSV file" (FR-08, FR-10) and the fleet "entered through forms". The requirements FR-08 (create customers) and FR-09 (an order through a form) were already Musts in the ARD's Chapter 3 (ARD lines for FR-08, FR-09). So no requirement is new. What is new is that Table 5.2 now also commits the forms (FR-08, FR-09) to the Alpha. Slide 29's notes call it "our addition to ARD Table 5.2".
- **Record of the decision.** The decision is not an ADR. Records found: the plan issue #115 "customers and orders one at a time" (created 23 November; goal: "A dispatcher creates a customer and places an order through forms in the web app ... the demo moment where a new customer and an order are entered by hand"), and the roadmap's demo script ([§4.3](../../roadmap.md#43-demo-script) step 2: "type one more customer into the form: its address is flagged as doubtful"; changed by PR #278 on 25 November). Decided on 23 November: the Alpha accepts orders and customers by forms (FR-08, FR-09) and by CSV (FR-10). Excel was considered and left in Semester B, as TS §20 has it.
- **Why.** Recorded reason: the demo needs "the demo moment where a new customer and an order are entered by hand" and its doubtful address, so that the dispatcher sees the flag and drags the location (#115, #222: "On demo day it belongs to the new customer typed into the form, not to a CSV row"). The issue #115 cites the ARD as saying "customers and orders entered through forms"; the ARD's Table 5.2 says that only of the fleet. This is a mis-citation in the issue, not in the deck.
- **Cost.** Two more screens on top of the import: the customer form (#203) and the order form (#212), with their API operations (#196, #202).

### Why we chose this

1. **A narrow Alpha, the rest "if time allows".** Risk R2 ("Scope too big for four", likelihood and impact both high): "The Alpha is a narrow, committed slice (Section 5.2)", early warning "An Alpha step more than a week late" (ARD Table 5.1; slide 16). The Alpha is "proof of the technical core" so the one path that everything depends on works: orders to validated routes (ARD §5.2, "Reduced risk of failure").
   - *Alternative:* the roadmap's own Alpha definition ([§4.2](../../roadmap.md#42-alpha-definition)), where publish, driving and the daily summary are in the Alpha (milestone M5, 7 to 20 December). It is not the scope the ARD committed, and the roadmap itself says "The mentor sets the final scope on 1 December". See the contradiction list.
   - *Revisit when:* ARD R2's trigger, an Alpha milestone more than a week late; and at the 12 January review ("Compare the weeks M0 to M5 really took with the planned ones", [roadmap §3](../../roadmap.md#3-checkpoints)).
2. **Why four people can do it.** The roadmap builds the domain layer of every module ahead of its milestone ([roadmap §2](../../roadmap.md#2-milestones), ADR-119), so what remains in the Alpha is application bodies, adapters and screens. The team's own estimate of the pace is on slides 27 and 29: at four days a week, the lanes end between 30 December and 19 January (Bentzion 30 December, Shai 4 January, Naim 16 January, Moshe 19 January), and the plan shows a client the system on 24 December. `Open question — how many person-days are left for the committed scope, and what is the plan if a lane is late?`
3. **OR-Tools first, our own solver later.** [OR-Tools](#or-tools) is the Alpha's solver; "our own solver comes later, once the product works end to end" (ARD §4.2.1). ADR-005 and ADR-004 (the pluggable solver port) record this. R5 mitigation: "OR-Tools runs the product" (slide 16).
4. **Version 1.0 items stay out because each needs something the Alpha lacks:** a phone app and a real device (location, camera, push), an SMS provider and its legal advice (Q-42, Q-95, Q-96), or a company (pilot, R1). Source: ARD §4.2.1, "Devices: real and simulated"; [roadmap §5](../../roadmap.md#5-waiting-on-people-outside-the-team).

### The speaker notes, explained

- **"ARD 5.2 and Table 5.2."** The scope is §5.2 of the ARD, Table 5.2 "Committed Alpha scope".
- **"The Alpha proves the technical core: a real day's orders loaded, placed on the map, and turned by OR-Tools into routes the validator accepts, within the time a dispatcher can wait, shown in the web app."** The ARD's own "Goal" sentence. "A real day's orders" in the ARD means synthetic orders on real addresses: all Alpha data is synthetic (ARD §4.2.1).
- **"The starred items are your requests."** See above.
- **"In full: fleet by form (...; FR-04 to FR-06, FR-54)"**: matches ARD Table 5.2's Fleet row.
- **"customers and orders by form or from a CSV file, the file all or nothing (FR-08, FR-09, FR-10)"**: Table 5.2 Orders row plus the addition. "All or nothing" is FR-204 and ADR-086.
- **"addresses geocoded, doubtful matches flagged, locations dragged into place (FR-12, FR-63, FR-14)"**: Table 5.2 Addresses row. The ARD says "wrong pins"; domain terms (§17) say *location*, not "pin", for a customer's location.
- **"a background OR-Tools solve with a 45 s limit on OSRM travel times, every solution validated, drops with reasons (FR-15 to FR-19)"**: Table 5.2 Planning row. [OSRM](#osrm-and-openstreetmap) is the road-routing engine that gives travel times. 45 s is FR-19's default. NFR-06 now allows 5 to 60 s; the ARD said 5 to 45 s (ARD NFR-06). The reason for 45 is **not recorded**: Q-21 says only "changed from 30 seconds on 2026-11-11 to match the ARD" and the ARD's scenario shows "after 45 seconds". `Open question — why 45 s as the default, and not 30 or 60?`
- **"routes on a map with each stop's planned arrival time (FR-24)"**: Table 5.2 Viewing row.
- **"If time allows: publishing has each driver see their own route and report stops in the web app, with a signature as proof."** ARD §5.2 says "publishing a plan, with each driver seeing their own route and reporting stops in the web app, with a signature as proof".

### Comparison with the roadmap and the ARD

| Point | ARD §5.2 | Deck slide 18 | `docs/roadmap.md` | Verdict |
|---|---|---|---|---|
| Committed items | 5 rows in Table 5.2 (Fleet, Orders, Addresses, Planning, Viewing) | 6 bullets (the same, with forms added) | M0–M4 build them | Match, plus the forms |
| Orders by form | CSV only in Table 5.2 | "by form or CSV" | Demo script step 2 types a customer into the form; §4.1 Orders row lists CSV only | Roadmap §4.1 does not name the forms |
| Sign-in, publish, drive, summary | "If time allows", in that order | "If time allows" 1 to 3 | In the Alpha: §4.1 Access row "Seeded accounts, sign-in, roles"; §4.2 definition; M5 | **Differs.** The roadmap schedules them as the Alpha's M5 (7 to 20 Dec); the ARD and the deck make them stretch |
| Geocoding | Committed (Addresses row) | Committed | In the Alpha since ADR-139 (M2); the tech stack's §9 and §20 already say so | Match |
| Demo day | About 60 orders, 5 vehicles, one depot | Not on a slide; the ARD's 60 and 5 stand (see the demo subsection) | §4.3: 200 orders, 12 vehicles, 12 drivers, two depots | **Differs.** PR #278 says "left for the roadmap's next update" |
| Version 1.0 list | Ten items | Ten items | M6–M13 in Semester B | Match; leave-at-door has no milestone in the roadmap |

### The demo and its success criteria (ARD §5.2), no longer on a slide

The deck had a slide for these until 30 November. The demo and its criteria are still in the ARD (§5.2, "Demo scenario"
and "Success criteria"), so the mentor may ask about them. The slide's own title was "The Alpha demo, and how we judge it
done".

**The demo (ARD §5.2).** A synthetic Be'er Sheva day of about 60 orders and 5 vehicles is imported from a CSV file, with
one row deliberately invalid to show that nothing is imported, then fixed. One address is flagged as doubtful, and we
drag its location into place. The solve returns 5 routes and one order dropped for capacity, with the fact behind it
(FR-144's example: "weighs 450 kg; the largest vehicle carries 400 kg"). The web app shows the routes on the map with
each stop's planned arrival time. It runs locally on a laptop, on synthetic data drawn from a recorded seed so that every
run repeats (ARD §4.2.1; FR-45).

**Done when (ARD §5.2, "Success criteria"), with where each stands on 30 November.**

| # | Criterion | Evidence | State |
|---|---|---|---|
| 1 | No step of the demo happens outside the product | #259 (a Playwright script that runs the whole demo), #222 (the demo day's files), #179 | Open |
| 2 | Every solution shown passed the validator, and the validator rejects every case in its test catalogue | `tests/domain/test_violation_catalogue.py` in the optimizer; #135, #158 | The catalogue exists and runs in CI; #158 and #135 are open |
| 3 | A synthetic day of 200 stops and 15 vehicles solves within a 45-second limit | #135 and #190; 200 stops is NFR-05, 15 vehicles NFR-04, 45 s is FR-19's default | Open: a target, not measured |
| 4 | The geocoding test reports GovMap's match rate on at least 100 real Be'er Sheva addresses with known locations | #132, #155, #175 | Open, and **at risk** (below) |
| 5 | Every component starts with one command, and CI passes | `just dev` (#172, closed); the latest CI run on `dev` (29 November) succeeded | Holds for what exists; must stay true as components join |

**What still matters for the exam.**

- **No criterion is met as a whole today.** Criterion 5 holds for what exists, and criterion 2's catalogue runs in CI.
  The 200-stop benchmark (#190), the 100-address test (#175) and the end-to-end demo script (#259) are open. Say so; do
  not describe the Alpha as demonstrated.
- **"Import 60 orders, 5 vehicles" is loose.** The ARD's demo scenario says the vehicles are imported, but ARD Table 5.2
  and #179 say the fleet is typed into forms, and no vehicle import exists in the Alpha. Say "import 60 orders and set up
  5 vehicles".
- **The roadmap's demo script differs.** Roadmap §4.3 uses 200 orders, 12 vehicles, 12 drivers and two depots; the ARD
  and #179 use 60, 5 and one depot. PR #278 leaves it "for the roadmap's next update". The roadmap's script also runs
  under Playwright in CI (#259).
- **Where 200 by 15 comes from.** NFR-05 and NFR-04, "final" for one company until a larger one appears (Q-90). #190
  measures from request to answer, validation included, which is stricter than NFR-06, where the limit covers the search
  only (ADR-051 puts validation inside the limit).
- **Criterion 4 and GovMap.** The criterion names GovMap. On 27 November the team found that its terms bar storing and
  showing its results without MAPI's written approval and that its documented API runs only in a browser (#153; R3 on
  slide 16). ADR-085's fallback, self-hosted Nominatim behind the same port, now applies, so the same 100 addresses would measure
  Nominatim (a Proposed ADR for the switch waits for team review, see slide 16); ADR-139 says only synthetic and public
  addresses go to GovMap in the demo, with a fake GovMap if the terms fail. Slide 29 asks whether to keep geocoding in the Alpha with Nominatim as the fallback, or move it to "if time
  allows". Expect the question.
- **No recorded reason** for 100 addresses rather than more, or for Be'er Sheva only; the Alpha's data, tiles and OSRM
  extract cover that rectangle (`infra/osrm/beer-sheva.geojson`), while DispatchFlow itself covers all of Israel.
  `Open question — why at least 100 addresses?`
- **One flagged address.** The ARD says "one address is flagged" and #222 plans no other flag as the list opens, but the
  mockup on slide 22 shows two flagged addresses ("2 of 60").
- **If the demo fails live.** Every run repeats from the recorded seed, ten runs on the demo laptop must look the same
  (#222), the whole script runs under Playwright in CI (#259), and the roadmap plans two rehearsals on 21 to 28 December
  (roadmap §2.2). If GovMap cannot be reached the demo runs against the fake GovMap (ADR-139).

### Questions Avi may ask

**Q:** Why is "sign-in" only "if time allows"? An app with no sign-in is not a product.
**A:** The Alpha is a local demo on one laptop with synthetic data, so it runs on a stand-in session of a seeded account that only the `dev` and `test` profiles allow (ADR-147, ADR-121 decision 5). Inferred, not recorded: real sign-in carries a large test burden (permission matrix, sessions, revocation); the Alpha's job is the planning core (ARD §5.2). It is the first thing we add if time allows.

**Q:** You commit to six things and list ten things for later. Is six too much for four people in about four weeks?
**A:** Honest answer: it is tight, and R2 says so (high/high). Slide 29's notes say that we work four days a week and track the Gantt weekly (R2), and slide 27 shows the lanes ending between 30 December and 19 January. The domain code and its rules are already in the tree, which is why the Alpha is feasible, though slide 19 shows the domain layer as in progress; what is left is the application bodies, the adapters and screens. 16 of the 131 Alpha-plan issues are closed today. The early-warning trigger is a step more than a week late, and the 12 January review compares planned and actual weeks.

**Q:** Why is the fleet entered by forms, and orders by file?
**A:** Table 5.2 commits it that way, and issue #179 draws the consequence: the demo fleet is typed into the forms (one depot, 5 vehicles, 5 drivers) and `just seed` is not used for the demo date. **No recorded reason beyond that.** (open question above.)

**Q:** Why did you add customers and orders by form since the ARD?
**A:** Decided on 23 November. The demo needs the moment where a new customer and an order are entered by hand, and the typed customer's doubtful address is the one we flag and drag (#115, #222, roadmap §4.3 step 2). The requirements FR-08 and FR-09 were already Musts in the ARD; we only moved them into the Alpha's table. We raise it on slide 29 so you can say no.

**Q:** Why are SMS, photo proofs and leave-at-door, which I asked for, not in the Alpha?
**A:** Because they depend on things the Alpha does not have: a phone with a camera for photo proofs (FR-368 needs a photo for a leave-at-door stop), an SMS provider with legal advice first (Q-95, Q-96), and solver changes for door windows (ADR-032: both solvers and the validator need a soft two-sided window, which "has not been checked" in OR-Tools). They are Musts in Version 1.0: FR-49, FR-364, FR-366. Only the signature is in the Alpha, under "if time allows".

**Q:** Why 45 seconds?
**A:** It is the default in FR-19 and the ARD (changed from 30 on 11 November to match the ARD, Q-21), and the success criterion is that 200 stops and 15 vehicles solve within it. The limit is settable between 5 and 60 s (NFR-06; the ARD said 5 to 45). **No recorded reason** for the number itself.

**Q:** The roadmap puts publish, driving and the summary in the Alpha. Which is it?
**A:** The scope the ARD committed to, and the one we ask you to approve today, is the committed column; publish, driving and the summary are the stretch, in that order. The roadmap's M5 schedules the stretch work for 7 to 20 December so it can start as soon as the core works. If you move any of it into the committed column, the Gantt changes the same day.

**Q:** Are the five success criteria met today?
**A:** No, not as a whole. Criterion 5 holds for what exists (`just dev` starts the stack and CI passes), and criterion 2's
catalogue runs in CI. The 200-stop benchmark (#190), the geocoding test (#175) and the end-to-end demo script (#259) are
open. The ARD sets the criteria (§5.2); the deck no longer shows them on a slide.

**Q:** How can you demo geocoding if GovMap's terms forbid storing its results?
**A:** ADR-139 (accepted 25 November) says only synthetic and public addresses go to GovMap in the demo, and the demo falls
back to a fake GovMap if the terms fail. R3's fallback is a self-hosted Nominatim behind the same port (ADR-085). We asked
MAPI in writing on 27 November (slide 26), and slide 29 asks whether to keep geocoding in the Alpha.

---
## Slide 19 — Progress so far

**Presenter:** Naim · **Part:** 2

### What is on the slide

Two columns under the title.

- **"Done":** three cards, each with a dark-blue circle holding a white check mark, a bold title and a grey line, in this order: **Design and architecture** (decided and documented) · **Dev stack** (one command starts all of it) · **Automated tests** (in every part, on every change). The first card is new in the deck of 30 November.
- **"In progress":** three cards, each with a half-filled amber ring in place of the check mark, a bold title and a grey line: **Domain layer** (the modules and their rules) · **Database** (mapping and migrations) · **Optimizer core** (validator, objective, drop reasons).

There are no numbers on the slide. The notes give one count: "162 decision records (ADRs)". The notes also say what the two statuses add up to: "No planning feature runs end to end yet: that is the Alpha." The slide has no legend for its two symbols; read them this way: a check mark means the thing is finished (a tool that runs today, or, for the first card, a design that is decided and written down), and a half-filled ring means the work has started and is not finished. The check mark on the first card does **not** mean the system is built to that design: the three "In progress" cards are the building.

### Word by word, with the evidence in the repo

Each row gives what the slide says, what exists, and what is still open. The "still open" column is the answer to "so what does it not do yet?".

| Block | What exactly exists | Evidence in the repo | Still open |
|---|---|---|---|
| **Design and architecture** (Done) "decided and documented" | Five kinds of document, all in the repository: the requirements (`requirements.md`: purpose and scope, functional requirements, business rules, non-functional requirements, non-goals, open questions); the tech stack (`tech_stack.md`, "Status: Decided, 14 November 2026"); the domain design (`domain_layer_design.md`, "Status: Decided, 14 November 2026"); the architecture description (`architecture.md`, "How DispatchFlow is built, as it is today"); and **162** decision records, `ADR-001` to `ADR-162`. All 162 have an "Alternatives considered" section (counted with `grep` on 30 November). The same folders hold more architecture notes: `bounded-contexts.md`, `code-structure.md`, `data-model.md`, `optimization-engine.md`. The notes say each ADR holds "the reason and the alternatives it rejected" | `docs/requirements/requirements.md`; `docs/architecture/tech_stack.md`; `docs/architecture/domain_layer/domain_layer_design.md`; `docs/architecture/architecture.md`; `docs/ADRs/` (162 files `ADR-*.md`, beside `README.md`, the index; counted on 30 November). Of the 162, 9 have the status "Superseded by ADR-NNN" and none is "Proposed" | **The ADD is not written.** It is the course's design document, due on 5 January, and issue #124 (open, 0 of 3 sub-issues done: #150 the outline, #164 the document, #151 the usability-study plan) is its ticket. On the Gantt (slide 27) the #124 bar runs 23 to 29 December. **`architecture.md` describes the system as built, not the design**: its first note says only the skeleton, the domain layer, the persistence and some plumbing exist, and its last section, "Target design", says "The code does not follow this yet" and sends the reader to the domain design, the tech stack and the ADRs. "Decided" is not "closed": `tech_stack.md` §22 lists **three open decisions** (SMS vendor, CI minutes, the team's chat service), and `requirements.md` still has open questions (Q-01 which company; Q-17 whether our own solver reaches enough iterations; Q-39, Q-42, Q-48, Q-95, Q-96 show no resolution). New ADRs keep arriving (the next will be ADR-163) |
| **Dev stack** (Done) "one command starts all of it" | `just dev` runs `docker compose -f infra/deploy/compose.dev.yaml --profile data up --build --wait`: PostgreSQL, the one-shot `migrate` step, the core, the optimizer, the tiles and the web app. It waits until each is healthy, prints their addresses and watches for edits ([just and Docker Compose](#just-and-docker-compose)) | `justfile` (`dev`, `dev-down`, `db-reset`); `infra/deploy/compose.dev.yaml`; ADR-151, ADR-152 | It needs Docker, a filled-in `infra/deploy/.env` (the recipe stops with a message if the file is missing) and `just data` for the tiles' git-ignored files. OSRM (#168) and the fake GovMap (#165) are "still to join" the stack (header of `compose.dev.yaml`) |
| **Automated tests** (Done) "in every part, on every change" | CI runs on every push and on every pull request into `dev` or `main`. It has eight jobs (`core`, `optimizer`, `research`, `web`, `mobile`, `contracts`, `audit`, `infra`), and each runs the same `just` recipe a developer runs locally. `just check` is those eight recipes ([Testcontainers and the test suites](#testcontainers-and-the-test-suites), [CI and the required checks](#ci-and-the-required-checks)) | `.github/workflows/ci.yml` (its header: "Every job runs the same `just` recipe we run locally"); `justfile` line 54 (`check`). The core's database tests start a real PostgreSQL in a container (`TestcontainersConfiguration.java`, ADR-042) | The end-to-end demo script (#259) and the load tests are not written: `tests/e2e/` and `tests/load/` are empty |
| **Domain layer** (In progress) "the modules and their rules" | The core's business objects and rules, written as plain Java with no framework dependency except the persistence annotations ADR-126 allows. One folder per module under `com/dispatchflow/`: `access`, `audit`, `fleet`, `liveops`, `messaging`, `orders`, `planning`, `reporting`, beside `shared` and `web` ([DDD and hexagonal architecture](#ddd-and-hexagonal-architecture), [Spring Boot and Spring Modulith](#spring-boot-and-spring-modulith)) | `src/backend/core/src/main/java/com/dispatchflow/*/domain/`. ArchUnit rules keep the domain pure (`src/test/java/com/dispatchflow/architecture/DomainPurityRules.java`, `DomainPackageRules.java`; TS §2.2) | The application layer is declared, not built: its bodies say "To Be Implemented." (ADR-119, ADR-132), and 484 files under `src/backend/core/src/main` contain that line (`grep`, 30 November). Each milestone fills its module's bodies ([roadmap §2](../../roadmap.md#2-milestones)). Spring Modulith is not yet a dependency (no entry in `pom.xml`), so a module's boundary is checked by review and ArchUnit until `verify()` is added (ADR-040; `src/backend/core/CLAUDE.md`) |
| **Database** (In progress) "mapping and migrations" | The domain classes are mapped to [PostgreSQL](#postgresql) through [JPA](#jpa-replacing-jooq), one schema per module, with Flyway migrations and two database roles (ADR-126, ADR-145). Twelve migrations: `V1__create_module_schemas.sql`, one per module `V2` to `V9` (access, audit, fleet, liveops, messaging, orders, planning, reporting), then `V10` (list positions), `V11` (app role grants), `V12` (audit purge) | `src/backend/core/src/main/resources/db/migration/`; each module's `adapter/out/persistence` folder; `*PersistenceIT` tests against a real PostgreSQL (ADR-127) | The use cases that fill the tables are the placeholders above, so nothing writes a demo day into the database yet. Every adapter for an outside service is an empty package: `govmap`, `osrm`, `sms`, `email`, `push` and the planning and reporting `optimizer` adapters hold only a `package-info.java` |
| **Optimizer core** (In progress) "validator, objective, drop reasons" | The Python optimizer's domain: the [feasibility validator](#the-feasibility-validator) (`feasibility.py`, `Problem.validate`), the shared [objective](#the-objective-priorities-and-drops) (`objective.py`: travel time, drop penalty K×(6 − priority) (BR-54, BR-126), door-window penalty, fixed vehicle cost), the drop reasons (`drops.py`: missing location, no vehicle available, unreachable location, capacity, time window, shift, depot hours and displaced), the problem factory, travel-time buckets and the penalty scale | `src/backend/optimizer/src/dispatchflow_optimizer/domain/` (about 4,100 lines). Tests in `tests/domain/` include `test_violation_catalogue.py` and `test_solomon_acceptance.py` ([Solomon benchmarks](#solomon-benchmarks)) | There is no solver yet. OR-Tools is not a dependency of the optimizer (`pyproject.toml` lists `fastapi`, `numpy` and `uvicorn`), and its adapter (`adapters/outbound/solvers/ortools/__init__.py`) is one docstring line; #134 (the daily solve with OR-Tools) is open. The solve use case (`application/solve.py`) raises `NotImplementedError`. The optimizer's HTTP API has one operation, a liveness probe (`contracts/optimization-api/v1/openapi.yaml`) |

Two things the slide does not list. They are in the repository, and Avi may ask about them:

- **Two API operations exist.** The core's client API has `openPlan` (`POST /plans`) and `requestSolve` (`POST /plans/{planId}/solves`), served from code generated from the contract ([OpenAPI contracts and generated code](#openapi-contracts-and-generated-code)): PR #312, ADR-159, ADR-160. The four read operations (#149, #214) and the solve worker that calls the optimizer are not built.
- **The map's tiles and the web shell exist.** `just data` builds Be'er Sheva's tiles (PR #309, ADR-158) and the web app has its Hebrew and English frame (ADR-089, ADR-143, ADR-153). No map is drawn yet: `maplibre-gl` is not a dependency of the web app, `src/frontend/web/src/components/map/` holds only a `.gitkeep`, and #174 (the map) is open.

### Why we chose this

- **Why two statuses.** The notes say only that no planning feature runs end to end yet (and, since 30 November, that the design is done). The roadmap explains the order: "The domain layer of every context, Java and Python, is built ahead of its milestone, from November 2026. The application layer is declared ahead too, as signatures whose bodies throw (ADR-119). Each milestone then fills its context's application bodies and builds its adapters on that domain" ([roadmap §2](../../roadmap.md#2-milestones)). So the three "In progress" blocks are the foundations the Alpha's milestones fill in, and the three "Done" blocks are the design, and the working tools around the build. **No recorded reason** why the slide shows these six blocks and no others, and none for adding the design card on 30 November; the deck is the only record. The reading that fits the repository: the design was decided before the code (the tech stack and the domain design are dated 14 November, the roadmap builds the domain "ahead of its milestone, from November 2026"), so the design is finished while the code that follows it is not. Say that if asked, and call it our reading.
- **The two changes against ARD Table 4.1.** The notes name them. The ARD's table says "Java 21, Spring Boot" for the core and "PostgreSQL, Flyway migrations, jOOQ" for the database. Two decisions changed it:

| | ARD Table 4.1 (12–15 Nov) | Now | Decision | Why | Revisit when |
|---|---|---|---|---|---|
| **Persistence** | jOOQ | JPA, with Hibernate through Spring Data JPA; the domain classes carry their own mapping, with no second set of entity classes | [ADR-126](../../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md): the team chose JPA on 22 November; the 16 decisions of how to use it were taken 23 November (ADR-127 and ADR-128 amend it). It amends [ADR-041](../../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md) (13 November), which had chosen jOOQ (status: Accepted; amended by ADR-126). Flyway and one schema per module stay | The ADR's forces: Hibernate writes the optimistic-lock check (`UPDATE ... WHERE id = ? AND version = ?`, ADR-057) itself; no hand-written mappers; "the team's strongest stack" (the ARD's own reason for the Java choice, repeated in the ADR). The cost: the domain imports `jakarta.persistence` annotations, a mapped class is not `final`, and PostgreSQL-specific SQL is an untested string unless it has an adapter test | Reads pile up as native SQL in Reporting or Live Operations (then add jOOQ for reads only); a measured 200-stop plan shows JPA's child-row writes cost more than Spring Data JDBC's would; a mapping needs a framework call in the domain |
| **Java** | Java 21 | Java 25 (`<java.version>25</java.version>`, `src/backend/core/pom.xml`) | [ADR-038](../../ADRs/ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md), Accepted, dated 13 November; the build moved in PR #100 on 22 November. [ADR-010](../../ADRs/ADR-010-toolchain-pins-in-version-files.md) had pinned Java 21 only because the implementation plan named it | "Since Java 24, a virtual thread no longer pins its carrier inside `synchronized`, which JDBC drivers and pools use"; the tech stack serves HTTP on virtual threads. Java 25 is also supported longer. Both are LTS (ADR-038) | See ADR-038's *Revisit when* |

  The notes say JPA replaced jOOQ on "23 November". ADR-126 is dated 2026-11-23; the choice itself was on 22 November. ADR-038 is dated **13 November**, two days before the ARD's submission, so the ARD's Java 21 was already out of date when submitted. Say "the ARD table is a 12 to 15 November snapshot" if asked.

### The speaker notes, explained

- **"Done: the system design and its architecture, decided and written down in the repository: the requirements, the tech stack, the domain design, the architecture description and 162 decision records (ADRs), each with its context and the alternatives it rejected."** The four documents and the folder of ADRs exist at the paths in the table. The count is right: `docs/ADRs/` holds `ADR-001` to `ADR-162` with no gap, and every one has a "Context" and an "Alternatives considered" section. Two cautions. First, a context is not always a reason: ADR-085 says "No reason was given for preferring GovMap to Nominatim" ([slide 22](#slide-22--first-gui--fixing-a-doubtful-address)), so do not promise a reason in every one. Second, "the architecture description" is `architecture.md`, and it describes what is built today, not the design (see the contradictions below).
- **"The ADD, the course's design document, is due on 5 January and will set this design out (#124)."** True, and it is the honest limit of "done": the ADD is not written. #124 is open with its three sub-issues (#150, #164, #151) open; the ADD is assembled from the domain document, the tech stack, the ADRs and the roadmap, and lives outside the repository in the faculty's template, like the ARD (#124; `tech_stack.md` §19; [roadmap §1](../../roadmap.md#1-the-course-calendar)). The Gantt plans it for 23 to 29 December ([slide 27](#slide-27--gantt-to-the-semesters-end)). See [ARD, ADD and ADRs](#ard-add-and-adrs).
- **"Also done: one command, `just dev`, starts PostgreSQL, the core, the optimizer and the web app."** Verified: those four are services of `compose.dev.yaml`, beside `migrate` and `tiles`. Do not add "on any of our laptops", because that is not verified: TS §5 and NFR-208 say the commands work on Windows and macOS, and the by-hand check of `just dev` on a Mac is an unchecked box in #120, and #152 (`just data` on a Mac) is open. This guide did not re-run it from a clean clone.
- **"CI runs every part's tests on every pull request, the same checks `just check` runs locally."** Verified in `.github/workflows/ci.yml` and `justfile` (see the table).
- **"In progress: the domain layer, module by module with its rules; the database mapping and its migrations; and the optimizer core."** The three rows above.
- **"No planning feature runs end to end yet: that is the Alpha."** True: the OR-Tools adapter, OSRM, the import, the map and the screens are open issues (#134, #136, #168, #116, #174, #123).
- **"Two decisions changed what ARD Table 4.1 says: JPA replaced jOOQ (ADR-126, 23 November) and the core moved to Java 25 (ADR-038)."** See the table in *Why we chose this*.
- **"Also changed since the ARD: customers and orders by form, and GovMap's terms (R3, on the challenges slide)."** The first is the Alpha addition of [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver). The second is the finding of 27 November (#153), explained under [slide 26](#slide-26--challenges-and-how-we-meet-them). ADR-139 (geocoding into the Alpha) does not change the ARD: the ARD already committed geocoding; the ADR changes the tech stack's schedule.

### Contradictions to know before the exam

- **"Design and architecture: decided and documented" beside three cards "In progress".** Not a contradiction if you separate the two: the design is the decisions and their documents (done), the domain layer, database and optimizer core are the code written to that design (in progress). But a mentor can still press on three points. (1) The ADD, the document that sets the design out for the course, is not written. (2) `architecture.md` is not the design: it describes the system as built and says of the design, "The code does not follow this yet". The decided design is `tech_stack.md`, `domain_layer_design.md` and the ADRs, and `architecture.md` points to them. (3) "Decided" leaves open items: three in `tech_stack.md` §22 and several rows of `requirements.md`'s open questions. Say "the baseline is decided; we add an ADR whenever a decision changes or a new one is made".
- **"Dev stack: one command starts all of it."** True only after `infra/deploy/.env` exists and `just data` has run, and without OSRM and the fake GovMap.
- **"Dev stack" is Done here, yet slide 27 has a bar for #120, the dev environment, to 31 December.** #120 stays open for checks no one has ticked: a clean clone reaching a running stack on all four laptops, with `just seed` loading a day; the by-hand checks on a macOS laptop; and the web app requesting a solve for a seeded date (#184). Say: the stack runs; #120 is open for those checks.
- **"Automated tests in every part"** is true, but the end-to-end and load test folders are empty, and the mobile app is a skeleton with one test file (`src/frontend/mobile/src/App.test.tsx`).
- **"Optimizer core"** is the validator and objective, not a solver: no solve can run.

### Questions Avi may ask

**Q:** Where is the design document?
**A:** In the repository, in five places, and each has one job: what the system must do is `docs/requirements/requirements.md`; the tools and why each beat the others is `docs/architecture/tech_stack.md`; the domain model (contexts, aggregates, rules) is `docs/architecture/domain_layer/domain_layer_design.md`; what is built today is `docs/architecture/architecture.md`; and the reason for each decision is in `docs/ADRs/`, 162 records. The course's own design document, the ADD, is not written yet: it is due on 5 January and will be assembled from these (#124). So the design exists; the ADD is its course form.

**Q:** How can the design be "done" when the domain layer is still "in progress"?
**A:** They are two different things. The design says what the domain layer must be: the tech stack and the domain design are marked "Decided, 14 November 2026". The domain layer is the code written to that design, module by module, and it is not finished: the application bodies still say "To Be Implemented." (ADR-119). The roadmap plans exactly that order: the domain is built ahead of each milestone, and each milestone then fills its module. We do not claim the system is built; the card says "decided and documented".

**Q:** So is the design final? Will it change?
**A:** It is the decided baseline, not a frozen one. Three decisions are still open in `tech_stack.md` §22 (the SMS vendor, CI minutes, the team's chat service), and `requirements.md` has open questions, among them Q-01 (the delivery company) and Q-17 (whether our solver reaches enough iterations). Decisions also change by a new ADR: 9 of the 162 are superseded, and the jOOQ to JPA change of 22 and 23 November (ADR-126) came after the ARD. A decision that has changed is never rewritten; a new ADR supersedes it or amends it, and the old one keeps its place.

**Q:** Is `architecture.md` the architecture you plan to build?
**A:** No. It describes the system as it is today, and says so at the top; its last section, "Target design", sends the reader to the domain design, the tech stack and the ADRs for what we are heading for, and says the code does not follow it yet. We update it as each milestone lands.

**Q:** Your ADRs "reject alternatives". Show me one.
**A:** Every ADR has an "Alternatives considered" section. For example ADR-126 (JPA replaces jOOQ) rejects jOOQ, and JPA with a second set of entity classes and mappers, each with its reason, and ADR-085 lists Google, Mapbox and HERE as rejected for their storage and display terms (see the table above and [slide 22](#slide-22--first-gui--fixing-a-doubtful-address)). **No recorded reason** is the honest answer where an ADR itself says none was given, as ADR-085 does for preferring GovMap to Nominatim.

**Q:** When will the ADD be ready, and who writes it?
**A:** Due by the end of 5 January 2027 (roadmap; #124). Each teammate writes the part they build: Naim the core's foundation, planning and the solve queue; Bentzion fleet, customers, orders and import; Shai geocoding and the map; Moshe the optimizer, OSRM and the research harness; #164 edits the sections into one document (#124). The plan on the Gantt puts Naim's #124 bar at 23 to 29 December. Nothing of it is written yet, and we say so.

**Q:** Does any of this let a dispatcher plan a day?
**A:** No, and the notes say so: no planning feature runs end to end yet; that is the Alpha. What exists is the foundation: the decided design, the domain rules of the core's modules, their tables and migrations, the validator and objective in the optimizer, and the dev stack and tests around them. What is missing is the solver adapter, OSRM, the import, the map and the screens.

**Q:** Why are the domain layer, the database and the optimizer core "in progress", not done?
**A:** Because the application bodies that use them are still declared signatures that say "To Be Implemented." (ADR-119), and the solver does not exist. The roadmap builds the domain ahead of each milestone, and each milestone then fills its module's bodies and adapters. **No recorded reason** for where the team draws the line in each block: no document lists what counts as still open. The answer above comes from the repository.

**Q:** Why did you switch from jOOQ to JPA after submitting the ARD?
**A:** The team chose JPA on 22 November and recorded the 16 rules of its use on 23 November (ADR-126). The deciding force is that Hibernate writes the optimistic-lock check ADR-057 requires for every aggregate, and that JPA is the team's strongest stack. The cost is that the domain classes carry persistence annotations. The trigger to add jOOQ again is Semester B reads piling up as native SQL.

**Q:** Why Java 25 and not 21?
**A:** ADR-038 (13 November): since Java 24 a virtual thread no longer pins its carrier inside `synchronized`, which JDBC drivers and pools use, and the core serves HTTP on virtual threads. Java 25 is also supported longer; both are LTS. The build moved on 22 November.

**Q:** How do you keep the modules apart?
**A:** Today by ArchUnit rules in CI (the domain imports no framework except the persistence annotations; adapters stay in their module) and by review. ADR-040 decides on Spring Modulith's `verify()` too, and it is not yet a dependency.

**Q:** Are you testing the right things? Coverage is not a goal.
**A:** The slide shows no numbers for that reason. What matters is that the tests are behavioural and run on every pull request: the persistence tests damage a stored value with SQL and load it again against a real PostgreSQL in a container (ADR-127), and the validator has a catalogue of crafted violations and the Solomon acceptance tests.

**Q:** What is not done that could threaten the Alpha?
**A:** The solver adapter (#134, #166), the OSRM travel times (#136, #178, #168), the import (#116), the planning screen (#123) and the map (#174). These are the bars to watch on the Gantt ([slide 27](#slide-27--gantt-to-the-semesters-end)).

**Q:** Does `just dev` really work from a clean clone?
**A:** Yes, with two one-time steps first: fill `infra/deploy/.env` from its example, and run `just data` to fetch the tiles. It needs Docker. (This guide did not re-run it from a clean clone.)

---

## Slide 20 — First GUI · the planning workspace

**Presenter:** Naim · **Part:** 2

### What is on the slide

A large screenshot of a **design mockup** on the left, with a dark badge "DESIGN MOCKUP · ALPHA" at its bottom-right corner. On the right, five numbered callouts in a column. Each is a red-outlined circle with a number, a bold title, a grey line and, for some, an FR. The same red circles are drawn on the mockup where each element is. Below the image, in italics: "Design mockup, not yet the running system". The red circles are the deck's only colour for callouts; they carry the number, so nothing depends on colour alone.

What the mockup shows (an English-language drawing of the dispatcher's screen):

- **Header:** the DispatchFlow logo and tabs Plan (selected), Orders, Customers, Fleet, Reports; a date picker "Tue 29 Dec 2026"; an EN | עב language toggle; the user "Meirav Dror, Dispatcher" (an invented name).
- **Left panel:** "Plan · Tue 29 Dec" with a green "Ready" badge and "Solved with OR-Tools in 41 s (limit 45 s)"; a green validator box "Validator: every rule kept, time windows · capacity · shifts · depots"; six tiles: Orders 60, Planned 59, Dropped 1, Vehicles 5, Distance 199 km, Driving 10 h 08; five route cards V1 to V5 with a driver's name, the stops, kilometres and a load bar (for example "V1 · Eli Ben-David, 12 stops, 49.3 km, 268 / 400 kg"); and a pink "Dropped orders" box with "BS-1047 Ha-Atzmaut 46, Be'er Sheva. Capacity: 450 kg; the largest vehicle holds 400 kg".
- **Centre:** tabs Map (selected), Timeline, Table; "Selected: V3 · Omer Haddad"; buttons "Solve again" and "Publish plan"; a map of a street grid with five coloured routes from the depot "Emek Sara", V3 highlighted in purple with numbered stops; and below it a stop table (columns #, Arrival, Order, Customer, Address, Window, Kg, Load after).

The numbers are consistent with each other: 12 + 12 + 11 + 12 + 12 = 59 planned stops, 59 + 1 dropped = 60 orders, and the five routes sum to 198.9 km (shown as 199 km). The same values appear in the Reports mockup (slide 25).

### Word by word

| Callout | Where on the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Validator verdict, "on every plan" | The green box at the top of the left panel | The [feasibility validator](#the-feasibility-validator) accepted the plan: every rule kept | FR-17 (the solve honours every rule), BR-15 (only validator-accepted solutions are shown as feasible), BR-42 | The validator is "the single judge of every solution" (ARD §5.2; BR-42). Showing the verdict on every plan lets the dispatcher trust it, and it is success criterion 2 of ARD §5.2 made visible |
| 2 Routes on the map, "along the roads" | The map, with the five colour-coded routes | Each route is drawn along the road network, not as straight lines | FR-24 (also FR-148: one colour and one label per route on the map, timeline and lists; FR-240: never colour alone) | "Drawn along the road network" is FR-24's wording. Route shapes come from OSRM's route service (#221, open) |
| 3 Stops with arrivals, "for the selected route" | The table below the map | For the selected route, each stop with its planned arrival, order, customer, address, window, kilograms and the load after the stop | None printed on the slide. ARD Table 5.2 ties "each route's stop list with planned arrival times" to FR-24. The ETA itself is FR-17; the sortable table is FR-151 (Should) | Inferred: the table is the accessible alternative to the map (tech stack §10: "the table is the accessible path (FR-25, FR-151)") |
| 4 Dropped order, "the fact behind it" | The pink box at the bottom of the left panel | The one dropped order, with the reason and the fact: "Capacity: 450 kg; the largest vehicle holds 400 kg" | FR-18 (dropped orders with reasons), FR-144 (the fact in plain language; its example is this one) | The dispatcher must know what to do about it: a drop with no reason is a dead end. The reason comes from the optimizer's drop reasons (`drops.py`) |
| 5 Solve in the background, "45 s limit" | The "Solve again" button and the "Solved ... in 41 s (limit 45 s)" line | A solve runs in the background; the dispatcher sees that the plan is solving; the limit is 45 s | FR-16 (background solve), FR-19 (time limit, default 45 s); BR-60 (a ready plan may be solved again) | A solve takes up to 45 s, so it must not block the browser: it is a queued job (`requestSolve` returns 202, ADR-051 one worker per lane) |

### Why we chose this

1. **One shared selection across map, timeline and table.** The notes: "Map, timeline and table share one selection: pick a route or a stop in one and it is selected in all three." Requirement FR-150 (Should): "Selecting a stop on the map, the timeline or a list selects it in the others." The tech stack decides *Zustand* for it: "one selection shared by map, timeline and table (FR-150)", chosen as "a small store with no boilerplate" over Redux Toolkit ("boilerplate for a few fields") and React context ("re-renders the whole workspace on every selection") (TS §10). The reason for the feature: the three views are the same plan seen three ways, and a dispatcher who finds a late stop in the table needs to see it on the map. The roadmap's M4 includes it. *Revisit when:* the tech stack's own rows (no trigger recorded for this one).
2. **The timeline is a Should, the map and table are in the Alpha's tabs.** FR-25 (timeline) is a Should and FR-24 (map) a Must. The mockup draws all three tabs because M4 builds "map, timeline and table with one shared selection" ([roadmap §2.2](../../roadmap.md#22-alpha-track)). Alternative libraries for the timeline (vis-timeline, Gantt libraries) were rejected: no right-to-left, weak accessibility (TS §10).
3. **Hebrew, right to left, with English** ([Hebrew, right to left](#hebrew-right-to-left)). Both apps must be available in both languages (NFR-27, ADR-089), because DispatchFlow works in Israel with Hebrew addresses. The mockup is in English so the slide can be read by the examiner.
4. **Mantine and MapLibre.** [Mantine](#react-typescript-and-mantine) (version 9) is the web app's UI kit because it gives right to left through one `DirectionProvider` and has dates, notifications and charts in one kit; rejected: MUI (right to left needs an Emotion plugin set up by hand, and its date pickers are a separate product), shadcn/ui (more assembly), Ant Design (heavy, "enterprise look") (TS §10). [MapLibre](#protomaps-and-maplibre) with self-hosted Protomaps tiles because map data must stay in Israel (NFR-209) and Google's and Mapbox's terms tie their results to their own maps; rejected: Leaflet (DOM markers struggle at 200 stops and 15 routes), OpenLayers (no React Native counterpart), Mapbox GL JS (proprietary licence, tokens), Google Maps, hosted tiles (ADR-084). The performance target is 30 frames a second at 200 stops and 15 routes (NFR-109). *Revisit when* (ADR-084): NFR-109 is missed on the mid-range laptop, Hebrew labels render wrongly on phones, or the Expo SDK cannot follow the native MapLibre package.
5. **A rich mockup but a small Alpha.** The mockup's "Publish plan" button is there because the dispatcher's day ends with it, but publishing is an "if time allows" item. The notes say so.

### The speaker notes, explained

- **"The screen the dispatcher spends the morning in."** The ARD's morning planning scenario: at 07:00 the dispatcher imports the day's orders and solves; the mockup's routes start at 07:30.
- **"Hebrew is the default language, right to left; the mockup is in English for the slides."** See the contradiction below.
- **"Stack: React, Mantine, MapLibre with self-hosted map tiles."** The tiles can be built and served (PR #309, ADR-158), but no map component exists yet (#174).
- **"Publish is an 'if time allows' item in the Alpha."** [Slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver): item 2.

### Be clear: this is a mockup

The slide caption says "Design mockup, not yet the running system", and the image carries the badge "DESIGN MOCKUP · ALPHA". The drawn map is a stylised street grid, not an OSRM route or a Protomaps tile. The names (Meirav Dror, Eli Ben-David, Omer Haddad, Rina Shapiro), the stops and the numbers are invented. Nothing on this screen runs: the map component, the solve button, the workspace (#225, #234) are open issues, and the planning API has only the two write operations, `openPlan` and `requestSolve` (#312).

### Contradictions to know before the exam

- **"Hebrew is the default language."** The built app opens in English (ADR-143). Say: "The product is Hebrew, right to left, and English. The Alpha shell opens in English until the company's default-language setting exists, then Hebrew; a user switches in Settings."
- **The mockup's header shows an "EN | עב" toggle.** ADR-143 rejected "a language switch in the header": the language is a setting at `/settings`.
- **"Van" and "pin" words.** The mockup (and the notes) use words the domain document does not: slide 23's mockup says "Van 1" (§17: "Vehicle. Not 'van'") and slide 22's says "Drag the pin" (§17: "Location. Not 'pin'"). Use *vehicle* and *location* aloud.

### Questions Avi may ask

**Q:** Is this the real screen?
**A:** No. It is a design mockup; the badge and the caption say so. The foundations it needs (the web shell, shared form parts, tiles) exist; the workspace itself is milestone M4 (30 November to 13 December).

**Q:** Why do the map, timeline and table share a selection?
**A:** They show one plan three ways. FR-150 requires that selecting a stop in one selects it in the others, and the tech stack holds it in one small store (Zustand) so that the workspace does not re-render on each selection.

**Q:** What happens if the dropped order can never be served?
**A:** The solve still returns a plan (FR-18). The dropped order is listed with the fact that caused it: "Capacity: 450 kg; the largest vehicle holds 400 kg", so the dispatcher can split or reassign it. A dropped order is never silently lost, and the drop penalty is scaled by priority (BR-54, BR-126).

**Q:** Why does the screen say "Solved ... in 41 s (limit 45 s)"?
**A:** 45 s is the limit (FR-19); the solver returns the best solution found within it. The 41 s is illustrative. The real measurement is criterion 3 of ARD §5.2 (200 stops and 15 vehicles in 45 s, #190), still open.

**Q:** Why Mantine and MapLibre and not MUI and Google Maps?
**A:** Right to left through one provider and one kit for dates and notifications (TS §10); self-hosted tiles keep map requests inside Israel and avoid vendor terms and limits (ADR-084, NFR-209). Their costs: Mantine's inline style elements are switched off under the content-security policy (ADR-143), and the phone app needs development builds for MapLibre (ADR-084).

**Q:** Is a map with 200 stops fast enough?
**A:** The target is 30 frames a second at 200 stops and 15 routes (NFR-109), measured on a mid-range laptop at the 95th percentile (NFR-181). It is not measured yet; ADR-084 names the trigger to revisit.

---

## Slide 21 — First GUI · loading the day's orders

**Presenter:** Bentzion · **Part:** 2

### What is on the slide

The same layout: a mockup on the left (badge "DESIGN MOCKUP · ALPHA"), four numbered red callouts on the right, and the caption "Design mockup, not yet the running system".

What the mockup shows: the Orders tab, page "Import the day's orders", with a three-step progress bar: 1 Upload file (done, green check), 2 Check every row (current, orange), 3 Confirm (grey). A pink banner: "1 row has an error. Nothing was imported. Row 17: window_end 09:00 is before window_start 10:00. Fix the row and upload the file again." A table of rows 14 to 21 of 60 (columns Row, Ref, Name, Address, Date, From, To, Kg, Litres, Min, Pri, Door), with row 17 (BS-1016, Liat Levi) highlighted pink and its "To" cell "09:00" in red. A right panel: the file `orders_29-12.csv`, "UTF-8 · 60 rows · 12 columns · 14 KB"; counts Rows 60, Valid 59, With errors 1, New customers 3; a disabled grey "Confirm import" button with "Enabled when every row is valid"; "Upload a corrected file"; "Download the template"; the word "or"; and "+ Add an order by form".

### Word by word

| Callout | On the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Every row checked, "all errors at once" | The pink banner and the right panel's counts | The upload is validated row by row, and the preview lists every error together, not one at a time | FR-10 (CSV import), FR-203 (every row validated, every rejected row reported with its reason) | A dispatcher with 60 rows should fix the file once, not upload it ten times. The domain's factories "collect every broken rule instead of stopping at the first" (ADR-086) |
| 2 The bad row, "named, with its reason" | Row 17, highlighted | The row number and the rule it broke, in the banner and on the row | FR-203 (and BR-53, the priority scale, as a possible cause) | The error must be actionable: "Row 17: window_end 09:00 is before window_start 10:00" says what to change. Error text exists in Hebrew and English (NFR-144) |
| 3 All or nothing, "confirm when all valid" | The disabled "Confirm import" button | A file with any rejected row imports nothing; Confirm is enabled only when every row is valid | FR-204 (an order file with any rejected row imports nothing), ADR-086 | A half-imported day is worse than none: the dispatcher would not know which orders are in. Resolved on 2026-10-10 (Q-10). `Alternative:` import the valid rows and report the rest. Rejected (ADR-086, Q-10) |
| 4 Or by form, "one order at a time" | The "+ Add an order by form" button | An order can also be entered one at a time through a form | FR-09 (an order through a form) | The Alpha addition of 23 November; the demo needs the typed customer ([slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver)) |

### Why we chose this

1. **Upload, then confirm.** An import is two calls: *upload* makes a previewed batch holding every parsed row and error; *confirm* writes everything or nothing, within one hour or the preview expires and its rows are deleted ([ADR-086](../../ADRs/ADR-086-csv-imports-upload-then-confirm-within-an-hour.md)). Why: the dispatcher sees the result before anything is written, and the preview holds personal data (names, phones, entrance codes) so it must not live forever. Alternative: one call that uploads and writes; rejected because it cannot show a decoded file for confirmation. Revisit: "Two imports in a row during the pilot are rejected for ambiguous or duplicate customers" (ADR-086's trigger, partly quoted).
2. **A row names its customer by address; no match creates a customer** (FR-205, FR-311, FR-310). The notes: "A row that matches no customer creates one from its name and phone." A new customer is flagged for a location check (FR-311) and geocoded after the commit (ADR-085, ADR-139). Hence "New customers 3" in the mockup.
3. **UTF-8 CSV only in the Alpha.** The demo file is ours; Excel and Windows-1255 wait for M7 "the encoding rules matter with real company files" ([roadmap §4.1](../../roadmap.md#41-whats-in-what-waits)).
4. **Columns are a downloadable template** (FR-309, FR-84): the mockup's "Download the template". The headers of the mockup (From, To, Kg, ...) are ARD Table A.1's short names; ADR-086 fixes `window_start`, `window_end`, `weight_kg`, ..., `leave_at_door` and accepts aliases in Hebrew or English. So the error text and the column headers use different names for the same columns: a cosmetic point in the mockup.

### The speaker notes, explained

- **"UC-05."** The use case "Load the day's orders": "Import a CSV or enter orders by form, or copy a previous day" (`requirements.md`, UC-05). Copying a previous day is FR-62 (Should), not in the Alpha.
- **"Orders come in by form, one at a time, or from a file. The file is uploaded, every row is checked, and the preview lists every error at once; nothing is imported while any row is invalid. Confirm is enabled only when every row is valid."** As above.
- **"The fleet screen (drivers, vehicles and shifts for a date) is plain forms and is not shown."** It is shown on slide 23, so the notes are stale: the deck now has a fleet slide.
- **The mockup's "Door" column** (yes/no) is the leave-at-door mark (FR-364). The importer stores it in the Alpha but the solve treats every window as hard (#179); leave-at-door behaviour is Version 1.0 (ADR-032).

### Be clear: this is a mockup

The numbers (60 rows, 59 valid, 3 new customers, 14 KB) are illustrative. The order import (#116, #141, #183, #213) and the forms (#115, #212) are open. The core's import domain exists (the `ImportBatch` aggregate, migration V7).

### Questions Avi may ask

**Q:** Why reject the whole file for one bad row? A real dispatcher wants the 59 good orders in.
**A:** Decided on 10 October (Q-10) and written in FR-204 and ADR-086: a partly imported day is worse, because the dispatcher would have to work out which orders are missing. The mockup shows every error at once, so one fix and one re-upload suffice. Revisit when imports in the pilot are rejected so often that it hurts (ADR-086's triggers).

**Q:** What if two customers share an address?
**A:** One match uses the customer; several reject the row and name them (FR-312). No match creates one from the row's name and phone (FR-311), and flags it for a location check.

**Q:** What about Excel, which companies actually use?
**A:** FR-138 (Excel) is a Must in Semester B (M7), with Windows-1255 and a confirmed preview. The Alpha reads UTF-8 CSV because the demo file is ours.

**Q:** How long can a preview wait?
**A:** One hour; then it expires and its rows are deleted (ADR-086), because it holds personal data.

**Q:** Why is the form in the Alpha when the ARD said CSV?
**A:** Decided on 23 November: the demo shows a new customer and an order entered by hand, and the doubtful address belongs to that customer (#115, #222). It is the one addition to Table 5.2 ([slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver), slide 29).

**Q:** How fast is an import?
**A:** NFR-60 (Could): 200 rows validated and reported in 10 seconds, not counting geocoding. Not measured yet.

---

## Slide 22 — First GUI · fixing a doubtful address

**Presenter:** Shai · **Part:** 2

### What is on the slide

A mockup on the left, three numbered callouts on the right, the caption and badge as before.

What the mockup shows: the Customers tab. Left panel "Addresses to check: 2 of 60 flagged before the solve. A flag never blocks the solve." Two cards, each with an amber "Check" label: **BS-1052, Ha-Shalom 18, Be'er Sheva, "More than 300 m from the nearest road"** (selected, amber border) and **BS-1009, Kakal 7, "Partial match: street found, number not found"**. A box "Fix BS-1052: Drag the pin to the delivery entrance, then save. A location set by hand is kept over later look-ups." with buttons "Save location" and "Cancel". The map is a street grid with building footprints. A faded marker labelled "Geocoder's guess · 340 m from a road" and a solid marker that has been dragged from it with a dashed arrow, labelled "BS-1052 · Ha-Shalom 18, Moved 140 m, onto Ha-Shalom"; other small circles are other customers' locations.

### Word by word

| Callout | On the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Flagged first, "never blocks the solve" | The first card in "Addresses to check" | Before a solve the system lists every address with a missing, partial or ambiguous match, outside the service area, or whose location is more than 300 m from the nearest road | FR-63; FR-216 (an address flag does not stop the solve) | A flag is a warning, not a gate: the dispatcher decides. The 300 m is "a starting value" that the 100-address test tunes (FR-63, ADR-085, decided 14 November) |
| 2 Drag the location, "to the entrance" | The dragged marker with the dashed arrow | The dispatcher fixes a bad match by dragging the customer's location on the map | FR-14 (drag), FR-218 (place by hand when the geocoder is unreachable or finds nothing) | The geocoder places the point on the street or the wrong building; only a person knows the delivery entrance. The *road* in the Alpha is the Be'er Sheva clip |
| 3 Kept, "hand-set location wins" | Near "Save location" | The saved location is used for all the customer's future orders and overrides any later geocoding result | BR-13 (corrected locations win), FR-215 (a corrected location is saved for that customer) | Without it every re-geocode (for example after a retry or a cache refresh) would undo the dispatcher's work |

### Why we chose this

1. **A flag never blocks the solve** (FR-216, Must; ADR-085). A dispatcher at 07:00 needs a plan even if three addresses are doubtful. The consequences are in the rules: an order with no location is dropped with the reason *missing location* (BR-14; the slide's notes: "an order with no location is dropped with that reason"), and an order outside the service area drops as *unreachable location* unless its location was set by hand (FR-320, ADR-139 decision 6).
   - *Alternative:* block the solve until every flag is cleared. Not recorded as an ADR alternative; it is what FR-216 forbids. `Open question — was a blocking flag considered, and why rejected?`
2. **A hand-set location wins** (BR-13): ADR-085: "A location placed by hand wins over any lookup (BR-13, FR-215)". The rule lives in the domain (`Customer.placeLocation`).
3. **Geocoding with GovMap, Nominatim as the fallback behind one port** ([GovMap](#govmap), [Nominatim](#nominatim); [ADR-085](../../ADRs/ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md)). ADR-085 records "No reason was given for preferring GovMap to Nominatim". The recorded considerations: Google, Mapbox and HERE restrict how long results may be kept or require their own map; GovMap holds the data in Israel (NFR-209). Rejected: Google, Mapbox, HERE (terms), self-hosted Nominatim as the first choice (about 2 GB of the VM; it is the fallback). *Revisit when* (ADR-139): GovMap's terms forbid storing or showing the results; the accuracy test finds GovMap missing addresses Nominatim would place; or the mentor removes geocoding from the Alpha. **Status:** on 27 November the terms check (#153) found exactly that: storing and showing need MAPI's written approval, and the documented API is browser-only. The team asked GovMap on 27 November (slide 26). Nominatim found 81% of 992 cleaned addresses in a test but placed some in the wrong city (slide 26 notes).
4. **A non-drag alternative is required.** NFR-46 (WCAG 2.2 AA) and TS §10: "dnd-kit, with a non-drag alternative for every drag ... tap-to-place for hand-placed locations (FR-14, FR-22, NFR-46)". Issue #227 builds "tap to place a location, the non-drag way". The mockup shows only the drag.
5. **Why the mockup shows two flagged addresses while the demo flags one.** The ARD: "One address is flagged as doubtful". #222 plans exactly one flag in the list as it opens, on the customer typed into the form. Two cards illustrate two different reasons (a snap distance over 300 m; a partial match). Say so if asked.

### The speaker notes, explained

- **"UC-04."** "Keep customers current: create or import customers; check geocoded pins; fix a bad pin by dragging it" (`requirements.md`).
- **"A flag never blocks the solve, but an order with no location is dropped with that reason."** FR-216, BR-14.
- **"Geocoding is in the committed Alpha in the ARD; the geocoding test on at least 100 real Be'er Sheva addresses decides how good a match must be."** ARD Table 5.2, criterion 4 and ADR-085: the results "set what FR-63 counts as a partial or ambiguous answer" and tune the 300 m. The ADR-139 amendment brought the tech stack's Semester B plan into line with the ARD.

### Be clear: this is a mockup

The mockup's map is a stylised grid. The GovMap adapter (#165), geocoding of new customers (#208), placing a location by hand (#209), the drag screen (#131, #220) and the tap-to-place alternative (#227) are all open. Only the `Geocoder` port and the domain (`Customer`, `AddressFlag`, `MatchQuality`) exist. The mockup words "pin" and "Check" follow FR-14's wording; the domain document §17 prefers *location*.

### Questions Avi may ask

**Q:** Why not block the solve when an address is doubtful?
**A:** FR-216: a flag never stops the solve. The dispatcher must be able to plan the day on time, and the flag says what to look at. The order is planned at its best known location, or dropped with an explicit reason if it has none (BR-14) or is outside the service area (FR-320).

**Q:** Why does a hand-set location beat a later geocode?
**A:** BR-13 and FR-215: a person who dragged the location to the entrance knows more than any lookup. If a retry or a refresh could overwrite it, the dispatcher's fix would silently vanish.

**Q:** GovMap's terms forbid storing and showing its results. How can you promise geocoding in the Alpha?
**A:** We read the terms on 27 November and asked GovMap. ADR-085 already says that if the terms forbid it, self-hosted Nominatim replaces GovMap behind the same port, and ADR-139 says the demo then runs on that or on the fake. We have measured Nominatim: 81% found on 992 cleaned addresses, with some in the wrong city, so the adapter must check the city and flag street-level matches (slide 26 notes). Slide 29 asks whether to keep geocoding in the Alpha.

**Q:** Where does 300 m come from?
**A:** A starting value decided on 14 November (ADR-085, FR-63), to be tuned by the 100-address test. **No further reason is recorded.**

**Q:** Is dragging accessible?
**A:** Not by itself. NFR-46 requires a non-drag alternative, so we add tap-to-place (#227; TS §10).

**Q:** What if the geocoder is down?
**A:** The customer is saved without coordinates, the lookup is retried every 15 minutes for 24 hours (FR-64), and the dispatcher can place the location by hand (FR-218, Must).

---

## Slide 23 — First GUI · the fleet for a date

**Presenter:** Shai · **Part:** 2

### What is on the slide

A mockup on the left (badge "DESIGN MOCKUP · ALPHA", a slightly smaller image than the other slides), four numbered callouts on the right, the caption.

What the mockup shows: the Fleet tab, page "Drivers and vehicles for a date", title "Tue 29 Dec 2026" with a green chip "5 drivers on shift · 5 vehicles". Buttons "Copy from Mon 28 Dec" and "+ Add driver to date". A table with columns Driver, Vehicle, Max kg, Max litres, Start and end depot, Shift, Status. Rows: Eli Ben-David, "Van 1 · 12-345-67", 400 kg, 2,400 litres, Emek Sara, 07:00–15:00, "On shift"; Rina Shapiro (Van 2, 400 / 2,400, 07:00–15:00); Omer Haddad (Van 3, 350 / 2,000, 07:00–14:00); Tal Gabay (Van 4, 400 / 2,400, 07:30–15:30); Sivan Katz (Van 5, 300 / 1,800, 07:00–13:00), each "On shift", with the driver's route colour as a dot; and a sixth row, Avi Gabso, no vehicle, "Day off" (greyed). Three summary tiles: "Depot: Emek Sara · 06:30–17:00", "Fleet capacity 1,850 kg" (400 + 400 + 350 + 400 + 300), "Earliest shift start 07:00".

### Word by word

| Callout | On the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Who drives today, "drivers on shift" | The Driver column and the status chips | For one delivery date, which drivers work | FR-54 (which drivers work, their shift hours and which vehicle each takes) | The solve must plan with who is actually working: "The solve uses exactly this roster" (notes). A driver on a day off has no route |
| 2 Vehicle capacity, "kg and litres" | The Max kg and Max litres columns | Each vehicle's weight and volume capacity | FR-05 (weight and volume capacity, start and end depot); BR-50 (kilograms and litres, positive values); ADR-061 | Capacity is the rule that creates drops (slide 20's 450 kg order). Two dimensions, because both weight and volume can bind |
| 3 Shifts, "start and end" | The Shift column | Each driver's shift start and end | FR-06 (a driver's shift), FR-190 (a shift ends after it starts and lies on its date); BR-06 (a route leaves no earlier than the shift start and returns no later than its end) | A route must fit the shift: the validator checks it (`BR_06` in `rules.py`) |
| 4 By form, "or copied from yesterday" | The "Copy from Mon 28 Dec" and "+ Add driver to date" buttons | The roster is set through forms, or filled from the previous day | FR-54, FR-189 (the values registered per driver are the default for a date), FR-79 (a weekly template, Should) | See the contradiction below |

### Why we chose this

1. **The roster is per date.** FR-54: "A dispatcher can set, for a given date, which drivers work, their shift hours and which vehicle each takes." Drivers fall sick, vehicles break, shifts differ by weekday, so the day's fleet is a fact of that date, not a standing list. The notes: "each date gets its own roster". The domain has it as the `DayRoster` aggregate (ADR-126) with the `Fleet register` of depots and vehicles beside it.
2. **Defaults make daily entry short.** FR-06 and FR-189: the values registered for a driver (usual shift, vehicle) are the default for a date. ADR-103 adds a weekly template (FR-79) and a "roster fill" that fills only the values nobody set, skips a driver whose default cannot be used and reports why. This is how the repo meets the aim the notes give: "saves the dispatcher the morning's typing".
3. **Forms, not CSV, for the fleet.** Table 5.2 says "entered through forms" (see [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver)). **No recorded reason.**

### The speaker notes, explained

- **"Depots, vehicles and drivers are entered through forms (FR-04 to FR-06), and each date gets its own roster: which drivers work, in which vehicle, and their shift (FR-54)."** As above.
- **"Copying yesterday's roster saves the dispatcher the morning's typing. The solve uses exactly this roster."** See the contradiction.
- The mockup's depot "Emek Sara" and its hours 06:30–17:00 correspond to depot opening hours (FR-129, a Should; routes leave no earlier than it opens and return no later than it closes, BR-46).

### Contradictions to know before the exam

- **"Copy from Mon 28 Dec" / "or copied from yesterday" has no requirement and is not built that way.** No FR row, ADR or issue records a "copy yesterday's roster" action. FR-62 copies a previous date's **orders**, not a roster. What is planned is `FillDayRoster` (declared, not built yet; #226 is open): it "fills a date's roster from each driver's defaults and weekly shifts, setting only the values nobody set (FR-54, FR-79, FR-189, ADR-103)", and issue #226 says "One button fills the date from each driver's defaults (FR-189)". So callout 4 and the notes describe a feature the repo does not plan. `Open question — should the slide say "or filled from each driver's defaults" (FR-189), or is a copy-from-yesterday action intended, and under which requirement?` Until answered, say "filled from the drivers' defaults, or set by hand".
- **"Van".** The mockup says "Van 1 · 12-345-67". The domain document §17 says "Vehicle. Not 'van'". FR-131 gives each vehicle a display name and a licence plate. Say *vehicle*.
- **The notes on slide 21 say the fleet screen "is not shown"**; it is shown here.

### Questions Avi may ask

**Q:** Why does the fleet belong to a date and not to the company once?
**A:** FR-54: who works, with which vehicle, changes every day. The registered values are the defaults (FR-189) and the roster is the day's fact, which the solve uses exactly. A day roster also records "day off" and an unavailable vehicle, which a standing list cannot.

**Q:** What if a driver's default vehicle is retired?
**A:** ADR-103: a roster fill skips the driver, fills the others and reports the reason for each skipped driver, so the dispatcher sets that one by hand.

**Q:** Is copy-from-yesterday a requirement?
**A:** Not as a row of its own. The planned behaviour fills a date from each driver's defaults (FR-189) and weekly shifts (FR-79). We will align the slide's wording. (See the open question above.)

**Q:** Where does the shift limit show up in a solve?
**A:** The validator rejects a route that starts before the driver's shift or returns after it (BR-06), and an order that cannot fit any shift is dropped with the reason *shift* (`drops.py`).

**Q:** Why kilograms and litres?
**A:** Weight and volume are both real limits (Q-11, BR-50, ADR-061): a vehicle full of mattresses fills its volume long before its weight. Both must be positive; a blank volume is refused.

---

## Slide 24 — First GUI · if time allows: the driver

**Presenter:** Bentzion · **Part:** 2

### What is on the slide

Two phone-shaped mockups drawn in a phone browser (the address bar shows `dispatchflow.local/driver` and `.../driver/stop/BS-1042`), with the badge "DESIGN MOCKUP · IF TIME ALLOWS" (not "ALPHA" as on the other slides). Three numbered callouts on the right. The caption: "Design mockup, not yet the running system · online only in the Alpha".

What the mockups show: **left phone**, "My route · Tue 29 Dec · V3, 11 stops · 37.4 km · 3 of 11 done". A highlighted card "Next stop · 4 of 11, Yehuda Halevi 42, Be'er Sheva · BS-1042, Nir Ohana, 35 kg, Window 08:00–10:00, planned 08:22" with three buttons: Arrived, Delivered (filled), Failed (red). Below it a list: Rothschild 58 (Delivered), Ahad Ha'am 86 (Delivered), Jabotinsky 89 (Delivered), then stops 4, 5, 6 with planned times 08:22, 08:33, 08:43 (these match the table in slide 20's mockup). **Right phone**, "Stop 4 · BS-1042, Proof of delivery": two tabs, "Photo" (selected) and "Signature"; a photo of a package at a door with the stamp "29/12/2026 09:42 · camera"; a "Retake" button and the line "From the live camera, never the gallery"; an optional note "Given to the neighbour on floor 2"; and a "Confirm delivered" button.

### Word by word

| Callout | On the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Own route only, "in a phone browser" | The left phone | A driver sees only their own published route (stops in order, planned arrivals, customer details, notes) in the browser of their phone | FR-27 (today's route); FR-26 (publish: each driver then sees their own route) | The server sends each account only what its role may read: "the Driver role gets its own published routes and nothing else" (ADR-035, NFR-85). The web app serves drivers "online only, on a desktop or in a phone's browser" (FR-326, NFR-15) |
| 2 Report each stop, "arrived, delivered, failed" | The three buttons | The driver marks a stop arrived, delivered or failed (failed needs a reason from a fixed list in the ARD) | FR-29 | These reports are the facts the dispatcher's live screen needs (UC-08). In the Alpha they are sent online, one at a time; offline queuing is Version 1.0 (ADR-087) |
| 3 Proof of delivery, "a signature in the Alpha" | The right phone | A delivered stop needs a proof: a signature (Alpha), or a photo (Version 1.0), with an optional note | FR-30 (a photo or a signature, with an optional note), FR-367 (the server refuses a driver's *delivered* without a proof; a dispatcher's recorded outcome needs none) | See below |

### Why we chose this

1. **Signature-only proof in the Alpha, photos later.** The roadmap's reason: "A driver's *delivered* needs a proof (FR-367), and a signature is the cheapest one that works with a mouse" ([roadmap §4.1](../../roadmap.md#41-whats-in-what-waits)). The ARD fixes "in the Alpha, a signature with an optional note", and lists photo proofs under Version 1.0. The Alpha's tech stack row names the pieces: `signature_pad` and ImageIO (TS §20). *Alternative:* photo in the Alpha. Not chosen: a photo means camera access in the page, framing rules, shrinking to about 5 MB (NFR-37) and storing files (ADR-027); this is the V1.0 scope. *Revisit when:* the mentor puts photo proofs in the Alpha.
2. **Live camera only, never the gallery** (the mockup's note "From the live camera, never the gallery"). NFR-222 (Must): "The web app takes proof photos from the live camera stream inside the page, never through a file picker." NFR-204: photos are taken inside the app, "which asks to frame the package and the door, not people; they never come from or reach the device's gallery". The reason, from ADR-035: "a file input lets the user pick any file. The server cannot tell where a photo came from." A live capture is the best evidence a photo is of this door now. Privacy: "not people". Hence also the stamp on the picture ("29/12/2026 09:42 · camera").
3. **Why a browser for the driver in the Alpha.** ADR-035: the ARD's own plan (§4.2.1) says the demo and the Alpha "need only the web app in a browser"; the phone app, location and notifications come after the Alpha. Rejected in ADR-035: "no driver screens in the web app" (the ARD's demo runs on the web app alone) and a desktop-only web app (the dispatcher's map would show no position, and a leave-at-door delivery needs a photo). The phone app (React Native and Expo) is Semester B (M10; [React Native and Expo](#react-native-and-expo)). *Revisit when* (ADR-035): under 10% of Admin and Dispatcher operations come from the phone app in a pilot month; a native capability a Must needs is missing from Expo SDK 58.
4. **Why it is "if time allows".** It is item 2 of the stretch column: publishing is not needed to prove the planning core, so it comes after the committed scope works.

### The speaker notes, explained

- **"The driver uses the web app in a phone's browser in the Alpha."** FR-326, NFR-15, ADR-035.
- **"Delivered needs proof: in the Alpha, a signature with an optional note (ARD 5.2)."** FR-367, FR-30.
- **"Photo proofs, from the live camera only, come with the phone app in Version 1.0; the mockup's photo tab shows that later step."** The mockup's selected tab is Photo, so the screen drawn is not the Alpha's. ADR-035 and NFR-222 say the **web** app also takes live-camera photos, so the photo's timing is the roadmap's (M10, with the phone app), not a limit of the browser. Say "photo proofs come in Version 1.0".
- **"The phone app, offline work and push come in Semester B."** M10 (phone app, push), M8 (idempotent reports; [Idempotency keys and offline reports](#idempotency-keys-and-offline-reports)). See [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver).

### Be clear: this is a mockup

The screens are drawn; none exists. The driver's reports (#117), publishing (#127) and sign-in (#126) are open stretch issues, and "Publish plan" is not built. The mockup shows three stops already delivered, which the demo script reproduces: "Mark three stops: delivered with a signature, delivered with a signature, failed with a reason" ([roadmap §4.3](../../roadmap.md#43-demo-script) step 7). The mockup's right phone shows a photo, so it shows Version 1.0, as the badge ("IF TIME ALLOWS") and the notes warn.

### Questions Avi may ask

**Q:** Why can a driver in the browser not use the gallery? It would be easier.
**A:** The server cannot tell where a gallery file came from, so a photo from a gallery proves nothing about this door today (ADR-035). NFR-222 makes live-camera capture a Must; the app also asks to frame the package and the door, not people (NFR-204).

**Q:** Is a signature a valid proof?
**A:** FR-30 allows a photo or a signature, with an optional note. A signature works with a mouse or a finger and needs no camera, which is why it is the Alpha's proof (roadmap §4.1). A leave-at-door delivery has nobody to sign, so it needs a photo (FR-368), which is why leave-at-door waits for Version 1.0.

**Q:** What if the driver has no connection?
**A:** In the Alpha the driver is online only (FR-326). In Version 1.0 the phone app queues reports with an idempotency key so a repeat takes effect once (FR-70, ADR-087).

**Q:** Why can a driver see only their own route?
**A:** Least privilege: the server filters the event stream and the data by role (ADR-035, NFR-85, BR-02). Inferred, not recorded: this may be why sign-in is the first stretch item, since without identities there is no "own".

**Q:** Why is the driver in the Alpha at all?
**A:** It is not in the committed scope. If time allows, it closes the loop of the demo: the dispatcher publishes, a driver reports, the dispatcher's screen changes without a reload (roadmap §4.3 steps 6 to 8).

**Q:** The mockup shows a photo screen. Which is in the Alpha?
**A:** The signature. The photo tab shows a Version 1.0 step; the badge on the mockup says "if time allows" and the caption says "online only in the Alpha".

---

## Slide 25 — First GUI · if time allows: reports

**Presenter:** Moshe · **Part:** 2

### What is on the slide

A mockup on the left, three numbered callouts on the right, the caption "Design mockup; the values are illustrative, not measured", and the badge on the image "DESIGN MOCKUP · ILLUSTRATIVE VALUES" (a different wording from the others).

What the mockup shows: the Reports tab, "Daily summary", title "Tue 29 Dec 2026 · against the nearest-neighbour baseline". Four tiles: **Distance 199 km (−13%), Baseline 229 km**; **Driver-hours 15 h 58 (−10%), Baseline 17 h 40**; **On time (planned) 100% (+8 pts), Baseline 92%**; **Dropped 1 (−2), Baseline 3**. Below, a card "Distance per route" with a paired bar for each of V1 to V5: a coloured bar for the DispatchFlow plan and a thinner grey bar for the baseline, with the values at the right ("49.3 / 55.2 km", "37.4 / 44.1 km", "37.4 / 40.8 km", "40.8 / 47.3 km", "34.0 / 41.1 km"). An "Export" button at the top right.

The figures are internally consistent (199 vs 229 km is −13%; 15:58 vs 17:40 is −10%; the five routes sum to 198.9 km), but they are made up: the notes say so.

### Word by word

| Callout | On the mockup | What it means | FR | Design reason |
|---|---|---|---|---|
| 1 Plan vs baseline, "km, driver-hours, on time" | The four tiles | The plan is compared with a nearest-neighbour baseline on the same orders and fleet, in kilometres, driver-hours and planned on-time percentage | FR-38 (daily summary), FR-39 (the baseline comparison) | The summary is "the line the room remembers" ([roadmap §4.3](../../roadmap.md#43-demo-script)); the baseline gives the numbers a reference |
| 2 Per route, "side by side" | The "Distance per route" bars | Each route's distance next to the baseline's | FR-38 ("per route and in total") | A total can hide a bad route; side by side shows where the gain is |
| 3 Export, "to a spreadsheet" | The Export button | The summary is exported to a spreadsheet | **No FR row found for this export.** `Open question — which requirement covers exporting the daily summary to a spreadsheet?` | — |

### Why we chose this

1. **A nearest-neighbour baseline.** [The nearest-neighbour baseline](#the-nearest-neighbour-baseline) is a naive plan: from the depot, always go to the nearest unserved stop. It must obey the business rules (windows, capacity, shifts), drop what does not fit and pass the validator (FR-342; Q-50 resolved 2026-11-04: "it obeys the business rules and is a sanity check"). Why: with no company yet (R1) there are no real manual routes to compare with (FR-40, a Should, needs the company's historical routes), so a simple, reproducible, well-understood reference stands in. The proof of value stays NFR-32: at least 10% below the company's own routes on at least 10 comparable pilot days. **No ADR records the choice of nearest neighbour over Clarke-Wright savings or another baseline.** `Open question — why nearest neighbour as the baseline and not savings?` (Clarke-Wright savings is the first stage of our own solver, FR-42, so it would not be an independent reference. This is **Inferred**.)
2. **The values are not measured.** The notes: "The numbers on this mockup are made up: we measure them on the demo day's data before the hackathon, and only then quote them." The roadmap says the same ([§4.3](../../roadmap.md#43-demo-script): "so measure it on the demo day's data before the hackathon, and keep that day's seed fixed"). Do not quote −13% as a result: it is an illustration; a measured result would come from #138 and the demo day (#179).
3. **Why "if time allows".** It is item 3 of the stretch column: it needs a solved plan and the nearest-neighbour solver, which sits in the optimizer's `nearest_neighbour` adapter, still empty (M1). The core's `Baseline` aggregate exists (ADR-126; DL).
4. **On time is the *planned* on-time rate**, because nothing is driven in the Alpha: "Orders a plan serves inside their windows, over every order of the day; a dropped order counts as not on time" (DL §17, FR-266). That is why the baseline's lower figure (92%) can include drops.

### The speaker notes, explained

- **"The Reports tab. Every plan is compared with a nearest-neighbour baseline on the same orders and fleet."** FR-39, FR-342.
- **"we measure them on the demo day's data before the hackathon, and only then quote them."** The hackathon is 29 December ([roadmap §1](../../roadmap.md#1-the-course-calendar)); the demo-day data is #179 and #222's tuned day.

### Be clear: this is a mockup with invented values

Nothing on this slide is a result. The reports (#138), the baseline adapter and the demo-day measurement have not been done. The mockup's "driver-hours 15 h 58" is route duration summed over five routes; the "Driving 10 h 08" of slide 20's mockup is driving time only. Both are consistent with FR-38 ("distance, driving time ... ") and FR-39 ("driver-hours"), but the difference could confuse a listener.

### Questions Avi may ask

**Q:** −13% kilometres. Is that your result?
**A:** No. It is an illustration; the slide says "the values are illustrative, not measured". We measure it on the demo day's data before the hackathon and quote it only then.

**Q:** Why compare with nearest neighbour? It is a weak baseline, so any plan looks good.
**A:** Correct, and the requirements say so: the baseline is "a sanity check" (Q-50); it obeys the same rules and passes the validator (FR-342). The proof of value is NFR-32, against the company's own routes in the pilot: 10% fewer kilometres and driver-hours on 10 comparable days. With no company yet the baseline is what we can measure now.

**Q:** Why is this only "if time allows"?
**A:** The Alpha proves the technical core: orders to validated routes on a map. The summary needs that core first. We will have it ready for the demo if time allows, because it is the "line the room remembers" (roadmap §4.3).

**Q:** What does "on time (planned)" mean when nothing has been driven?
**A:** The share of the day's orders that the plan serves inside their windows, with a dropped order counting as not on time (DL §17, FR-266). It is a plan figure, not a driving one.

**Q:** Can I export this?
**A:** The mockup shows an Export button. **No requirement row was found for it** (open question above), so it is a design intention, not a commitment.

**Q:** How do you prevent a baseline that cheats?
**A:** The baseline meets windows, capacity and shifts, drops what does not fit, and passes the same validator as our plan (FR-342, BR-15), and it is scored by the same objective. A day where a vehicle is withdrawn is compared on kilometres and on-time without driver-hours (Q-24).

---


## Slide 26 — Challenges and how we meet them

**Presenter:** by risk, as on [slide 16](#slide-16--risks-and-how-we-handle-them): R1 the whole team; R2 Naim; R3 and R7 Shai; R6 Bentzion; R4 and R5 Moshe · **Part:** 2

### What is on the slide

Three light-grey cards side by side, each with a heading and a column of challenges. Each challenge is a dark-blue circle holding its risk ID (R1 to R7), a bold name, a one-line mitigation in grey and, for two of them, a status line in orange under the mitigation. The slide is the seven risks of [slide 16](#slide-16--risks-and-how-we-handle-them) regrouped. It names no people.

| Card | Risk | Name on the slide | Mitigation line | Orange status line |
|---|---|---|---|---|
| **Project** | R1 | No company yet | Weekly outreach; synthetic days | Early warning: today |
| | R2 | Scope too big | Narrow Alpha; the rest if time allows | none |
| **Technical** | R3 | Hebrew geocoding | Nominatim fallback; flag and drag | GovMap terms: asked 27 Nov |
| | R4 | Arrival times off | Hourly travel times plus a buffer | none |
| | R5 | Our solver too slow | OR-Tools runs the product | none |
| **Law and money** | R6 | Privacy law | Location only on route; data in Israel | none |
| | R7 | Running costs | Hosting cap; SMS capped; lookups cached | none |

The slide's numbers run **1 to 7 with no gap**. They are the slide's own numbers, the same as on slide 16; two of them differ from the ARD's (see the first row of the next table). The two orange lines are the only live state on the slide. Footer: "DispatchFlow · ARD and Alpha · 01/12/2026", page number 26.

### Word by word

| Phrase or number | What it means | Source |
|---|---|---|
| R1 to R7 | The risks are numbered 1 to 7 on the slides. **R1 to R5 have the ARD's numbers (Table 5.1). The slide's R6, privacy law, is the ARD's R7. The slide's R7, running costs, is the ARD's R10**, widened from "SMS cost, spam law" to every running cost (the mapping is on [slide 16](#slide-16--risks-and-how-we-handle-them)). The ARD's R6 (phones stop tracking), R8 (integration slips) and R9 (offline reports lost or doubled) are not on the slides. If Avi says "your R6 is not the ARD's R6", he is right, and the answer is this row. Each risk has a likelihood, an impact, a mitigation and an *early warning*: the event that tells us to act. The full rows are on [slide 16](#slide-16--risks-and-how-we-handle-them) | ARD §5.1 |
| Project / Technical / Law and money | A regrouping made for this slide, to fit seven risks on one page. The ARD does not group them. Project = the people and the plan (R1, R2); Technical = geocoding, travel times, the solver (R3, R4, R5); Law and money = privacy law and running costs (R6, R7) | Deck choice |
| Early warning: today | R1's early warning is "No interview by the week-7 meeting (01/12/2026)". The meeting is today, so the question is whether a dispatcher has been interviewed | ARD Table 5.1, R1 |
| GovMap terms: asked 27 Nov | R3's early warning has fired ("terms forbid storing or showing its coordinates"). On 27 Nov the team asked MAPI in writing for approval. No answer is recorded yet | #153 (comment of 27 Nov), ARD R3 |
| Nominatim fallback | Self-hosted [Nominatim](#nominatim) behind the same `Geocoder` port, replacing [GovMap](#govmap) if its terms fail | ARD R3, ADR-085 |
| Flag and drag | A doubtful match is flagged (FR-63); the dispatcher drags the location into place (FR-14), and a hand-placed location wins over any lookup (BR-13) | ARD §5.2 Table 5.2, ADR-085 |
| Hourly travel times plus a buffer | **The word "hourly" is not what we built.** Travel times use three time-of-day buckets (morning peak 07:00-09:30, evening peak 15:30-18:30, off-peak otherwise; factors starting at 1.3, 1.3, 1.0) plus a 10% buffer, with no live traffic. The ARD says "by time of day", not hourly. Say "time-of-day" aloud | FR-321, FR-322, ADR-048; ARD R4 |
| OR-Tools runs the product | OR-Tools is the product's solver; our own solver is research and can fail without blocking a release. See [The solver port and our own solver](#the-solver-port-and-our-own-solver) | ARD R5, ADR-004, ADR-005 |
| Running costs | The slide's R7, which is the ARD's R10 as the deck now defines it: every running cost, not only SMS. The ARD's R10 was "SMS costs more than the company will pay, or the spam law limits the rating request" | Deck choice; ARD Table 5.1, R10 |
| Hosting cap; SMS capped; lookups cached | Hosting is capped at ₪550 a month with VAT; SMS is off until an Admin turns it on and at most 1,000 messages leave the company a day; geocoding lookups are cached and held to 1,000 a day. Detail below | NFR-52, ADR-078; FR-350, NFR-196, NFR-254; FR-13, NFR-135 |

### What this slide adds to slide 16

[Slide 16](#slide-16--risks-and-how-we-handle-them) gives each risk's likelihood, impact, owner area and early warning. This slide groups the same seven risks and adds two status lines, as of 1 December. The other five risks have no status line; know the evidence behind all seven.

#### R1: "Early warning: today"

- The register says R1 is High likelihood and High impact: the company is not identified (ARD R1; Q-01).
- What is recorded: #103 ("find a delivery company", all four assigned) is open, with weekly outreach to pharmacies, florists, bakeries and couriers, preferring Be'er Sheva. No outcome is written in the issue, and Q-01 still says there is no company.
- **Open question** — has any dispatcher been interviewed (the early warning is "no interview by 1 Dec")? The notes say to answer this aloud; no document records the answer.
- If no company is confirmed by the start of M13 the pilot is staged: five working days on synthetic data with classmates as drivers and a stand-in dispatcher (FR-407, ARD R1). A staged pilot's people count as real personal data (FR-410).

#### R2: "Scope too big" (no status line)

The notes say: "the Gantt that follows is the evidence". The Gantt ([slide 27](#slide-27--gantt-to-the-semesters-end)) shows that at 4 working days a week all four lanes end after the 29 Dec hackathon (Bentzion 30 Dec, Shai 4 Jan, Naim 16 Jan, Moshe 19 Jan). R2's early warning is "an Alpha milestone finishes more than a week late" (ARD R2; slide 16: "an Alpha step more than a week late"). Measured against the roadmap's own dates ([roadmap §2.2](../../roadmap.md#22-alpha-track), written 14 Nov), several Alpha milestones are already more than a week behind **on paper** (inferred mapping of tickets to milestones):

| Roadmap milestone | Ends (roadmap) | Matching bar on the chart | Ends (chart) |
|---|---|---|---|
| M1 optimizer | 6 Dec | #134 OR-Tools daily solve; #135 validator catalogue, benchmark | 14 Dec; 20 Dec |
| M2 records, import, geocoding | 6 Dec | #116 CSV import; #130 GovMap geocoding | 30 Dec; 4 Jan |
| M3 travel times | 29 Nov | #136 OSRM travel times | 24 Dec |
| M4 solve jobs, planning workspace | 13 Dec | #122 solve in the background | 11 Jan |
| M5 publish, drive, report | 20 Dec | #123 the planning screen (publishing is stretch) | 16 Jan |

R2's mitigation is the narrow Alpha, the stretch list after it, and the 12 Jan review where the team compares the real weeks with the plan and lowers the Semester B Musts that no longer fit (ARD R2; Q-63: FR-13, FR-21 and FR-47 stay Must; roadmap §3). The chart makes the warning visible instead of hiding it. The decision asked today is [slide 29](#slide-29--what-we-need-from-you-today)'s first line.

#### R3: "GovMap terms: asked 27 Nov"

This is the line most likely to draw a question, and the notes say little. Full record: #153's two comments of 27 Nov. See [The GovMap finding](#the-govmap-finding-in-full) and [The Nominatim test](#the-nominatim-test) below.

#### R4: "Hourly travel times plus a buffer"

The slide says "hourly"; the design is three time-of-day buckets plus a 10% buffer (see the table above). R4's early warning is "many arrivals more than 15 minutes off" (slide 16 notes). The notes add that the times are calibrated from real arrivals (in the pilot, ARD R4) and that re-optimization absorbs drift.

#### R5: "OR-Tools runs the product" (no status line)

- R5 is "our Python solver is too slow or too weak to compete". The mitigation is structural: OR-Tools runs the product, so the solver of ours is research and can fail without blocking a release (ARD R5; ADR-004, ADR-005; see [The solver port and our own solver](#the-solver-port-and-our-own-solver)).
- It is **not** a measurement of our own solver. The solver is a research bar that starts in January ([slide 28](#slide-28--gantt-to-the-end-of-the-project-june-2027)), and R5's early warning is "too few search iterations within 5 s and 60 s", which no test has measured yet. The notes say "we measure ours early on the Solomon instances" ([Solomon benchmarks](#solomon-benchmarks)).
- The product's own solver, OR-Tools, is not yet in the optimizer either: it is not a dependency and its adapter is empty (#134 is open; see [slide 19](#slide-19--progress-so-far)).

#### R6: "Privacy law" (the ARD's R7)

On the slides this is R6; in the ARD's Table 5.1 it is R7.

- Location is collected only during a route and the data is hosted in Israel (NFR-30, NFR-209). The notes add short retention, no personal data in logs (NFR-19) and legal advice before real data (Q-42, not yet sought).
- The company-data-in-Israel rule has four accepted exceptions (NFR-262: the push service, app builds and updates, the app stores, Navigate's map apps).

#### R7: "Running costs" (the ARD's R10)

The slide's R7 is wider than the ARD's R10. The ARD's R10 was "SMS costs more than the company will pay, or the spam law limits the rating request"; the ARD names no owners, and the deck of 29 November gave it to Front end. The deck's R7 is every running cost, owned by the team. The spam-law half is still in the ARD (§4.3, Table 5.1, and slide 5's notes, which cite "R10 in ARD Table 5.1" on purpose). Three costs, each with a cap or a limit:

| Cost | The cap or limit | The figures | Source |
|---|---|---|---|
| **Hosting** (server, disk, backups, email) | At most ₪550 a month with VAT, checked against the bills each pilot month. An AWS budget alert fires at 90% (about ₪495) | One `t3a.xlarge` (4 vCPU, 16 GB) server in Tel Aviv: about ₪520–530 a month with VAT, an estimate, not measured, a margin of about ₪20–30. The ARD's ₪275 was for the smaller `t3a.large` (2 vCPU, 8 GB) | NFR-52; ADR-078; ARD §4.2.1 |
| **SMS** | Off until an Admin turns messages on, and at most 1,000 messages a day | ₪275–680 a month with VAT in the ARD (about 3,300 deliveries a month, about 3.5 messages each, ₪0.02–0.05 a message); ₪550–850 a month with VAT in the later estimate, at 150 deliveries a day | FR-350, NFR-196; NFR-254; ARD §4.2.1 |
| **Geocoding lookups** | Cached, and held to 1,000 a day; past that they wait for the next day and the dispatcher is told | GovMap is free today; MAPI may charge later and publishes no limit (#153) | FR-13, NFR-135; #153 |

- **Open source on our own server.** Routing (OSRM), map tiles (Protomaps, served by Caddy) and the fallback geocoder (Nominatim) run on our own server, so they have no per-call price (TS §9; ADR-084; ADR-085).
- **Early warning** (slide 16 notes): SMS above ₪680 a month with VAT, or a complaint about a message, as in the ARD's R10 ("a monthly SMS bill above NIS 680 with VAT, or a complaint about a message"), and, our addition, hosting above its ₪550 cap.
- **Who pays.** DispatchFlow is free to the company, which pays its own hosting and SMS ([requirements purpose and scope](../../requirements/requirements.md); ARD 1.4). The company's yes to both caps is still awaited (Q-62).
- **Why two SMS ranges.** The ARD's figure counts about 3.5 messages a delivery at ₪0.02–0.05. ADR-031's own estimate counts 1.5 segments a message, because Hebrew goes out as Unicode, and gives ₪350–870 before VAT. NFR-254's ₪550–850 is a later figure. **No recorded reason** for how NFR-254's range was derived. `Open question — which SMS range should be said aloud, and what changed between the ARD's and NFR-254's?` Say both, and say that they are estimates.
- **Why a bigger server than the ARD's.** ADR-078: the memory limits of the services add up to about 14 GB, which needs the 16 GB size, with the Grafana stack on the same VM and OSRM's memory still to be measured. Revisit when a pilot month's bill passes ₪550 with VAT (ADR-078).

### The GovMap finding, in full

Source: #153, comments of 27 Nov 2026 (two: one by the team member who ran the Nominatim test, one by the
team member who read GovMap's terms). Hebrew quotes are in the issue; the English below is their
translation. This is **not legal advice** (that is Q-42's legal advice, not yet sought).

**What GovMap is.** [GovMap](#govmap) is Israel's national map service, run by **MAPI** (מפ"י, the
Survey of Israel). The ARD chose it as our geocoder (ARD glossary; ADR-085, decided 2026-11-13) with no
recorded reason for preferring it to Nominatim ("No reasons were given", ADR-085).

**What the terms forbid, without MAPI's prior written approval:**

| Need | What the terms say (translated) | Effect on DispatchFlow |
|---|---|---|
| Any use that is not personal or private | "No commercial and/or non-personal use of the information … without the Centre's prior approval, in advance and in writing." MAPI may attach conditions, payment included | A delivery company's system is not personal use; a student project is not either |
| Storing and databases | "No creating collections or databases based on the site's content" | Coordinates kept on customers (FR-12), the cache (FR-13) |
| Combining | "No combining or mixing information from the site with information from other sources to create new content" | Our MapLibre map plus GovMap results, joined with our own customers |
| Showing | "No creating interfaces or applications that show the site's information differently from the original" | Showing results on our own map (ADR-084) |
| Repeated use | "No downloading large amounts or repeated downloads". They name rate limiting or required identification as enforcement; no number is published | NFR-135's 1,000 lookups a day: unknown whether allowed |
| Undocumented API | Using APIs "without explicit permission" counts as scraping; "dynamic scraping" that bypasses protections is forbidden | A server calling the site's internal endpoint with a forged `Origin` header is out |

**Allowed without approval:** ordinary viewing through the original interface and occasional screenshots
for personal or educational use. That covers a slide, not the product.

**How it is called.** Only a browser JavaScript API is documented: `govmap.search(...)` and
`govmap.geocode(...)`, loaded from `govmap.api.js`. Every call must send "a valid API key, from the
approved domain". The key belongs to one web domain, the GovMap site team approves it by hand, and
`localhost` is refused. There is no REST endpoint, no header and no server-to-server key.
**Why this matters:** our adapter is server-side (a lookup queue after an import, retries every 15
minutes for 24 hours, FR-64). A browser-only, domain-bound API does not fit that design.

**The rest of the findings:**

- **Price and limits:** free today; MAPI may charge later, has a premium tier, and may make approval
  conditional on payment. No rate or daily limit is published.
- **Where the data is held (NFR-209):** not stated officially. Only the integrator's post says the new
  GovMap runs on Israel's government cloud in AWS's Israel region. TS §13's "Israel" for GovMap was
  never checked (the TS rows still say "Not yet checked").
- **Coordinate system:** the Israeli grid, ITM (EPSG:2039), not WGS 84. No request parameter asks for
  WGS 84, so the adapter would convert.
- **Match quality:** `geocode()` returns `ResultCode` 1 (one exact result), 2 (partial, such as street
  found but not the house number, or one similar result) or 3 (several results, or none). Code 2 mixes a
  street-level match with a fuzzy one, and code 3 mixes ambiguous with no match, so it does not map
  one-to-one onto `MatchQuality` (FR-63).
- **Scripts:** Hebrew yes; English by option; Arabic not documented (Q-83, success criterion 4).
- **What it keeps of our requests:** IP address, browser, device, usage and cookies "as long as needed";
  nothing specific about the search text.
- **Registration:** nothing was registered, no token was requested and no call was made, because each
  would rest on terms the team had not accepted.

**What the team did.** On 27 Nov the team asked MAPI in writing, through its support form, whether a
server may call the search API, whether we may store and cache the coordinates, whether we may show them
on our own map, the volume (a few dozen lookups a day, a few hundred on test days), the price, where
addresses are held, and the credit. The issue records no reply as of 29 Nov.

**What the decisions already say.** ADR-085 (accepted 2026-11-13): if the terms forbid keeping the
coordinates or showing them on our map, self-hosted Nominatim replaces GovMap behind the same port.
ADR-139 (accepted 2026-11-25, decided before the mentor's scope decision of 1 Dec) brought GovMap
geocoding into the Alpha, and lists as "Revisit when" both of these findings: terms that forbid storing or
showing, and a browser-only API. "A new ADR records the change." **No such ADR is in the repository**
(`dev` at `6fbede39`, highest ADR is 162). #153's comment says a Proposed ADR has Nominatim replace
GovMap now and "is waiting for the team's review"; it is not committed. Until it is accepted, #165 (the
GovMap adapter), #208 and #209 wait.

### The Nominatim test

Source: #153, first comment of 27 Nov. A measured result, on public business addresses only.

| Item | Value |
|---|---|
| Software | `mediagis/nominatim:5.3` in Docker on a laptop (8 CPUs, 7.7 GB for Docker) |
| Map data | Geofabrik's "Israel and Palestine" extract, 116 MB |
| Test list | Bank of Israel's open list of bank branches (data.gov.il): 1,114 open branches in 153 cities; the Bank's published coordinates are the truth. The test table uses 992 cleaned addresses; how 1,114 became 992 is not stated |
| Cleaning | To street plus first house number. Raw text has mall names, "ללא", house number 0, postcodes; raw, only 49% were found |
| Import | About 17 min; memory peaked about 3.1 GB, 2.0 GB idle; 3.8 GB on disk |
| Lookup speed | 42 ms median, 85 ms for the slowest 5% |
| Setup trap | The image's database defaults assume a big server (`maintenance_work_mem` 10GB, `effective_cache_size` 24GB) and must be lowered |

| Result | All Israel (992) | Be'er Sheva (29) |
|---|---|---|
| Found | **81%** | 26 of 29 |
| Matched the building | 43%, median error 33 m | 5 of 29 |
| Matched only the street | 37.5%, median error 363 m | 21 of 29 |
| Within 100 m of the true location | 36% | 14% |
| Within 300 m | 56% | 41% |

Takeaways recorded in the issue:

1. Nominatim is accurate when OpenStreetMap has the house number. It often does not, and Be'er Sheva has few.
2. **Confident wrong-city matches:** `שדרות הרצל 106, ירושלים` came back in Ashdod, 51 km away; `יפו 103,
   ירושלים` in Tel Aviv. So the adapter must check that the result is in the requested city, and flag
   street-level matches. This is what slide 26's notes mean.
3. ADR-085 counts a street-level match as `EXACT`. With Nominatim that leaves about a third of addresses a
   few hundred metres off with no flag, and drivers navigate by our coordinates. The flag rule must
   change (FR-63 and ADR-085's quality mapping), by a new ADR.
4. Bank branches sit on main streets, which OpenStreetMap maps best, so residential addresses will
   probably do worse (inferred by the test's author).

Costs of the fallback: about 2 GB of the VM's 16 GB (ADR-085's estimate; the test's 2.0 GB idle agrees,
3.1 GB peaks during import); Nominatim is GPL software run unmodified (TS §18); data stays on our VM, so
[Data stays in Israel](#data-stays-in-israel) holds with no exception.

**Other geocoders the team checked (#153):** Photon (same OpenStreetMap data, adds typing suggestions,
FR-139), Pelias (too heavy for one country), open government address data (none exists: MAPI's open
server publishes parcels and blocks only), Google (terms bar use with a non-Google map and cap cached
coordinates at 30 days), Mapbox and HERE (storing needs a paid tier; addresses leave Israel, NFR-209),
the public nominatim.openstreetmap.org (usage policy bans bulk use and personal data). A Mapbox comparison
on the same list was offered, not run. Running the same 992 addresses through GovMap, to compare the two,
needs GovMap's access first.

### Why we chose this

- **Grouping the risks and showing status.** Deck choice: seven risks regrouped on one slide, short phrases, the detail in the notes. The two orange lines are the only statuses. Inferred: both (R1, R3) are uncomfortable, and the slide shows them on purpose. **No recorded reason** why these two risks, and not R2, carry a status line.
- **GovMap first, Nominatim as the fallback (R3).** ADR-085: Google, Mapbox and HERE rejected on their storage and display terms; Nominatim first rejected for needing a container and about 2 GB; choosing by a test against an alternative dropped. ADR-139 added GovMap to the Alpha; its alternatives were seeding customers with coordinates (drops ARD Table 5.2's Addresses row, the demo's doubtful address and success criterion 4), self-hosted Nominatim now (it is the fallback, not the choice), and running the demo on the WireMock fake alone (shows none of GovMap's real matches; it becomes the demo's fallback if the terms fail). **Revisit when:** the terms forbid storing or showing (fired), the API is browser-only (fired), the match rate is low, or the mentor removes geocoding on 1 Dec (ADR-085, ADR-139).
- **OR-Tools runs the product (R5).** [The solver port and our own solver](#the-solver-port-and-our-own-solver); ADR-004, ADR-005; Q-63 says dropping our solver needs an ADR superseding ADR-004 and ADR-005.
- **A hosting cap and an SMS cap, not one budget (R7, the ARD's R10).** ADR-078 splits the old single cap of NFR-52 in two: hosting at most ₪550 a month with VAT, and SMS as a separate per-message cost that exists only while messages are on (FR-350). The cap was first ₪450 and was raised to ₪550 once VAT was counted (ADR-078, decided 2026-11-14). **Revisit when** a pilot month's bill passes ₪550 with VAT, or the company declines the cap (ADR-078).

### The speaker notes, explained

- **Presenters:** R1 the whole team; R2 Naim; R3 and R7 Shai; R6 Bentzion; R4 and R5 Moshe. Issue #105 had proposed different owners; the deck is the later decision.
- **Naim, R2:** "a narrow committed Alpha, everything else 'if time allows', Semester B Musts lowered on 12 Jan; we ask you to confirm the scope today." The ask is [slide 29](#slide-29--what-we-need-from-you-today)'s first line. "The Gantt that follows is the evidence": [slide 27](#slide-27--gantt-to-the-semesters-end).
- **Shai, R3:** the terms, MAPI's approval, the browser-only key bound to a domain, the 27 Nov request, the Nominatim 81% of 992 and the wrong-city matches. All explained above.
- **Shai, R7:** one server in Tel Aviv, about ₪520–530 a month with VAT against the ₪550 cap, with a budget alert at 90% (ADR-078); SMS off until an Admin turns it on, at most 1,000 a day, ₪275–680 a month in the ARD and ₪550–850 in the later estimate (NFR-254); geocoding lookups cached and held to 1,000 a day; routing, map tiles and the fallback geocoder open source on our own server. All explained under R7 above. The notes no longer mention the spam law here; it is slide 5's notes (ARD §4.3).
- **The team, R1:** weekly outreach; synthetic days keep development independent of a company; if no company by the pilot it is staged (FR-407).
- **Bentzion, R6:** location only during routes, data in Israel, short retention, no personal data in logs, legal advice before real data.
- **Moshe, R4 and R5:** travel times by time of day plus a buffer, calibrated from real arrivals (in the pilot, ARD R4); re-optimization absorbs drift. R5 as above.

### Questions Avi may ask

**Q:** Your early warning for R1 is "today". Have you interviewed a dispatcher?
**A:** We have not recorded one, and I will say so plainly. **Open question for the actual answer.** What we have: weekly outreach is #103, synthetic days keep the Alpha independent (FR-45), and if no company is confirmed by the pilot it is staged with classmates (FR-407). We ask you today for an introduction to a delivery business ([slide 29](#slide-29--what-we-need-from-you-today)).

**Q:** GovMap's terms forbid what you need. Why was it ever your choice, and why is it still in the Alpha?
**A:** ADR-085 chose GovMap on 13 Nov over Google, Mapbox and HERE, whose terms bar storing and showing, with the data in Israel; it records no reason for preferring GovMap to Nominatim, and it made reading the terms a precondition of building the adapter. ADR-139 put it in the Alpha on 25 Nov because the ARD commits geocoding to it. We read the terms on 27 Nov, as ADR-085 requires, before writing any adapter code, and the terms fail. We asked MAPI in writing the same day. That is the process working, not a surprise.

**Q:** So what do you do if MAPI says no, or does not answer before the hackathon?
**A:** ADR-085's rule applies: self-hosted Nominatim replaces GovMap behind the same `Geocoder` port, so one adapter changes and the domain, the port and the tests stay. A new ADR records it. The demo can also run on the WireMock fake GovMap, as ADR-139 provides. The cost is measured: Nominatim finds 81% of 992 addresses across Israel but only 43% at building level, so the adapter must check the city and flag street-level matches.

**Q:** Your own Nominatim test says only 14% of Be'er Sheva addresses were within 100 m. Is the Alpha's geocoding worth keeping?
**A:** It is a sample of 29 bank branches, so treat it as a warning, not a rate. It is why street-level matches must be flagged (ADR-085 would otherwise count them `EXACT`) and why FR-14 lets a dispatcher drag a location into place. The Alpha's own accuracy test (#132, 100 public Be'er Sheva addresses in Hebrew, Arabic and transliterated) is success criterion 4 of ARD §5.2. It needs a geocoder to be running first.

**Q:** "OR-Tools runs the product" answers a solver that is too slow. Is it built?
**A:** Not yet, and we do not claim it is. R5 is answered by structure: OR-Tools runs the product behind a solver port, so a slow solver of ours never blocks a release (ADR-004, ADR-005). The OR-Tools adapter is the Alpha's biggest open item (#134). Our own solver is research from January, and its speed is measured then, on Solomon instances.

**Q:** Your scope is big for four people. Why should I trust it?
**A:** The plan is dated and public: [slide 27](#slide-27--gantt-to-the-semesters-end) shows every lane ending after the hackathon, from 30 Dec to 19 Jan, and R2's early warning is defined (an Alpha step more than a week late). The mitigation is the narrow committed scope, the stretch list after it and the review on 12 Jan that lowers Semester B Musts. We ask you to confirm the scope today.

**Q:** Why is "arrival times off" a risk, and what is "hourly"?
**A:** Travel times drive every arrival time, and the road data has no live traffic. The design is three time-of-day buckets (two peaks and off-peak) plus a 10% buffer (FR-321, FR-322, ADR-048), calibrated from real arrivals in the pilot. The slide's word "hourly" is loose; say "time-of-day".

**Q:** Who pays for hosting and SMS, and is ₪550 enough?
**A:** DispatchFlow is free to the company, which pays its own hosting and SMS. Hosting is capped at ₪550 a month with VAT (NFR-52); our estimate for one `t3a.xlarge` in Tel Aviv is ₪520–530, an estimate and not a measurement, with a budget alert at 90% (ADR-078). We watch it each pilot month. The company's yes to the caps is still awaited (Q-62).

**Q:** What does SMS cost, and what stops it growing?
**A:** SMS is off until an Admin turns it on (FR-350), and at most 1,000 messages leave the company a day (NFR-196). The ARD estimated ₪275–680 a month with VAT; the later estimate is ₪550–850 (NFR-254). Both are estimates at 150 deliveries a day. The early warning is a monthly bill above ₪680 with VAT. SMS is Semester B work, so nothing is spent in the Alpha.

**Q:** What happened to the ARD's spam-law risk, now that our R7 is about costs?
**A:** It still stands in the ARD (§4.3 and Table 5.1, in the ARD's R10). The rating request may count as advertising under the spam law, so it stays off until legal advice. The deck's R7, the ARD's R10 widened, is the cost half and covers hosting and lookups too.

**Q:** Your R6 is privacy law. The ARD's R6 is something else. Which is it?
**A:** The slides number the seven risks they show from 1 to 7. R1 to R5 are the ARD's numbers. Our R6, privacy law, is the ARD's R7, and our R7, running costs, is the ARD's R10, widened from SMS to every running cost. The ARD's R6 (phones stop tracking), R8 (integration slips) and R9 (offline reports lost or doubled) are not on the slides. **No recorded reason** why those three are left out; the notes only say they are not on the slide. `Open question: should they be added to the deck, or is leaving them out deliberate?`

---

## Slide 27 — Gantt to the semester's end

**Presenter:** Naim · **Part:** 2

### What is on the slide

A Gantt chart, 23 Nov to 18 Jan, one weekly tick per Monday (23 Nov, 30 Nov, 7 Dec, 14 Dec, 21 Dec,
28 Dec, 4 Jan, 11 Jan, 18 Jan). Two legend swatches: **passed** (green) and **planned** (navy). Rows are
grouped by owner, with a ticket number and a short title on each row:

| Group | Rows (ticket, title on the slide) |
|---|---|
| **All four** | #105 Exam prep, all four; #103 Find a company, weekly |
| **Naim** | #102 Folders for every layer; #119 The core's foundation; #120 The dev environment; #121 The web foundation; #122 Solve in the background; #123 The planning screen; #124 ADD and usability plan |
| **Bentzion** | #113 Seed-file stand-ins; #114 Depots, vehicles, drivers; #115 Customers and orders, forms; #116 CSV import, all or nothing |
| **Shai** | #128 The map; #129 The fleet forms; #130 GovMap geocoding, flags; #131 Drag a location into place; #132 Match rate, 100 addresses |
| **Moshe** | #134 OR-Tools daily solve; #135 Validator catalogue, benchmark; #136 OSRM travel times; #137 The demo day; #133 Route lines on the map |
| **If time allows** | "5 items: #126, #127, #117, #138, #242", and "from 16 Jan, after the demo →" with a short grey bar at the right edge |

Dashed vertical lines, each labelled at the top (labels stagger in two rows; each line starts just
under its own label and stops above the last row, so none runs through a label or the stretch caption): **Exam** (1 Dec), **Show client** (24 Dec),
**Hackathon** (29 Dec), **ADD due** (5 Jan), **Demo, R2 review** (12 Jan). There is no shaded band and no
amber bar: every planned bar is navy. Two bars use a colour not in the legend: the lighter steel blue of
#103 (an ongoing shared task, and #105's last stub) and the grey of the stretch bar. Footer page number 27.

### Word by word

| Phrase or number | What it means | Source |
|---|---|---|
| Gantt chart | A bar chart of tasks over time. The course requires one to the end of the project, detailed to the end of the semester | Roadmap §1 (1 Dec row), #105 |
| One bar per parent ticket | Each row is a parent ("epic") issue; its bar runs from the start of its first open child to the end of its last | The build script; slide 27 notes |
| passed / planned | Green = time that has already passed: 23 Nov to 30 Nov, on every bar that has started. Navy = planned: the rest of the bar, from 30 Nov on. The split is by date, not by ticket. #102 and #121 (every child closed) are green whole, though #121's parent issue is still open | The build script; the deck render; slide 27 notes ("Green is time already passed, navy is planned") |
| Exam, 1 Dec | Today's oral exam on the ARD (15% of the grade) | Roadmap §1 |
| Show client, 24 Dec | The date the notes give for a client walk-through, "five days before the hackathon". It is a milestone line, not a bar: no ticket is tied to it. It is the Gantt's side of the ask on [slide 29](#slide-29--what-we-need-from-you-today), "a client walk-through before 29/12" | Slide 27 notes; slide 29; the build data's comment ("5 days before the hackathon") |
| Hackathon, 29 Dec | Course milestone: a working Alpha shown at the end of the day, even if not fully tested (10%) | Roadmap §1; ARD glossary |
| ADD due, 5 Jan | Iteration 1, by the end of the day: the ADD (Application Design Document), the full Alpha demo and a usability-study plan. See [ARD, ADD and ADRs](#ard-add-and-adrs) | Roadmap §1; #124 |
| Demo, R2 review, 12 Jan | The Alpha demo to the mentor and customer (40%), the oral exam on iteration 1 (15%) and the customer's impression (20%); also the Q-63 review where R2 lowers Semester B Musts | Roadmap §1, §3; Q-63 |
| 4 days a week | Each person's assumed working days on the project beside other courses | The build script ("decided 29 Nov 2026"); slide notes |
| Lane | One person's row group. A ticket belongs to its parent's lane, but each *child* ticket is scheduled on its own assignee | The build script |
| Lane ends: Bentzion 30 Dec, Shai 4 Jan, Naim 16 Jan, Moshe 19 Jan | The latest end date of any bar in each lane. The slide's notes no longer list them; they are read off the bars | The build script's output; `gantt.json` |
| A bar that ends more than a week after this plan is R2's warning | From now on, a bar that ends more than a week after the date this snapshot gives it is R2's early warning | Slide notes; ARD R2 |
| Holidays not modelled | The chart assumes 4 working days a week with no breaks for Israeli holidays or exams | Slide notes |
| The board's timeline stays the living chart | The slide is a dated snapshot; the GitHub Projects timeline (board #9) is the chart to keep current | Slide notes; #125; TS §5 |

### How the chart was computed

The method is in the chart's build script, kept outside the repository with the deck's other build scripts. Read from
the script and re-run on a copy (30 Nov), which reproduced the deck's lane ends exactly:

1. **Inputs.** Every open child ticket of every parent, with its days from the Alpha workspace's (outside the repository) ticket
   list and its owner, size label, blockers and parent from GitHub. A child without days gets one from its
   size label: XS 0.5, S 1, M 2, L 4, XL 6 days (#119 includes estimated children).
2. **Days are working days.** Each ticket's days are its owner's working days, at 4 a week (decided 29 Nov
   2026). One working day equals 7/4 = 1.75 calendar days.
3. **Start.** Open work is laid out from Monday 30 Nov. Done work is drawn from 23 Nov, when the issues
   were opened and the lanes started.
4. **Order.** Plain list scheduling. At each step the scheduler picks, among tickets whose blockers are
   finished, the one that can start earliest on its owner's lane; ties go to the earlier due date, then the
   order of #125. Committed parents are scheduled first, the five stretch parents after them.
5. **One fixed rule.** #124 (the ADD) cannot start before 21 Dec and is due 5 Jan, because the roadmap
   has the ADD drafted from 21 Dec ([roadmap §2.2](../../roadmap.md#22-alpha-track)).
6. **Bars.** One per parent, from its first open child's start to its last open child's end. A bar with
   closed children starts on 23 Nov. A parent with no children (#113, #242) is its own bar.
7. **Colours.** On a bar that has started, 23 Nov to 30 Nov is green and the rest navy; a bar with every
   child closed is green; a bar not yet started is navy. #103 and #105's last stub are steel blue, and the
   stretch bar is grey.
8. **What it ignores.** Holidays, exams, sick days, the day-to-day pace of anyone, review and rework time,
   and any blocker outside the Alpha plan ("drawn as a note, not a wait").

Consequences: a parent's bar can hold children owned by another person (two of #114's children are
Shai's; one of #137's is Bentzion's), so a lane's end date is not one person's finish date. The chart is
a **plan from estimates**, not a measurement. Ticket days are the team's estimates (#119's partly from
size labels). The deck notes and the script comment agree on 4 days a week; #125's body still says that
number is "not decided yet" and asks to lay bars out "from 24 November".

### The rows, one by one

Days are total and still open (the unit is the owner's working days); dates are the chart's. Children:
closed of total on GitHub, 29 Nov.

| Ticket | What it is (from the issue) | Owner | Days (open) | Chart dates | Children |
|---|---|---|---|---|---|
| #105 | docs: prepare the 1 December ARD exam and Alpha showing | All four | n/a | 23 Nov to 1 Dec | n/a |
| #103 | chore: find a delivery company to work with (Q-01, R1); weekly outreach; contact list stays outside the repo | All four | n/a | 23 Nov to 12 Jan | n/a |
| #102 | chore: declare a folder for every layer, adapters included (closed) | Naim | 2 (0) | passed, 23 to 29 Nov | 2 of 2 |
| #119 | chore(core): the core's foundation: first client-API operation end to end, stand-in session, RFC 9457 errors | Naim | 17 (8.75, estimated) | 23 Nov to 15 Dec | 6 of 11 |
| #120 | chore(infra): the dev environment: `mise install`, `just setup`, `just data`, `just dev`, `just seed` on Windows and macOS | Naim | 3.75 (2.25) | 23 Nov to 31 Dec | 2 of 4 |
| #121 | chore(web): the web foundation: pnpm workspace, generated client, Hebrew right-to-left shell, shared form and table pieces | Naim | 3.75 (0) | passed, 23 to 29 Nov | 3 of 3 (parent still open) |
| #122 | feat(planning): solve a date in the background: OR-Tools within 45 s, validator, plan *ready* | Naim | 14.25 (9.5) | 23 Nov to 11 Jan | 2 of 9 |
| #123 | feat(web): the planning screen: date, solve, progress, routes, drops | Naim | 3 (3) | 11 to 16 Jan | 0 of 4 |
| #124 | docs: the ADD and the usability-study plan, due 5 Jan | Naim | 3.5 (3.5) | 23 to 29 Dec | 0 of 3 |
| #113 | chore(core): serve `FleetFacts` and `OrdersForDate` from a seed file, so Planning can solve a day before Fleet and Orders store anything | Bentzion | 1 (1) | 30 Nov to 2 Dec | none |
| #114 | feat(fleet): depots, vehicles, drivers and a date's roster (FR-04, FR-05, FR-06, FR-54) | Bentzion | 5.5 (5.5) | 2 to 15 Dec | 0 of 5 |
| #115 | feat(orders): customers and orders one at a time (FR-08, FR-09) | Bentzion | 6 (6) | 4 to 18 Dec | 0 of 7 |
| #116 | feat(orders): import orders from CSV, all or nothing (FR-10, ADR-086) | Bentzion | 6.5 (6.5) | 18 to 30 Dec | 0 of 6 |
| #128 | feat(web): the map of Be'er Sheva, Hebrew right to left, OSM attribution, our own tiles | Shai | 3.25 (3.25) | 30 Nov to 6 Dec | 0 of 3 |
| #129 | feat(web): the fleet forms | Shai | 2.5 (2.5) | 7 to 18 Dec | 0 of 4 |
| #130 | feat(orders): geocode addresses with GovMap and flag unsure matches (FR-12, FR-63, FR-13, FR-64) | Shai | 8.75 (8.25) | 23 Nov to 4 Jan | 1 of 6 |
| #131 | feat(web): drag a customer's location into place (FR-14) | Shai | 2 (2) | 20 to 23 Dec | 0 of 2 |
| #132 | test(orders): GovMap's match rate on 100 addresses (success criterion 4) | Shai | 2 (2) | 23 to 27 Dec | 0 of 2 |
| #134 | feat(optimizer): daily solve with OR-Tools, served at `/v1/solve` | Moshe | 7.75 (7.75) | 30 Nov to 14 Dec | 0 of 7 |
| #135 | test(optimizer): the validator's catalogue and the 200-stop benchmark (criteria 2 and 3) | Moshe | 2.5 (2.5) | 14 to 20 Dec | 0 of 3 |
| #136 | feat(planning): travel times and route shapes from OSRM (ADR-048) | Moshe | 3.75 (3.75) | 17 to 24 Dec | 0 of 4 |
| #137 | chore(research): the demo day: 60 synthetic Be'er Sheva orders, 5 vehicles, one bad row, one doubtful address, one drop | Moshe | 4 (4) | 30 Dec to 19 Jan | 0 of 4 |
| #133 | feat(web): route lines on the map, with arrival times (FR-24); moved from Shai to Moshe on 27 Nov | Moshe | 1.5 (1.5) | 24 Dec to 17 Jan | 0 of 2 |

The deck's row titles are shortened from the issues' titles. The "passed" status of #121 is by its children;
the parent issue is still open. The chart's x-axis stops at 18 Jan, so #137 (to 19 Jan) is cut at the edge.
"Criteria 2 and 3" and "success criterion 4" are the ARD §5.2 demo criteria.

### The two colours and the milestone lines

- **Green (passed):** 23 Nov to 30 Nov on every bar that has started: #102 and #121 whole, and the first
  week of #119, #120, #122 and #130 (each has closed children), and #105 and #103 as far as 30 Nov.
- **Navy (planned):** everything after 30 Nov, on every committed bar. There is no third state on the
  legend: the slide does not mark late or at-risk bars by colour.
- **Exam, 1 Dec:** where the chart "splits" the plan: everything left of it is past, right is future.
- **Show client, 24 Dec:** five days before the hackathon. Read off the chart (derived, not on the slide):
  of the 21 committed bars, 12 end on or before 24 Dec (#102, #121 whole, and #113, #114, #115, #119,
  #128, #129, #131, #134, #135, #136), and 9 end after it (#116 30 Dec, #120 31 Dec, #122 11 Jan, #123
  16 Jan, #124 29 Dec, #130 4 Jan, #132 27 Dec, #133 17 Jan, #137 19 Jan). So on 24 Dec a client would
  see the system in parts: the fleet and order forms, the map, the OR-Tools solve and the travel times,
  not yet the whole flow. **No recorded reason** for the choice of 24 Dec beyond "five days before the
  hackathon", and no document says what the client is shown. `Open question — what is shown to the client on 24 December, and by whom?`
- **Hackathon, 29 Dec:** the working-Alpha day. Every lane's last bar ends after it (30 Dec, 4 Jan,
  16 Jan, 19 Jan).
- **ADD due, 5 Jan:** #124 ends 29 Dec, in time.
- **Demo, R2 review, 12 Jan:** three bars end after it: #123 the planning screen (16 Jan), #133 route
  lines on the map (17 Jan), #137 the demo day (19 Jan). Those three are the end of the demo scenario.
- **"If time allows":** five stretch tickets, in the ARD's order: #126 sign-in with the three roles
  (Naim), #127 publishing a plan (Naim), #117 driver reports with a signature (Bentzion), #138 the
  nearest-neighbour baseline and daily summary (Moshe), #242 stops change colour as reports arrive (Shai).
  On the same computation they run 16 Jan to about 14 Feb (#126 to 26 Jan; #127 and #138 to 3 Feb; #242
  to 10 Feb; #117 to 14 Feb). The slide shows only the first two days of the bar, hence "from 16 Jan,
  after the demo". They are not promised (ARD §5.2). See [Alpha, Version 1.0 and "if time
  allows"](#alpha-version-10-and-if-time-allows).

**The first end-to-end solve (not on the slide).** Derived by running a copy of the script (again on 30 Nov,
with the same result): #113 ends 2 Dec; #177
(`POST /v1/solve`) 9 to 12 Dec; #197 (run a solve job from the queue) ends 23 Dec; #198 (the optimizer
client) 31 Dec to 2 Jan; #204 (apply a solve's result) 2 to 4 Jan; #214 (read a plan and progress) 5 to
8 Jan; #225 (web: solve a date and watch) 11 to 13 Jan. So the first *whole* solve is about 4 Jan, and
it appears in a browser about 13 Jan. Issue #120 still says "15 December's first end-to-end solve
runs on `just core-run`, with #113's stand-ins", and #113 says "end to end before 15 December"; the chart does not agree
with those sentences.

### What the chart means for the Alpha

At 4 working days a week: Bentzion's lane ends 30 Dec, Shai's 4 Jan, Naim's 16 Jan and Moshe's 19 Jan.
The hackathon on 29 Dec, then, would show a partial Alpha ("even if not fully tested" is the course's own
wording), and the demo on 12 Jan would still lack three bars. Remedies already in the decisions:

- #113's seed-file stand-ins let Planning solve before Fleet and Orders exist.
- ADR-139's WireMock fake GovMap lets the demo run if GovMap is unavailable.
- Everything beyond ARD Table 5.2 is stretch and sits after the committed bars.
- R2's 12 Jan review lowers Semester B Musts if the weeks run over.

What the chart does **not** do: it does not cut committed scope. That is the decision asked on [slide 29](#slide-29--what-we-need-from-you-today).
Which committed tickets could move to "if time allows" is the mentor's and the team's call; the one
candidate analysed here is geocoding (see slide 29).

### Contradictions to know before the exam

- **The roadmap has a bug-fix-only period, 21 to 28 Dec, and the chart has feature bars in it.** The
  roadmap's milestone table lists "Freeze, 21–28 Dec: bug fixes only; the demo rehearsed twice; the ADD
  drafted" ([roadmap §2.2](../../roadmap.md#22-alpha-track)). The deck does not show or mention it, and
  the chart plans work through those days. If asked, say the chart is the plan from the team's estimates
  and the roadmap's dates are from 14 Nov. `Open question — will docs/roadmap.md §2.2 be updated after the exam to match the chart?`
- **"Show client, 24 Dec" and the first whole solve on about 4 Jan** are on the same chart. See the
  question below.

### Why we chose this

- **One bar per parent, to the back of the room.** #125: the chart must read from the back of the room, so
  never one bar per child.
- **Tickets and days, not milestones.** The roadmap's Alpha milestones (M0 to M5) are lane-less and date
  from 14 Nov. The chart uses the four lanes' tickets and their days, so "who builds what, and when" is
  answered (#105, #125). **No recorded reason** for dropping the roadmap's M-dates from the deck.
- **4 days a week.** Decided 29 Nov 2026 (script and notes). **No recorded reason** for 4 rather than
  3 or 5. **Open question** — why 4, and does each of the four agree for exam weeks in January?
- **Native PowerPoint shapes, not an exported Mermaid image.** The Mermaid source was deleted from the
  repository; the board's timeline is the living chart.
- **Revisit when:** the 12 Jan review compares real dates with this plan (ARD R2); or the mentor changes
  the scope on 1 Dec, when the Gantt is updated the same day (slide 29 notes).

### The speaker notes, explained

- **"One bar per parent ticket, with each ticket's days read as its owner's working days at 4 days a week, laid out from 30 November in the order the blockers allow, across lanes."** See
  [How the chart was computed](#how-the-chart-was-computed).
- **"Green is time already passed, navy is planned."** The two legend colours.
- **"A client walk-through is planned for 24 December, five days before the hackathon."** The "Show client" line. It is the same
  ask as [slide 29](#slide-29--what-we-need-from-you-today)'s second line.
- **"Lanes end: Bentzion 30 Dec, Shai 4 Jan, Naim 16 Jan, Moshe 19 Jan."** The end of each presenter's
  last bar on the chart. All four are after the 29 December hackathon: be ready for "is the plan
  realistic?" (R2; [slide 26](#slide-26--challenges-and-how-we-meet-them)).
- **"A bar that ends more than a week after this plan is R2's warning."** From now on, a bar that ends
  more than a week after the date this snapshot gives it is R2's early warning. The first check is the
  weekly one.
- **"Holidays are not modelled."** No Israeli holiday, exam or break is subtracted.
- **"The board's timeline stays the living chart."** Board #9, GitHub Projects.

### Questions Avi may ask

**Q:** You are already late before you start. Why should I approve this scope?
**A:** The chart shows the lateness instead of hiding it: at 4 working days a week every lane ends after
the hackathon, from 30 Dec to 19 Jan. The scope is the ARD's own committed slice (Table 5.2) plus the
customer and order forms. Everything else is stretch and after it. We ask you to confirm it today so the
Gantt can be updated the same day, and we have measures: seed-file stand-ins, the fake GovMap, and the
12 Jan review that lowers Semester B Musts.

**Q:** The roadmap said the Alpha runs by 29 Dec. Your plan finishes on 19 Jan. Is that a failure?
**A:** On paper it is a slip of up to three weeks on the last bar, and R2's early warning ("an Alpha
milestone more than a week late") has fired. We plan for it. The hackathon accepts a working Alpha "even if
not fully tested", and the full demo is 12 Jan; three bars (the planning screen, route lines, the demo
day) end after 12 Jan, which is the part we need to discuss.

**Q:** What will you show a client on 24 December, if the first whole solve is about 4 January?
**A:** The parts that are done by then, not the whole flow: on the chart the fleet and order forms, the map,
the OR-Tools solve and the OSRM travel times end by 24 Dec, while the import, geocoding and the planning
screen end after it. **Open question** — no document says what the client is shown on 24 Dec. The walk-through
is the ask on slide 29 and is R1's mitigation.

**Q:** Why 4 days a week and not 5?
**A:** The team decided it on 29 Nov. #125 frames the number as the days each person gives the project
"beside other courses", and the roadmap calls the team "four people who also have other courses" (§1).
**Open question** why 4 and not 3 or 5; no ADR or issue records the choice. At 5 days a week every date moves earlier by about a fifth.

**Q:** Your estimates: where do the days come from?
**A:** From the team's ticket list in the Alpha workspace, kept outside the repository; a child without days gets one from its size
label (XS 0.5, S 1, M 2, L 4, XL 6). #119's 17 days are partly estimated this way. They are estimates, not
measurements. The 12 Jan review compares real against planned (R2).

**Q:** Are holidays and exams included?
**A:** No. The chart assumes 4 working days a week all the way, which means that real dates will be later
if a holiday or an exam week falls in. We track the pace weekly (R2) and the board's timeline is the
living chart.

**Q:** What do "passed" and "planned" mean? Does green mean finished?
**A:** Green is time that has already passed, up to 30 Nov: the start of each bar. It does not mean the ticket is finished.
Navy is the planned time after it. Only #102 and #121 are green whole, because every child ticket under them is closed.

**Q:** Why is the planning screen last, when it is what the demo shows?
**A:** It waits on the solve being applied (#204), the reads (#214), and the shared web pieces. The
scheduler puts blocked tickets after their blockers. The risk is real: #123 ends 16 Jan, after the demo.

**Q:** Issues #113 and #120 say the first end-to-end solve is before 15 December. The chart says about 4 January. Which is it?
**A:** The chart is the plan from the estimates and the blockers; it puts the whole flow (the solve job, the optimizer client, applying the result) at about 4 Jan. The issues give 15 Dec for a first solve on `just core-run` with #113's stand-ins. **Open question** whether 15 Dec still stands as a goal.

---

## Slide 28 — Gantt to the end of the project, June 2027

**Presenter:** Naim · **Part:** 2

### What is on the slide

A second Gantt, Dec to Jul, one tick per month. Across the top, three dashed vertical lines: **Alpha
demo** (12 Jan), **Semester B** (8 Mar) and **Project end** (27 Jun). Two shaded bands, labelled above the chart, mark
**Semester A** (from the chart's start to 17 Jan) and **Semester B** (8 Mar to 27 Jun); the stretch
between them is unshaded and carries no label. Left, two groups:

| Group | Rows |
|---|---|
| **The Alpha, by lane** | Naim: committed; Bentzion: committed; Shai: committed; Moshe: committed (each one navy bar, from 23 Nov to the lane's end date); then "If time allows (5 items)" in grey, from about 16 Jan to about 14 Feb |
| **Version 1.0 (the plan)** | Our own solver and its study; Live tracking and alerts; Phone app; Re-optimization and its preview; Offline work and photo proofs; Push notifications; SMS messages and ratings; Leave-at-door orders; Pilot preparation: server, backups; Pilot: company or staged (steel-blue bars) |

Italic footer: "Semester B dates are our plan; reviewed on 12 Jan (R2)." Page number 28.

### Word by word

| Phrase or number | What it means | Source |
|---|---|---|
| The Alpha, by lane | The four lane bars of [slide 27](#slide-27--gantt-to-the-semesters-end), collapsed to one each. All navy, ending on the lane's end date | Slide 28 notes |
| Committed | The Alpha's committed scope (ARD Table 5.2 plus the customer and order forms) | ARD §5.2 |
| If time allows (5 items) | The five stretch tickets of [slide 27](#slide-27--gantt-to-the-semesters-end). Not promised | ARD §5.2 |
| Version 1.0 (the plan) | What the ARD lists as "Not in the Alpha (Version 1.0)", grouped into bars. The ARD gives no dates inside Semester B, so the dates are our plan | ARD §5.2; slide notes |
| Semester A / Semester B | Course calendar. Semester B runs **8 March to 27 June 2027**; Semester A's classes end 17 Jan; the weeks between them carry no label | Slide notes (BGU calendar); the chart's build data |
| Alpha demo, 12 Jan | Meeting with the mentor: status, Semester B plan, Alpha demo (40%), oral exam on iteration 1 (15%), customer's impression (20%) | Roadmap §1 |
| Project end, 27 Jun | End of Semester B; the roadmap says only "June 2027, end of the project" | Roadmap §1 |
| Reviewed on 12 Jan (R2) | On 12 Jan the team compares the Alpha's real dates with this plan and lowers the Semester B Musts that no longer fit | ARD R2; Q-63; roadmap §3 |

### The Semester B bars

Dates are from the chart's build data, kept outside the repository, not from a repository document. The requirement IDs are
the ones the file attaches to each bar. The ARD and the roadmap give weeks, not dates; the dates below are
**a plan** (ARD: "no dates inside Semester B").

| Bar | Dates on the chart | Length | What it covers | Roadmap milestone |
|---|---|---|---|---|
| Our own solver and its study | 18 Jan to 30 May | 19 weeks | ALNS solver behind the `Solver` port, the Solomon benchmark harness, the study (FR-42, FR-43) | M11, "from January, research lane" |
| Live tracking and alerts | 8 Mar to 28 Mar | 3 weeks | Live positions, stops at risk (FR-33, FR-34) | M8, 3 weeks |
| Phone app | 8 Mar to 4 Apr | 4 weeks | The driver's route and Navigate (FR-27, FR-28), React Native | M10, 4 weeks |
| Re-optimization and its preview | 29 Mar to 18 Apr | 3 weeks | FR-35 to FR-37 | M9, 3 weeks |
| Offline work and photo proofs | 5 Apr to 25 Apr | 3 weeks | FR-69, FR-70, FR-30 | inside M8/M10 |
| Push notifications | 26 Apr to 9 May | 2 weeks | FR-71 | inside M10 |
| SMS messages and ratings | 19 Apr to 2 May | 2 weeks | FR-49, FR-351 to FR-363 | M12, 2 weeks |
| Leave-at-door orders | 3 May to 16 May | 2 weeks | FR-364, FR-366 | no milestone of its own |
| Pilot preparation: server, backups | 17 May to 6 Jun | 3 weeks | NFR-28 and the production setup | M13, 3 weeks |
| Pilot: company or staged | 7 Jun to 27 Jun | 3 weeks | FR-47; or the staged pilot, FR-407 | M13 |

The order, as the notes state it: "live tracking before re-optimization and messages, the phone app before
offline work and push, the pilot last. Our own solver is research, from January." On the chart: live
tracking ends 28 Mar and re-optimization starts 29 Mar; the phone app ends 4 Apr and offline work starts
5 Apr; SMS starts 19 Apr, after live tracking; push 26 Apr, after the phone app; leave-at-door 3 May; the
pilot's preparation 17 May and the pilot 7 Jun, last.

**Why that order.** Only some reasons are recorded:

- *Recorded:* "M11 depends only on M1" (the solver is independent, so it can run beside everything from
  January); "M13 needs a partner company" or a staged pilot (roadmap §2.3); the pilot is last because it
  needs everything it will run.
- *Inferred from the requirement text:* re-optimization (FR-35) works on "the remaining stops of a
  published plan", which needs live status first; offline work and push (FR-69, FR-70, FR-71) are phone-app
  features, so the app comes first; recipient messages (FR-49) are triggered by what live operations know.
- **No recorded reason** for the order *among independent bars* (offline before push; SMS before
  leave-at-door), for the exact week counts of the offline, push and leave-at-door bars, or for the solver
  ending 30 May. **Open question** — why do offline and push have their own bars when the roadmap's M10
  includes push inside the phone app, and why 30 May for the solver?

### How it compares with the roadmap's Semester B track

The roadmap (§2.3, written 14 Nov) says: "Sized in weeks. The dates go in once the Semester B calendar is
known." It has seven milestones besides the solver: M6 access in full (2 weeks), M7 imports in full and depot
geocoding (2), M8 live operations (3), M9 re-optimization (3), M10 phone app (4), M12 messages (2), M13
production and pilot (3): **19 weeks**. The chart has nine other bars, with parallel bars from 8 March.
Differences to know:

- **M6 and M7 are not on the slide.** Sessions, refresh rotation, rate limits and step-up (M6) and Excel
  import, Windows-1255 and depot geocoding (M7) are on the roadmap but not in the ARD's "Not in the Alpha"
  list, which this slide follows. They are four weeks of Semester B work the chart does not show.
- **The pilot has two bars of three weeks** (preparation, pilot); the roadmap gives M13 three weeks in total.
- **Roadmap dates are stale.** `docs/roadmap.md` still has no Semester B dates; the 8 March and 27 June
  dates are in the deck only. The roadmap's own §3 says the 1 Dec Gantt shows "the Semester B ones in
  weeks".
- 19 roadmap weeks or the chart's 25 bar-weeks in about 16 calendar weeks (8 Mar to 27 Jun is 111 days) only
  fit because bars run in parallel across four people. The chart shows the Alpha lanes done by 19 Jan, so
  each person is free in March **only if** the Alpha is finished on plan.

### Why we chose this

- **Coarse bars, one per ARD group.** #125 (step 4): one bar per group of the ARD's "Not in the Alpha
  (Version 1.0)" list, plus our own solver, the pilot, and any stretch not done by 12 Jan. The ARD gives no
  dates, so order by what depends on what, label them as the plan.
- **Semester B starts 8 March, ends 27 June.** From BGU's calendar (slide notes). **Unverified by the repo:**
  no document in the repository states these dates. **Open question** — a link or screenshot of the
  BGU calendar page for Semester B 2026-27, and whether the January exam period is modelled.
- **Our own solver starts 18 Jan, between the semesters, where the slide shows no label.** It is a research lane (M11) that depends
  only on M1, so it can start as soon as the Alpha is done. **Open question** — does the team work
  18 Jan to 7 Mar?
- **Who owns each bar.** The slide gives none. **Open question** — which lane builds each
  Semester B bar?
- **Revisit when:** the 12 Jan review compares real weeks with plan (R2, Q-63) and lowers Semester B Musts
  that no longer fit; the mentor sets the Alpha scope today; any company is confirmed (M13); the advisor
  confirms Q-93 and NFR-117 for the study (roadmap §5).

### The speaker notes, explained

- **"The Alpha rows are the lanes of the previous chart."** Collapsed from [slide 27](#slide-27--gantt-to-the-semesters-end), same lane-end dates.
- **"One coarse bar per group of the ARD's 'Not in the Alpha (Version 1.0)' list."** The ARD's list: the
  phone app, live tracking and alerts, re-optimization and its preview, offline work, photo proofs, push
  notifications, SMS messages to recipients, leave-at-door orders, our own solver, a pilot at a company.
  The slide merges offline work and photo proofs, and splits the pilot in two.
- **"Inside Semester B (8 March to 27 June 2027, from BGU's calendar)."** See above.
- **"The ARD gives no dates inside Semester B, so these bars are the plan."** True: ARD Table 5.1 R2 and
  §5.2 only say the Musts are lowered on 12 Jan.
- **"Our own solver is research, from January."** M11, ADR-005, ADR-091, ADR-092. Needs the advisor's yes
  on Q-93, NFR-117's 1% margin and whether the `alns` loop counts as our solver, before the first measured
  run (roadmap §5).
- **"On 12 January (R2) we compare the Alpha's real dates with this plan and lower the Semester B Musts that
  no longer fit."** Q-63, resolved 2026-11-13: every Must stays until then; FR-13, FR-21 and FR-47 stay
  Must; dropping a solver row needs an ADR superseding ADR-004 and ADR-005.

### Questions Avi may ask

**Q:** Where do the Semester B dates come from?
**A:** The semester's start and end are BGU's calendar (8 March to 27 June). The bars inside it are our
plan: the ARD gives none. The order follows dependencies, and the 12 Jan review adjusts the plan to the
Alpha's real speed (R2).

**Q:** Four lanes in March: who builds the phone app and who builds live tracking?
**A:** **Open question** — the slide assigns no owner. The roadmap's lanes put the phone app in the
front-end lane (M10), live operations in core (M8), and the own solver in the optimizer lane (M11).

**Q:** Your Semester B has ten bars and ends on the last day. What if the Alpha is three weeks late?
**A:** The plan has no slack at the end: the pilot ends on 27 Jun. This is why the 12 Jan review lowers
Semester B Musts that no longer fit (Q-63), and why the pilot can be the staged one (FR-407, five working
days). If the Alpha slips, the bars move right and the review chooses what drops; FR-13, FR-21 and FR-47
stay Must.

**Q:** Why is our own solver a 19-week bar?
**A:** It is research (FR-42, FR-43): a savings construction plus ALNS, a benchmark harness on the Solomon
instances, and a study whose design needs the advisor's yes (Q-93). It depends only on M1, so it runs beside
the product. **No recorded reason** for 30 May as the end. If it fails, OR-Tools still runs the product
(R5, ADR-005).

**Q:** The roadmap has access in full and Excel import in Semester B. Where are they?
**A:** They are not bars on this slide, which follows the ARD's list. Access in full (M6: sessions,
refresh rotation, rate limits, step-up) and imports in full (M7: Excel, Windows-1255, depot geocoding) are
four weeks on the roadmap. We should add them or say where they fit. **Open question** how to answer.

**Q:** When do you decide the pilot is staged?
**A:** At the start of M13, if no company is confirmed (FR-407, Q-01). On this chart that is about
17 May, when preparation starts. A staged pilot runs five working days on synthetic data with classmates
as drivers, on the team's own app-store accounts (ADR-080); its length and shadow period are still open
(Q-40).

---

## Slide 29 — What we need from you today

**Presenter:** Naim · **Part:** 2

### What is on the slide

A dark navy closing slide: the title in white, three plain lines beneath it in pale blue:

1. Agree the committed Alpha scope
2. A client walk-through before 29/12
3. Your questions

### Word by word

| Phrase | What it means | Source |
|---|---|---|
| Agree the committed Alpha scope | The mentor confirms ARD §5.2 Table 5.2 (fleet by forms; customers and orders by forms and CSV; geocoding; the background OR-Tools solve; routes on a map), plus the stretch list in its order. The course says the mentor sets the Alpha with us at this meeting | #105; roadmap §1 and §4.2 |
| A client walk-through before 29/12 | Walking the Alpha through with someone from a delivery business before the hackathon. This is R1's mitigation: interview a dispatcher with a fixed script and walk them through the Alpha; what they change becomes requirement updates. The Gantt marks it as "Show client" on 24 December, five days before the hackathon ([slide 27](#slide-27--gantt-to-the-semesters-end)) | ARD R1, §5.2; slide 27 notes |
| 29/12 | The hackathon, 29 December 2026 | Roadmap §1 |
| Your questions | The question round of the exam. Slide 2's agenda lists this slide as "Our ask" | Slide 2 |

**What exactly we ask for in line 2.** The slide's first draft spelled it out: we need one dispatcher
or delivery business to walk through the Alpha before 29 December, or the mentor's agreement to act as
the client for that walk-through. The reason is in the course calendar: the 12 January meeting grades
"the customer's impression" at 20% (roadmap §1), and R1 means we have no company yet. Notes item (4),
"an introduction to a delivery business (R1)", is the same ask from the other side.

### Why we chose this

- **End on two decisions, not a summary.** Slide notes: "End on the two decisions. If Avi changes the scope,
  write it down in the meeting and update the Gantt the same day." The roadmap and #105 list what then
  changes: ARD Table 5.2 and the demo scenario, TS §9, §14 and §20, and, if geocoding is dropped, a new
  ADR superseding ADR-139 (#105 names it as #154's).
- **Why the scope needs the mentor today.** The syllabus has the Alpha "set with the mentor at this
  meeting" (roadmap §1). ADR-139 was accepted without waiting, deliberately, and names the mentor's removal
  of geocoding as a "Revisit when".

### The speaker notes, explained: the four "also raise" items

"Also raise, if time allows":

1. **Customers and orders by form (FR-08, FR-09), our addition to ARD Table 5.2.** The ARD's Table 5.2
   already lists FR-08 (customers) under the CSV row and has orders only by CSV (FR-10). The scope adds the
   forms for customers and orders. FR-09 is the order form. The reason: the demo has one new customer typed
   by hand (geocoded, flagged, then moved). The ticket is #115 (Bentzion, 6 days). Surface it so the
   mentor knows the committed scope is the ARD's plus this.
2. **Geocoding.** "Storing or showing GovMap's results needs MAPI's written approval, which we asked for on
   27 November; keep geocoding in the Alpha with Nominatim as the fallback, or move it to 'if time allows'?
   If it leaves the Alpha, a new ADR supersedes ADR-139."
   - *What it costs to keep it.* #130 has 8.25 open days (Shai), plus #132 (2 days, the 100-address test).
     #130 ends 4 Jan, after the hackathon; #132 ends 27 Dec, two days before it. The GovMap adapter #165 waits on the terms (#153) and on
     the Proposed ADR.
   - *What moving it out would touch.* A superseding ADR must say what happens to what ADR-139 amended:
     ADR-085's test timing, ADR-086's import sentence, ADR-042's "no outside network" exception and
     ADR-121's service-area line (inferred: they would revert or be re-amended). The ARD's Addresses row,
     the demo's doubtful address and success criterion 4 would change (ADR-139's first rejected
     alternative). Customers would again be seeded with coordinates, or hand-placed (FR-218).
   - *Not a simple reorder.* Our what-if run of the schedule (#130 and #132 moved behind the stretch
     tickets) fails: the demo-day tickets depend on geocoding's sub-issues. #179 (demo day: 60 orders) is
     blocked by #165; #222 (tune the demo day) by #208 and #219; #243 (`just seed`) by #209; #220 (drag a
     location) by #209; #259 (the Playwright demo script) by #219 and #222. So the demo chain, and the end of
     the Gantt, would need re-planning too. The what-if run is ours, not in the deck.
   - *The fallback is not free.* Nominatim found only 43% of addresses at building level in our test (14%
     within 100 m in Be'er Sheva); the adapter needs a city check and street-level flags. ADR-085's rule is
     that Nominatim *replaces* GovMap once the terms fail. The notes' "as the fallback" language leaves the
     decision open.
3. **The pace.** "We work 4 days a week and track the Gantt weekly (R2)." The notes state it and ask nothing
   more. The evidence is on [slide 27](#slide-27--gantt-to-the-semesters-end): at 4 days a week every lane's last
   bar ends after the 29 December hackathon (30 Dec to 19 Jan). Inferred: the point of raising it is to
   hear the mentor's view on the pace and the scope together.
4. **What helps us most.** "An introduction to a delivery business (R1)": the only thing outside the team
   that moves R1 (Q-01, #103, roadmap §5 "the company: no fixed date").

### Questions Avi may ask

**Q:** What exactly do you want me to agree to?
**A:** Two things. The committed Alpha scope: ARD Table 5.2 plus customers and orders by form, with sign-in,
publishing and the daily summary as stretch in that order. And a client walk-through of the Alpha before the
hackathon on 29 Dec, which is R1's mitigation. If you change the scope we write it down here and update the
Gantt the same day.

**Q:** If I say geocoding should leave the Alpha, what happens?
**A:** A new ADR supersedes ADR-139. ARD Table 5.2's Addresses row, the demo's doubtful address and success
criterion 4 change; TS §9, §14 and §20 are updated; and the demo-day tickets that depend on geocoding are
re-planned. Shai's #130 and #132 (about 10 open days) come out of the committed bars. The domain, the
`Geocoder` port and the tests stay. What we would lose: the success criterion that measures GovMap's match
rate, and the demo's flagged-address moment.

**Q:** Why not just drop geocoding and decide now?
**A:** ADR-139 put geocoding in the Alpha because the ARD commits to it (Table 5.2's Addresses row, the
demo and success criterion 4), and R3 asks for a geocoding test. The open item is a permission from MAPI,
asked for on 27 Nov, with Nominatim ready behind the same port. We bring the choice to you because the
syllabus has you set the Alpha scope at this meeting. **Open question** which option they recommend.

**Q:** Customers and orders by form are not in the ARD's table. Isn't that scope creep?
**A:** It is our addition and we say so. FR-08 and FR-09 are both Must requirements that Table 5.2 left
partly out. The demo needs a new customer typed by hand (to flag a doubtful address), so the form is the
smaller path. It is #115 (6 days, Bentzion). Inferred: if you hold to the table, the CSV import creates new customers, each
geocoded (FR-311, roadmap §4.1), so a doubtful address can still appear in the demo.

**Q:** Why should I believe you can deliver, if your Gantt shows you late?
**A:** Because the plan is public, dated and tracked: weekly through the board, with R2's warning defined
(a bar more than a week late) and a review on 12 Jan that cuts Semester B Musts if needed. Four lanes also
share work: two of #114's tickets are Shai's, one of #137's is Bentzion's. We can name the three bars that
end after the demo (the planning screen, route lines, the demo day) and what falls first if time runs out:
the stretch list, in the ARD's order.

**Q:** What would you cut first, if I told you to cut scope?
**A:** **Open question** for their answer; no document records one. Evidence for the answer: the bars
that end after the hackathon are on [slide 27](#slide-27--gantt-to-the-semesters-end) (seven of the 21
committed bars end after 29 December; nine end after Show client on 24 December); the ones with no later dependants are not recorded in a document, and the stretch list
already sits after all of them.

**Q:** What do you need from a client, and what if no client shows up?
**A:** A dispatcher to interview and walk through the Alpha with a fixed script (ARD R1). If no company is
confirmed by the pilot, it is staged (FR-407): synthetic data, classmates as drivers, a stand-in dispatcher.
Legal advice (Q-42) must come before any real company data enters the repository or the system (#103's
constraints).

## Technologies

Each entry below explains one tool or service named on the deck or in its notes: what it is, why it is
there, what it beat, and what would make us look again. Sources are in brackets. "TS" is
[`tech_stack.md`](../../architecture/tech_stack.md), the decided design; "ARD Table 4.1" is the ARD's
platform table (ARD §4.2, pages 16 and 17 of the PDF). The ARD is a snapshot of 12 to 15 November, so
each entry says what the ARD said and what holds now. Where the two differ, the later accepted ADR wins
(`.claude/CLAUDE.md`, *Documentation*).

Three things to know before the exam:

- The repository state used here is `dev` at commit `6fbede39`, 29 November 2026. "Not in the tree yet"
  means not on that commit.
- Several tools are decided and not yet built: Spring Modulith, OR-Tools in the optimizer, the MapLibre
  map in the web app, OSRM in `just dev`, `mise`, Playwright, and every adapter to an outside service.
  In the core, the `adapter/out` folders `govmap`, `osrm`, `optimizer`, `email`, `sms` and `push` hold only
  a `package-info.java`, declared ahead ([ADR-130]). Each entry says so. Do not describe them as running.
- Where no record gives a reason, the entry says **No recorded reason.** and leaves a
  `Open question`.

| Technology | Component | Role in one line | Decided by |
|---|---|---|---|
| [Java 25](#java-25) | Core | Language of the system of record and the API | [ADR-038] (ARD said Java 21: [ADR-002]) |
| [Spring Boot and Spring Modulith](#spring-boot-and-spring-modulith) | Core | Framework, and the checker of module boundaries | [ADR-002], [ADR-040] |
| [JPA replacing jOOQ](#jpa-replacing-jooq) | Core | How aggregates are written to and read from the database | [ADR-126] (replaces part of [ADR-041]) |
| [PostgreSQL](#postgresql) | Database | System of record, one schema per module | [ADR-007], [ADR-041] |
| [Python and FastAPI](#python-and-fastapi) | Optimizer | Service that hosts the solvers and the validator | [ADR-002] |
| [OR-Tools](#or-tools) | Optimizer | The solver the product runs on | [ADR-005] |
| [OSRM and OpenStreetMap](#osrm-and-openstreetmap) | Road routing | Travel times and route shapes on Israel's roads | TS §9; no ADR ([ADR-048] for time of day) |
| [GovMap](#govmap) | Geocoding | Turns addresses into coordinates | [ADR-085], [ADR-139] |
| [Nominatim](#nominatim) | Geocoding | Self-hosted fallback behind the same port | [ADR-085] |
| [Protomaps and MapLibre](#protomaps-and-maplibre) | Maps | Our own map tiles and the renderer in both apps | [ADR-084], [ADR-158] |
| [Waze and Google Maps](#waze-and-google-maps) | Phone app | Navigation hand-off for the driver | TS §11, [ADR-077] (exception) |
| [Push notifications](#push-notifications) | Phone app, core | Alerts to a phone in the background | [ADR-026], [ADR-083], [ADR-077] |
| [Email sender](#email-sender) | Core | Set-password and recovery links | [ADR-078] (Amazon SES) |
| [SMS provider](#sms-provider) | Core | Messages to recipients, and their replies | [ADR-031] |
| [React, TypeScript and Mantine](#react-typescript-and-mantine) | Web app | The browser app for every role | [ADR-003] (superseded by [ADR-035]), TS §10 |
| [React Native and Expo](#react-native-and-expo) | Phone app | One codebase for iOS and Android | [ADR-003], [ADR-035] |
| [OpenAPI contracts and generated code](#openapi-contracts-and-generated-code) | Between components | The only coupling across languages | [ADR-006], [ADR-043] |
| [Testcontainers and the test suites](#testcontainers-and-the-test-suites) | Tests | Real PostgreSQL in tests, and the suites per component | [ADR-014], [ADR-042] |
| [just and Docker Compose](#just-and-docker-compose) | Developer workflow | One command to run, one to check | [ADR-009], [ADR-042], [ADR-151], [ADR-156] |
| [CI and the required checks](#ci-and-the-required-checks) | Delivery | Eight jobs that gate every merge | [ADR-015], [ADR-135], [ADR-151] |
| [TestFlight and Play internal testing](#testflight-and-play-internal-testing) | Phone app | How the phone app reaches testers | [ADR-028], [ADR-080] |
| [Hebrew, right to left](#hebrew-right-to-left) | Both apps | Interface language and layout | [ADR-089], [ADR-143] |

### Java 25

- **What it is:** Java is a statically typed language that runs on the JVM. 25 is a long-term-support
  (LTS) release, so it gets fixes for years. The core, which holds every record and is the only part the
  apps call (slide 8 notes), is written in it.
- **Where it appears in the deck:** slide 19 notes only ("the core moved to Java 25 (ADR-038)"). It is
  on no slide face.
- **What we use it for:** the core's domain and application code. Records are the value objects, sealed
  interfaces and pattern matching are the state machines (BR-12, BR-33, BR-87), and virtual threads serve
  the event streams and the workers (TS §6).
- **Why we chose it:** "Our strongest stack" (ARD Table 4.1); the team knows Java and Spring and the
  ecosystem is mature ([ADR-002]). Java 25 over 21: since Java 24 a virtual thread no longer pins its
  carrier inside `synchronized`, which JDBC drivers and pools use, and 25 is supported longer ([ADR-038],
  TS §6).
- **Alternatives we rejected, and why:**
  - Java 21: also LTS, but it lacks that fix ([ADR-038]).
  - Kotlin: a second language on top of Java and Python for the team, and Spring Modulith's
    documentation is Java-first (TS §6).
  - An all-Python backend: the team chose Java for familiarity, and the system of record is the larger
    part of the code ([ADR-002]).
  - One Java backend with OR-Tools' Java bindings: PyVRP and the research harness would still be Python,
    and the research solver would be tied to the backend's release cycle ([ADR-002]).
  - Node (JavaScript or TypeScript) for the backend: **No recorded reason.**
    `Open question — was a Node backend ever considered, and why was it not chosen?`
- **Version and when adopted:** Java 25, Eclipse Temurin (TS §21); `<java.version>25</java.version>` in
  the core's `pom.xml`, `25` in `.java-version`. Decided on 13 November ([ADR-038]); the code moved on
  22 November (#100). `mise.toml`, which [ADR-038] makes the single pin, is not in the tree yet
  (README, "Spring Modulith and mise are not in the tree yet"), so `.java-version` still pins it and CI
  reads that file (`ci.yml`).
- **ARD Table 4.1 said / what holds now:** the ARD said "Java 21, Spring Boot". Java 25 holds. The ARD
  was committed in its final form on 15 November (#87), two days after [ADR-038] was accepted, so its
  table was already behind that ADR when submitted. The deck's wording "two decisions changed what ARD
  Table 4.1 says" is right about the table, but only the jOOQ change happened after submission.
- **Licence and cost:** no licence is recorded for Temurin or the JDK. Free to use; no cost recorded.
- **Revisit when:** a plugin or library the build needs does not support JDK 25, then pin 21 until it
  does ([ADR-038]).
- **Questions Avi may ask:**
  - **Q:** Your ARD says Java 21. Why is the core on 25?
    **A:** [ADR-038] decided on 13 November that the core moves to Java 25, because virtual threads stop
    pinning their carrier in `synchronized` code from Java 24 and 25 is supported longer. The ARD table
    was not updated to say so; the code moved on 22 November and CI passes on 25.
  - **Q:** Why Java and not Kotlin or Node?
    **A:** Kotlin is recorded: it would be a second JVM language beside Java and Python, and Spring
    Modulith is documented Java-first (TS §6). Node has no recorded reason.
  - **Q:** Is a Java 25 build a risk?
    **A:** [ADR-038] listed it as unchecked on 13 November. The CI run of 28 November on commit
    `43f4d692` built and tested the core on 25 and passed (its CI log shows it). Plugins that stop supporting
    25 are the trigger to pin 21.

### Spring Boot and Spring Modulith

- **What it is:** Spring Boot is the Java framework that provides the web layer, configuration,
  persistence integration and, later, security. Spring Modulith is a library that verifies the boundaries
  between the modules of one application, delivers events between them through a database-backed
  registry, and supports tests that boot one module alone ([ADR-040], TS §6).
- **Where it appears in the deck:** on no slide. The ARD names "Spring Boot" and "a modular monolith with
  one module per business area" in Table 4.1; the notes of slide 8 say the core "holds every record".
- **What we use it for:** the core is one deployable with eight modules, one per bounded context
  (`access`, `fleet`, `orders`, `planning`, `liveops`, `messaging`, `reporting`, `audit`); Optimization
  is the Python service ([ADR-040], [ADR-002]). Spring MVC on virtual threads serves the contract's
  interfaces (TS §6). NFR-14 (one VM) and NFR-133 (CI) frame it.
- **Why we chose it:** one deployable keeps transactions local and operations simple on one VM; TS §1
  rule 1 says an option that needs a cluster, a broker or a second database loses. The framework is the
  team's strongest ([ADR-002]). Spring Boot 4.1 has open-source support until 31 July 2027, past the end
  of the project (TS §6). Modulith gives module verification, a JDBC event registry and module tests
  ([ADR-040], [ADR-064]).
- **Alternatives we rejected, and why:**
  - Quarkus or Micronaut: faster start-up and native images, which a long-running VM does not need, and
    nothing there matches Modulith, its event registry and Spring Security (TS §6).
  - A Maven multi-module build: compile-time boundaries, but nine modules of build configuration and no
    event registry ([ADR-040]).
  - ArchUnit alone: checks packages but has no event registry or module tests. It is still used, for the
    purity rules ([ADR-040]).
  - jMolecules' hexagonal rules: the same layering at the price of annotating every type ([ADR-040]).
  - One service per context (microservices): nine services on one VM and distributed transactions for no
    gain ([ADR-040], [ADR-002]).
  - Clean Architecture with interactors and presenters: more ceremony than ports and adapters
    ([ADR-040]).
- **Version and when adopted:** Spring Boot 4.1.2 (core `pom.xml`); 4.2.x planned for the January break
  (TS §6, §20). Spring Modulith 2.1 is decided for the Alpha (TS §6) but **is not a dependency yet**:
  `pom.xml` has ArchUnit 1.5.1 and no Modulith, and `architecture.md` says "Spring Modulith is not a
  dependency". Until it lands, 29 test files import ArchUnit and review checks module access
  (`src/backend/core/CLAUDE.md`).
- **ARD Table 4.1 said / what holds now:** "Java 21, Spring Boot ... a modular monolith with one module
  per business area". Spring Boot and the modular monolith hold. The ARD does not name Spring Modulith;
  [ADR-040] (13 November) decided it and it is still to come.
- **Licence and cost:** Spring is Apache-2.0 ([ADR-017], [ADR-074]). Spring Modulith's licence is not
  recorded ([ADR-040]: "the sources do not give the licence or maintenance status"). No cost.
- **Revisit when:** two modules change together in most pull requests (merge them); a module must scale
  or fail apart from the rest, or the single-VM requirement is lifted (split it); the January build
  cannot take Error Prone's compiler flags; `verify()` passes while a breach reaches review ([ADR-040]).
- **Questions Avi may ask:**
  - **Q:** What is a modular monolith, and why not microservices?
    **A:** One deployable made of modules with checked boundaries. Nine services on one VM would add
    distributed transactions for no gain ([ADR-040], [ADR-002]); a module can be split out later by
    changing adapters only.
  - **Q:** Who checks that modules do not reach into each other?
    **A:** Today ArchUnit rules and review. Spring Modulith's `verify()` is decided in [ADR-040] and is
    not in the build yet, so do not say it runs in CI.
  - **Q:** Is Spring Boot 4 too new?
    **A:** Boot 4.1 was chosen for its support window, to 31 July 2027 (TS §6). 4.2 waits for the January
    break so a `.0` release stays out of the weeks before the Alpha.

### JPA replacing jOOQ

- **What it is:** JPA (Jakarta Persistence) is Java's standard for mapping objects to database tables;
  Hibernate implements it and Spring Data JPA adds repository interfaces on top. jOOQ is a library that
  generates Java classes from the schema and builds typed SQL; a team using it writes its own mappers
  from rows to domain objects.
- **Where it appears in the deck:** slide 19 notes ("JPA replaced jOOQ (ADR-126, 23 November)").
- **What we use it for:** the core's persistence adapters. The persistence adapters and migrations V1 to
  V12 are in the tree (#244); slide 19 shows the database mapping and migrations as in progress. Hibernate writes the version check that optimistic locking
  needs (BR-76, [ADR-057]); Flyway alone changes the schema, and Hibernate only validates it
  (`ddl-auto=validate`, TS §6.3).
- **Why we chose it:** decided on 22 November, and its 16 points on 23 November ([ADR-126]). Hibernate
  writes the version check itself; there is no generated code, no code-generation plugin, no hand-written
  mapper and no second set of entity classes, because the domain classes carry their own mapping
  ([ADR-126]). The README calls Spring Data JPA the team's strongest stack ([ADR-126], Context).
- **Alternatives we rejected, and why:** all from [ADR-126] unless noted.
  - jOOQ ([ADR-041]'s choice): the version check and the mappers would be written by hand, and it needs a
    code-generation plugin.
  - JPA with a second set of entity classes: doubles the classes and adds a mapper per aggregate, which
    was why [ADR-041] turned JPA down.
  - Spring Data JDBC: it saves a changed collection by deleting and reinserting every child row, so every
    edit would rewrite a 200-stop plan.
  - MyBatis (SQL in XML, no compile-time checking) and `JdbcTemplate` (no type safety across the tables).
  - Not adopted, each with a trigger: Hibernate Envers, `@SoftDelete`, second-level caches, bytecode
    enhancement, JDBC batching, `ddl-auto` set to `create` or `update`.
- **Version and when adopted:** Hibernate 7.4.13, Spring Data JPA 4.1.2 and Jakarta Persistence 3.2.0,
  as Spring Boot 4.1.2 manages them (TS §21). Alpha. The history in one line: [ADR-007] (30 October)
  said JPA; [ADR-041] (13 November) said jOOQ with hand-written mappers; [ADR-126] (23 November) said
  JPA again, before any entity or persistence adapter existed. The core's `pom.xml` has declared
  `spring-boot-starter-data-jpa` since the first scaffold of 30 October and never declared jOOQ, so
  nothing was rewritten ([ADR-126], Context).
- **ARD Table 4.1 said / what holds now:** "PostgreSQL, Flyway migrations, jOOQ". PostgreSQL and Flyway
  hold; JPA replaces jOOQ. Table 4.1's reason ("one schema per module; versioned changes") still holds.
- **Licence and cost:** not recorded for Hibernate, Spring Data or jOOQ ([ADR-041]: "the sources do not
  state its licence"). No cost.
- **Revisit when:** Semester B's Reporting or Live Operations reads pile up as native SQL (add jOOQ for
  those reads only); a measured 200-stop plan shows JPA's child-row writes cost more than Spring Data
  JDBC's; an aggregate cannot be mapped with the listed annotations (a second set of entity classes for
  that aggregate) ([ADR-126]).
- **Questions Avi may ask:**
  - **Q:** You changed your persistence tool after submitting the ARD. Why, and what did it cost?
    **A:** Decided on 22 November, recorded on 23 November in [ADR-126]. It removed the hand-written
    version check, the mappers and the code generator. It cost nothing to undo because no jOOQ code was
    ever written; the `pom.xml` had JPA from the start.
  - **Q:** Does mapping annotations on the domain classes break your "pure domain" rule?
    **A:** It relaxes one rule on purpose. The domain still imports no Spring, I/O or transport type; the
    persistence annotations are the one exception [ADR-126] allows (`.claude/CLAUDE.md`). Architecture
    tests keep the rest.
  - **Q:** JPA is known for surprises. What are yours?
    **A:** [ADR-126] names them: native SQL is an unchecked string, a position constraint must be
    deferrable, a save with only child changes costs one more statement, and a new plan's 200 stops need
    about 400 statements (estimated, not measured). Adapter tests against a real PostgreSQL guard the
    Hibernate behaviours it relies on.

### PostgreSQL

- **What it is:** an open-source relational database. It is the system of record: one database
  (`dispatchflow`), one schema per module, changed only by Flyway migrations ([ADR-041]).
- **Where it appears in the deck:** slide 19 (the Database card, under In progress: "mapping and
  migrations"; notes: "just dev starts PostgreSQL, the core, the optimizer and the web app").
- **What we use it for:** every record. Real rules rely on its features: a partial unique index for one
  plan per date (BR-34, BR-38), `FOR UPDATE SKIP LOCKED` for the solve queue, advisory locks, `jsonb`, and
  two database roles so the application never owns a table (`dispatchflow_owner` runs Flyway; `app` runs
  the core, [ADR-145], TS §6.3). NFR-12 (a queued solve survives a restart) and NFR-165 (migrations tested
  against the last release's schema) depend on it.
- **Why we chose it:** the data is relational ([ADR-007]); partial indexes, `SKIP LOCKED`, advisory locks
  and `jsonb` carry real rules (TS §6); a job table is enough for the solve queue at this scale, so no
  broker is needed (TS §6, §23).
- **Alternatives we rejected, and why:**
  - MySQL: no partial indexes, which BR-34 and BR-38 rely on ([ADR-041], TS §6).
  - H2 in tests: its SQL behaves differently, so Testcontainers runs the real database ([ADR-014],
    [ADR-042]).
  - Liquibase: XML or YAML changelogs and rollbacks, which expand-then-contract migrations do not need
    ([ADR-007]).
  - Hibernate auto-DDL: leaves no record of what ran and no SQL file for a reviewer ([ADR-007]).
  - A document database: rejected in general because the data is relational ([ADR-007]). MongoDB is not
    named in any record.
  - One shared schema for all modules: ownership would not be checkable ([ADR-041]).
  - Redis, RabbitMQ, Kafka for the queue: one VM, no second service (TS §23).
- **Version and when adopted:** PostgreSQL 18; `postgres:18.7` in `compose.dev.yaml` and in
  `TestcontainersConfiguration`. PostgreSQL 19 was due on 19 November 2026; "don't switch during the
  project" (TS §21). Flyway comes with Spring Boot (TS §21). Alpha; V1 to V12 migrations are in the tree.
- **ARD Table 4.1 said / what holds now:** "PostgreSQL, Flyway migrations, jOOQ; relational data with real
  constraints; one schema per module; versioned changes to the schema". Everything holds except jOOQ
  (see [JPA replacing jOOQ](#jpa-replacing-jooq)).
- **Licence and cost:** PostgreSQL's licence is not recorded in the repository. Self-hosted on the VM, so
  its cost sits inside the hosting cap of ₪550 a month with VAT (NFR-52, [ADR-078]).
- **Data residency:** it runs on the VM in `il-central-1`, with backups to S3 in the same region (TS §15,
  [ADR-078], NFR-209). No outside service.
- **Revisit when:** a module is split out as a service (its schema moves to its own database); the first
  feature needs a spatial query (add PostGIS, Q-18); solve jobs outgrow a table used as a queue
  ([ADR-041], [ADR-007]).
- **Questions Avi may ask:**
  - **Q:** Why PostgreSQL and not MySQL or MongoDB?
    **A:** The data is relational, and two business rules (BR-34, one plan per date; BR-38, one
    re-optimization at a time) need partial unique indexes, which MySQL lacks ([ADR-041], TS §6). A document database was rejected
    because the data is relational ([ADR-007]).
  - **Q:** Why is the database also your job queue?
    **A:** One VM and no second service (NFR-14, TS §1 rule 1). A `solve_job` table claimed with
    `FOR UPDATE SKIP LOCKED` in two lanes covers it; RabbitMQ, Redis and Kafka each add a service
    (TS §6, §23).
  - **Q:** Why does the core not own its tables?
    **A:** An owner can always grant itself back whatever was revoked, so the owner role runs only the
    one-shot `migrate` step and the core connects as `app` with exact grants ([ADR-041], [ADR-145]).

### Python and FastAPI

- **What it is:** Python is the language; FastAPI is a web framework that validates requests and
  publishes the OpenAPI description; Uvicorn is its server; Pydantic holds its data models. Together they
  are the optimization service.
- **Where it appears in the deck:** slide 8 notes ("the optimization service solves, in Python with
  OR-Tools, behind one solver port").
- **What we use it for:** the optimizer hosts the solvers behind one `Solver` port, plus the validator and
  the objective ([ADR-002], [ADR-004]). Only the core calls it; it receives the whole problem in the
  request and reads no database ([ADR-002]). It serves `contracts/optimization-api/v1`. FR-17, FR-18,
  FR-19 and NFR-06 sit on it.
- **Why we chose it:** OR-Tools' documentation and ecosystem are richest in Python, PyVRP (the benchmark
  reference) is a Python library, and the research solver iterates on its own schedule apart from the
  backend ([ADR-002]). FastAPI gives async handlers for the pipe to the solver workers, validation and
  OpenAPI built in, and models generated from the contract (TS §7).
- **Alternatives we rejected, and why:**
  - One Java backend using OR-Tools' Java bindings, an all-Python backend, or Python embedded in the
    JVM: see [Java 25](#java-25) and [ADR-002] (an embedded runtime would not be the OpenAPI contract,
    and would tie the optimizer's release to the JVM's).
  - Flask: no async and no built-in validation. Litestar: similar features, smaller community. gRPC:
    [ADR-006] chose OpenAPI, and gRPC is harder to inspect with curl or Bruno (TS §7).
  - Python 3.15 (OR-Tools has no 3.15 wheels yet) and 3.13 (its bug-fix releases end about now) (TS §7).
  - Django: **No recorded reason.**
    `Open question — was Django considered for the optimizer, and why was FastAPI chosen over it?`
- **Version and when adopted:** Python 3.14 (`.python-version`, `requires-python`); `fastapi>=0.162.0`,
  `numpy>=2.5.4`, `uvicorn>=0.54.0` in `pyproject.toml`; baseline FastAPI 0.162.x and Pydantic 2.14.x
  (TS §21). Tooling: uv, ruff, mypy strict, pytest ([ADR-011]). Alpha; slide 19 shows the optimizer core
  (validator, objective, drop reasons) as in progress. The solver itself is not yet in the tree (see
  [OR-Tools](#or-tools)).
- **ARD Table 4.1 said / what holds now:** "Python, FastAPI, Google OR-Tools; OR-Tools' richest bindings;
  solver work proceeds apart from the backend". It holds unchanged.
- **Licence and cost:** FastAPI is MIT ([ADR-017]). Python's own licence is not recorded. No cost.
- **Revisit when:** Q-17 shows Python cannot reach enough search iterations in the time limit (revisit the
  language of the solver core, not the service boundary); the research solver is dropped (the Java
  bindings might remove a service and a language); a solver needs a different runtime ([ADR-002]).
- **Questions Avi may ask:**
  - **Q:** Why two languages for four people?
    **A:** [ADR-002] names the cost: two toolchains, two models of the routing problem kept in step only
    by the contract, and one more deployable. It accepts it because OR-Tools, PyVRP and the research
    work live in Python and the research solver changes without a backend release.
  - **Q:** What if Python is too slow for your own solver?
    **A:** That is Q-17, an open risk in [ADR-002] and [ADR-005]. Numba compiles the hot loop (TS §7); the
    stated fallback is a faster language for the solver core only, with the port and the boundary
    unchanged. The product does not wait for it because it runs on OR-Tools.
  - **Q:** What happens if the optimizer is down?
    **A:** A solve fails with a reason, and hand-overs and cancellations still complete with their routes
    marked "not yet checked" until it returns; publishing refuses ([ADR-058], TS §6.4).

### OR-Tools

- **What it is:** Google's open-source optimization toolkit. Its Routing library solves vehicle routing
  problems with time windows and capacities using local search (guided local search is the default
  metaheuristic). It is "the solver the product runs on" ([ADR-005]). The problem class is explained in
  [VRPTW and NP-hard](#vrptw-and-np-hard).
- **Where it appears in the deck:** slides 6 (the "Solver vs. OR-Tools" column; the notes call OR-Tools "the engine inside our
  product"), 8, 16 (R5 "OR-Tools runs the product"), 18 ("OR-Tools solve,
  45 s, validated"), 26 and 27 (#134, "OR-Tools daily solve").
- **What we use it for:** the default solver for every daily solve and re-optimization (FR-20). The model
  is a time dimension, two capacity dimensions (weight and volume), disjunctions with priority-based drop
  penalties (BR-54), a fixed vehicle cost (FR-21) and guided local search. Warm start for
  re-optimization goes through `ReadAssignmentFromRoutes` (FR-280, TS §7). Every result is judged by the
  separate validator, never by the solver ([ADR-004], [ADR-044]).
- **Why we chose it:** OR-Tools is mature, and a student team is unlikely to beat it on static VRPTW in
  one year; if the product depended on an unfinished solver of ours, the project's requirements,
  architecture and testing would all be at risk ([ADR-005]). Every DispatchFlow rule maps to a standard
  construct, warm start is built in, and it is free; registered matrices measured about 4.5 times faster
  than Python callbacks (TS §7; the measurement is in the retired implementation plan, not re-checked for
  this guide, so treat the figure as TS's claim).
- **Alternatives we rejected, and why:**
  - OR-Tools only, with no solver of our own: removes the research component ([ADR-005]).
  - Only our own solver, with OR-Tools as a benchmark: the demo and the pilot would depend on the least
    predictable component ([ADR-005], [ADR-004]).
  - Our solver first, then OR-Tools: it puts the riskiest work before the first working system
    ([ADR-005]).
  - VROOM: fast C++ with OSRM built in, but its time windows are hard constraints and its objective has
    no terms for re-optimization stability or priority-weighted drops (TS §7).
  - PyVRP in the product: FR-286 keeps it as the study's reference solver only (TS §7).
  - Timefold: Java, outside the Python research stack and its validator (TS §7).
  - Hexaly or Gurobi: commercial licences (TS §7).
  - jsprit: **No recorded reason.**
    `Open question — was jsprit (or another Java VRP library) considered, and why not?`
- **Version and when adopted:** OR-Tools 9.15.6755, pinned exactly (TS §21). **Not in the tree yet:** the
  optimizer's `pyproject.toml` and `uv.lock` do not list `ortools`, and the adapter folder
  `adapters/outbound/solvers/ortools/` holds one docstring (declared ahead, [ADR-130]). #134, the
  OR-Tools daily solve, is on the Gantt (slide 27); slide 19 says no planning feature runs end to end
  yet, which is the Alpha. Phase 1 of [ADR-005] builds the working system on OR-Tools first.
- **ARD Table 4.1 said / what holds now:** "Python, FastAPI, Google OR-Tools". It holds. The ARD gives
  the solve limit as 5 to 45 s; NFR-06 has allowed 5 to 60 s since its first version, so the ARD
  narrowed it (see [Changed since the ARD](#changed-since-the-ard)). The default is 45 s in both
  (FR-19).
- **Licence and cost:** Apache-2.0 ([ADR-017], [ADR-074]). Free.
- **Revisit when:** our solver meets NFR-25 on the pilot's real days and beats warm-started OR-Tools at
  the shorter limits (consider making it the default for re-optimization only); warm-started OR-Tools
  matches ours at every limit in the study (move the research focus to route stability); Q-17 shows
  Python cannot reach enough iterations ([ADR-005]).
- **Questions Avi may ask:**
  - **Q:** If OR-Tools solves the problem, where is your research?
    **A:** Our own solver (Clarke-Wright construction plus ALNS) is a measured research track aimed at
    re-optimization, where a repair search may beat a fresh one. Beating OR-Tools on static instances is
    a non-goal; the target is within 5% on the Solomon benchmarks at 60 s (NFR-24), and a miss is a
    result we report, not a failed release ([ADR-005], slide 7 notes).
  - **Q:** Is OR-Tools running in your code today?
    **A:** No. The optimizer has the validator, the objective and the drop reasons; the OR-Tools adapter
    is the next ticket (#134). The Alpha's claim is that this solve works end to end by January.
  - **Q:** What if OR-Tools cannot solve 200 stops in 45 seconds?
    **A:** R5 and slide 26 treat a slow solver of ours as the risk; for OR-Tools the criterion is a
    synthetic day of 200 stops and 15 vehicles inside the 45 s limit (Alpha criterion 3, #135). Solves
    are anytime searches, so the limit returns the best plan found so far (FR-19).
  - **Q:** Why not a commercial solver?
    **A:** Hexaly and Gurobi carry commercial licences (TS §7), and TS §1 rule 6 asks for free or open
    source. OR-Tools already maps every rule to a standard construct.

### OSRM and OpenStreetMap

- **What it is:** OpenStreetMap (OSM) is a community map of the world's roads. OSRM, the Open Source
  Routing Machine, is a routing engine that loads an OSM extract and answers two questions fast: a `table`
  of travel times between many points, and a `route` with the road geometry (TS §9). Geofabrik publishes
  the Israel and Palestine extract we load.
- **Where it appears in the deck:** slides 4 ("OpenStreetMap + OSRM: Israel road network, travel times"),
  8 ("Travel times (OSRM)"), 16 (notes, R7: routing "open source on our own server"), 18 and 27
  (#136).
- **What we use it for:** the travel-time matrix the solver plans on (NFR-57: built within 5 s) and the
  route shapes drawn on the map (FR-24). OSRM gives base durations only; the Python `TravelTimeModel`
  applies the three time-of-day factors (morning peak, evening peak, off-peak: 1.3, 1.3, 1.0 as
  estimates, FR-321) and the buffer ([ADR-048]). There is no live traffic ([ADR-048]). Each plan stores
  the matrix it was solved with ([ADR-052]).
- **Why we chose it:** free and self-hosted (ARD Table 4.1). TS §9: the fastest open-source matrix
  queries, "a 216-point table in well under NFR-57's 5 s", and the one extract also gives the service
  area.
- **Alternatives we rejected, and why:**
  - Valhalla: time-dependent and truck costing, but slower matrices; reconsider only if vehicle-type road
    limits (FR-118) are built (TS §9, [ADR-048]).
  - GraphHopper: its fast matrix is part of the paid service, not the open-source engine (TS §9).
  - Hosted matrix APIs (Google, Mapbox, HERE): priced per element, about 47,000 per solve, and the data
    leaves Israel (TS §9, [ADR-048]).
  - Commercial road data: licences, and no better coverage of Israeli streets for this use (TS §9).
- **Version and when adopted:** OSRM 26.x (26.7 latest), car profile, contraction hierarchies, with
  `--max-table-size` raised above its default of 100 (TS §9). Alpha, milestone M3 (23 to 29 November,
  roadmap). **Not in `just dev` yet:** `compose.dev.yaml` lists OSRM (#168) as "still to join". In the
  Alpha the extract is the Be'er Sheva clip (TS §9, [ADR-139]). The road data is refreshed monthly, and the
  team is told past 60 days (NFR-129).
- **ARD Table 4.1 said / what holds now:** "OSRM on the OpenStreetMap Israel extract; free, self-hosted
  travel times". It holds.
- **Licence and cost:** OSRM is BSD-2-Clause ([ADR-017], [ADR-074]). The licence of the OSM data is not
  recorded in the repository; NFR-18 only requires "the attribution its licence requires" on every map
  built on it. Inferred, from general knowledge and not checked here: ODbL. Free.
- **Data residency:** OSRM runs on the VM; the only download is the public extract, so no company data
  goes to an outside service (TS §13).
- **Revisit when:** vehicle-type road limits (FR-118) are built (consider Valhalla); the measured memory of
  OSRM, the core, the optimizer and monitoring does not fit the 16 GB VM ([ADR-078]); the company asks for
  live traffic (the non-goal reopens, [ADR-048]).
- **Questions Avi may ask:**
  - **Q:** Why not Google Maps for routing?
    **A:** Per-element pricing of about 47,000 elements per solve, and company data would leave Israel
    ([ADR-048], TS §9, NFR-209).
  - **Q:** Arrival times in rush hour will be wrong without live traffic. What do you do?
    **A:** Three time-of-day buckets (07:00 to 09:30, 15:30 to 18:30 and off-peak) plus a buffer that
    starts at 10%, calibrated from real arrivals (R4, [ADR-048], FR-321). The factors are estimates, not
    measurements, and re-optimization absorbs drift. Live traffic is a non-goal until a company asks.
    Slides 16 and 26 say "Hourly travel times plus a buffer"; the ARD's R4 and FR-321 say time of day in
    three buckets, so say "by time of day", not "hourly".
  - **Q:** Have you measured the 216-point matrix in under 5 seconds?
    **A:** Not in this repository: OSRM is not in the stack yet, and M3's acceptance test is the
    measurement (roadmap). TS §9 states it without a source.
    `Open question — where does TS §9's "well under 5 s" for a 216-point table come from?`

### GovMap

- **What it is:** Israel's national map service, run by MAPI (the Israel Mapping Center, in Hebrew מרכז
  למיפוי ישראל, as the terms name it in #153). Its search turns a Hebrew address into coordinates and says
  how well it matched. Geocoding is the step "address to coordinates" that FR-12 requires.
- **Where it appears in the deck:** slides 4, 8, 16 (R3; notes, R7: lookups cached and held to 1,000 a day), 19 (notes), 26, 27 (#130, #132) and 29
  (the open question). Alpha criterion 4 is in ARD §5.2; no slide repeats it.
- **What we use it for:** geocoding every customer address, Hebrew included (FR-12), behind the `Geocoder`
  port in the orders module. Doubtful matches are flagged, never blocking a solve (FR-63, FR-216); a
  location placed by hand wins (FR-14, BR-13); lookups are held to 1,000 a day (NFR-135); a lookup that
  fails is retried every 15 minutes for 24 hours (FR-64). The Alpha demo runs with
  `DISPATCHFLOW_GOVMAP_MODE=real`; every other run, including CI, uses a WireMock fake ([ADR-139]).
- **Why we chose it:** the ARD says "Israel's national map service". [ADR-085] records it was decided on
  13 November and says: "No reason was given for preferring GovMap to Nominatim." What the records do
  give is why the big providers lost: their terms (see below). **No recorded reason** beyond that.
  `Open question — why GovMap first rather than self-hosted Nominatim? (Match quality for Hebrew,
  being the national service, or only the terms of the big providers?)`
- **Alternatives we rejected, and why:**
  - Google Geocoding API: its terms forbid showing results on a non-Google map and cap cached coordinates
    at 30 days; results would also leave Israel ([ADR-085], TS §9, §23).
  - Mapbox: standard results must appear on a Mapbox map and cannot be stored. HERE: storage limited to
    30 days without a paid licence ([ADR-085]).
  - Self-hosted Nominatim: not chosen first because it needs a container and about 2 GB of the VM; it
    stays the fallback ([ADR-085]). See [Nominatim](#nominatim).
  - Checked on 27 November (#153 thread): Photon (same OSM data, adds suggestions), Pelias (too much for
    one country), open government address data (none found), and the public nominatim.openstreetmap.org
    (its policy bans bulk use and personal data).
  - Choosing by a head-to-head test: dropped; the accuracy test now measures GovMap alone ([ADR-085]).
- **Version and when adopted:** the tech stack first placed geocoding in Semester B (TS §20 as written
  before [ADR-139]). Decided on 23 November and accepted on 25 November, [ADR-139] brought it into the
  Alpha, as the ARD's §5.2 promises (FR-12, FR-63, FR-14; success criterion 4; R3). Roadmap M2
  (23 November to 6 December); tickets #165 (adapter), #153 (terms) and #132 (the 100-address test).
- **What the terms say (#153, read on 27 November):**
  - Storing coordinates, caching, and showing them on our own map: not without MAPI's prior written
    approval. The terms also ban building databases from the site's content and mixing it with other
    sources.
  - The API runs only in a browser, with a key bound to an approved domain; `localhost` is refused.
  - Price: free today, no published rate limits (so 1,000 a day is unconfirmed), and MAPI may charge.
  - Coordinates come in the Israeli grid (ITM, EPSG:2039), not WGS 84. A result code of 1 is one exact
    result, 2 is partial or a single similar result, 3 is several or none. Hebrew works; Arabic is not
    documented.
  - Where it processes addresses is not stated officially. An integrator's post says the new GovMap runs
    on the government cloud in AWS's Israel region.
  - "Two of the Revisit-when triggers in ADR-085 and ADR-139 fire" (#153). R3's early warning has fired
    (slide 16 notes). The deck says the team asked GovMap on 27 November (slide 26). #153 records that MAPI
    was asked in writing on 27 November, through its support form, and what was asked; **no answer is recorded yet**.
- **ARD Table 4.1 said / what holds now:** "GovMap; self-hosted Nominatim as the fallback: Israel's
  national map service; the fallback sits behind the same interface if GovMap's terms forbid storing or
  showing its coordinates". The design holds, and the condition for the fallback has now been met on the
  face of the terms. ARD §4.2.1 said "GovMap's price and request limits are still to be checked": price is
  now known (free today), limits are unpublished.
- **Licence and cost:** terms of use, not a software licence (see above). Free today; MAPI may charge or
  attach a payment to its approval.
- **Data residency:** GovMap receives the normalized address text (at most 200 characters) and the team's
  token, never a name or phone (`data-inventory.md`). TS §13 and [ADR-139] record it as held in Israel,
  so no NFR-262 exception; but `data-inventory.md` says "not yet verified (#153)" and #153 says Israel is
  not officially stated. Until legal advice (Q-42) and NFR-148 are settled, only synthetic and public
  addresses go to GovMap ([ADR-139]).
- **Revisit when:** the terms forbid storing or showing coordinates (run Nominatim behind the port, new
  ADR); the API only works through a browser (the token, the data flow and the web app's content security
  policy change, new ADR); GovMap holds the addresses outside Israel (an NFR-262 exception or the
  fallback); the mentor removes geocoding from the Alpha on 1 December (a new ADR supersedes [ADR-139]);
  the 100-address run shows GovMap missing addresses Nominatim would place ([ADR-085], [ADR-139]).
- **Questions Avi may ask:**
  - **Q:** GovMap's terms forbid storing and showing its results. Why is it still in your Alpha?
    **A:** [ADR-139] brought it in because ARD §5.2 promises addresses to coordinates, the flagged address
    in the demo and criterion 4. The terms check ran on 27 November and fired the revisit triggers, so
    we asked MAPI for written approval. If it refuses, Nominatim replaces it behind the same port, and
    that is the question on slide 29.
  - **Q:** Why not Google?
    **A:** Its terms forbid showing results on a non-Google map and cap cached coordinates at 30 days, and
    results leave Israel ([ADR-085], NFR-209).
  - **Q:** The API only works from a browser with an approved domain. How does a server-side adapter on a
    laptop call it?
    **A:** It cannot without MAPI's approval: #153 lists a server-to-server key as the first thing to ask
    for. That is why the demo's fallback is the WireMock fake ([ADR-139], *Revisit when*).
    `Open question — has MAPI answered, and can the Alpha demo reach the real GovMap from a laptop?`
    (The core's `orders/adapter/out/govmap` folder holds only a `package-info.java` today; ticket #165 builds it.)
  - **Q:** Is GovMap good enough for Hebrew?
    **A:** Unmeasured. The 100-address Be'er Sheva test (#132, criterion 4) reports GovMap's match rate.
    The only measured number is for the fallback: Nominatim found 81% of 992 bank-branch addresses (see
    [Nominatim](#nominatim)).

### Nominatim

- **What it is:** a geocoder that runs on OpenStreetMap data and that we host ourselves. Photon is a
  separate server built on Nominatim's data that adds suggestions while typing (#153).
- **Where it appears in the deck:** slides 4 ("Nominatim as the fallback"), 16 (R3; notes, R7: the fallback geocoder "open source on our
  own server"), 26 and 29.
- **What we use it for:** the fallback behind the same `Geocoder` port if GovMap's terms fail; without
  that failure no Nominatim container runs ([ADR-085]). The adapter must check that a result lies in the
  requested city and flag street-level matches (slide 26 notes).
- **Why we chose it:** it is self-hosted, so addresses stay on our VM in Israel and no provider's storage
  limit applies ([ADR-085], TS §13). It takes about 2 GB of the VM's 16 GB (an estimate, [ADR-085]).
- **Evidence (the test of 27 November, #153 thread):** `mediagis/nominatim:5.3` and Geofabrik's 116 MB
  Israel extract, on a laptop. The addresses were the Bank of Israel's open list of branches, cleaned to
  street and first house number; public business addresses only.

  | | All Israel (992 addresses) | Be'er Sheva (29) |
  |---|---|---|
  | Found | 81% | 26 of 29 |
  | Matched the building | 43%, median error 33 m | 5 of 29 |
  | Matched only the street | 37.5%, median error 363 m | 21 of 29 |
  | Within 100 m / 300 m | 36% / 56% | 14% / 41% |

  Raw text found only 49%. The import took about 17 minutes; memory peaked near 3.1 GB and sat at 2.0 GB
  idle; the database takes 3.8 GB on disk; a lookup took 42 ms at the median. Two warnings: some
  confident answers land in the wrong city (`שדרות הרצל 106, ירושלים` came back in Ashdod, 51 km away),
  and bank branches sit on main streets, so residential addresses will probably do worse.
- **Alternatives we rejected, and why:** the same list as under [GovMap](#govmap): Photon, Pelias, the
  public instance, Google, Mapbox, HERE. Why GovMap was tried before Nominatim has no recorded reason
  (see GovMap).
- **Version and when adopted:** `mediagis/nominatim:5.3` was used for the test only; it is not pinned or
  declared in `compose.dev.yaml`. It runs only if GovMap fails ([ADR-085]); then "one adapter and one
  container" change ([ADR-085], Consequences).
- **ARD Table 4.1 said / what holds now:** "self-hosted Nominatim as the fallback". Unchanged.
- **Licence and cost:** GPL ("GPL and AGPL services ... Nominatim only as GovMap's fallback"), run as an
  unmodified, separate container and never linked into our code ([ADR-074], TS §18). The exact GPL
  version is not recorded. Cost: about 2 GB of VM memory, no licence fee.
- **Data residency:** it runs on the VM in Israel, so no outside service is involved (TS §13).
- **Revisit when:** GovMap fails its terms or its limits (it then takes over); the 100-address run shows
  Nominatim would place addresses GovMap misses; the fallback has to be modified, which ends the GPL
  exception ([ADR-085], [ADR-074]).
- **Questions Avi may ask:**
  - **Q:** Is the fallback good enough?
    **A:** It found 81% of 992 addresses, 43% at the building with a median error of 33 m; 37.5% matched
    only the street, with a median error of 363 m. Because [ADR-085] counts a street match as exact,
    about a third would be hundreds of metres off with no flag, so the adapter must check the city and
    flag street-level matches (#153).
  - **Q:** Is a GPL service a problem for a proprietary licence?
    **A:** [ADR-074] allows GPL and AGPL software only as an unmodified, separate container, never linked
    into the core or the optimizer.
  - **Q:** Why does the test use bank branches?
    **A:** They are public business addresses with published coordinates, so no customer data is used.
    The same 992 addresses are meant to run through GovMap once it grants access, for a direct
    comparison (#153).

### Protomaps and MapLibre

- **What it is:** MapLibre GL JS is an open-source map renderer that draws vector tiles in the browser
  with WebGL; its React Native sibling draws them on phones. Protomaps supplies a basemap built from OSM
  data as one PMTiles file, which a plain web server serves with range requests, so there is no tile
  server ([ADR-084], TS §9).
- **Where it appears in the deck:** slide 4 ("Map tiles: Protomaps, served by us"), slide 16 notes (R7: the map tiles
  "open source on our own server") and slide 20 notes ("Stack: React, Mantine, MapLibre with self-hosted
  map tiles").
- **What we use it for:** the dispatcher's map: routes drawn along the road network (FR-24) and a location
  dragged into place (FR-14), at 30 frames a second with 200 stops and 15 routes (NFR-109). Both apps share
  one style and one set of route colours in `@dispatchflow/map-style` (FR-148, FR-240). Labels use Hebrew
  (`name:he`) through MapLibre's right-to-left text plugin. Caddy serves the tiles (the `tiles` service
  in `compose.dev.yaml`). OSM attribution is shown (NFR-18).
- **Why we chose it:** one style in both apps, no tile vendor, and map requests stay in Israel
  (ARD Table 4.1; [ADR-084]). WebGL holds the frame rate at 200 stops; draggable markers; the same vector
  style on the phone (TS §9).
- **Alternatives we rejected, and why:** all from [ADR-084] and TS §9.
  - Leaflet: DOM markers struggle at 200 stops and 15 routes, and it cannot render the vector style.
  - OpenLayers: capable, but no React Native counterpart, so two map stacks.
  - Mapbox GL JS: a proprietary licence and access tokens.
  - Google Maps: terms, and data leaving Israel.
  - `react-native-maps`: platform map SDKs with a different look and no vector style.
  - OpenMapTiles with `tileserver-gl`: another running service.
  - Hosted tiles (MapTiler, Stadia): a vendor, usage limits, and requests leaving Israel.
- **Version and when adopted:** MapLibre GL JS 6 through react-map-gl 8 for the web;
  `@maplibre/maplibre-react-native` 11.5 for the phone (Semester B, M10); Expo Go cannot load MapLibre, so
  the phone app uses development builds (TS §9, §21, [ADR-084]). **The web app's map is not built yet:**
  `src/frontend/web/package.json` has no `maplibre-gl` or `react-map-gl`; #128 (the map) and #133 (route
  lines) are on the Gantt (slide 27). What is done is the tiles: `just data` cuts Be'er Sheva's tiles
  from Protomaps build 20260811 (basemap 4.15.1) with the `pmtiles` CLI, pinned by SHA-256 ([ADR-158]).
- **ARD Table 4.1 said / what holds now:** "MapLibre in both apps; Protomaps tiles of Israel, served from
  our server". It holds, with one amendment: [ADR-084] planned a monthly rebuild; [ADR-158] (28 November)
  pins one build for the Alpha because Protomaps deletes daily builds after about a week. The pinned
  build is 109 days old on 28 November, past NFR-129's 60 days, and the Alpha accepts that until it passes
  120 days ([ADR-158]). The Alpha tiles cover Be'er Sheva only; the product covers all of Israel.
- **Licence and cost:** the licences of MapLibre and Protomaps are not recorded; TS records only that
  Mapbox GL JS is proprietary. No fee. The tiles are one static file on the VM's disk; its size is not
  stated ([ADR-084]).
- **Data residency:** no request leaves Israel. Tiles, fonts and sprites are served from our own host
  (TS §9, §10); the build step downloads public tiles and fonts, never company data.
- **Revisit when:** NFR-109 is missed at 200 stops and 15 routes; Hebrew labels render wrongly on real
  phones; MapLibre's React Native package cannot follow an Expo upgrade; Caddy serving the file shows up
  as slow loads in the pilot ([ADR-084]); the monthly refresh is built; Protomaps keeps a newer version's
  last build; or the pinned build passes 120 days ([ADR-158]).
- **Questions Avi may ask:**
  - **Q:** Why not Google Maps or Mapbox?
    **A:** Their terms tie results to their own maps, they limit storage, and the requests leave Israel;
    Mapbox GL JS is also proprietary ([ADR-084], TS §9). Self-hosted tiles need no vendor and add no row
    to the data inventory.
  - **Q:** Does the web app show a map today?
    **A:** No. The tiles are served by `just dev`; the map component is ticket #128, planned inside the
    Alpha. Slide 20 is a design mockup.
  - **Q:** Your tiles are four months old. Is that a problem?
    **A:** Not for the Alpha, which runs on synthetic data. [ADR-158] accepts tiles older than 60 days
    until the pin passes 120; routing uses OSRM's road data, not the tiles.
  - **Q:** Can it hold 30 frames a second?
    **A:** Not measured yet on either app ([ADR-084], *Hard*). NFR-181 defines how: 200 stops, 15 routes,
    p95, on a mid-range laptop and a mid-range Android phone.

### Waze and Google Maps

- **What it is:** two navigation apps on the driver's phone. DispatchFlow gives turn-by-turn navigation
  no code of its own: the Navigate button opens one of them on a stop (FR-28).
- **Where it appears in the deck:** slide 4 ("Waze / Google Maps: navigation hand-off"), slide 6
  (notes only: Google Maps takes at most 9 stops and Waze one stop, so they are not similar systems and
  are not on the slide) and slide 13 (UC-08, step 3,
  "Navigate: Waze or Google Maps").
- **What we use it for:** one Navigate button per stop (FR-28). It sends the stop's stored coordinates, so
  a corrected location is honoured (FR-325), and only the coordinates, never a name, phone or address
  text (NFR-271). The links are `https://waze.com/ul?ll={lat},{lon}&navigate=yes` and
  `https://www.google.com/maps/dir/?api=1&destination={lat},{lon}` (TS §11).
- **Why we chose it:** drivers already use them, and links need no SDK (TS §11). The ARD: "DispatchFlow
  only hands a stop's destination to them".
- **Alternatives we rejected, and why:** turn-by-turn navigation inside the app: "a large build for what
  Waze already does" (TS §11). Google Maps Platform as a routing or geocoding service is rejected
  elsewhere; see [OSRM](#osrm-and-openstreetmap) and [GovMap](#govmap). A driver with neither app:
  **No recorded reason** or fallback. `Open question — what does a driver see if neither Waze nor
  Google Maps is installed?`
- **Version and when adopted:** Semester B with the phone app (M10; TS §11). Not in the Alpha: slide 24's
  driver screens run in a phone browser, online only.
- **ARD Table 4.1 said / what holds now:** Table 4.1 does not list it; ARD §2 names the navigation app as
  an actor and NFR-209 lists the hand-off among the accepted exceptions. It holds.
- **Licence and cost:** none recorded; deep links, no SDK (TS §11).
- **Data residency:** an accepted exception to "hosted in Israel", the fourth in NFR-262 ([ADR-077]). The
  link carries coordinates only and opens only on the driver's tap. Once the map app is open it receives
  the driver's live position while they navigate; that is the map app's own use of the phone's location,
  and part of the exception. Legal advice (Q-42) checks it before the pilot handles real data.
- **Revisit when:** legal advice says the coordinates may not leave Israel; the company refuses the
  exception ([ADR-077]).
- **Questions Avi may ask:**
  - **Q:** You say data stays in Israel. Is handing a stop to Google Maps not a leak?
    **A:** It is a declared exception ([ADR-077], NFR-262): coordinates only, on the driver's tap, no name,
    phone or address text, listed in the data inventory (NFR-217). The legal advice of Q-42 checks it
    before real data.
  - **Q:** Why not navigate inside your app?
    **A:** It is a large build for what drivers already have (TS §11).
  - **Q:** Does the Alpha have Navigate?
    **A:** No. Navigate belongs to the phone app in Semester B; the Alpha's driver screens are a browser
    flow with a signature as proof (slide 24 notes).

### Push notifications

- **What it is:** a message that Apple (APNs) or Google (FCM) delivers to a phone even when the app is
  closed. DispatchFlow sends through Expo's push service, which forwards to APNs and FCM ([ADR-083],
  TS §11).
- **Where it appears in the deck:** slide 4 ("Phone notifications: route alerts"; notes: "the phone's
  notification service delivers alerts"), slide 18 (Version 1.0), slide 24 notes and slide 28. The deck
  never names Expo; the repository does.
- **What we use it for:** a route changed (FR-71), and the alerts of Admins and Dispatchers while the app
  is in the background ([ADR-083]). A push says only that something changed, with no personal data, for
  any role (NFR-218); the app fetches the details with its own token. Expo accepts sends only with our
  access token (NFR-264). Online readers get the event stream instead: the web app reads server-sent
  events ([ADR-026]). Target: alerts reach an online reader within 30 s and an offline phone within 60 s
  of reconnecting, p95 (NFR-180).
- **Why we chose it:** a backgrounded app has no open connection, so only a push can reach it; Expo's
  service is one API for APNs and FCM (TS §11, [ADR-026]).
- **Alternatives we rejected, and why:**
  - FCM and APNs directly: two providers to configure, and it would not avoid the exception because both
    are outside Israel ([ADR-077], TS §11).
  - WebSockets: the upward direction would stay unused, reconnect and heartbeat handling would be ours,
    and OpenAPI cannot describe the messages ([ADR-026]).
  - Polling only: a backgrounded app receives nothing, which breaks FR-71 ([ADR-026], [ADR-083]).
  - Event stream only, or push only, for Admins and Dispatchers: one leaves a backgrounded app blind, the
    other ties NFR-180 to a service we do not run ([ADR-083]).
  - A push carrying the alert's text: NFR-218 forbids personal data in a push ([ADR-083]).
- **Version and when adopted:** `expo-notifications` on Expo SDK 58, Semester B, M10 (roadmap). **Not in
  the Alpha** (slide 18, slide 24 notes). The core port `PushNotifier` calls the Expo Push API and has a
  fake in tests (TS §6.4).
- **ARD Table 4.1 said / what holds now:** "Server-sent events to the web app; push notifications to the
  phone app: updates without reloading; alerts reach a phone app in the background". It holds. The ARD
  says only "phone notification service"; the repository names Expo.
- **Licence and cost:** a service, not recorded as a licence; "the exceptions cost nothing" ([ADR-077]).
- **Data residency:** an accepted exception (NFR-262, [ADR-077]): Expo, APNs and FCM are outside Israel
  and receive push tokens and the "something changed" message. Tokens are removed at sign-out, at
  revocation and when Expo reports the device gone. Whether the law treats a push token as personal data
  is not recorded; the advice of Q-42 decides.
- **Revisit when:** a client must send many messages a second over one connection; Expo misses NFR-180 in
  the pilot or its terms stop fitting; legal advice says tokens may not leave Israel; a feature needs more
  than "something changed" in a payload ([ADR-026], [ADR-077], [ADR-083]).
- **Questions Avi may ask:**
  - **Q:** Does a notification contain customer data?
    **A:** No. It says only that something changed; the app fetches the details with its own token
    (NFR-218, [ADR-083]).
  - **Q:** Your data stays in Israel, but push goes through Expo, Apple and Google?
    **A:** It is one of four accepted exceptions: push tokens and "something changed" only
    ([ADR-077], NFR-262).
  - **Q:** What if the push never arrives?
    **A:** The alert waits in the alert list and shows when the app opens; an offline phone shows waiting
    alerts within 60 s of reconnecting ([ADR-083], NFR-180).
  - **Q:** Is push in the Alpha?
    **A:** No. It comes with the phone app in Semester B (slide 18).

### Email sender

- **What it is:** the service that sends the system's emails. The decision is Amazon SES in the Tel Aviv
  region (`il-central-1`) ([ADR-078]); Mailpit catches email in development and tests (TS §6.4).
- **Where it appears in the deck:** slide 4 ("Email sender: set-password links") and slide 9 (UC-01 and
  UC-02, "with the email sender").
- **What we use it for:** account emails: a new user's set-password link, which works once, expires after
  72 hours and allows nothing except setting a password (FR-294), and recovery links. Emails that carry a
  link token have link and open tracking off (NFR-223). The core calls it through the `EmailSender` port
  with the AWS SDK v2, authenticated by the VM's IAM role (TS §6).
- **Why we chose it:** SES runs in the same region as the VM, so email stays in Israel without a second
  provider ([ADR-078], TS §15, NFR-209).
- **Alternatives we rejected, and why:**
  - SMTP to SES: needs SMTP credentials to store and rotate (TS §6).
  - SendGrid or Mailgun: data leaves Israel (TS §6).
  - Azure Israel Central or Google Cloud `me-west1`: also in Israel, but email would need a separate
    provider ([ADR-078]).
- **Version and when adopted:** before the pilot (TS §6, §20: "Pilot (Mailpit before)"). In the Alpha no
  email is sent: `compose.dev.yaml` says Mailpit joins "with the first ticket that sends an email".
- **ARD Table 4.1 said / what holds now:** "Amazon SES, Tel Aviv region: set-password and recovery links
  are sent from Israel". It holds. The ARD's hosting estimate has moved: §4.2.1 priced one t3a.large server (2 vCPU, 8 GB) at
  about ₪275 a month with VAT; [ADR-078] sizes it at t3a.xlarge (4 vCPU, 16 GB), estimated at ₪520 to ₪530
  with VAT (TS §15), still under the ₪550 cap that covers the server, disk, backups and email.
- **Licence and cost:** a service. Email's cost is "not itemised" and sits inside the hosting cap of ₪550
  a month with VAT (NFR-52, [ADR-078]).
- **Data residency:** users' email addresses and link tokens stay in Israel (SES in `il-central-1`,
  TS §13).
- **Revisit when:** a pilot month's bill passes the ₪550 cap, or a requirement drops Israeli hosting
  ([ADR-078]). No trigger is recorded for SES alone.
- **Questions Avi may ask:**
  - **Q:** The email sender is on the context diagram. Does the Alpha send email?
    **A:** No. UC-01 and UC-02 name it because set-password links are how accounts get access; real email
    waits for the pilot, and Mailpit stands in until then (TS §6, `compose.dev.yaml`).
  - **Q:** Is a link in an email safe?
    **A:** Link tokens are 256-bit random values stored as hashes, work once and expire in 72 hours
    (TS §6, FR-294, NFR-211); tracking is off (NFR-223).
  - **Q:** Why not an email service you already know?
    **A:** Anything outside Israel needs an NFR-209 exception, and SES in `il-central-1` needs none
    ([ADR-078]).

### SMS provider

- **What it is:** an Israeli company that sends text messages for us from a two-way virtual number, so a
  recipient's reply (a rating, a comment, STOP) comes back to DispatchFlow ([ADR-031]).
- **Where it appears in the deck:** slides 4 ("new"), 5, 8, 9 (UC-14), 14, 16 (R7, "Costs: SMS, hosting, services"), 18, 26 and 28.
- **What we use it for:** messages to the recipient: out for delivery, arriving in 15 minutes, a delay,
  drop or cancel, a rating request, and their replies (FR-49, FR-351 to FR-363, UC-14). Messages are off
  until an Admin turns them on (FR-350); the rating question has its own switch, off until legal advice
  (FR-375, Q-95); STOP stops everything (FR-363). The core's `SmsGateway` port has an adapter for the
  provider and a fake everywhere except production, which alone holds the credential (NFR-206); the
  provider's calls are accepted only with its signature or secret (NFR-192). At most 1,000 messages a day
  (NFR-196).
- **Why we chose it:** decided on 10 November after the mentor's request ([ADR-031]). SMS reaches every
  phone, is set up in days and needs no Meta review. A sender shown as a name cannot receive replies,
  and the rating needs replies. One message holds 70 Hebrew characters in Unicode, so wording is fixed and
  short.
- **Alternatives we rejected, and why:** all from [ADR-031].
  - WhatsApp only: it waits for the company's own Meta business verification, Meta approves every
    template, a recipient without WhatsApp gets nothing, and Meta can pause a number. It is cheaper, about
    ₪190 a month.
  - WhatsApp first with SMS as the fallback, or both channels: two integrations and de-duplication rules.
  - SMS through Twilio: 16 to 40 times the price of an Israeli provider (about ₪14,000 a month).
  - Email: DispatchFlow holds a phone for each customer but no email address, and email is read too late
    for a 15-minute warning.
  - A rating page opened from a link: a public page falls under IS 5568, and links in SMS look like
    phishing.
- **Version and when adopted:** Semester B, M12 (roadmap); the team builds against the fake gateway first
  (TS §22). **No vendor is chosen:** an Israeli provider is picked against Q-96's checklist when M12 starts,
  and a signed data-processing agreement comes before any real recipient gets a message (TS §22). Nothing
  is in the Alpha (slide 5 notes). The names TextMe and Teleco in [ADR-031] are the sources of the
  price figures, not chosen vendors.
- **ARD Table 4.1 said / what holds now:** "SMS through an Israeli provider, from a two-way virtual
  number: reaches every phone and takes replies; set up in days; WhatsApp would need the company's own
  Meta verification". It holds.
- **Licence and cost:** paid per message, only while messages are on. The deck's figure comes from the
  ARD §4.2.1: about 3,300 deliveries a month, about 3.5 messages each, at ₪0.02 to ₪0.05, so about
  ₪230 to ₪580 before VAT and ₪275 to ₪680 with VAT (an estimate, not a quote). Two other figures exist
  in the repository, and they differ: [ADR-031] says ₪350 to ₪870 before VAT, ₪410 to ₪1,030 with VAT
  (it counts 17,250 segments, at 1.5 segments a message); NFR-254 says ₪550 to ₪850 with VAT. No record
  reconciles the three. SMS is not inside the hosting cap (NFR-52 is hosting only; Q-62).
- **Data residency:** the vendor is Israeli ([ADR-031]); where it holds the data is "confirm under Q-96"
  (TS §13). It receives recipient phones, message text and replies, which are personal data (ARD §4.3
  names Amendment 13). It is not one of the four NFR-262 exceptions. The Communications Law (the "spam
  law") may treat the rating request as advertising, so it stays off until legal advice (the spam-law half of the ARD's R10, Table 5.1).
- **Revisit when:** the company passes Meta's verification and asks for WhatsApp; the SMS bill passes ₪870
  before VAT; legal advice says the rating request needs consent ([ADR-031]). R7's warning on slide 16 (the ARD's R10, widened) is SMS
  above ₪680 a month with VAT or a complaint about a message, as in ARD Table 5.1, and, our addition, hosting
  above its ₪550 cap (slide 16 notes).
- **Questions Avi may ask:**
  - **Q:** Why SMS and not WhatsApp, which is cheaper?
    **A:** WhatsApp needs the company's Meta verification and the company is not identified yet, Meta
    approves each template, and recipients without WhatsApp get nothing. SMS reaches every phone and takes
    replies ([ADR-031]).
  - **Q:** What does it cost, and why do your documents give different numbers?
    **A:** The ARD says ₪275 to ₪680 a month with VAT. [ADR-031] and NFR-254 use other assumptions (1.5
    segments a message; a different volume). All are estimates; no provider has quoted us. The cost of
    messages is paid per message and only while the Admin turns them on.
  - **Q:** You have no provider. Is that a risk?
    **A:** Naming one is a decision due when M12 starts, against Q-96's checklist, with a signed data
    agreement first (TS §22). Messages are Version 1.0 work and none is in the Alpha.
  - **Q:** Is the rating request legal?
    **A:** Delivery notices are not advertising; the rating request might be, so it stays off until legal
    advice answers (ARD §4.3, the ARD's R10, Q-95).

### React, TypeScript and Mantine

- **What it is:** React is a library for building user interfaces from components; TypeScript is
  JavaScript with types; Vite builds and serves the app; Mantine is a kit of ready components (forms,
  dates, notifications, charts) with built-in right-to-left support.
- **Where it appears in the deck:** slide 20 notes ("Stack: React, Mantine, MapLibre with self-hosted map
  tiles"). The ARD's table names React and
  TypeScript; Mantine is not in the ARD.
- **What we use it for:** the web app for Admins, Dispatchers and Drivers in a desktop browser; its driver
  screens also work in a phone's browser (NFR-15, [ADR-035]). In the Alpha it is the only client. The
  planning screen shares one selection across the map, the timeline and the table (FR-150, Zustand).
  Other recorded choices: TanStack Query, Router and Table, React Hook Form with Zod, i18next (TS §10).
- **Why we chose it:** React lets the web and phone apps share packages and skills (TS §10). Mantine gives
  right-to-left through one `DirectionProvider`, plus dates, notifications and charts in one kit (TS §10,
  [ADR-089]). ARD: "rich maps and tables in any modern browser".
- **Alternatives we rejected, and why:**
  - Next.js: nothing needs server rendering and it adds a server ([ADR-003], TS §10).
  - Angular: heavier, nothing shared with React Native. Vue or Svelte: nothing shared with the phone app
    (TS §10).
  - Expo and `react-native-web` for the web app too: map editing and dense tables are weaker, and it
    would have cut client work by about half ([ADR-035], rejected on 11 November).
  - MUI: right to left needs an Emotion plugin set up by hand, and its date pickers are a separate
    product. shadcn/ui: more assembly. Ant Design: heavy, with an enterprise look (TS §10, [ADR-089]).
  - TypeScript 7: typescript-eslint supports only versions below 6.1, so stay on 6.0 (TS §10, [ADR-039]).
  - Biome in place of ESLint and Prettier: its type-aware rules cover a subset ([ADR-039]).
  - Google Fonts' CDN: a request to an outside service on every load; Heebo is served by Fontsource from
    our own origin (TS §10).
- **Version and when adopted:** React 19.3.1, TypeScript 6.0.3, Vite 8.3.8, Vitest 5.1.0, Mantine 9.8.2 (web
  `package.json`). Alpha; the web shell is in the tree (`src/frontend/web/src/routes`). Mantine's run-time `<style>` elements stay off
  so the Content-Security-Policy needs no nonce, which rules out `AppShell` and `Grid` ([ADR-143]).
- **ARD Table 4.1 said / what holds now:** "React, TypeScript: rich maps and tables in any modern
  browser". It holds. In the same table's last row "npm" became pnpm for the web app: one pnpm workspace
  with the shared packages ([ADR-039], 25 November, #281). The phone app stays on npm until M10.
- **Licence and cost:** React is MIT ([ADR-017]); `@mantine/dates`, `@mantine/notifications`, Day.js, React Hook Form, Zod,
  i18next and MSW are MIT; Heebo is SIL OFL 1.1 (TS §21). Mantine core's own licence is not recorded
  separately. Free.
- **Revisit when:** typescript-eslint supports TypeScript 7; Biome's type-aware rules mature; a native
  capability a Must needs is missing in Expo; a Mantine upgrade changes the rules `theme.css` copies
  ([ADR-039], [ADR-035], [ADR-143]).
- **Questions Avi may ask:**
  - **Q:** Why two UI stacks, React and React Native?
    **A:** A dense desktop console with maps and tables suits plain React in a browser; background
    location needs a native app. Both share the non-view code in `@dispatchflow/*` packages, and only the
    views are written twice ([ADR-035], [ADR-039]).
  - **Q:** Why Mantine?
    **A:** Right-to-left through one provider, and dates, notifications and charts in one kit; MUI needs a
    hand-set Emotion plugin for right to left (TS §10, [ADR-089]). No ADR records the choice itself; TS §10
    does.
  - **Q:** What does the web app do today?
    **A:** A shell with routes, sign-in beside it, shared form, refusal and table pieces, and the
    generated client of the core ([ADR-143], [ADR-153], [ADR-161]). No planning screen runs yet: the
    planning workspace on slide 20 is a mockup.

### React Native and Expo

- **What it is:** React Native builds native iOS and Android apps with React and TypeScript. Expo is the
  toolchain and set of services around it: pinned compatible native modules, EAS builds, push and
  updates ([ADR-003]).
- **Where it appears in the deck:** slides 4 ("phone app"), 8, 18 ("Phone app", Version 1.0), 24 notes, 28.
- **What we use it for:** the phone app, for all three roles (NFR-132, [ADR-035]): background location
  every 30 s (FR-31), offline work with a report outbox ([ADR-087], FR-69, FR-70), encrypted storage,
  push, and the route-change alerts (FR-71). Admin and Dispatcher screens are native with parity to the
  web app (FR-120). Its web build is a test aid only (NFR-220).
- **Why we chose it:** one codebase for iOS and Android, background location being the reason it is not a
  web page (ARD Table 4.1; [ADR-003], FR-31). It shares packages with the web app (TS §11).
- **Alternatives we rejected, and why:** from [ADR-003] and [ADR-035] unless noted.
  - A web page or PWA: a web page reports location only while open; TS §11 adds "no background location on
    iOS".
  - Flutter: a fourth language, Dart, that shares nothing with the web app.
  - Two native apps in Swift and Kotlin: two codebases for the team.
  - Bare React Native without Expo: the team would manage native projects and module versions itself, and
    there would be no EAS.
  - One Expo codebase for web, iOS and Android: see [React, TypeScript and
    Mantine](#react-typescript-and-mantine).
  - A web view for Admin and Dispatcher screens in the phone app: it needed web screens at phone width, a
    safe sign-in hand-off and storage cleared at sign-out (TS §23).
- **Version and when adopted:** Expo SDK 58 (`~58.0.26`) and React Native 0.88.1 (`package.json`);
  Semester B, M10 (roadmap). The folder exists with lint and Jest tests (`jest-expo`) and its own
  `package-lock.json`; it joins the pnpm workspace at M10 (`pnpm-workspace.yaml`). In the Alpha, drivers
  use the web app in a phone's browser (slide 24).
- **ARD Table 4.1 said / what holds now:** "React Native, Expo: one codebase for iOS and Android; location
  reporting in the background". It holds. The ARD's NFR-15 and NFR-132 put every role on both apps, which
  [ADR-035] confirms.
- **Licence and cost:** React Native and Expo are MIT ([ADR-017]). Apple's developer account costs $99 a
  year and Google Play's $25 once (ARD §4.2.1, TS §11), about ₪400 in the first year (estimate). See
  [TestFlight and Play internal testing](#testflight-and-play-internal-testing).
- **Revisit when:** a native capability a Must needs is missing in the Expo SDK (background location first,
  then photo capture); the pilot shows a permission-matrix capability one app lacks; under 10% of Admin and
  Dispatcher operations come from the phone app in a pilot month ([ADR-035], [ADR-003]).
- **Questions Avi may ask:**
  - **Q:** Why a phone app at all? A browser would be less work.
    **A:** A browser tab cannot report location in the background, especially on iOS, and FR-31 is a
    Must ([ADR-003], TS §11).
  - **Q:** Why Expo and not bare React Native?
    **A:** Expo pins a compatible set of native modules per SDK and gives EAS builds without a Mac on every
    desk ([ADR-003], TS §11).
  - **Q:** Is this too much for four people?
    **A:** It is why the phone app is Semester B, why the Alpha's driver screens run in the browser, and
    why "Phone app" sits under Version 1.0 on slide 18. Full role parity on the phone (Admins and
    Dispatchers too) is a scope choice in [ADR-035]; it also rejected one Expo codebase for web and
    phone, which "would have cut the client work by roughly half", because desktop maps and dense tables
    are weaker in `react-native-web`.

### OpenAPI contracts and generated code

- **What it is:** OpenAPI 3.1 is a standard YAML description of an HTTP API. "Contract first" means the
  file is written and reviewed before the code, and each side's code is generated from it, so no
  hand-written type crosses a boundary (TS §1 rule 5).
- **Where it appears in the deck:** on no slide or note. The ARD's R8 (Table 5.1) names it: "Interfaces agreed
  first as contracts".
- **What we use it for:** two contracts: `contracts/client-api/v1` between the core and both apps, and
  `contracts/optimization-api/v1` between the core and the optimizer (NFR-21). Today the client API has
  two operations, `openPlan` and `requestSolve`; the optimization API has one, a liveness probe
  (`openapi.yaml` files). Generators: openapi-generator 7.27.0 builds the core's Spring interfaces into
  `target/`, never committed; openapi-typescript 7.13.0 and openapi-fetch 0.17.0 build the apps' client
  ([ADR-043], [ADR-160], [ADR-161]). Errors are RFC 9457 Problem Details with a stable `code` both apps
  translate. Requests that break the contract are refused by validation generated from it (NFR-56,
  [ADR-073]). Redocly lints both in `just contracts-check`.
- **Why we chose it:** three languages meet at two HTTP boundaries ([ADR-006]); a contract changes in the
  same pull request as the provider and each consumer that calls what it changes ([ADR-006], [ADR-159]).
  The ARD: "each side is built and tested against the contract".
- **Alternatives we rejected, and why:** from [ADR-006] and [ADR-043].
  - Code first, generating the specification from Spring and FastAPI: two providers, two generators,
    consumers waiting on the implementation.
  - gRPC or GraphQL: nothing asks for streaming RPC or graph queries; gRPC is harder to inspect with curl.
  - Hand-written DTOs and clients: against TS §1 rule 5.
  - orval or openapi-generator's TypeScript output: more code, or bulky classes (TS §12).
  - Pact: built for teams that do not own both sides; we own both, so the OpenAPI file is the contract.
  - A custom error JSON: every client would have to learn it.
- **Version and when adopted:** OpenAPI 3.1.0; [ADR-006] on 30 October, generators in [ADR-043]. The
  openapi-typescript and openapi-fetch maintainer froze both on 19 September 2026, so they are pinned
  exactly ([ADR-161]). The Python side's generator, datamodel-code-generator (TS §7), is **not wired yet**
  (the `justfile` has `core-gen` and `web-gen` only). `oasdiff` and Schemathesis come in the January break
  ([ADR-043]).
- **ARD Table 4.1 said / what holds now:** "OpenAPI 3.1 contracts: each side is built and tested against
  the contract". It holds. The core's path version was amended: a literal `/api/v1` prefix instead of
  Spring's API versioning ([ADR-160]).
- **Licence and cost:** openapi-typescript and openapi-fetch are MIT (TS §21). openapi-generator's licence
  is not recorded. Free.
- **Revisit when:** a consumer we do not own appears (weigh Pact); the Spring Boot 4.2 upgrade breaks the
  generator's output; `oasdiff` flags a change the phone app needs and a new path version cannot keep the
  previous app working ([ADR-043], [ADR-006]).
- **Questions Avi may ask:**
  - **Q:** Why write the contract first?
    **A:** The Python service and the phone app need a reviewed contract before the code exists, and a
    code-first contract would follow whatever the Java happens to do ([ADR-006], TS §6). It also makes the ARD's R8
    (integration slips) smaller: both sides build against one file.
  - **Q:** What does "generated code" mean for the Alpha?
    **A:** Opening a plan and requesting a solve are already served from generated Spring interfaces and
    called from a generated TypeScript client (#312, #313); no planning feature runs end to end yet
    (slide 19 notes).
  - **Q:** The TypeScript generator is unmaintained. Is that a risk?
    **A:** Its maintainer froze both packages on 19 September 2026. [ADR-161] pins them exactly, runs the
    generator only at build time, and keeps the runtime small, so a replacement touches one package.

### Testcontainers and the test suites

- **What it is:** Testcontainers is a library that starts a real Docker container, such as PostgreSQL,
  for a test and throws it away afterwards. "The test suites" is the set of frameworks per component:
  JUnit and ArchUnit for the core, pytest and Hypothesis for the optimizer, Vitest with Testing Library
  and MSW for the web app, and Jest (`jest-expo`) for the phone app.
- **Where it appears in the deck:** slide 19 (the Automated tests card, under Done: "in every part, on
  every change"; notes: "CI runs every part's tests on every pull request, the same checks just check
  runs locally"). The run command is ARD §5.2 criterion 5.
- **What we use it for:** the core's integration tests start `postgres:18.7` in a container, with an empty
  database each run, and test migrations, persistence adapters and the database roles against the real
  server ([ADR-042], NFR-165). Tests use a controllable clock and no outside network (NFR-175).
- **Why we chose it:** the real database, not an imitation: H2 behaves differently (TS §17.1, [ADR-014]).
  The tests are written against ports, with in-memory fakes for the application layer (TS §17.1).
- **Alternatives we rejected, and why:**
  - H2 in memory: a different SQL dialect, so a test could pass on H2 and fail on PostgreSQL ([ADR-014]).
  - A shared development database: tests would share state. A hand-installed PostgreSQL: machines drift
    ([ADR-014]).
  - Mockito everywhere: tests that check calls instead of outcomes (TS §17.1).
  - jqwik for property tests in Java: its documentation does not state JUnit 6 support, and it prints
    messages aimed at AI coding agents into test output (TS §17.1).
  - Cypress: one tab at a time, so the dispatcher-and-driver script could not run in one test; Playwright
    is chosen (TS §17.1). Jest instead of Vitest for the web app: a second transform pipeline (TS §10).
  - Detox (heavier than Maestro) and automated native UI tests now: they cost setup and CI time, and
    background location needs real phones ([ADR-028]).
- **Version and when adopted:** JUnit and Testcontainers versions are those Spring Boot manages (TS §21);
  Vitest 5.1.0, pytest 9.2, `jest-expo` ~58. **Not in the tree yet:** Playwright and the end-to-end suite
  (`tests/e2e` holds a `.gitkeep`; the demo script under Playwright is M5, roadmap), Schemathesis and
  oasdiff (January). Hypothesis and the validator suite are in the optimizer.
- **ARD Table 4.1 said / what holds now:** "JUnit with Testcontainers, pytest, Vitest, Jest". It holds:
  Vitest for the web app, Jest for the phone app. Playwright is not in the ARD table.
- **Licence and cost:** not recorded for Testcontainers. CI minutes are free on a public repository's
  standard runners ([ADR-135]).
- **Revisit when:** a team laptop cannot run the Compose stack; the PostgreSQL version strings disagree and
  a migration passes in one and fails in the other ([ADR-042]).
- **Questions Avi may ask:**
  - **Q:** Slide 19 shows automated tests under Done, yet no planning feature works end to end. What do
    they test?
    **A:** Inferred from the test names in the CI log: the integration tests run the stored state of the
    aggregates, the database roles' grants and the startup session guard against a real PostgreSQL. No
    planning feature runs end to end yet; that is the Alpha (slide 19 notes).
  - **Q:** Why a real database in tests and not mocks?
    **A:** Rules like the one-plan-per-date index and the roles' grants only exist in PostgreSQL, and H2
    behaves differently (TS §6, [ADR-014]).
  - **Q:** How do you test the solver?
    **A:** Every solution passes the same validator, which is tested hardest, with published Solomon
    best-known solutions accepted and a catalogue of crafted violations rejected (TS §17.1; NFR-80, NFR-167
    to NFR-169). Property tests run under iteration budgets, not wall-clock limits.

### just and Docker Compose

- **What it is:** `just` is a command runner: a `justfile` lists named recipes (`just check`). Docker
  Compose describes and starts a group of containers from one file.
- **Where it appears in the deck:** slide 19 (the Dev stack card, under Done: "one command starts all of it";
  notes: "one command, just dev, starts PostgreSQL, the core, the optimizer and the web app on any of our
  laptops"). ARD §5.2 criterion 5 is "every component starts with one command, and CI passes".
- **What we use it for:** the root `justfile` is the only entry point and CI runs the same recipes
  ([ADR-009]). `just setup` installs every component; `just check` runs everything CI runs (core,
  optimizer, research, web, mobile, contracts, audit, infra); `just format`; `just <component>-check` and
  `-run`; `just data` builds the map tiles. `just dev` runs `up --build --wait` on
  `infra/deploy/compose.dev.yaml`, prints where each service listens, then watches for edits; Ctrl+C stops only the
  watch (just reports it as a failed recipe) and `just dev-down` stops the stack ([ADR-156]).
  `just db-reset` wipes the one database every checkout shares. NFR-16 (one Compose command) and
  NFR-208 (Windows and macOS through Docker Desktop) frame it.
- **What `just dev` starts today:** PostgreSQL, the `migrate` step, the core, the optimizer, the `tiles`
  service and the web app's dev server (`compose.dev.yaml`). **Not yet:** OSRM (#168), WireMock (#165) and
  Mailpit, which `compose.dev.yaml` lists as "still to join". ARD §5.2's criterion 5, "every component starts
  with one command", needs them.
- **Why we chose it:** `make` is not installed on Windows, and "everything CI checks" must be defined once
  ([ADR-009]). A Compose file is shared between laptops and production, and "someone always forgets" a
  container started by hand (TS §5, [ADR-042]). One VM and one Compose file is rule 1 of TS §1.
- **Alternatives we rejected, and why:**
  - `make`: not installed on Windows; tab-sensitive syntax. npm scripts: tie Java and Python tasks to
    Node. Taskfile: YAML for a list of shell lines (TS §5, [ADR-009]).
  - Per-language scripts with no common wrapper, and CI steps that repeat each command ([ADR-009],
    [ADR-015]).
  - Starting containers by hand ([ADR-042]).
  - Testcontainers for the whole stack at development time: "good too", but the Compose file is shared
    with production ([ADR-042], TS §5).
  - Spring Boot's Docker Compose support for the IDE: it would connect the core as the PostgreSQL
    superuser, which the core's startup guard refuses ([ADR-151]).
  - Podman: each of Testcontainers, Compose and production needs extra setup on Windows (TS §5).
  - Kubernetes, k3s or Nomad: a cluster for one VM (TS §15, §23).
- **Version and when adopted:** `just` 1.59.0, run in CI as `uvx --from rust-just==1.59.0 just`
  (`ci.yml`); `mise` is meant to replace that pin ([ADR-038]) and is not in the tree yet. Compose v2;
  `postgres:18.7`, `caddy:2.11.9-alpine`. `compose.dev.yaml` landed on 27 November (#302, [ADR-151]);
  `just dev`'s wait-then-watch behaviour is [ADR-156] (28 November).
- **ARD Table 4.1 said / what holds now:** "just, Maven, uv, npm: one command set locally and in CI; tests
  against a real database". `just`, Maven and uv hold; npm became pnpm for the web app ([ADR-039]).
- **Licence and cost:** no licence recorded for `just` or Docker Compose. `just` installs from PyPI as
  `rust-just` ([ADR-009]). Docker Desktop's terms are not recorded either. Free.
- **Data residency:** nothing leaves the laptop: every port is published on `127.0.0.1` and each service
  has only its own passwords ([ADR-151]).
- **Revisit when:** no contributor works on Windows any more; a check cannot be written as one recipe for
  both shells ([ADR-009]); a laptop cannot run Compose Watch; `just infra-check` becomes the longest step
  of `just check` ([ADR-151]).
- **Questions Avi may ask:**
  - **Q:** Does one command really start the whole system?
    **A:** One command starts what exists: PostgreSQL, migrations, the core, the optimizer, the tiles and
    the web app. OSRM and the fake services join as their tickets land; ARD §5.2's criterion 5 needs
    them (`compose.dev.yaml`).
  - **Q:** Why `just` and not `make`?
    **A:** `make` is not installed on Windows, and the team's laptops are a mix of Windows and macOS
    (TS §5, NFR-208); `just` defines "everything CI checks" once ([ADR-009]).
  - **Q:** What does `just check` run?
    **A:** Eight recipes, one per CI job: core, optimizer, research, web, mobile, contracts, audit
    (vulnerability scan) and infra (the Compose file and the live stack) (`justfile`).

### CI and the required checks

- **What it is:** continuous integration: a workflow in GitHub Actions (`.github/workflows/ci.yml`) that
  runs on every push and every pull request into `dev` or `main`. It has one job per component, and each
  job runs the same `just` recipe a developer runs locally.
- **Where it appears in the deck:** slide 19 (the Automated tests card; notes: "CI runs every part's tests
  on every pull request, the same checks just check runs locally"). ARD §5.2 criterion 5 includes "CI
  passes".
- **What we use it for:** the **eight** required checks are `core`, `optimizer`, `research`, `web`,
  `mobile`, `contracts`, `audit` and `infra`. They come from the live ruleset ("PR-only + protected:
  to main & dev"), read with `gh api` on 29 November. The ruleset also requires a pull request, one approving review
  that a later push dismisses, an automatic Copilot code review on every push, squash merges only, linear history, and no force-push or deletion
  ([ADR-135], [ADR-138]). The one Admin account can bypass all of it: the bypass is `always`
  (`gh api`, [ADR-138]), because the pull-request-only bypass refused the merge commit that promotes `dev`
  to `main`. Actions are pinned to commit SHAs
  and every job has a timeout of 10 to 25 minutes (`ci.yml`). The CI run of 28 November on commit
  `43f4d692` passed all eight jobs.
- **Why we chose it:** NFR-133 (CI builds and tests every change); a red check blocks the merge
  (`.claude/CLAUDE.md`). One job per component with the same recipes means a green `just check` predicts a
  green pipeline ([ADR-009], [ADR-015]).
- **Alternatives we rejected, and why:**
  - Path-filtered jobs: a skipped workflow leaves its required check pending and blocks the merge
    ([ADR-015]).
  - Workflow steps that repeat each command: they would define "everything CI checks" a second time
    ([ADR-015], [ADR-009]).
  - One gate job as the only required check: not now; [ADR-015] names it for when CI takes more than about
    10 minutes ([ADR-135]).
  - Required checks with no approval, or requiring a branch to be up to date before merge: the first lets
    changes through unread; the second makes every merge into `dev` rerun CI for each open pull request
    ([ADR-135]).
  - A self-hosted runner: a machine to keep patched (TS §18). GitLab: "equally capable; the team is
    already on GitHub" (TS §5).
- **Version and when adopted:** `ubuntu-24.04` runners; Alpha. [ADR-135] (24 November) made seven jobs
  required; [ADR-151] (27 November) added `infra` as the eighth. The index and the title of [ADR-135]
  still say "seven".
- **ARD Table 4.1 said / what holds now:** "GitHub Actions". It holds. The ARD said nothing about required
  checks; they came on 24 November.
- **Licence and cost:** "CI minutes are free on the standard runners of a public repository" ([ADR-135]).
  The repository is public (`gh repo view`); TS §5 and §18 still say it is private, which no longer holds.
- **Data residency:** the CI sees code and images only, never company data; tests use synthetic data and
  no outside network (TS §13, NFR-175).
- **Revisit when:** a job is renamed, added or removed (update the required checks in the same pull
  request); CI takes more than about 10 minutes of wall time (add a gate job); pull requests wait more
  than two working days for an approval; the bypass is used to merge a red pull request ([ADR-135]).
- **Questions Avi may ask:**
  - **Q:** What stops broken code from reaching `dev`?
    **A:** Eight required checks that run the same recipes as `just check`, plus one approving review that
    a later push dismisses, for everyone except the one Admin account, whose bypass is documented in
    [ADR-138] (see the next question).
  - **Q:** Your ADR says seven required checks, but CI has eight. Which is right?
    **A:** Eight. [ADR-135] listed seven on 24 November; [ADR-151] added the `infra` job on 27 November,
    and the live ruleset lists all eight.
  - **Q:** Can anyone merge a red pull request?
    **A:** Technically one account can: the Admin bypass is `always`, which the promotion from `dev` to
    `main` needs ([ADR-138]). [ADR-138] says plainly that it guards against mistakes, not theft, and
    [ADR-135] makes using it on a red pull request the trigger to narrow who holds it.

### TestFlight and Play internal testing

- **What it is:** TestFlight is Apple's beta channel and Google Play internal testing is Google's. Testers
  install the phone app without a public store release.
- **Where it appears in the deck:** on no slide or note. The ARD's R6 (Table 5.1) names it: "TestFlight and
  Google Play internal testing".
- **What we use it for:** the phone app reaches the pilot's phones this way, on the company's developer
  accounts (NFR-186, [ADR-028]); EAS Build and EAS Submit do the builds. A scripted checklist on real phones
  runs before each pilot build, because background location, offline work and Hebrew map labels cannot be
  tested on the web build (NFR-140, [ADR-028]). JavaScript-only fixes can go out through EAS Update during
  the pilot ([ADR-081]). The ARD's R6 (Table 5.1) adds "early builds on our iOS and Android phones", and printed
  routes and outcomes recorded by the dispatcher as fallbacks.
- **Why we chose it:** drivers can install without a public store release (ARD Table 4.1). The company owns
  the Apple and Google accounts ([ADR-028], Q-48).
- **Alternatives we rejected, and why:**
  - The team's own accounts: not chosen at first, because the app would have to move to the company later
    ([ADR-028]). They are the fallback when there is no company: about $99 a year (≈₪320) and $25 once
    (≈₪80), about ₪400 in the first year, an estimate ([ADR-080], TS §11).
  - Waiting for a company before any build ships: the search has no fixed date ([ADR-080]).
  - Android only, by direct install: works only if every driver has Android ([ADR-028]).
  - Local Xcode and Gradle builds: a Mac for every iOS build (TS §11, [ADR-077]).
  - Store builds only, with no EAS Update: a day or more per fix ([ADR-081]).
  - Automated native UI tests (Maestro): rejected for now, still optional once the checklist has run by
    hand twice ([ADR-028], TS §17.1).
- **Version and when adopted:** Semester B, M10 for the app; the checklist and test tracks before the
  pilot (M13) (roadmap). **Not used in the Alpha**, which needs only the web app (ARD §4.2.1).
- **ARD Table 4.1 said / what holds now:** "TestFlight and Google Play internal testing: lets drivers
  install the phone app without a public store release; on the company's developer accounts, or ours in a
  staged pilot". It holds; [ADR-080] (14 November) fixes the staged-pilot case.
- **Licence and cost:** Apple Developer Program $99 a year; Google Play developer account $25 once (ARD
  §4.2.1). Whether EAS needs a paid plan for Update code signing is unverified (TS §18).
- **Data residency:** an accepted exception: testers' store accounts, and through TestFlight testers'
  feedback screenshots and crash logs go to Apple; EAS builds and updates send app code ([ADR-077],
  NFR-262).
- **Revisit when:** the company cannot open its accounts in time; a native regression passes the checklist
  more than once; the app is released beyond one company's drivers ([ADR-028]); Apple or Google refuses or
  delays the team's account ([ADR-080]).
- **Questions Avi may ask:**
  - **Q:** Will Apple accept an app that tracks location in the background?
    **A:** Unknown. Q-48 asks how long store review takes and what Apple's rules require; it was put off
    on 13 November and could move the pilot date. The mitigation is early builds on our own phones, and
    printed routes as the last fallback (the ARD's R6).
  - **Q:** What if there is no delivery company by the pilot?
    **A:** The pilot is staged, with the team's own Apple and Google accounts and a production-like VM
    ([ADR-080], FR-407).
  - **Q:** Why not publish in the stores?
    **A:** TestFlight and internal testing need no public review of a pilot app, and the app is for one
    company's drivers ([ADR-028]).

### Hebrew, right to left

- **What it is:** Hebrew is written right to left (RTL), so a screen must mirror its layout, and mixed text
  such as an address with numbers has to render in the right order. DispatchFlow ships Hebrew and English
  and no other language ([ADR-089]).
- **Where it appears in the deck:** slide 6 (the "Hebrew planner" column: LionWheel and OptiRoutes ✓, Routific and OptimoRoute ✗), slide 15 (NFR-27,
  "HE + EN: every screen, Hebrew right to left"), slide 16 (R3, Hebrew geocoding), slide 20 notes and
  slide 26.
- **What we use it for:** every screen of both apps in Hebrew, laid out right to left, and in English
  (NFR-27; ARD §4.1.4). A user picks their language (FR-124), and a new user starts with the company's
  default (FR-182). Tools: i18next with react-i18next, one Mantine `DirectionProvider`, `<bdi>` around
  mixed-direction text (NFR-136), the Heebo font from our own origin through Fontsource, MapLibre's
  right-to-left text plugin with `name:he` labels, and on the phone `I18nManager.forceRTL` plus a reload
  ([ADR-089], TS §10). The strings live in `@dispatchflow/i18n`, with the Hebrew files typed against the
  English keys, so a missing Hebrew key fails the type check ([ADR-143]). Every error code has Hebrew and
  English text and a next step (NFR-144, NFR-69). Dates, 24-hour times, kilometres and shekels are the same
  in both languages (NFR-68).
- **Why we chose it:** Israel only, with Hebrew addresses ([ADR-089]).
- **Alternatives we rejected, and why:**
  - Hebrew only: NFR-27 requires English as well ([ADR-089]).
  - Arabic and Russian for drivers now: rejected on 4 November (Q-44), no driver needs them yet; FR-121
    stays a Could ([ADR-089]).
  - FormatJS instead of i18next: richer ICU messages, but i18next is simpler and works the same in React
    Native (TS §10). MUI for right to left: see [React, TypeScript and
    Mantine](#react-typescript-and-mantine). A font CDN such as Google Fonts: a request to an outside
    service on every load ([ADR-089]).
  - Hebrew as the first language of the web app: recommended by #163 and rejected on 25 November
    ([ADR-143]); see "what holds now".
- **Version and when adopted:** i18next 27.2.7 and react-i18next 18.x, Heebo 5.3.0 (SIL OFL 1.1, 12 KB for
  Hebrew) (TS §21). Alpha for the web app; Semester B for the phone app. The web shell has the language
  setting and both string sets ([ADR-143]).
- **ARD Table 4.1 said / what holds now:** Table 4.1 does not list it. The ARD requires it in NFR-27 ("every screen of both apps ... Hebrew (right to
  left) and in English") and does not list it in Table 4.1. **The web app opens in English today:**
  [ADR-143] decision 5 says "The web app opens in English, and turns Hebrew only through its settings",
  stored under `dispatchflow.language`, until FR-124 and FR-182 are built (also `web/CLAUDE.md`). Slide 20's
  notes say "Hebrew is the default language", which is the intended end state, not the shell today.
- **Licence and cost:** i18next is MIT; Heebo is SIL OFL 1.1 (TS §21). Free.
- **Revisit when:** a pilot driver cannot use the app in Hebrew or English (build Arabic or Russian);
  the company's dispatcher has a different Hebrew word for a term in the domain document §17; the device
  checklist finds Hebrew labels or mixed text rendering wrongly on a real phone; a recipient message must
  go out in more than the company's default language ([ADR-089]).
- **Questions Avi may ask:**
  - **Q:** Is Hebrew right to left built?
    **A:** The web shell has right-to-left layout through Mantine's `DirectionProvider`, both string sets
    and a language setting; the language is chosen in Settings and the app opens in English ([ADR-143]).
    Hebrew map labels and the phone app's `forceRTL` come later; native label rendering is checked on real
    phones (NFR-140).
  - **Q:** Why does it open in English?
    **A:** Decided on 25 November in [ADR-143]: until the user's own setting (FR-124) and the company
    default (FR-182) exist, the app opens in English and a user switches in Settings. That ADR rejected
    "Hebrew first".
  - **Q:** What about Arabic-speaking drivers?
    **A:** Not built: Q-44, decided on 4 November, found no driver needs it yet; FR-121 stays a Could
    ([ADR-089]). Arabic addresses are an input question: the geocoding test includes them and a miss is
    flagged for a location placed by hand.

[ADR-002]: ../../ADRs/ADR-002-core-backend-and-separate-optimization-service.md
[ADR-003]: ../../ADRs/ADR-003-dispatcher-console-and-driver-app.md
[ADR-004]: ../../ADRs/ADR-004-pluggable-solver-port.md
[ADR-005]: ../../ADRs/ADR-005-or-tools-first-research-solver-for-re-optimization.md
[ADR-006]: ../../ADRs/ADR-006-versioned-openapi-contracts.md
[ADR-007]: ../../ADRs/ADR-007-postgresql-with-flyway-migrations.md
[ADR-009]: ../../ADRs/ADR-009-just-as-the-single-entry-point.md
[ADR-011]: ../../ADRs/ADR-011-python-tooling-uv-ruff-mypy-pytest.md
[ADR-014]: ../../ADRs/ADR-014-real-dependencies-in-containers-for-tests-and-local-runs.md
[ADR-015]: ../../ADRs/ADR-015-ci-one-workflow-one-job-per-component.md
[ADR-017]: ../../ADRs/ADR-017-proprietary-licence.md
[ADR-026]: ../../ADRs/ADR-026-server-sent-events-and-push-for-live-updates.md
[ADR-028]: ../../ADRs/ADR-028-driver-app-through-test-tracks-with-a-device-checklist.md
[ADR-031]: ../../ADRs/ADR-031-sms-through-an-israeli-provider-for-recipient-messages.md
[ADR-035]: ../../ADRs/ADR-035-both-apps-serve-every-role.md
[ADR-038]: ../../ADRs/ADR-038-mise-pins-every-toolchain-and-core-moves-to-java-25.md
[ADR-039]: ../../ADRs/ADR-039-one-pnpm-workspace-for-both-apps-and-shared-packages.md
[ADR-040]: ../../ADRs/ADR-040-core-is-a-spring-modulith-monolith-with-one-module-per-context.md
[ADR-041]: ../../ADRs/ADR-041-one-postgresql-schema-per-module-read-and-written-through-jooq.md
[ADR-042]: ../../ADRs/ADR-042-compose-dev-for-local-runs-testcontainers-for-tests.md
[ADR-043]: ../../ADRs/ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-044]: ../../ADRs/ADR-044-solver-port-takes-start-budget-and-seed-and-problem-judges.md
[ADR-048]: ../../ADRs/ADR-048-travel-times-from-buckets-and-a-buffer-with-no-live-traffic.md
[ADR-052]: ../../ADRs/ADR-052-each-plan-stores-the-matrix-and-values-it-was-solved-with.md
[ADR-057]: ../../ADRs/ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md
[ADR-058]: ../../ADRs/ADR-058-routes-changed-while-the-optimizer-is-down-are-checked-when-it-returns.md
[ADR-064]: ../../ADRs/ADR-064-events-only-where-they-earn-their-place-through-the-modulith-registry.md
[ADR-073]: ../../ADRs/ADR-073-runtime-contract-validation.md
[ADR-074]: ../../ADRs/ADR-074-dependency-licences-checked-against-an-allow-list.md
[ADR-077]: ../../ADRs/ADR-077-push-builds-and-app-stores-are-accepted-exceptions-to-hosting-in-israel.md
[ADR-078]: ../../ADRs/ADR-078-hosting-on-one-aws-vm-in-tel-aviv-built-with-terraform.md
[ADR-080]: ../../ADRs/ADR-080-team-accounts-stand-in-when-there-is-no-company.md
[ADR-081]: ../../ADRs/ADR-081-eas-update-for-javascript-only-fixes-during-the-pilot.md
[ADR-083]: ../../ADRs/ADR-083-admins-and-dispatchers-get-alerts-by-stream-and-push-in-the-phone-app.md
[ADR-084]: ../../ADRs/ADR-084-maplibre-in-both-apps-with-self-hosted-protomaps-tiles.md
[ADR-085]: ../../ADRs/ADR-085-govmap-geocodes-addresses-with-nominatim-as-the-fallback.md
[ADR-087]: ../../ADRs/ADR-087-driver-reports-sync-through-an-idempotent-outbox.md
[ADR-089]: ../../ADRs/ADR-089-interface-languages.md
[ADR-126]: ../../ADRs/ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-130]: ../../ADRs/ADR-130-every-folder-is-declared-ahead-empty-and-documented.md
[ADR-135]: ../../ADRs/ADR-135-the-seven-ci-jobs-are-required-checks-and-a-pull-request-needs-one-approval.md
[ADR-138]: ../../ADRs/ADR-138-the-admin-bypass-returns-to-always-because-a-pull-request-bypass-refuses-the-promotion.md
[ADR-139]: ../../ADRs/ADR-139-govmap-geocoding-comes-into-the-alpha.md
[ADR-143]: ../../ADRs/ADR-143-the-web-app-shell-declares-routes-per-area-opens-in-english-and-renders-no-style-element.md
[ADR-145]: ../../ADRs/ADR-145-the-migrate-command-runs-flyway-as-the-owner-and-the-core-connects-as-app.md
[ADR-151]: ../../ADRs/ADR-151-the-dev-stack-runs-the-core-as-a-compose-service-and-the-core-checks-its-database-session.md
[ADR-153]: ../../ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-156]: ../../ADRs/ADR-156-just-dev-waits-for-a-healthy-stack-then-watches-and-the-stack-outlives-the-watch.md
[ADR-158]: ../../ADRs/ADR-158-the-alphas-tiles-come-from-a-pinned-protomaps-build-checked-by-hash.md
[ADR-159]: ../../ADRs/ADR-159-a-contract-change-goes-with-its-provider-and-the-consumers-that-call-what-it-changes.md
[ADR-160]: ../../ADRs/ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ADR-161]: ../../ADRs/ADR-161-the-apps-client-is-generated-before-every-check-never-committed-from-the-frozen-pair-pinned.md

## Concepts

How to read this part. Each entry defines a term in plain words, then says where the deck uses it, why
DispatchFlow needs it, what it was chosen over, and what a mentor may ask. A definition marked
**(general)** is standard usage, not a project document: no file in the repository defines it, so no
source is cited for it. Every statement about DispatchFlow carries its source in brackets. "The ARD"
is the document as submitted (cover dated 12 November 2026, submitted 15 November). Where the
repository has moved on since, the entry says what the ARD says and what changed.

### VRPTW and NP-hard

- **What it is:**
  - **VRPTW**, the Vehicle Routing Problem with Time Windows. Given a depot, a fleet of vehicles with
    capacities, and customers who each have a demand, a service time and a time window, decide which
    vehicle serves which customer and in what order. Every route starts and ends at the depot, every
    customer is served once, no capacity is exceeded, every service starts inside its window (a vehicle
    that arrives early waits), and the cost, here mostly driving time, is as low as possible (ARD
    glossary "VRPTW"; ARD §1.1).
  - **Small example.** Slide 10's four orders: B-201 must start between 08:00 and 09:00, B-202 between
    08:30 and 10:30, B-203 between 09:00 and 11:00, B-204 between 09:00 and 09:30. The sample route
    leaves the depot at 07:30, reaches B-201 at 08:05, B-202 at 08:40 and B-203 at 09:25, and is back at
    09:55 with B-204 dropped (ARD Tables A.1 and A.2; illustrative values, not a measured result). Move
    one stop and the arrival times of every later stop on that route change.
  - **What makes it harder than the Travelling Salesman Problem (TSP)** **(general)**. TSP asks for the
    shortest single tour through all the stops. VRPTW adds three things:

    | Added to TSP | Why it makes the search harder | In DispatchFlow |
    |---|---|---|
    | Many vehicles | Besides ordering stops, the solver must split them among vehicles. Both choices affect each other. | 15 vehicles at most (NFR-04) |
    | Capacity | Which stops share a vehicle must also fit its load: a packing problem on top of the ordering problem. | Weight and volume, both limits at once (ADR-061; BR-05) |
    | Time windows | Order now decides feasibility, not only length. A shorter route can break a window, and even finding one feasible plan can be hard. | Hard windows, driver shifts, depot hours (BR-03, BR-06, BR-46) |

  - **What the ARD says real operations add** to the textbook model: capacity in weight and volume,
    driver shifts, priorities between orders, Hebrew addresses that must become coordinates, travel times
    that vary by hour, and a plan that must be repaired during the day (ARD §1.1). The repairing is the
    dynamic variant, "where our research will focus" (ARD §1.1).
  - **NP-hard** **(general)**. A problem is NP-hard if it is at least as hard as every problem in the
    class NP, where a proposed answer can be checked quickly. If someone found a method that always
    returned the best plan in time that grows slowly with the number of stops, the same method would
    solve every NP problem quickly. Nobody has found one, and most researchers think none exists, but
    that is unproven (the "P versus NP" question). The ARD's own definition is the practical one: "no
    method is known that finds the best solution quickly as the problem grows" (ARD glossary "NP-hard").
  - **Why VRPTW is NP-hard** **(general)**. Set one vehicle, unlimited capacity and windows that are
    always open: VRPTW becomes TSP, which is NP-hard. So VRPTW is at least as hard as TSP.
  - **What NP-hard does not mean.**
    - It does not mean "impossible" or "unsolvable". Small days can be solved to proven optimality
      **(general)**.
    - It does not mean "no good plan can be found fast". Heuristics find very good plans quickly; they
      cannot prove that nothing better exists. That is the line the notes draw: "the solver finds a very
      good plan within a time limit" (slide 3 notes). "Very good" is not yet measured in this project:
      the first comparison with OR-Tools is a Version 1.0 study (FR-43).
    - It does not mean that checking a plan is hard. Checking whether a given plan obeys the rules is
      one pass along each route, so it is fast. Finding is hard; checking is easy. That asymmetry is why
      DispatchFlow can run a validator on every plan, and on every manual edit (NFR-08 asks for edit
      checks within 500 ms at the 95th percentile).
  - **A feel for the size** **(general; arithmetic, an illustration)**. One vehicle serving 200 stops can
    order them in 200! ways, about 10^375. Fifteen vehicles add the choice of who serves what. A search
    cannot try them all; it samples good neighbourhoods until the clock ends.
- **Where it appears in the deck:** slide 3 (notes: "VRPTW, NP-hard"), slide 7 (goals 1 and 5), slide 8
  (notes: the validator checks every solution), slide 10 (the sample day), slides 12 and 18 (the 45 s
  solve), slides 16 and 26 (R5, "Our solver too slow").
- **What we use it for:** it is the problem the product solves (FR-15 to FR-19) and the problem the
  research study compares two solvers on (FR-42, FR-43). It is the reason for two design rules:
  a solve stops at a time limit and returns the best plan found (FR-19, NFR-06), and no solution is
  stored or shown until a separate validator accepts it (BR-15, BR-42).
- **Why we need it / why this framing:**
  - Hand planning costs kilometres, missed windows and no recovery; commercial planners are "too
    expensive and too complex" for these businesses (ARD §1.1).
  - **Time-limited solver.** Because no method guarantees the best plan quickly, a solve is an "anytime"
    search: it runs until its limit and returns the best plan found. The limit is configurable between
    5 and 60 seconds, 45 by default (FR-19, NFR-06; see the contradiction note below). Both solvers are
    "anytime searches that run until their limit" (ADR-005).
  - **Separate validator.** A heuristic gives no proof, and its model of the rules can differ from the
    business rules. So an independent checker judges every solution: "no solver's own check is the final
    word on its solution" (BR-42). Details are under
    [The feasibility validator](#the-feasibility-validator).
  - **Fair research.** Because neither solver is provably optimal, the study gives both the same limit
    and scores both with the same objective (ADR-005; ADR-004). Details are under
    [The solver port and our own solver](#the-solver-port-and-our-own-solver).
- **Alternatives we rejected, and why:**
  - *An exact method that proves optimality.* **No recorded reason.** No ADR compares exact methods with
    heuristics. The commercial optimisers Hexaly and Gurobi were turned down for their licences
    (TS §7, product solver row). Open question: was an exact method (a MIP solver) considered for
    the daily solve, and why was it not chosen? Inferred: NP-hardness makes a proof of optimality
    unreliable within 5 to 60 seconds on 200 stops.
  - *Solving VRPTW by hand or with a spreadsheet.* This is the status quo the project replaces (ARD §1.1).
- **Version and when adopted:** the problem statement is in the ARD (§1.1). The solver arrives in the
  Alpha as an OR-Tools adapter (ARD §5.2; ticket #134 is open at 29 November). What is in the tree today is the
  validator, the objective and the drop reasons, as code with tests (optimization-engine.md); slide 19
  shows the optimizer core as in progress.
- **Revisit when:** a real company's days are far smaller than 200 stops and an exact method returns a
  proof within the limit. This trigger is Inferred, not recorded.
- **Contradictions and cautions to know before the exam:**
  - The ARD (§4.1.1) and slides 12 and 15 say the solve limit is 5 to 45 seconds (slide 18 says 45 s). requirements.md
    says 5 to 60 seconds (NFR-06), and so does ADR-002 (2026-10-30). The notes of slides 12 and 15 say
    requirements.md "has since widened" the limit. The git history of requirements.md shows it said
    "between 5 and 60 seconds" from its first commit (2026-10-26, before the ARD) and never said 5 to 45;
    the ARD's 5 to 45 is the number that differs. The default, 45 seconds, is the same everywhere
    (FR-19). Slide 12's "≤ 45 s" is the default, not the largest allowed setting.
  - NFR-06's limit covers the search, "not building the travel-time matrix". Ticket #135 measures from
    request to answer with validation included, which is stricter (#135; ADR-051).
- **Questions Avi may ask:**
  - **Q:** What is the difference between VRPTW and the travelling salesman problem?
    **A:** TSP is one vehicle and one tour. VRPTW splits the stops among several vehicles, keeps each
    vehicle's load within its weight and volume capacity, and requires every service to start inside
    its window, so the order of stops decides feasibility, not only length (ARD §1.1, glossary).
  - **Q:** What does NP-hard mean, and does it mean you cannot solve it?
    **A:** No known method finds the best plan quickly for every input as the problem grows (ARD
    glossary). It does not mean no good plan exists: the solver finds a very good plan within a time
    limit, and the validator checks that it is feasible (slide 3 notes; FR-19, BR-15).
  - **Q:** If you cannot prove the plan is the best, what do you promise?
    **A:** Feasible and good, not optimal. Feasible: the validator accepts every plan before it is saved
    or shown (BR-15). Good: compared with a nearest-neighbour baseline on every plan (FR-39) and, in the
    study, with OR-Tools within a stated margin (NFR-24, NFR-25). Neither claim is measured yet.
  - **Q:** Why not use an exact solver?
    **A:** No document records that choice. Open question. What is recorded is that OR-Tools was
    chosen because every rule maps to a standard construct, warm start is built in, and it is free
    (TS §7), and that commercial optimisers were rejected for licence.
  - **Q:** What did you add to the textbook problem?
    **A:** Weight and volume capacity (ADR-061), driver shifts (BR-06), order priorities that decide what
    to drop when not everything fits (BR-54), leave-at-door windows that are preferences (ADR-032),
    time-of-day travel times (ADR-048) and repair during the day (ARD §1.1). Each is explained in its
    own entry.
  - **Q:** Is 200 stops at 15 vehicles realistic?
    **A:** Those are hard limits, not estimates: the system refuses a sixteenth vehicle and a date's
    201st order (ADR-060; NFR-04, NFR-05). They were set for small businesses and are final until a
    larger company asks (Q-90, ADR-024's risk).

### The solver port and our own solver

- **What it is:**
  - A **solver** turns orders, vehicles and shifts into routes (ARD glossary "Solver"). DispatchFlow has
    three kinds: OR-Tools (the product's solver), our own solver (research), and the nearest-neighbour
    baseline (a deliberately simple solver used as a yardstick). PyVRP is a fourth, used only in the
    research harness (ADR-004, ADR-044).
  - A **port** is an interface the inside of the system owns and an adapter implements; see
    [DDD and hexagonal architecture](#ddd-and-hexagonal-architecture). The **solver port** is one such
    interface for every solver: `solve(problem, start, budget, seed) → solution`. `start` is an optional
    warm start (the current routes, for a repair), `budget` is a time limit, an iteration budget or a
    solution limit, and `seed` makes random choices repeatable (ADR-044; `Solver` in
    `application/ports.py`).
  - A solver is **chosen by name** for each solve through a registry that has no default; a name it does
    not hold is refused (ADR-004). Outside the optimization service a solver is known only by its name
    (FR-20, FR-224).
  - **Our own solver** (also "the DispatchFlow solver"): a Clarke-Wright savings construction improved by
    Adaptive Large Neighbourhood Search (ALNS) with destroy and repair operators and simulated-annealing
    acceptance (FR-42). Plain words (ARD glossary):
    - *Clarke-Wright savings*: start with one route per customer and merge routes in the order of the
      distance each merge saves.
    - *ALNS*: repeatedly remove part of a solution and rebuild it, preferring the removal and rebuild
      methods that worked well so far.
    - *Simulated annealing*: sometimes accept a worse solution to escape a dead end, less often as the
      search goes on.
  - The hot loops are written with Numba (TS §7). The loop that picks operators and accepts moves comes
    from the `alns` package (MIT licence); construction, operators and kernels stay ours (ADR-092).
- **What the research study compares and how** (all of it is Version 1.0 work; nothing is measured yet):

  | Study | What is compared | Limit | Rule | Source |
  |---|---|---|---|---|
  | Static quality | Our solver against OR-Tools on the Solomon instances (56 instances, 100 customers each) | 60 s each, same hardware, 10 runs per instance, one solver at a time | Our mean objective is on average within **5%** of OR-Tools' (gap = (ours − OR-Tools) ÷ OR-Tools, averaged over instances) | FR-43, NFR-24, NFR-111, NFR-112 |
  | Live insertion | One new order into a published plan of up to 15 vehicles and 200 stops: our solver repairs the plan, OR-Tools is warm-started from it | **5 s** each (also 1, 2, 10, 20, 30 s) | Our objective is on average **no worse** than OR-Tools', within a margin of **1%** of OR-Tools' mean objective | NFR-25, NFR-117, NFR-120 |
  | Scale and reference | Both solvers at 25, 50, 100, 200 stops; PyVRP as a reference under the same limits | as above | reported, no target | FR-44, FR-51 |

  - **The insertions:** 10 seeded new orders into each of 30 synthetic full-scale plans, 300 in all,
    each made on its own, from the same plan, at a time drawn from the seed (NFR-182, NFR-245, NFR-246).
    OR-Tools solves the 30 plans first, at 60 seconds (NFR-244).
  - **Fairness rules:** both solvers get the same limit and hardware (FR-278); every result is scored by
    the shared objective after the validator accepts it, never by a solver's own number (FR-279, BR-42);
    each run records seed, iterations reached and solver versions so it can be replayed (NFR-115); a
    failed run is reported, not hidden (NFR-113, NFR-114).
  - **How "within" is tested.** Paired, one-sided Wilcoxon signed-rank tests of non-inferiority at
    level 0.05, on (gap − 0.05) for the 5% target and on (ours − OR-Tools − margin) for the 1% target
    (FR-165, FR-288; ADR-091). A plain difference test cannot show that one solver is within 5% of
    another (TS §8).
  - **Size of the study:** the static study alone is about 28 hours of solver time, 56 instances × 10
    runs × 3 solvers × 60 s (TS §8, arithmetic from the limits). The insertion study adds about 11
    hours (300 × 2 × 68 s, ADR-091, "arithmetic from the limits, not a measurement").
  - **A missed target is a result to report, not a failed release** (requirements.md, Solver research
    targets; ARD §1.3 goal 5).
  - **Evidence of the risk:** a prototype reached about 1,800 ALNS iterations in 30 s on a 200-stop day
    (2026-10-10, Q-17, "whether that competes is for the benchmarks"). That is why R5 exists.
- **Where it appears in the deck:** slide 6 (the "Solver vs. OR-Tools" column; notes: FR-42, FR-43), slide 7 (goal 5
  and notes), slide 8 (notes: "behind one solver port, so our own solver can replace it"), slides 16 and
  26 (R5, "OR-Tools runs the product"), slide 18
  ("OR-Tools solve, 45 s, validated" is committed; "Our own solver" is Version 1.0), slide 19
  ("Optimizer core"), slide 28 (the bar "Our own solver and its study", 18 January to 30 May).
- **What we use it for:** OR-Tools serves every daily solve and re-optimization and the demo (ADR-005).
  The port keeps the product independent of the research: "No product capability depends on the
  DispatchFlow solver" (FR-274). It also lets the baseline and the study's solvers be called the same
  way (ADR-044).
- **Why we chose it:**
  - *OR-Tools first.* OR-Tools is mature, so a student team is unlikely to beat it on static VRPTW in
    one year, and the product, demo and pilot must not depend on an unfinished solver (ADR-005,
    "Context"). Decided on 2026-10-27.
  - *Own solver as research.* Without it, "DispatchFlow becomes a well-built CRUD and maps application"
    (ADR-005). It is aimed where it can plausibly win: live re-optimization, where ALNS's
    destroy-and-repair design suits a repair under a short limit. OR-Tools can also start from given
    routes, so "the advantage has to be measured, not assumed" (ADR-005).
  - *One port.* The same input, limit, feasibility rules and objective are needed for a fair
    comparison; comparing each solver's self-reported objective is not fair because the solvers model
    some terms differently (ADR-004). The port moved the limit and the seed to call arguments, because
    tests must not run on wall-clock limits (ADR-044, 2026-11-13).
  - *`Problem` judges, solvers do not.* `Problem.validate`, `Problem.cost` and `Problem.explain_drop`
    are the single definition of feasibility, cost and drop reasons. A solution carries routes and
    dropped orders but no reasons (ADR-044).
  - *Separate Python service.* OR-Tools' richest bindings, PyVRP and the research libraries are Python
    (ADR-002; TS §2). The Java core calls it over a versioned OpenAPI contract (NFR-21).
  - *Process model.* One HTTP process and one solver worker per lane, started with `spawn`; a worker
    that overruns its limit by 30 seconds is killed (ADR-051).
- **Alternatives we rejected, and why:**
  - *OR-Tools only, no solver of our own:* removes the research component, "the main thing that sets
    the project apart" (ADR-005, ADR-004).
  - *Only our own solver, OR-Tools as a benchmark:* the demo and pilot would depend on "the least
    predictable component" (ADR-005).
  - *Our solver first, then OR-Tools:* puts the riskiest work before the first working system (ADR-005).
  - *Aiming our solver at static benchmarks:* a loss against OR-Tools' tuning is the likely outcome and
    says little; the static study stays a measurement, a non-goal for winning (ADR-005; requirements.md
    Non-goals "Beat OR-Tools on static benchmarks").
  - *A `Solver` interface in the Java core:* the solvers are Python; the core would need a client per
    solver (ADR-004). *One service per solver:* duplicates translation, validation and contract; nothing
    about load calls for it at 15 vehicles and 200 stops (ADR-004).
  - *Other product solvers:* VROOM (hard time windows, no terms for stability or priority-weighted
    drops), PyVRP in the product (kept as the study's reference, FR-286), Timefold (Java, outside the
    Python research stack), Hexaly and Gurobi (commercial licences) (TS §7).
  - *Letting each solver validate and explain its own result:* rejected, objectives that solvers report
    are not comparable (ADR-044).
  - *Writing the ALNS loop ourselves instead of using `alns`:* kept as the fallback "if the advisor
    wants every line owned" (TS §7; ADR-092).
- **Version and when adopted:** the port, the registry and the use cases exist as declared signatures
  whose bodies throw; no solver implements the port yet, and the three solver packages `ortools`, `alns`
  and `nearest_neighbour` are declared and empty (optimization-engine.md; ADR-119, ADR-130). The OR-Tools
  adapter is the Alpha's ticket #134 (open at 29 November). Our own solver is milestone M11, "from
  January, research lane" (roadmap §2.3; TS §20 puts it in "Semester B"). PyVRP stays out of the product: import-linter and
  `test_dependency_boundary.py` check it (ADR-044).
- **Revisit when** (ADR-005):
  - our solver meets NFR-25 on real days and beats OR-Tools warm-started at the shorter limits:
    consider making it the default for re-optimization only, in a new ADR;
  - OR-Tools warm-started does as well as ours at every limit: the re-optimization edge does not hold;
    report it and move the research focus to drops and lateness under short limits (ADR-091 item 11);
  - Q-17 shows Python cannot reach enough iterations: revisit the language of the solver core, not the
    port. ADR-004: a solver needs a different runtime or must scale alone.
  - Dropping FR-42 needs a new ADR that supersedes ADR-005 and ADR-004 (Q-63).
- **Contradictions and cautions to know before the exam:**
  - The ARD says its targets are "fixed before the study" (§1.3). The values 5%, 5 s, 60 s, 1% and the
    tests are recorded as "resolved on 2026-11-04 (and 13), not yet agreed with the academic advisor"
    (Q-29, Q-30, Q-84, Q-93; ADR-091: "The advisor has not yet seen these answers"). The advisor's
    sign-off before the first measured run is still open (roadmap §5).
  - **No recorded reason** why the targets are 5% and 1% rather than other values, or why 60 s and 5 s.
    Open question: why were 5% (static), 1% (insertion), 60 s and 5 s chosen as the targets?
  - The repository says "the academic advisor". Open question: is the academic advisor the same
    person as the seminar mentor who sits the exam?
  - Slide 18 lists "OR-Tools solve, 45 s, validated" as committed, but no solver exists yet. It is a
    plan (Alpha ticket #134), not a built feature; slide 19 says so ("No planning feature runs end to
    end yet", notes).
- **Questions Avi may ask:**
  - **Q:** Why build your own solver at all if OR-Tools is better?
    **A:** Without it the project is a well-built CRUD and maps application (ADR-005). The aim is not to
    beat OR-Tools on static benchmarks, which is a stated non-goal, but to test whether a
    destroy-and-repair search repairs a live plan at least as well within 5 seconds (NFR-25).
  - **Q:** What if your solver is worse?
    **A:** We report it. A missed target is a result, not a failed release, and OR-Tools runs the product
    whatever the outcome (requirements.md Solver research targets; R5).
  - **Q:** What is a port, and why does it matter here?
    **A:** An interface owned by the inside of the system. Every solver implements `solve(problem,
    start, budget, seed)`, so the core knows a solver only by name, and the study runs two solvers on
    identical input under identical rules (ADR-004, ADR-044).
  - **Q:** What do "within 5%" and "within 1%" mean exactly?
    **A:** Static: on the 56 Solomon instances at 60 s, our mean objective is on average no more than 5%
    above OR-Tools' (NFR-24, NFR-112). Insertion: over 300 insertions at 5 s, our objective is on average
    no worse than OR-Tools' plus a margin of 1% of OR-Tools' mean (NFR-117). Both are tested as
    non-inferiority with a paired one-sided Wilcoxon test (FR-165).
  - **Q:** Is the comparison fair?
    **A:** Same limit, same hardware, one solver at a time on an idle machine, 10 runs, a shared
    objective and a shared validator, OR-Tools warm-started in the insertion study so it is not weakened
    (FR-278, NFR-111, FR-279; ADR-005 "Hard"). Insertions OR-Tools cannot serve from scratch are counted
    and reported (NFR-118, NFR-243).
  - **Q:** Python is slow. Can your solver even reach enough iterations?
    **A:** Unknown. A 2026-10-10 prototype reached about 1,800 iterations in 30 seconds on 200 stops,
    and whether that competes is for the benchmarks (Q-17). The mitigation is that OR-Tools runs the
    product (R5) and our solver's hot loops use Numba (TS §7).
  - **Q:** Why is the solver in Python when the core is Java?
    **A:** The solver ecosystem (OR-Tools bindings, PyVRP, NumPy, Numba) is Python, and a 60-second
    CPU-bound solve should not share a process with HTTP (ADR-002; TS §2). The cost is two languages,
    two toolchains and a network call; they meet only at a versioned OpenAPI contract (ADR-002).
  - **Q:** Why is the solver a Must (FR-42) but not in the Alpha?
    **A:** The Alpha proves the technical core on OR-Tools; the own solver is research on top of a
    working product and "is never on Phase 1's critical path" (ARD §5.2; ADR-005). Dropping it would
    need an ADR (Q-63).

### The feasibility validator

- **What it is:**
  - A **feasibility validator** checks a finished plan against the planning rules and either accepts it
    or rejects it, naming the broken rule. It is "independent of the algorithm that produced the plan,
    and the same validator judges every solver" (ARD §1.3, goal 1).
  - **Example.** A route that carries 450 kg in a vehicle that holds 400 kg: the validator rejects it and
    names BR-05 (capacity). A route that reaches a stop at 09:20 when the window closed at 09:00: it
    names BR-03 (the arrival times are the example in FR-144).
  - **Where it lives.** In the Python optimization service, as `Problem.validate` (rules in
    `feasibility.py`); the Java core asks for it through a port and does not re-implement it (ADR-044;
    DL §2.1 shows `FeasibilityChecker`). The validator is the same code for the daily solve, manual
    edits, the publishing re-check, re-optimization and research scoring (BR-42).
  - **FR-17 and its rules.** FR-17 says a solve "assigns orders to vehicles, orders the stops of every
    route, and gives each stop a planned ETA, honouring every rule in Business rules". The rules the
    code checks, by their requirement row (`RuleId` in `rules.py`):

    | Rule | What the validator rejects |
    |---|---|
    | BR-03 | Service at a stop starts outside its time window (an early vehicle waits); also a claimed start before the window opens |
    | BR-04 | A claimed service start earlier than the validator's own (service time or travel ignored, or the wrong travel factor) |
    | BR-05 | Weight or volume above the vehicle's capacity |
    | BR-06 | A route that returns after its driver's shift end |
    | BR-07 | An order served twice, served and dropped, or neither served nor dropped |
    | BR-14 | A stop with no location, or a road that does not exist (to, from or between depots) |
    | BR-20 | A route whose driver is not the vehicle's rostered driver |
    | BR-39 | A vehicle or a driver with more than one route |
    | BR-40 | A route that does not start at its vehicle's start depot or end at its end depot |
    | BR-46 | A return after the end depot closes |
    | BR-105 | Where breaks are reserved, a return less than 45 minutes before the end of a shift of 6 hours or more (a Should; the law is unverified, Q-39) |
    | BR-119 | A leave-at-door stop served outside the driver's shift or off its date (its window is a preference, so its window is not checked) |
    | FR-91 | A pinned order not served by its pinned vehicle or driver (or dropped) |
    | BR-10, BR-51, BR-52, BR-106, BR-108 | Re-optimization only: a locked stop moved, a route starting in the wrong place, a withdrawn route not ending at its last reported stop, a stop moved off its vehicle or onto an unavailable one, a stop added to a finished route |

    A late stop in a re-optimization (BR-107) is flagged, never refused, so it is a finding of the
    report and not a violation (`rules.py`).
  - **The numbers.** All times and loads are 64-bit floats; every limit is inclusive and compared within
    1e-6 seconds, kilograms or litres, so a published Solomon solution is not rejected over rounding
    noise (ADR-098, NFR-168). A route may carry the service starts its solver claims; the validator times
    the route itself and compares each claim, accepting a later claim as a planned wait (ADR-099).
- **Why a separate validator: "no solver grades its own work"** (slide 7 notes). Sources:
  - The ARD makes it the backbone of goal 1 (§1.3) and says the same validator judges every solver.
  - BR-15: no solution is "stored as a plan or shown as feasible unless the independent feasibility
    validator accepts it". BR-57: a rejected solution fails the solve and lists the violations.
  - BR-42: one definition of feasibility for edits, publishing, solver acceptance and research scoring,
    "so no solver's own check is the final word".
  - ADR-004: objectives that solvers report themselves are not comparable, so one judge scores all.
  - ADR-044: the validator lives only in Python "so both score routes identically"; a validator in the
    Java core was rejected because "the product and the study must share one validator".
  - Inferred: a heuristic search does not guarantee that its internal model is the business rule (for
    example, OR-Tools' travel-time callback cannot see the time of day, ADR-029 "Context").
- **How it is tested (the "test catalogue", Alpha criterion 2).**
  - **The catalogue** (`tests/domain/test_violation_catalogue.py`, NFR-169): one feasible day, then
    crafted solutions that each break one rule one way, with the exact set of rules the validator must
    report. It holds 39 cases: 28 for the daily rules and 11 for re-optimization (counted from the file).
    A test checks that every `RuleId` is covered by at least one case.
  - **Limit cases** (NFR-168, NFR-194): solutions exactly on a limit are accepted; a limit passed beyond
    the tolerance names exactly its rule.
  - **Published best-known Solomon solutions** are accepted (NFR-167): six instances (c101, r101, rc101,
    c201, r201, rc201), checked against SINTEF's published distances (`test_solomon_acceptance.py`).
  - **Mutation testing:** before the first measured study run, mutmut runs once over `Problem.validate`;
    every surviving mutant becomes a test or is recorded as equivalent (ADR-091 item 12).
  - **Ticket #135**, "the validator's catalogue and the 200-stop benchmark", gives the evidence for ARD
    success criteria 2 and 3. Its sub-ticket #158 adds cases on the product's travel model (buckets and
    the 10% buffer), because today every case runs on the static model, factor 1 and no buffer (#158).
    #135 and #158 are open at 29 November.
- **Where it appears in the deck:** slide 6 (the "Separate validator" column; notes: FR-17), slide 7
  (goal 1, "A separate validator approves every plan"), slide 8 ("Validator checks"), slide 12 (UC-06
  step 4 and "Broken rule: publishing blocked"), slide 14 (FR-17, "Plan the day"), slide 18
  ("validated"), slide 19 ("validator, objective, drop reasons", under In progress) and slide 20
  ("Validator verdict", FR-17). The Alpha's criterion 2 (ARD §5.2) is about it.
- **What we use it for:** FR-17, FR-233 (violations after a manual edit), BR-17 (open violations block
  publishing), BR-21 and ADR-054 (publishing re-checks every route), BR-57, NFR-167 to NFR-169, NFR-194.
- **Alternatives we rejected, and why:** each solver checks itself (ADR-044, BR-42); a validator in the
  Java core (ADR-044); comparing solvers on the objective each reports (ADR-004).
- **Version and when adopted:** built and tested in the Python domain (`feasibility.py`, `rules.py`;
  optimization-engine.md; slide 19 shows the optimizer core as in progress); the Alpha wires it behind the solve, and success criterion 2 is its
  evidence. It is M1 in the roadmap ("Accepts best-known Solomon solutions; rejects the crafted
  violation catalogue, naming each rule").
- **Revisit when:** `Problem.validate` gains a rule that changes feasibility, such as vehicle types
  (FR-118) or pickups: run mutmut again before the next measured run (ADR-091).
- **Questions Avi may ask:**
  - **Q:** Why does a separate component check what the solver already respects?
    **A:** A heuristic solver gives no proof and models the rules in its own way, so its own check
    cannot be the final word (BR-42). One independent validator also lets two solvers be compared on
    identical rules (ADR-004).
  - **Q:** What exactly does it check?
    **A:** Time windows, service time, weight and volume capacity, driver shifts, depot start and end and
    depot hours, one route per vehicle and driver, every order served once or dropped, and locations
    with roads (ARD §1.3; rules table above). In a re-optimization it also checks locked stops and
    stops staying on their vehicles.
  - **Q:** What happens when it rejects a plan?
    **A:** The solve fails and lists the broken rules (BR-57); an edit by hand that breaks a rule is kept
    and marked, and publishing is blocked until it is fixed (BR-17; slide 12 notes).
  - **Q:** Who checks the validator?
    **A:** A catalogue of 39 crafted violations that must each be rejected with exactly their rules, limit
    cases, six published Solomon solutions it must accept, and a mutation run before the first measured
    study (NFR-167 to NFR-169; ADR-091). Success criterion 2 is that evidence.
  - **Q:** Is the validator tested on the travel times the Alpha really uses?
    **A:** Not yet. All catalogue cases run on the static model; #158 adds cases on the buckets and the
    buffer and is open (#158).
  - **Q:** Can the validator be slow?
    **A:** It times each route once. It runs inside the solve limit (ADR-051, NFR-119), and NFR-08
    targets edit checks within 500 ms at the 95th percentile. That is a target, not a measurement.
  - **Q:** Why do leave-at-door stops pass outside their window?
    **A:** Their window is a preference priced in the objective; the validator still requires the stop to
    be inside the driver's shift and on its date (BR-119, NFR-194; ADR-032).

### The objective, priorities and drops

- **What it is:**
  - The **objective** is the single number a solve tries to make small, and the same number scores every
    solver. In DispatchFlow it is measured in seconds (BR-09; ADR-049). A solve minimises:

    | Term | What it charges | Source |
    |---|---|---|
    | Travel | Driving time of every leg, per time-of-day bucket, without the safety buffer | BR-09, FR-402 |
    | Drops | For each unserved order, K × (6 − priority) | BR-54, BR-126, ADR-049 |
    | Door window | 5 × the seconds a leave-at-door stop is served outside its window | BR-120 |
    | Fixed vehicle cost | A cost per vehicle used, when the company enables it | FR-21 |

    A re-optimization adds route stability (5 minutes of travel for each stop that leaves its vehicle)
    and lateness (5 minutes for each late minute of a stop that keeps a hard window) (BR-56, BR-115).
    The 5 minutes and the 5× are starting values, tuned on a separate seeded set and fixed before the
    study (BR-115, BR-120).
  - **Priority** is an order's importance, a whole number from **1, the highest, to 5**, default 3 when
    blank (BR-53; ARD Appendix A: "Priority 1 is the highest"). More important means more expensive to
    drop: priority 1 costs 5K, priority 5 costs K (ADR-049).
  - **Illustration of the arithmetic** (computed from BR-54, not a measured behaviour): because the
    penalty is proportional to 6 − priority, one priority-1 order (5K) is cheaper to drop than six
    priority-5 orders (6K). That is the stated trade: "several low-priority orders can outweigh one
    high-priority order" (BR-54; ARD glossary "Priority"; ADR-029 lists it as a risk).
  - **K, the drop unit.** K = 5L + 2T + F + 1 seconds, where L is the larger of the date's longest shift
    and the longest a leave-at-door stop can spend outside its window, T the largest entry of the
    unbuffered travel-time matrix at the highest factor, F the fixed vehicle cost (BR-126; ADR-049,
    ADR-100). It is large on purpose: "no order drops just to save travel" and a leave-at-door order
    is never dropped for its window (BR-55, BR-121). ADR-049's worked example gives a cheapest drop of
    about 62.6 hours of travel; those values come from a test, not from settings.
  - **A drop** is an order the plan does not serve. "An order is dropped only when not every order can
    be served" (BR-08). The solve still returns a plan and lists every dropped order with its reason
    (FR-18).
  - **The reasons** (FR-223; ADR-053, ADR-100): *missing location*, *no vehicle available*, *unreachable
    location*, *removed by a dispatcher* (FR-146), *pin not honoured* (FR-228), *capacity*, *time window*,
    *shift* (and depot hours), and *displaced* (the order would fit alone and other orders took its
    place). Each comes with its fact in plain words, such as "weighs 450 kg; the largest vehicle carries
    400 kg" (FR-144, a Should).
  - **How a reason is produced** (ADR-044; `drops.py`): the solver returns only the routes and the set of
    dropped orders. After the solve, `Problem.explain_drop` tests each dropped order in a fixed order and
    stops at the first test that fails: missing location; no vehicle available; unreachable location; a
    dispatcher's removal; an impossible pin; capacity; time window (the earliest arrival any suitable
    vehicle can make is after the window ends); shift or depot hours; and, last, displaced. "Alone"
    means a one-stop route on a usable vehicle, timed by the validator's own `check_route`, so a drop
    reason cannot disagree with what `validate` would say (BR-42). An order that fails two tests shows
    the first (ADR-053 "Risk").
  - **How leave-at-door windows become priced preferences** (ADR-032, decided 2026-11-10, after the
    mentor's request of that day):
    - the order is marked (FR-364); its window is a preference: service may start outside it, within the
      driver's shift and on its date (BR-119);
    - the vehicle never waits at a door stop; it serves it on arrival (BR-122);
    - time outside the window costs 5× its length, early or late (BR-120);
    - the order is never dropped for its window: K is set so that dropping it always costs more than
      serving it at the worst time in the shift (BR-121, ADR-049, ADR-100);
    - the validator accepts such a stop outside its window within shift and date (NFR-194).
    - *Illustration, computed from BR-120:* a door stop served 30 minutes early or late adds
      5 × 1,800 s = 9,000 s, 150 minutes of travel, to the objective. The solver will detour to avoid that,
      but a drop would cost far more.
  - **The ADRs that extend or amend ADR-032:** ADR-048 (extends; the solver may plan a wait at a door
    stop, and the validator re-times it with no waiting and charges an early arrival as time outside the
    window); ADR-100 (amends; K's L also covers a door window wholly outside a shift, and *no vehicle
    available* becomes a drop reason); ADR-049 (K, the drop unit) and ADR-105 (re-optimization: L also
    covers lateness).
- **Where it appears in the deck:** slide 5 (card 2: "Leave at the door, window becomes a preference",
  ADR-032), slide 10 (the priority column, the door column, "Dropped: B-204"), slide 12 ("Order doesn't
  fit: dropped, with reason"), slide 14 ("Explain drops", "Leave at the door"), slide 18 ("Drops with
  reasons"), slide 19 ("validator, objective, drop reasons"), slide 20 ("Dropped order: the fact behind
  it").
- **What we use it for:** FR-17 to FR-19, FR-223, FR-144, FR-364, BR-08, BR-09, BR-53 to BR-55, BR-119 to
  BR-122, BR-126.
- **Why we chose it:**
  - *Proportional penalty with a very large unit.* ADR-029 (2026-11-04) fixed "proportional to 6 minus
    the priority, and large enough that no order drops just to save travel"; ADR-049 (2026-11-13) gave
    the number, derived so that no order is dropped to save its detour (2T), its own window penalty (5L)
    or a vehicle it needs alone (F), added because the three can happen together.
  - *Reasons after the solve.* One place, `explain_drop`, so a dispatcher reads one reason and one
    fact for each drop and no adapter supplies its own (ADR-044, ADR-053).
  - *Door windows as preferences.* The mentor asked for leave-at-door on 2026-11-10; the window stays a
    preference rather than being dropped, so a door order can fill a gap in a route instead of being
    dropped on a tight day (ADR-032 "Context", "Consequences").
- **Alternatives we rejected, and why:**
  - *Strict drop penalties, each priority outweighing all lower ones:* needs a rule for pins and locks;
    a many-for-one trade is acceptable (ADR-029).
  - *Ignore a door order's window entirely:* "the customer's preferred time should still count"
    (ADR-032). *Keep the window binding:* gives up the routing freedom that leaving at the door allows
    (ADR-032). *Penalise lateness only, so an early vehicle waits:* a vehicle would wait hours outside a
    door window; kept as the fallback if two-sided windows prove hard (ADR-032). *Let the solver choose
    each door stop's start time:* changes the solution contract and both solvers (ADR-032).
  - *Hard windows in a re-optimization:* a stop 10 minutes late would drop with its goods on the
    vehicle (ADR-029).
  - *K as the maximum of the three terms instead of their sum:* OR-Tools 9.15 dropped such an order in a
    test (ADR-049).
- **Version and when adopted:** the objective, the penalty scale and the drop reasons are in the
  Python domain (`objective.py`, `penalty.py`, `drops.py`; slide 19 lists the optimizer core as in
  progress). Wiring them into a solver is Alpha work (#134). Door orders themselves are Version 1.0
  (slides 5, 18, 28).
- **Revisit when:**
  - ADR-029: the pilot shows high-priority orders dropped to save smaller ones; pilot arrivals show the
    peak factor drops orders that would have fit; the company needs vehicles to reload.
  - ADR-032: door orders in the pilot often land more than an hour outside their windows or customers
    complain; packages left at the door go missing; a solver cannot express the two-sided window within
    the study's limits.
- **Contradictions and cautions to know before the exam:**
  - **Slide 10 and ARD Table A.2 label B-204's reason "time window … would delay a more important stop".**
    In the model, *time window* means the earliest arrival any vehicle can make is already after the
    window ends, so it fits no solution (ADR-053; `drops.py`). "It would fit alone, and other orders took
    its place" is *displaced*, whose fact deliberately names no single cause (ADR-053; Q-51). If Avi
    asks which reason B-204 really has, the honest answer is that the ARD example is illustrative and its
    label is loose; by the repository's own definitions it is *displaced*.
  - Slide 20 says the dropped order comes with "the fact behind it" and cites FR-18. FR-18 requires the
    reason; the fact is FR-144, a Should, not a Must.
  - The ARD's demo drops one order "for capacity" (§5.2); slide 10's sample drops one for its window.
    They are two different illustrations.
- **Questions Avi may ask:**
  - **Q:** What does the solver minimise?
    **A:** Total travel time plus drop penalties, plus the penalty for leave-at-door stops served outside
    their windows, plus a fixed cost per vehicle when the company turns it on (BR-09). In a
    re-optimization it also charges moved stops and late stops (BR-56).
  - **Q:** Is priority 5 more important than priority 1?
    **A:** No. Priority 1 is the highest and 5 the lowest; a blank row means 3 (BR-53). Dropping priority
    1 costs five times what dropping priority 5 costs (ADR-049).
  - **Q:** So a high-priority order can still be dropped?
    **A:** Yes, if that saves enough lower-priority orders: six priority-5 orders outweigh one priority-1
    order in the penalty arithmetic. It is a documented trade-off and a risk the pilot would test
    (BR-54; ADR-029).
  - **Q:** Why is an order dropped, and how do you know why?
    **A:** Only when not every order can be served (BR-08). After the solve, `explain_drop` tests the
    order against the reasons in a fixed order and reports the first that fails, with its fact (ADR-044,
    ADR-053, FR-144).
  - **Q:** How does leave-at-door change the plan?
    **A:** The window becomes a preference. The vehicle serves the stop on arrival, any time in the
    driver's shift, and outside the window costs 5× the time outside; the order is never dropped for its
    window (ADR-032; BR-119 to BR-122).
  - **Q:** Slide 10 says B-204 was dropped for its time window. Is that really the reason?
    **A:** See the caution above: by the model's definitions the reason would be *displaced*, because the
    order would fit alone. The ARD's example is illustrative (ARD Table A.2; ADR-053; Q-51).
  - **Q:** Is a package left at the door at 07:00 for a customer who asked for 17:00 acceptable?
    **A:** It is the stated risk: "the penalty is the only brake" (ADR-032). The trigger to reopen is
    complaints or lost packages in the pilot; an earliest drop-off time that binds is the remedy
    (ADR-032).

### The nearest-neighbour baseline

- **What it is:**
  - **Nearest neighbour** **(general)**: build routes by always driving to the closest stop not yet
    served; when nothing feasible is left for that vehicle, return to the depot and start the next one.
    It is quick, easy to explain and usually clearly worse than a real optimiser, which makes it a fair
    "what a simple rule gives" yardstick.
  - **The ARD's wording:** "A simple plan built by always driving to the closest remaining stop; every
    plan is compared with it to show the value of optimizing" (ARD glossary "Baseline").
  - **What the baseline must obey:** it meets windows, capacity and shifts, drops what does not fit, and
    passes the validator (FR-342; Q-50 resolved 2026-11-04).
  - **What is compared:** kilometres, driver-hours and planned on-time percentage, on the same orders
    and fleet (FR-39). It is computed when a plan is published and recomputed only when a revision
    withdraws a vehicle or adds orders, so both sides cover the same orders and fleet (DL §4.7; ADR-109).
    With a withdrawn vehicle the comparison uses kilometres and on-time only (FR-267 to FR-271).
  - **Small example** (illustrative numbers, mockup only): slide 25 shows a Reports tab with plan against
    baseline in kilometres, driver-hours and on-time; "the values are illustrative, not measured".
- **Why it is the yardstick (goal 4):**
  - ARD §1.3 goal 4, "Proven value": "Every plan will be compared with a simple baseline plan. During a
    pilot, on at least 10 comparable days, kilometres and driver-hours will be at least 10% below the
    company's own manual routes (below the baseline plan in a staged pilot)." (NFR-32, NFR-248,
    NFR-250).
  - A staged pilot has no company manual routes, so the baseline is the comparison (NFR-250, FR-407).
  - The baseline is a **sanity check**, not the proof of value: "it obeys the business rules and is a
    sanity check. The proof of value stays NFR-32, against the company's own routes" (Q-50).
  - It is not the yardstick for solver quality. That is OR-Tools on Solomon instances, see
    [Solomon benchmarks](#solomon-benchmarks).
- **Where it appears in the deck:** slide 6 (the "Baseline comparison" column; notes: FR-38,
  FR-39), slide 7 (goal 4 "Proven value" and notes), slide 8 (output "Summary vs. baseline"), slide 18
  (if time allows: "Summary vs. baseline"), slide 25 (Reports: "Plan vs
  baseline", FR-38, FR-39).
- **What we use it for:** FR-38, FR-39, FR-40, FR-342, NFR-32, NFR-250; the roadmap's demo step 9 ("the
  line the room remembers"); the daily summary's comparison (UC-12).
- **Why we chose it:** the requirement states it ("a naive nearest-neighbour baseline", FR-39). No ADR
  records why nearest neighbour rather than another simple heuristic. **No recorded reason.**
  Open question: why nearest neighbour rather than another simple baseline (for example the
  sweep algorithm, or Clarke-Wright savings, which is already part of our own solver)?
- **Alternatives we rejected, and why:** comparing only with the company's manual routes (needs a
  company, R1; kept as the pilot's proof, NFR-32); comparing with OR-Tools for product value (OR-Tools
  *is* the product, so the comparison would show nothing about optimizing at all).
  Those two lines are **Inferred**, not recorded.
- **Version and when adopted:** the `Baseline` aggregate in Reporting is in the domain code (slide 19 shows the domain layer as in progress); the
  `nearest_neighbour` solver adapter is declared and empty (optimization-engine.md). In the ARD and on
  slide 18 the summary against baseline is an "if time allows" Alpha item (ticket #138, stretch). The
  daily summary and baseline comparison are also listed as "in the Alpha" by DL §4.7, TS §20 ("Reporting's
  summary and baseline", "nearest neighbour") and roadmap M5. See the contradictions in [Alpha, Version 1.0 and "if time allows"](#alpha-version-10-and-if-time-allows).
  The 10% target is a judgment, not a measurement (requirements.md "Product success targets").
- **Revisit when:** the pilot's manual routes show the baseline is far worse or far better than the
  company's own routes (Inferred, not recorded). Q-24 and FR-270: a day with a withdrawn vehicle is "not
  strictly like for like".
- **Details the repository does not record:** how "nearest" is measured (travel time or distance), the
  tie-break, and the order in which vehicles are filled. **No recorded reason.** Open question: how
  does the nearest-neighbour solver choose the next stop and the next vehicle, and how does it fill
  vehicles, so that the example can be explained at the board?
- **Questions Avi may ask:**
  - **Q:** What is the nearest-neighbour baseline?
    **A:** A simple plan built by always driving to the closest remaining stop. It still obeys windows,
    capacity and shifts and passes the validator, so the comparison is between two feasible plans
    (ARD glossary; FR-342).
  - **Q:** Is beating nearest neighbour not trivial?
    **A:** Yes, on purpose. It is "a sanity check", not the proof of value; the proof is at least 10%
    fewer kilometres and driver-hours than the company's own manual routes over 10 comparable days
    (Q-50, NFR-32). In a staged pilot with no company, the baseline is the comparison (NFR-250).
  - **Q:** Do you have a number yet?
    **A:** No. The Reports mockup's numbers are made up; we measure them on the demo day's data before
    the hackathon and only then quote them (slide 25 notes; roadmap §4.3).
  - **Q:** Why 10%?
    **A:** It is "a judgment, not a measurement" (requirements.md "Product success targets"; Q-40,
    resolved 2026-11-13). No further reason is recorded. Open question: why was 10% chosen?
  - **Q:** Does the baseline play any part in the solver study?
    **A:** No. Solver quality is judged against OR-Tools and PyVRP on benchmark instances (FR-43, FR-51).
    The baseline compares a plan with a simple rule for the dispatcher (FR-39).

### Solomon benchmarks

- **What they are:**
  - A **benchmark instance** is a published test problem with a known best solution, used to compare
    solvers (ARD glossary "Benchmark instance"). **Solomon's** set is the standard public set of VRPTW
    instances with 100 customers each; Gehring-Homberger's sets go up to 1,000 customers (ARD glossary
    "Gehring-Homberger, Solomon").
  - There are **56** Solomon instances of 100 customers in six classes: C1, C2, R1, R2, RC1, RC2 (FR-43).
    The class letters, **(general)**: C = customers in geographic clusters, R = randomly placed, RC =
    a mix; "1" = a short scheduling horizon and small vehicle capacity, so short routes with few
    customers; "2" = a long horizon and large capacity, so long routes with many customers. The set
    dates from 1987 (SINTEF's page, read on 29 November 2026; the class meanings are general knowledge,
    not read from the repository).
  - The published best-known solutions use a **hierarchical objective**: first fewest vehicles, then
    shortest total distance, with Euclidean distances (SINTEF, same page). DispatchFlow's objective
    differs: it is total travel time plus drop penalties (BR-09). So the static study scores both
    solvers with the shared objective, with a drop penalty large enough that nothing drops if avoidable,
    no fixed vehicle cost, factor 1.0 and no buffer (NFR-110), and also reports the gap from best-known
    solutions where they are published (FR-277).
- **Why the field uses them:** **(general)** the same problems, with known good solutions, let different
  papers and programs be compared; they are the standard yardstick. The ARD says "standard benchmark
  sets (Solomon; Gehring-Homberger)" (§1.1).
- **How we use them:**
  1. **Validator acceptance, now (Alpha).** The validator must accept published best-known solutions of
     six instances (c101, r101, rc101, c201, r201, rc201), under a stated rounding convention (NFR-167,
     ADR-098). The files come from SINTEF and were retrieved on 2026-11-14; neither page states a
     licence and committing them was approved (`tests/domain/data/solomon/README.md`).
  2. **The static quality study, Version 1.0.** Our solver against OR-Tools on all 56 instances at 60 s,
     10 runs each (FR-43, NFR-24, NFR-111). PyVRP runs as a reference under the same limits (FR-51).
  3. **A small Solomon smoke run in CI**, never the full study (Q-22; roadmap M11).
  4. **Early measurement of our solver's speed** on the instances (R5; slide 26 notes).
  5. **Demands read as weights only**, with no volume limit: Solomon instances have no volume, so FR-390
     exempts the harness from BR-50.
  - **Gehring-Homberger** instances of 200 customers (400 if time remains) are also run, offline and never
    in CI, because DispatchFlow's day is up to 200 stops (FR-275, NFR-05; Q-22). The second part is
    Inferred: nothing says why 200 was chosen, but 200 matches the plan size limit.
  - The Solomon and Gehring-Homberger instances carry no door orders, so the static study does not
    test leave-at-door windows (ADR-032).
- **Where it appears in the deck:** slide 6 (notes: "our own solver against OR-Tools on the Solomon benchmarks"), slide 7
  (goal 5 and notes: "within 5% … on the Solomon benchmarks at 60 s"), slides 16 and 26 (R5: "we measure ours early on the
  Solomon instances", "Too few search iterations within the study's 5- and 60-second limits").
- **What we use it for:** FR-43, FR-275, FR-277, FR-390, NFR-24, NFR-110 to NFR-115, NFR-167, UC-13.
- **Why we chose it:** the ARD names them as the benchmark sets for the study (ARD §1.1, §1.3). The
  choice of public instances over private ones is partly forced: there is no company yet (R1), so
  there are no real days to benchmark on (the pilot's days are added when available, FR-276).
- **Alternatives we rejected, and why:** none recorded for the choice of Solomon. **No recorded reason**
  why Solomon and Gehring-Homberger rather than other sets. Open question: why Solomon and
  Gehring-Homberger rather than another benchmark family?
- **Version and when adopted:** Solomon files in the validator's tests since 2026-11-14 (data README);
  the study is milestone M11 (roadmap §2.3) and the `vrplib` reader is "Alpha (validator tests), B"
  (TS §8). 
- **Revisit when:** the pilot supplies real days (FR-276), or a result shows the instances do not
  represent DispatchFlow's days (Inferred).
- **Questions Avi may ask:**
  - **Q:** What are the Solomon benchmarks?
    **A:** The standard public set of VRPTW test problems: 56 instances of 100 customers in six classes,
    C1, C2, R1, R2, RC1 and RC2, each with a published best-known solution (FR-43; ARD glossary).
  - **Q:** Why use them and not real data?
    **A:** They are the field's common yardstick, so a result can be compared with the literature, and
    we have no company yet (R1). Real days are added when the pilot provides them (FR-276).
  - **Q:** Your day has up to 200 stops and Solomon has 100 customers. Is that a mismatch?
    **A:** We also run the 200-customer Gehring-Homberger instances, offline (FR-275), and the Alpha's
    own benchmark is a synthetic day of 200 stops and 15 vehicles (ARD §5.2 criterion 3; #135).
  - **Q:** Solomon's objective is vehicles then distance. Yours is not. How do you compare?
    **A:** Both our solvers are scored by the shared objective, with factor 1, no buffer and no fixed
    vehicle cost (NFR-110), and we also report the gap from the best-known solutions (FR-277). The
    validator is tested against the best-known solutions' published distances (NFR-167).
  - **Q:** Where are the benchmarks used today?
    **A:** In the validator's tests: six instances and their best-known solutions are accepted
    (NFR-167). The solver comparison is Version 1.0 (slide 18).

### p95 and how we measure

- **What it is:**
  - A **percentile** **(general)**: the value that a given share of measurements does not exceed. Sort
    100 measurements from fastest to slowest; the **95th percentile (p95)** is the 95th one. Nineteen of
    every twenty are at or below it; the slowest five are not.
  - **Small example (illustration):** 100 preview times where 95 are 3 seconds and 5 are 40 seconds. The
    average is 4.85 s and looks fine; the p95 is 3 s but the worst 5% are 40 s. A p95 target of 30 s
    would fail only if more than 5 of them exceeded 30 s. To judge the tail, read p95 beside the
    maximum.
  - **Why p95 and not the average** **(general)**: an average hides the slow tail that a dispatcher
    feels; a maximum is set by one freak sample; p95 says "19 times out of 20". With fewer than 20
    samples, p95 equals the maximum, so the number of samples matters.
  - **The measuring rule** (ARD chapter 4, §4.1.1): "Every target below will be measured on a realistic
    full delivery day of 200 stops and 15 routes: on the server, on a mid-range laptop (4 cores, 8 GB of
    memory) and on a mid-range Android phone (Galaxy A5x class), at the 95th percentile over at least
    100 samples." In the repository this is NFR-181, with NFR-241 defining "mid-range": a laptop with 4
    cores, 8 GB of memory and integrated graphics under 4 years old; an Android phone of the Galaxy A5x
    class under 3 years old. TS §17.4 says how each is measured (OpenTelemetry spans, Playwright, k6,
    Lighthouse CI).
  - **Where the numbers come from:** 200 stops and 15 routes are the system's hard limits (NFR-04,
    NFR-05; ADR-060), so a target is measured at the worst day the system accepts.
  - **The targets on slide 15:** re-optimization preview ≤ 30 s, p95 (NFR-07); daily solve limit
    5–45 s, configurable (NFR-06, hard limit, not a percentile); server answers ≤ 500 ms, p95, for
    requests that do not solve (NFR-59); stop updates reach the map ≤ 5 s, p95 (NFR-09); downtime ≤ 1% in
    operating hours (NFR-29, about 8 minutes in a 14-hour day, measured monthly); Hebrew and English on
    every screen (NFR-27). All are **targets, not measured results**: nothing in the system is measured
    yet, because the features are not built.
  - **Load test (NFR-10, NFR-59):** 15 phones, each sending a position every 30 s and a report about
    every 2 minutes, and 5 web sessions, for 10 minutes with k6; fewer than 1% of requests may fail, and
    a request fails on a server error or an answer over 2 seconds (NFR-10, NFR-237 to NFR-239).
- **Where it appears in the deck:** slide 15 (three of the six cards say "p95": NFR-07, NFR-59 and
  NFR-09; notes: "at the 95th percentile over at least 100 samples"), slide 7 (goal 3: "a repair
  preview within 30 s") and slide 6 (its notes cite NFR-07 for the "Re-plans, fewest moves" column).
- **What we use it for:** NFR-07, NFR-08, NFR-09, NFR-57 to NFR-61, NFR-109, NFR-180, NFR-181, NFR-241,
  TS §17.4.
- **Why we chose it:** **No recorded reason** for the choice of the 95th percentile, of 100 samples, or of
  the "realistic day" definition; the ARD and NFR-181 state them. The statistical reasons above are
  general. Open question: why p95 and why at least 100 samples (rather than p99 or the average)?
- **Alternatives we rejected, and why:** none recorded. Note that some targets are different by design:
  NFR-119 holds the insertion study's 5-second limit "at the 99th percentile inside the optimization
  service", and ADR-051 subtracts the validator's measured 99th-percentile time from the search budget,
  so the whole call stays inside 5 seconds.
- **Version and when adopted:** the measurement tools are adopted with the features; NFR-07 is measured at
  M9 and the live map at M8 (roadmap §2.3). Nothing on slide 15 is measured in the Alpha except what the
  Alpha builds, which is the solve limit and the travel-time matrix time (NFR-57, M3).
- **Revisit when:** Q-90's limits move (a larger company), which would reopen NFR-07 (Q-90).
- **Contradictions and cautions to know before the exam:**
  - The ARD says every target in chapter 4 is measured at p95 over at least 100 samples. NFR-181, the
    row that carries the rule, lists only NFR-08, NFR-09, NFR-57 to NFR-61, NFR-109 and NFR-180.
    NFR-07 states its own p95, NFR-06 is a limit and NFR-29 a monthly share. So the rule is not
    uniform across the rows.
  - Slide 15 shows NFR-59 and the notes call these "main non-functional requirements"; NFR-59 is a
    Should, and NFR-181 is a Should too.
- **Questions Avi may ask:**
  - **Q:** What is p95, and why not the average?
    **A:** The value that 95% of measurements are at or below. The average hides the slow tail; p95
    says that 19 times out of 20 the dispatcher gets the answer within the target (general; ARD §4.1.1).
  - **Q:** Why at least 100 samples, on 200 stops and 15 routes?
    **A:** With 100 samples, p95 is set by the slowest five, not by a single outlier. 200 stops and 15
    routes are the limits the system accepts (NFR-04, NFR-05), so each target is measured on the
    hardest day it must handle. No document records why 100 was chosen (an open question above).
  - **Q:** Have you measured any of these?
    **A:** No. They are targets. The Alpha measures the solve limit and the matrix time (NFR-06, NFR-57);
    the rest are measured with the features in Semester B (roadmap M8, M9; TS §17.4).
  - **Q:** Why is the solve limit not a p95?
    **A:** It is a configured limit: a solve stops at it and returns its best plan (FR-19, NFR-06). The
    p95 targets are for responses the system does not control by a clock.
  - **Q:** What does "mid-range laptop" mean?
    **A:** 4 cores, 8 GB of memory, integrated graphics, under 4 years old; for phones, a Galaxy A5x
    class device under 3 years old (NFR-241).

### DDD and hexagonal architecture

- **What it is:**
  - **Domain-driven design (DDD)** **(general)**: model the software on the business domain, with the
    business rules in a core that experts could read, and one shared vocabulary. Terms in the order an
    examiner asks:
    - **Bounded context:** a part of the system inside which a word has one meaning, owned by one team.
      "A boundary is drawn where the language changes or a consistency rule stops" (DL §1). Example: a
      *route* in Planning is intent the dispatcher edits; in Live Operations a *route run* is what a
      driver did, and the two must never contend (BR-76; DL §1).
    - **Aggregate:** a cluster of objects changed together as one unit, behind one root that guards its
      invariants. "An aggregate is drawn around a consistency rule, not around a noun or a table"
      (DL §3.1). Between aggregates only IDs are held; a transaction changes one existing aggregate and
      saves it with a version check (DL §3.1; BR-76; ADR-063).
    - **Ubiquitous language:** one word per concept in code, screens and documents; the English terms and
      their Hebrew screen terms are in DL §17, with a list of "words not used".
  - **Hexagonal architecture (ports and adapters)** **(general)**: the business core sits in the middle
    and knows nothing about the outside. It owns **ports** (interfaces named in domain language, for
    example `RouteOptimizer`, not `OptimizerHttpClient`); **adapters** at the edge implement them (web
    controllers, database repositories, the OSRM client, the SMS provider). "Dependencies point inward
    only" (TS §2.1). The domain "imports no framework, I/O or transport type" (ADR-001), apart from the
    persistence annotations ADR-126 lists.
  - **The eight modules** of the core: `access`, `audit`, `fleet`, `liveops` (Live Operations),
    `messaging` (Recipient Messaging), `orders` (Customers & Orders), `planning` and `reporting`. With
    the Python optimization service they are the **nine bounded contexts** (DL §1; ADR-040;
    bounded-contexts.md). The core is a modular monolith: one deployable, one module per context.
    Planning and Optimization are the core subdomains; the rest are supporting or generic (DL §1).
  - **The 20 aggregates** (DL; counted as `extends AggregateRoot` in the code; the visual guide lists
    them). Audit has none, and the Python domain has none:

    | Module | Aggregates |
    |---|---|
    | Access | `UserAccount` (a person's sign-in and roles), `Session` (one signed-in device), `CompanyProfile` (the company's settings, one per company) |
    | Fleet | `FleetRegister` (depots and vehicles), `Driver`, `DayRoster` (who works and with which vehicle on one date) |
    | Customers & Orders | `Customer`, `Order`, `ImportBatch` (an uploaded file, previewed then confirmed) |
    | Planning | `Plan` (the intent for one date), `SolveJob` (one queued or running call to the optimizer), `ReoptimizationProposal`, `PlanningSettings` |
    | Live Operations | `Delivery` (the facts recorded for one stop), `RouteRun` (a route being driven), `Alert` |
    | Recipient Messaging | `StopMessages`, `RatingRequest`, `MessagingSettings` |
    | Reporting | `Baseline` (the nearest-neighbour plan a plan is compared with) |

    3 + 3 + 3 + 4 + 3 + 3 + 1 = 20.
  - **How the modules talk:** one-way module graph; a module's contract is three packages, `api` (what
    others call), `events` (what they hear) and `spi` (ports it owns for others to implement); "No
    domain object crosses a boundary"; each module owns its tables in its own PostgreSQL schema (DL §2.3).
    Planning reaches the Python service over HTTP behind ports (ADR-040).
  - **How it is checked.**
    - **Today, in the core:** ArchUnit rules run in the build: the domain's purity rules (imports only the
      JDK, the shared kernel, its own domain and events, pure libraries and persistence annotations; no
      clock, no random IDs, no I/O, no generic exceptions for business rules), package rules, application
      rules, persistence rules and transaction rules (`src/test/java/com/dispatchflow/architecture/`; ADR-040,
      ADR-126, ADR-129).
    - **Spring Modulith's `ApplicationModules.verify()`** (no cycles between modules; modules use only each
      other's exposed packages) is decided in ADR-040 and planned for the Alpha (roadmap §4.1) but is
      **not yet a dependency of the core** (core `pom.xml`; architecture.md; core CLAUDE.md: "Review
      checks an adapter's use of another module until Modulith's `verify()` runs").
    - **In the optimizer:** import-linter contracts forbid the domain from importing FastAPI, Pydantic,
      OR-Tools, PyVRP, Numba, clocks, randomness or I/O, and keep the validator, objective and drop
      reasons from importing `problem` (`pyproject.toml`).
- **Where it appears in the deck:** slide 19 (under In progress: "Domain layer: the modules and their rules"; "Database:
  mapping and migrations"), slide 8 (notes: the core service holds every record and is the only part the
  apps call; the optimization service sits behind one solver port).
- **What we use it for:** the whole core and the optimizer; it makes the rules testable without a web
  server, a database or a solver, and every outside system replaceable and fakeable (ADR-001; TS §2).
- **Why we chose it:** (ADR-001, decided 2026-10-30) the rules are the product; outside systems change
  and fail; two solvers sit behind one port; the testing rules need a named interface to fake; and
  several people work on separate parts, so a package boundary matching an area of ownership keeps
  changes apart. ADR-040 (2026-11-13) settled the context map and the enforcement ADR-001 left open.
- **Alternatives we rejected, and why:**
  - *Classic layers (controller, service, repository) with JPA entities as the domain:* the domain
    imports JPA and Spring, so a rule can only be tested with a framework around it, and an outside call
    sits inside a service with no port to fake (ADR-001).
  - *Microservices, one per context:* three people (now four) deploy to a single VM (NFR-14); every
    boundary needs a versioned contract and a build; "a package boundary costs far less to move than a
    network boundary" (ADR-001; TS §2).
  - *A modular monolith without hexagonal internals:* ownership boundaries without testable rules or
    swappable systems (ADR-001). *Clean Architecture:* more ceremony for the same separation (TS §2,
    ADR-040). *A Maven multi-module build, ArchUnit alone, jMolecules:* ADR-040.
  - *A flat or layered Python optimizer:* the optimizer is one context with `domain`, `application`,
    `adapters` (ADR-001).
- **Amendments:** ADR-001 is "Accepted; amended by ADR-040 and ADR-126". ADR-040 replaces ADR-001's
  package layout (`api` beside `domain`) with `api`, `events`, `spi`, `domain`, `application`, `adapter`
  and settles the context map and its enforcement. ADR-126 (2026-11-23) replaced jOOQ with JPA and lets
  the domain classes carry their own persistence annotations, instead of a second set of entity classes
  with mappers. That removes the "three classes for one concept" cost ADR-001 listed as Hard, at the price
  of a domain no longer free of annotations; ArchUnit keeps it to the listed annotations (ADR-126;
  TS §2.1). ADR-001's context text still speaks of "organization" and "three people"; ADR-024 says it
  overrides those mentions. See [JPA replacing jOOQ](#jpa-replacing-jooq).
- **Version and when adopted:** domain code for every context is in the tree, ahead of its milestone
  (roadmap §2); slide 19 shows the domain layer as in progress. The application layer is declared as
  signatures whose bodies throw, except the parts the Alpha has built (ADR-119). Java 25 and JPA changed
  what ARD Table 4.1 says (Java 21, jOOQ): ADR-038 and ADR-126 (slide 19 notes).
- **Revisit when** (ADR-001, ADR-040): two modules change together in most pull requests (merge them); a
  module needs to scale, deploy or fail apart, or the single-VM rule (NFR-14) is lifted (split it,
  following DL §2.3); a context holds no rule and no outside system (flatter layout); Modulith's
  `verify()` passes while a boundary breach reaches review (add an ArchUnit rule). ADR-126: native SQL
  reads pile up in Semester B (add jOOQ for reads only).
- **Contradictions and cautions to know before the exam:**
  - TS §3 says "nine contexts"; ADR-040 says eight core modules. Both are right: eight are
    core modules and the ninth is the Python optimization service (DL §1).
  - architecture.md (around its closing section) still says no module's schema, tables or persistence
    adapters are in the tree. The code has migrations V1 to V12 and the persistence adapters
    (`db/migration`), and bounded-contexts.md says so. The sentence in architecture.md about Spring
    Modulith not being a dependency is still true. Do not quote architecture.md on persistence.
- **Questions Avi may ask:**
  - **Q:** What is DDD, in one sentence?
    **A:** Build the software around the business rules and language, with boundaries where the language
    changes: eight modules in the core, one Python service, and twenty aggregates that each protect one
    consistency rule (DL §1, §3.1).
  - **Q:** What is hexagonal architecture, and what do you gain?
    **A:** The domain owns ports and knows no framework; adapters for the web, the database, OSRM or SMS
    implement them. The rules run as plain unit tests, and an outside system is replaced or faked by one
    adapter (ADR-001; TS §2.1).
  - **Q:** How do you stop the dependencies from drifting?
    **A:** ArchUnit rules in the build check the domain's purity and the layers; import-linter does it in
    the optimizer. Spring Modulith's `verify()` for module cycles is decided and planned for the Alpha but
    not added yet; until then review checks module use (ADR-040; core CLAUDE.md).
  - **Q:** Why a modular monolith and not microservices?
    **A:** One VM and one Compose command are the first rule for close calls (TS §1); microservices would
    add nine services and distributed transactions for no gain (TS §2). A module can become a service
    later by changing adapters only (DL §2.3).
  - **Q:** Is this too much structure for four people?
    **A:** It costs boilerplate: each module carries the same package layout (ADR-001 "Hard"; ADR-040
    "Hard"). The domain code is already in the tree with its rules under test (slide 19 shows the layer as in
    progress), so much of the cost is paid; the gain is that the Alpha's adapters build on rules that are
    tested. The recorded trigger to flatten a module is
    a context with no rule and no outside system (ADR-001).
  - **Q:** You put JPA annotations in the domain. Is that still hexagonal?
    **A:** Only the persistence annotations ADR-126 lists, and ArchUnit refuses anything else of JPA in
    the domain. The alternative was a second set of entity classes and a mapper per aggregate, which
    doubles the classes (ADR-126, 2026-11-23).
  - **Q:** What is an aggregate, and name some.
    **A:** The unit one transaction changes, behind a root. `Plan`, `Order`, `Customer`, `Delivery`,
    `DayRoster` and `Baseline` are examples; there are 20 (table above).
  - **Q:** Why is the optimizer a separate service and a separate context?
    **A:** Its ecosystem is Python, its work is CPU-bound, and it "knows nothing about the core" (DL §2.2;
    ADR-002).

### Idempotency keys and offline reports

- **What it is:**
  - An **idempotent** operation gives the same result however many times it is run **(general)**. An
    **idempotency key** is a unique label on a request, so the server can tell a retry from a new request.
  - **The problem (R9, ARD Table 5.1):** "Reports sent without a connection are lost or applied twice".
    A driver's phone has no signal, so reports wait on the phone and are sent later, over a connection
    that can drop halfway: the same report can arrive twice, and a late one can arrive after the stop has
    left the driver's route (ADR-087 "Context").
  - **Example (illustration):** a driver marks stop 7 *delivered* in a lift. The request reaches the
    server but the answer is lost, so the phone sends it again. Without a key, the server records two
    deliveries and could send two SMS messages. With a key, the server finds the key, sees the same body
    and returns the first answer: "A report received twice takes effect once, and the repeat gets the
    first answer" (BR-28).
  - **How it works (ADR-087, decided 2026-11-13):**
    - *On the phone:* every report is written first to an **outbox**, a table in the phone's encrypted
      database. The outbox row's `id`, a UUID made when the driver acts, is the `Idempotency-Key`. One
      sender loop sends the oldest report of a route first, so reports of one route go in the order they
      were made (FR-247). A report stays queued until the server acknowledges it (FR-248). On a network
      error or a 5xx answer it backs off 5, 10, 20, 40, then 60 seconds; a refused report (409 or 422) is
      shown to the driver; a rate-limit refusal is silent and keeps the report (NFR-100, NFR-101).
      Queued reports are sent within 60 seconds of the connection returning while the app is open
      (FR-246).
    - *On the server:* the key is scoped to the signed-in user (primary key `(user_id, idem_key)`,
      NFR-65). It stores the body's hash and the response. The same hash returns the stored response; a
      different body with a used key answers 409 `IDEMPOTENCY_KEY_REUSED` (NFR-130). The key row, the
      change and the audit record are written in one transaction.
    - *Late reports:* an outcome a driver recorded while the stop was on their route is accepted however
      late it arrives (BR-27); the first outcome wins; the phone's clock offset corrects the report's
      time (BR-114); a backdated report that would override a cancellation or move a stop off another
      driver's route can be held for the dispatcher (BR-132).
    - Position batches carry a user-scoped key too (NFR-285; ADR-093).
  - **Offline work in the requirements:** FR-69: the phone app shows the last received route, customer
    details and notes without a connection, with the route's date and when it was received. FR-70: a
    driver can start and finish a route and report stops without a connection, and capture proof too,
    which is sent with its report. Both are Must. NFR-64: a report the server has acknowledged is not
    lost when any one service crashes or restarts.
  - **In the web app, drivers work online only** (FR-326).
- **Where it appears in the deck:** slide 13 (UC-08: "No signal: reports sent later"; notes: "FR-69 and
  FR-70 (works without a connection; reports sent once, in order)"), slide 18 and slide 24 ("Offline work"
  is Version 1.0; "online only in the Alpha"). R9 itself, "Reports sent without a connection are lost or
  applied twice", is in ARD Table 5.1 and on no slide.
- **What we use it for:** FR-69, FR-70, FR-246 to FR-248, FR-331, BR-27, BR-28, NFR-64, NFR-65, NFR-100,
  NFR-101, NFR-130; ADR-087.
- **Why we chose it:** a phone on the road loses signal, and a driver's report must neither be lost nor
  doubled (ARD R9). ADR-087 adopted the design of the retired implementation plan: user-scoped keys, a
  `request_key` store on the server, and a per-route order in the outbox.
- **Alternatives we rejected, and why** (ADR-087): a key scoped to the whole system (NFR-65 scopes it to
  the user); answering a repeat with an error (BR-28 says the repeat gets the first answer); judging a
  late report against the plan as it is now (it would refuse a report on a stop that has since moved,
  against BR-27); sending queued reports in parallel or in any order (FR-247); showing a rate-limit
  refusal to the driver or counting it as an attempt (NFR-100, NFR-101).
- **Version and when adopted:** Version 1.0, Semester B: idempotent reports are milestone M8, the outbox
  and phone app M10 (roadmap §2.3; slide 28 "Offline work and photo proofs"). The core has the ports
  declared (`IdempotencyKey`, `ReportReceipts` in `liveops/application/port/out`) and the contract has
  no `Idempotency-Key` yet; nothing is built or tested end to end, so R9's early warning ("duplicate or
  missing outcomes in tests") cannot fire yet.
- **Known limits** (ADR-087 "Consequences"): no retention rule for `request_key` rows yet (the table
  grows); a phone offline for 14 days wipes its queued reports and proofs with the route data; a shared
  phone keeps the previous driver's encrypted reports until that driver signs in again.
- **Revisit when:** ADR-087 states no explicit trigger. Inferred: the pilot shows duplicate or missing
  outcomes (R9's early warning).
- **Contradictions and cautions to know before the exam:** the notes of slide 13 give "FR-69 and FR-70" as
  "works without a connection; reports sent once, in order". FR-69 is showing the last route offline,
  FR-70 is starting, finishing and reporting offline. "Sent once" is BR-28 and NFR-65; "in order" is
  FR-247.
- **Questions Avi may ask:**
  - **Q:** What is an idempotency key and why do you need one?
    **A:** A unique label on each report so a repeat takes effect once. A phone with a weak signal may
    send the same report twice; the key lets the server return the first answer instead of recording a
    second delivery (the ARD's R9; BR-28).
  - **Q:** Where is the key made, and what if the same key comes with a different report?
    **A:** On the phone, when the driver acts: the outbox row's UUID. The server refuses a used key with a
    different body, 409 `IDEMPOTENCY_KEY_REUSED` (ADR-087; NFR-130).
  - **Q:** What if a report arrives after the stop moved to another driver?
    **A:** An outcome recorded while the stop was on the driver's route is accepted however late it
    arrives, and the plan is reconciled and the dispatcher alerted; a backdated report that would
    override a cancellation or move a stop off another route can be held for the dispatcher (BR-27,
    BR-132; ADR-087).
  - **Q:** Is any of this in the Alpha?
    **A:** No. In the Alpha the driver uses the web app online only; offline work, the outbox and photo
    proofs are Version 1.0 (FR-326; slides 18 and 24).
  - **Q:** How do you test it?
    **A:** The ARD's plan is tests with a controllable clock and dropped connections, and R9's early
    warning is duplicate or missing outcomes in those tests (ARD Table 5.1). Nothing is built yet.
  - **Q:** What does a report need to be safe if the server crashes?
    **A:** A report the server has acknowledged is not lost when one service crashes or restarts
    (NFR-64); an unacknowledged report stays on the phone until it is acknowledged (FR-248).

### One company, no multi-tenancy

- **What it is:**
  - **Multi-tenancy** **(general)**: one installation serves several customers ("tenants") whose data
    must be kept apart, so every record carries a tenant key and every query filters on it.
  - DispatchFlow does the opposite: "One deployment serves one delivery company. There is no
    organization or tenant entity, and no table carries a company key" (ADR-024). There is no public
    sign-up; the first Admin account is created by a step on the server, with no default credential
    (FR-01, FR-291). The company's settings are one record (FR-125).
  - Withdrawn by this decision, never to be reused: BR-01 (tenant isolation), NFR-02, NFR-41, FR-78,
    FR-122, Q-13, Q-41, Q-61 (ADR-024; requirements.md preamble).
  - **Not removed:** access control. A valid token on every call, roles checked on the server, and a
    driver limited to the stops of their own routes (ADR-024; BR-02, NFR-85, NFR-176).
  - **Limits that go with it:** at most 15 vehicles and 200 stops (NFR-04, NFR-05); the system refuses a
    sixteenth vehicle and a 201st order (ADR-060; BR-36, BR-101). "Final" until a larger company asks
    (Q-90).
- **Where it appears in the deck:** slide 4 (the central box "DispatchFlow: one system for one company";
  notes: "One installation serves one delivery company"), slides 16 and 26 (R1: "No delivery company yet").
- **What we use it for:** it simplifies the whole system: no isolation filter on every query, no
  second organization in every test, no sign-up that could spend the paid geocoding quota, no platform
  operator role, no other company's solve delaying ours (ADR-024 "Consequences").
- **Why we chose it:** decided on 2026-11-03 (ADR-024 dated 2026-11-04): DispatchFlow is made for a
  single customer, one delivery company, "that company is the pilot's company too" and is not named yet
  (Q-01). "This is the cheapest moment to decide": no organization concept existed in `src/` or
  `contracts/` (ADR-024 "Context"). The ARD says the same: "One installation serves one delivery
  company, with one plan per day" (§4.3).
- **Alternatives we rejected, and why** (ADR-024): keep multi-tenancy for a possible second customer
  (no second customer exists; every query, test and sign-up flow would carry the cost); keep a company
  key on every table with one company in it (makes a later migration cheaper, but every query still needs
  the filter and every API test still needs to prove it).
- **Version and when adopted:** decided 2026-11-04, before the ARD; no tenancy code exists.
- **Consequences to own** (ADR-024): a second company needs its own deployment or a migration adding a
  company key to every table and query; tenant isolation no longer backs up the role checks, so FR-03,
  NFR-85, BR-02 and the tests of NFR-176 carry all of the access control; with no platform operator,
  recovering a lost Admin needs a second Admin (BR-19: the company keeps two active Admins) or a team
  member with server access (FR-292); the limits of 15 vehicles and 200 stops "were set for small
  businesses" and "a larger company reopens them".
- **Revisit when** (ADR-024): a second delivery company wants DispatchFlow (compare separate deployments
  with company keys; separate deployments stay simpler until running and upgrading them costs more than
  the migration); or the company's own structure needs separation, such as branches whose dispatchers
  must not see each other's data (that needs a scope inside the company, not a tenant).
- **Contradictions and cautions to know before the exam:** ADR-001's context still says "every entity
  belongs to exactly one organization (BR-01)"; ADR-024 states that it overrides those mentions.
  Quote ADR-024. The 15 and 200 limits were set before any company was identified (Q-90; R1), so they
  are assumptions about the company until one is found.
- **Questions Avi may ask:**
  - **Q:** Why no multi-tenancy? Is that not short-sighted?
    **A:** There is one customer, the pilot's company, and no second one exists. Multi-tenancy would put
    an isolation filter in every query and a second tenant in every test for a customer that may never
    come. A second company gets its own deployment, which stays simpler until running them costs more
    than a migration (ADR-024).
  - **Q:** What breaks if a second company appears?
    **A:** Every table and query would need a company key, or a second deployment is needed. That is
    recorded as the cost of the decision (ADR-024 "Hard").
  - **Q:** How does the first user get an account without sign-up?
    **A:** A step on the server, run only when no active Admin exists, creates the first Admin with a
    set-password link and no default credential, and leaves an audit record (FR-291, FR-01).
  - **Q:** If you have no company, how do you know 15 vehicles and 200 stops are right?
    **A:** We do not. They are final limits set for small businesses and reopen when a larger company
    wants the system (Q-90, ADR-024 "Risk"). The company is still unidentified (R1, Q-01).
  - **Q:** Does one company mean weaker security?
    **A:** Tenant isolation no longer backs up the role checks, so the role checks and the tests that
    prove them carry all of the access control (ADR-024 "Risk"; NFR-176).

### Data stays in Israel

- **What it is:**
  - The rule: "The server and its data, backups included, are hosted in Israel", with four accepted
    exceptions (NFR-209; NFR-262; ADR-077). In the project's rules: "Company and personal data stay in
    Israel. Code sends them to no outside service hosted elsewhere unless NFR-262 accepts it as an
    exception, and every outside service that receives company data is named in the data inventory
    (NFR-217)" (`.claude/CLAUDE.md`, Security).
  - **The four accepted exceptions** (NFR-262, ADR-077, decided 2026-11-14):

    | What leaves Israel | Service | What it receives |
    |---|---|---|
    | Phone alerts | Expo's push service, through APNs and FCM | Push tokens, and "something changed" only; no personal data (NFR-218) |
    | Builds and updates | EAS Build and EAS Update | The app's code |
    | App distribution | TestFlight and Google Play | Testers' store accounts |
    | Navigate | Waze or Google Maps, opened on the driver's tap | The stop's coordinates only, never a name, phone or address text; while navigating, the map app also gets the driver's live position (NFR-271) |

    Conditions: payloads carry no personal data; push tokens are removed at sign-out and revocation;
    Navigate carries coordinates only; all of it goes in the data inventory; legal advice (Q-42) checks
    it before the pilot handles real data (ADR-077).
  - **What stays in Israel:** hosting on one AWS virtual machine in the Tel Aviv region `il-central-1`,
    built with Terraform, capped at ₪550 a month (ADR-078); account emails through Amazon SES in Tel Aviv
    (ARD Table 4.1); map tiles, routing (OSRM on the OpenStreetMap Israel extract), crash reports
    (GlitchTip) and the monitoring stack run on that VM, so "no outside service is involved" (TS §13;
    ADR-079, ADR-084); self-hosted Nominatim replaces GovMap only if GovMap's terms fail (ADR-085).
  - **The rule behind the choices:** "Personal data stays in Israel (NFR-209). Anything that touches
    personal data is self-hosted when self-hosting is cheap, and an outside service needs an accepted
    exception" (TS §1, rule 2). Fonts and map tiles load from our own host and error reports go to our
    own GlitchTip (`.claude/CLAUDE.md`).
  - **The data inventory** (NFR-72, NFR-217) lists every kind of personal data kept, where, why, for
    how long and who can read it, and names each outside service that receives company data, what it
    receives and whether it is kept in Israel or an accepted exception. Today `docs/operations/
    data-inventory.md` names one service, GovMap; ticket #251 completes it, and TS §13 covers the rest
    until then (the inventory's own text).
  - **The law behind it** (ARD §4.3): Israel's Protection of Privacy Law, including Amendment 13, applies
    to tracking employees' locations, to sending customers' addresses to a geocoder, and to sending
    recipients' phone numbers to an SMS provider. Personal data is hosted in Israel and kept only for
    limited periods. This is risk R6 on the slides (L/H), the ARD's R7. Legal advice (Q-42) comes before real data; a staged pilot's
    classmates count as real data (FR-410; R6 on the slides).
- **Where it appears in the deck:** slide 15 (notes: "data hosted in Israel (NFR-209)"), slides 16 and 26
  (R6: "Location only on route; data in Israel"; notes: "location only during routes, data in Israel,
  short retention, no personal data in logs, legal advice before real data"), slide 4 ("Map tiles:
  Protomaps, served by us"; "OpenStreetMap + OSRM"), slide 5 (an Israeli SMS provider), slide 6 (the "Data in Israel" column: LionWheel "mostly"; Onfleet, Routific, OptimoRoute and Spoke
  Dispatch ✗).
- **What we use it for:** NFR-209, NFR-262, NFR-217, NFR-72, NFR-31 (retention), NFR-30 (location only
  while the route is in progress), NFR-218, ADR-075 (retention).
- **Why we chose it:** the privacy law (ARD §4.3), and "data stays in Israel; low latency for Israeli
  users" (ARD Table 4.1, hosting row). The exceptions exist because background alerts, store
  distribution and navigation have no Israeli alternative at no cost (ADR-077).
- **Alternatives we rejected, and why:** hosted logging, monitoring and identity services (personal data
  and telemetry would leave Israel, and the vendor would set retention); Google, Mapbox or HERE for maps
  and geocoding (terms forbid storing results or showing them on our map, per-element pricing, data
  leaves Israel); hosted Sentry (needs an exception; GlitchTip on the VM speaks the same SDK) (TS §23;
  ADR-079). Twilio for SMS was ruled out at $0.2575 a segment (Q-96, ADR-031).
- **Version and when adopted:** the Alpha runs on laptops with synthetic data; no real personal data and
  no deployed server are involved (ARD §4.2.1). Hosting arrives with the pilot (milestone M13).
- **Revisit when:** ADR-077 sets none beyond legal advice (Q-42); Inferred: an outside service is added
  that touches personal data, or the legal advice says an exception is not allowed.
- **Contradictions and cautions to know before the exam:**
  - Whether GovMap itself is hosted in Israel is **not verified**: TS §13 says "Israel", but the data
    inventory says "as TS §13 records; not yet verified (#153)". The demo calls the real GovMap only in
    `real` mode, on synthetic and public addresses (ADR-139; data inventory). GovMap is not one of the
    four accepted exceptions (NFR-262). Be ready for "is the geocoder in Israel?".
  - An "Israeli SMS provider" (slide 5, ADR-031) is not the same as "the provider keeps data in Israel":
    where it holds the data is still to be confirmed (TS §13: "Confirm under Q-96"). The vendor is chosen
    by M12.
  - Slide 15's notes say "data hosted in Israel (NFR-209)" without naming the four exceptions, which the
    requirement carries. Name them if asked about push or Navigate.
  - Slide 6 gives our row a plain ✓ for data in Israel and LionWheel "mostly"; the same four exceptions
    apply to us. See the slide 6 question on it.
  - The data inventory is incomplete (one service so far) although NFR-217 requires every outside service
    to be named (#251).
- **Questions Avi may ask:**
  - **Q:** What does "data stays in Israel" mean in practice?
    **A:** The server and its data, backups included, are in AWS Tel Aviv; routing, map tiles, crash
    reports and monitoring run on that server. The only exceptions are push, app builds, the app stores
    and the hand-off of a stop's coordinates to Waze or Google Maps (NFR-209, NFR-262, ADR-077, ADR-078).
  - **Q:** Why Israel?
    **A:** Israel's Protection of Privacy Law, with Amendment 13, applies to tracking drivers, to sending
    addresses to a geocoder and to sending phone numbers to an SMS provider; we host in Israel and keep
    data for limited periods (ARD §4.3; the ARD's R7, R6 on the slides). Legal advice comes before real data (Q-42).
  - **Q:** Push notifications go through Apple and Google. Is that not leaving Israel?
    **A:** It is one of the four accepted exceptions. A push carries no personal data, only "something
    changed", and the app fetches the details with its own token (NFR-218; ADR-077).
  - **Q:** Is GovMap in Israel?
    **A:** It is Israel's national map service (ARD glossary), but its hosting location is not yet
    checked, and its terms restrict storing and combining its results without written approval, which we
    asked for on 27 November (data inventory; #153; slide 26 notes). Nominatim, self-hosted, is the
    fallback behind the same port (ADR-085).
  - **Q:** Where does the SMS provider keep recipients' phone numbers?
    **A:** Not decided. It must be an Israeli provider with a statement of where it holds data; a signed
    data agreement comes before real recipients get messages (ADR-031, Q-96, roadmap M12).
  - **Q:** What data does the Alpha handle?
    **A:** Synthetic data only, on our laptops (ARD §4.2.1). The only call to an outside service is the
    GovMap test, on synthetic and public addresses (ADR-139).

### Israel local time

- **What it is:**
  - The rule: "Every date, time window, shift and schedule is Israel local time" in the zone
    `Asia/Jerusalem`, "on clock-change days too" (BR-31; ADR-088; `.claude/CLAUDE.md`). A person or a
    device has no zone of its own.
  - **Why it needs a decision:** Israel changes its clocks, so a delivery date is 23, 24 or 25 hours
    long. A dispatcher types a window as wall-clock time, such as 09:00, but a travel duration is elapsed
    time. On a clock-change day 09:00 is 8 or 10 hours after the date's midnight, so wall-clock seconds
    and elapsed seconds differ by an hour for part of the day (ADR-088 "Context").
  - **What the code does** (ADR-088, decided 2026-11-13):
    - the shared kernel holds three values: `DeliveryDate`, `IsraelDateTime` (refuses a time in the hour
      the clock skips and reads a repeated hour as its first occurrence, BR-111) and `DaySeconds`
      (elapsed seconds since the date's local midnight);
    - a solve works in `DaySeconds`: the core converts every window, shift and depot hour once, with
      `ZonedDateTime` in `Asia/Jerusalem`, so the solver and the validator "work with integers and never
      see a daylight-saving rule";
    - the domain never reads the clock: `now` and `today` come in through a `Clock` port;
    - the database keeps instants (`timestamptz`) apart from Israel-local values (`date`, `time`); the
      session runs in UTC; schedules run in the zone (a plan completes at 00:00 at the end of its date,
      BR-102);
    - the wire keeps instants as UTC RFC 3339 `date-time` and a time a person enters as the date plus a
      local `HH:mm` (ADR-155, 2026-11-28);
    - the core's JVM runs in Israel's zone (ADR-151) and the web tests run in New York's zone, so no
      code depends on the machine's zone (ADR-154).
  - **Travel times** are from the road network by time-of-day bucket, with no live traffic (ARD §4.3;
    ADR-048), which is a different thing: buckets are local times too.
- **Where it appears in the deck:** it is not named on any slide. It underlies every time shown: the
  windows and arrival times of slide 10, the 07:30 depot departure, the shifts of slide 23, and the
  Appendix A dates. It is stated in the ARD §4.3 ("all times are Israel local time").
- **What we use it for:** BR-31, BR-111, BR-102, ADR-088, ADR-155; the `DeliveryDate`, `IsraelDateTime`
  and `DaySeconds` values of the shared kernel (DL §3.3).
- **Why we chose it:** the company works in Israel (ADR-024) and windows and shifts are given as local
  times (BR-31). One zone for the system means a dispatcher, a driver and the server read the same date
  and the same 09:00 (ADR-088 "Consequences").
- **Alternatives we rejected, and why** (ADR-088): UTC everywhere, converted at the edges (windows and
  shifts are local times and a date's length varies; each consumer would handle 23- and 25-hour days);
  wall-clock seconds since midnight (an hour wrong on a clock-change day); a zone per user or per device
  (BR-31 makes everything Israel local time); Day.js for arithmetic (zones come through plugins); the
  browser's `Temporal` (not yet in every browser drivers use).
- **Consequences to own** (ADR-088): a time in the skipped hour is refused, and in the repeated hour it
  reads as its first occurrence, which a dispatcher meets on two days a year; `DaySeconds` is not a
  wall-clock offset, so code that adds it to local midnight is an hour wrong on a clock-change day; the
  JDK must be patched when Israel's rules change; a drifting server clock misjudges staleness (chrony on
  AWS Time Sync is the control).
- **Version and when adopted:** the shared values and the optimizer's time model are in the domain code
  (slide 19 lists the domain layer as in progress); the wire format settled in ADR-155 for the first operations (`openPlan`, `requestSolve`).
  A solve reads its inputs in elapsed seconds in the Alpha.
- **Revisit when** (ADR-088): a second company or work outside Israel appears (then a zone per company);
  Israel changes its daylight-saving rules (check the JDK's tzdata).
- **Questions Avi may ask:**
  - **Q:** Why one time zone for everything?
    **A:** The company works in Israel, and windows and shifts are given as local times. One zone keeps a
    dispatcher, a driver and the server reading the same 09:00 (BR-31; ADR-088).
  - **Q:** What happens on the day the clocks change?
    **A:** The date is 23 or 25 hours long. The core converts local times to elapsed seconds once, at the
    edge of a solve, so the solver never sees a daylight-saving rule. A time in the skipped hour is
    refused; a time in the repeated hour counts as its first occurrence (ADR-088; BR-111). The tests
    include clock-change days (ADR-088).
  - **Q:** Why not store everything in UTC?
    **A:** We do store instants in UTC in the database and on the wire; but windows and shifts are
    wall-clock times and a date's length varies, so Israel-local values stay as such, and each is
    converted at one place (ADR-088; ADR-155).
  - **Q:** What if a driver's phone is set to another zone or has the wrong clock?
    **A:** The phone has no zone of its own in the system. The server corrects a report's device time by
    the phone's clock offset (BR-114; ADR-087).
  - **Q:** What does a solve use for time?
    **A:** Integers: elapsed seconds since the date's local midnight (`DaySeconds`) (ADR-088).

## Course terms

### Requirement IDs and priorities

- **What it is:**
  - **IDs.** Every row of `docs/requirements/requirements.md` has a stable ID with a prefix:

    | Prefix | Means | Example |
    |---|---|---|
    | **FR-** | Functional requirement: something a user or caller can do | FR-17: a solve assigns orders to vehicles, orders the stops and gives each stop a planned ETA |
    | **BR-** | Business rule or invariant: a constraint the domain always enforces | BR-05: capacity never exceeded |
    | **NFR-** | Non-functional requirement: a quality with a number (speed, security, persistence, platform) | NFR-07: preview within 30 s at p95 |
    | **Q-** | Open question or the record of how one was resolved | Q-50: what the baseline obeys |
    | **UC-** | Use case: a main flow and its failures, traced to the rows it exercises | UC-06: planning the day |

    The ARD adds **R-** for risks (R1 to R10) (ARD Table 5.1); the slides number the seven they
    show R1 to R7. Counted from the file on 29 November 2026:
    404 FR rows, 135 BR rows, 280 NFR rows, 93 Q rows and 14 UC rows.
  - **Why IDs are never renumbered:** "Never renumber or reuse an ID; ADRs, tests and issues cite them"
    (`docs/CLAUDE.md`). A withdrawn ID stays retired: FR-78, FR-122, BR-01, NFR-02, NFR-41, Q-13, Q-41, Q-61
    (ADR-024), FR-50, FR-295; some numbers were never used (requirements.md preamble). A split row keeps
    its ID for its core statement and each other part takes the next free ID and sits directly under it
    (`docs/CLAUDE.md`). That is why IDs in the file are not in numerical order: FR-17, FR-18 and FR-223
    sit together. "An ID identifies a requirement and does not imply an order" (ARD §3).
  - **Priorities: MoSCoW** **(general)**: Must, Should, Could, Won't. As the requirements use it:
    **Must**, "the functions DispatchFlow cannot do without" (ARD chapter 3); **Should** and **Could** are
    lower priorities, listed in the repository only (ARD §3); **Won't** is the section *Non-goals*
    (requirements.md preamble). FR rows have a Priority column. BR and NFR rows state "Priority: Must"
    (or Should or Could) at the end of the text if they have one, and many have none (requirements.md
    preamble). By count, FR rows: 256 Must, 99 Should, 49 Could (counted 29 November 2026).
  - **Must is not "in the Alpha".** FR-42 (our own solver) and FR-364 (leave at the door) are Musts built in
    Version 1.0. The Alpha is a slice of the Musts (ARD §5.2). In the plan, "Every Must stays until the
    review on 12 January, where the Semester B Musts that no longer fit are lowered" (R2; Q-63). FR-13,
    FR-21 and FR-47 stay Must (Q-63). R2's mitigation: "Could requirements wait for Version 1.0" (ARD
    Table 5.1).
  - **Other columns:** *Size* (XS to XL) is set by the team when it sizes the work; *Enforced by* names the
    test that enforces the row, blank until it is implemented (`docs/CLAUDE.md`). Today few rows have
    one (for example FR-15 and FR-19 cite `RequestSolveTest` and `PlanControllerIT`).
  - **Rules for rows** (`docs/CLAUDE.md`): one testable thing, about 25 words and at most 40; links
    between rows are reference-style; `ADR pending: <title>` marks a decision the requirements rely on
    with no ADR yet.
  - **What the ARD holds:** only the Must requirements, as a hierarchy following the delivery day,
    "under the same IDs" as the repository (ARD §3; slide 14 notes).
- **Where it appears in the deck:** on nearly every slide as small captions: slide 5 (FR-49, FR-351 to
  FR-354; ADR-031), slide 6 (notes: FR-17, FR-35 to FR-37, FR-38, FR-39, FR-42, FR-43, NFR-07), slide 9 (UC-01
  to UC-14), slides 11 to 13 (the steps' requirements), slide 14 (FR-10, FR-17, FR-18, FR-26, FR-33,
  FR-35, FR-36, FR-364, FR-366, FR-49, FR-351, FR-357, FR-30), slide 15 (NFR-07, NFR-06, NFR-59, NFR-09,
  NFR-29, NFR-27), slides 20 to 25 (FR captions); "Musts" on slides 14 and 26.
- **What we use it for:** `requirements.md` "states what it must do" and the team reads "the relevant
  parts before proposing work" (`.claude/CLAUDE.md`); tests, ADRs and issues cite the IDs. The file's
  sections are Purpose and scope, Functional requirements, Business rules and invariants, Non-functional
  requirements, Non-goals and Open questions (requirements.md).
- **Why we chose it:** the ARD follows the course ARD template (ARD cover). **No recorded reason** for
  choosing MoSCoW, or for the split into FR, BR and NFR. Open question: was MoSCoW chosen by the
  team or required by the course template?
- **Precedence:** `requirements.md`, then the domain document, then the tech stack; an accepted ADR beats
  a design document; the ARD is a snapshot of 12 to 15 November, so where the repository has moved on the
  repository wins (`.claude/CLAUDE.md`; ADR-093). Behaviour found in code is evidence of a requirement,
  never proof of one (`.claude/CLAUDE.md`).
- **Version and when adopted:** the file was restored on 2026-10-26 (git log) and aligned with the ARD on
  2026-11-11 (#46).
- **Revisit when:** not applicable; the ID rule is permanent.
- **Contradictions and cautions to know before the exam:** the ARD table of non-functional requirements
  shows its IDs in a different order from the repository; the IDs and content are the same. Slide 15's
  NFR-59 is a Should in the repository, while the slide sits under "Main non-functional requirements".
- **Questions Avi may ask:**
  - **Q:** What do FR, BR, NFR, UC and Q mean?
    **A:** Functional requirement, business rule, non-functional requirement, use case and open question.
    Each row has a stable ID; the ARD shows the Musts under the same IDs the repository uses (ARD §3;
    requirements.md).
  - **Q:** Why do the IDs jump around, and why are they never renumbered?
    **A:** A row is split by adding the next free ID, never by renumbering, because ADRs, tests and
    issues cite the IDs (`docs/CLAUDE.md`). Withdrawn rows stay retired (for example BR-01 when
    multi-tenancy was dropped).
  - **Q:** What does Must mean, and does every Must go into the Alpha?
    **A:** Must is what DispatchFlow cannot do without (ARD §3). No: the Alpha is a narrow slice. Musts
    like leave-at-door and our own solver are Version 1.0, and on 12 January we compare the real weeks
    with the plan and lower the Semester B Musts that no longer fit (ARD §5.2; R2; Q-63).
  - **Q:** Why is [a particular requirement] a Must?
    **A:** Ask which row. For the ones on slide 14: the ARD keeps only the Musts, and the team's rule is
    that a priority changes only by a recorded decision (Q-63). Rows the mentor requested on 10 November
    are Musts (FR-364, FR-366, FR-49).
    Open question: is there a written rule for what makes a requirement a Must?
  - **Q:** Is the ARD still accurate?
    **A:** It is a snapshot. The repository is current: for example Java 25 replaced Java 21 (ADR-038) and
    JPA replaced jOOQ (ADR-126). The ARD's numbers still hold unless a row says otherwise.

### ARD, ADD and ADRs

- **What it is:**
  - **ARD**, the Application Requirements Document: "the course document" that states the problem, the
    people, the main functional and non-functional requirements, the risks and the plan for the Alpha. It
    is derived from the course ARD template (last revised 21 October 2018). Ours is dated 12 November
    2026, was submitted by the end of 15 November, and is the subject of the oral exam on 1 December (ARD
    cover; roadmap §1). It lives as a PDF built outside the repository,
    [`docs/requirements/ARD/DispatchFlow_ARD.pdf`](../../requirements/ARD/DispatchFlow_ARD.pdf).
    The ARD is a snapshot; the living statement of what the system must do is
    [`requirements.md`](../../requirements/requirements.md).
  - **ADD**, the Application Design Document: "the course document, after this one, that describes how
    DispatchFlow will be built" (ARD glossary). It is due by the end of 5 January 2027, together with the
    usability-study plan (roadmap §1; ticket #124). It lives outside the repository in the faculty's
    template, and "points to the design rather than restating it": the domain document gives the model,
    the tech stack the tools, the ADRs the reasons; each teammate writes the section for what they build,
    and diagrams are exported from the repository's Mermaid (#124). The ADD is the next document; the
    exam is on the ARD.
  - **ADR**, Architecture Decision Record: "one file per decision" in
    [`docs/ADRs/`](../../ADRs/README.md), named `ADR-NNN-short-kebab-title.md`, with a Context, a
    Decision, Consequences (Easy, Hard, Cost, Risk), Alternatives considered, and Revisit when
    (`docs/CLAUDE.md`). The ARD answers *what*; the architecture documents *how*; ADRs *why*. "Record a
    decision *not* to adopt something too, with the trigger that would reopen it" (`docs/CLAUDE.md`).
  - **ADR statuses** (`docs/CLAUDE.md`):

    | Status | Meaning | Example |
    |---|---|---|
    | Proposed | Written, not yet accepted; code it governs does not merge | none today |
    | Accepted | In force | ADR-024 |
    | Accepted; extended by ADR-NNN | The later ADR adds to this one without changing course | ADR-032, extended by ADR-048 |
    | Accepted; amended by ADR-NNN | The later ADR replaces part of this one; the rest stands | ADR-001, amended by ADR-040 and ADR-126 |
    | Superseded by ADR-NNN | The later ADR replaces this one whole | ADR-003, replaced by ADR-035; ADR-007 by ADR-041; ADR-037 by ADR-123 |

    Accepted ADRs are never rewritten: "To change course, write a new one." Of the 162 ADR files on 29
    November, 153 are Accepted in some form (56 plain, 97 extended or amended) and 9 are Superseded; none
    is Proposed (counted from the status lines). The next free number is 163.
  - **Which wins** (`.claude/CLAUDE.md`; ADR-093): `requirements.md`, then the domain document, then the
    tech stack. An accepted ADR stands until a new ADR supersedes it: where it and a design document
    disagree, build from the ADR and correct the document. On when a tool is adopted, TS §20 wins over the
    roadmap; on milestones and dates, the roadmap wins. An accepted ADR comes before the code it governs
    merges.
- **Where it appears in the deck:** slide 1 (the exam is "on the ARD"; "The ARD we submitted on 15 November
  is open on the laptop"), slides 2 and 3 (Part 1 follows the ARD's own order), slide 8 notes ("The
  detailed design belongs to the ADD"), slides 5, 11, 12, 15 and 19 notes (ADR-031, ADR-032, ADR-086, ADR-002,
  ADR-126, ADR-038), slide 27 ("ADD due", ticket #124), slide 29 notes
  ("a new ADR supersedes ADR-139").
- **What we use it for:** the ARD is the exam's subject; the ADRs are the recorded reasons for every choice
  the team may be asked to justify; the ADD is the course deliverable of 5 January.
- **Why we chose it:** the ARD and the ADD are course deliverables. For ADRs, the project's own rule:
  record every architectural decision, including a decision not to adopt something, with the trigger to
  revisit it (`.claude/CLAUDE.md`, Engineering judgment). ADR-093 (2026-11-14) retired the implementation
  plan and let a roadmap hold the dates, so a set-in-stone plan does not mislead once the work moves.
- **Alternatives we rejected, and why:** a single implementation plan holding decisions and dates (retired
  by ADR-093: it had drifted from the decisions, still named Sentry and had no *abandoned* plan state).
- **Version and when adopted:** ARD submitted 15 November; the ARD PDF is committed under
  `docs/requirements/ARD/`; 162 ADRs by 28 November (the last, ADR-162, dated 2026-11-28).
- **Revisit when:** ADR-093 sets none beyond the rule that a change to a decision needs a new ADR.
- **Contradictions and cautions to know before the exam:** the ARD says Java 21 and jOOQ (Table 4.1) and a
  5 to 45 second limit; the repository says Java 25, JPA and 5 to 60 (ADR-038, ADR-126, NFR-06). The notes
  of slides 12 and 15 say requirements.md "has since widened" NFR-06; its history shows 5 to 60 from the
  start (see the VRPTW entry). Say "the ARD is a snapshot of 12 to 15 November; the repository is
  current".
- **Questions Avi may ask:**
  - **Q:** What is the difference between the ARD, the ADD and the ADRs?
    **A:** The ARD is the course's requirements document, submitted on 15 November and examined today. The
    ADD is the design document that follows, due 5 January, assembled from the domain document, the tech
    stack and the ADRs. ADRs are our one-decision-per-file records of why, with alternatives and the
    trigger to reopen each (ARD glossary; #124; `docs/CLAUDE.md`).
  - **Q:** What do "extended", "amended" and "superseded" mean?
    **A:** Extended: a later ADR adds without changing course. Amended: it replaces part and the rest
    stands. Superseded: it replaces the whole, and only the old status line changes. Accepted ADRs are
    never rewritten (`docs/CLAUDE.md`).
  - **Q:** The ARD is already out of date, is it not?
    **A:** In the tools, Java 25, JPA, pnpm and a larger server (ADR-038, ADR-126, ADR-039, ADR-078);
    in the Alpha, forms for customers and orders; and since 27 November, GovMap's terms. The ARD is a
    snapshot and the repository holds the current decisions, each with its ADR. The NFR-06 range never
    changed: our requirements always allowed 60 s, and the ARD committed to 45.
  - **Q:** Why 162 ADRs for a four-person project?
    **A:** A rule of the project: every architectural decision, including decisions not to adopt
    something, is an ADR with a revisit trigger (`.claude/CLAUDE.md`). Many record the review of a
    built layer, for example ADR-111 to ADR-118 after the domain layer's review (ADR index). The cost is
    a lot to read; the index lists each status.
  - **Q:** Which document wins when they disagree?
    **A:** `requirements.md`, then the domain document, then the tech stack; an accepted ADR beats a
    design document; the roadmap wins on dates (`.claude/CLAUDE.md`; ADR-093).

### Alpha, Version 1.0 and "if time allows"

- **What it is:**
  - **Alpha** (ARD glossary "Alpha": "The proof-of-concept version of DispatchFlow (Section 5.2)").
    In the course, the Alpha is "set with the mentor at this meeting" (the exam, roadmap §1; slide 17
    notes); it is graded as a demo: the hackathon on 29 December asks for "a working Alpha shown at the
    end of the day, even if not fully tested" (10%), and the Alpha demo of 12 January is 40% (roadmap
    §1, "the syllabus").
  - **The ARD's goal for the Alpha:** "prove the technical core of DispatchFlow: that a real day's
    orders can be loaded, placed on the map, and turned by OR-Tools into routes that the feasibility
    validator accepts, within the time a dispatcher can wait, and shown to the dispatcher in the web app.
    We deliberately keep the Alpha narrow" (ARD §5.2).
  - **Our committed slice** (ARD Table 5.2; slide 18 column "Committed"):
    1. fleet by form: one depot, vehicles with capacities, drivers with a date's shifts (FR-04 to FR-06,
       FR-54);
    2. customers and orders by form or CSV, the file all or nothing (FR-08 to FR-10). Customers and
       orders by form is our one addition to ARD Table 5.2, decided on 23 November (slide 18 notes);
    3. addresses geocoded, doubtful matches flagged, locations dragged into place (FR-12, FR-63, FR-14);
       geocoding is in the ARD's Alpha, and ADR-139 (2026-11-25) brings GovMap's adapter into it,
       behind the `Geocoder` port;
    4. a background OR-Tools solve with a 45-second limit on OSRM travel times, every solution
       validated (FR-15 to FR-19);
    5. drops with reasons (FR-18);
    6. routes and arrival times on a map (FR-24).
  - **"If time allows"** (ARD §5.2): "In this order, and only once the committed scope works": sign-in with
    the three roles; publishing a plan, with each driver seeing their own route and reporting stops in the
    web app, with a signature as proof; the daily summary with the comparison with the nearest-neighbour
    baseline. "Features beyond it are listed as if time allows and are not promised." On slide 18 the
    second column, in amber. In the Gantt, five items: #126 sign-in, #127 publishing, #117 driver reports
    with a signature, #138 baseline and summary, #242 stops change colour as reports arrive (all
    "stretch"; slide 27 starts them on 16 January, after the demo).
  - **Version 1.0** (ARD glossary): "The full first release of DispatchFlow at the end of the course, after
    the Alpha." The ARD's "Not in the Alpha (Version 1.0)" list: the phone app, live tracking and alerts,
    re-optimization and its preview, offline work, photo proofs, push notifications, SMS messages to
    recipients, leave-at-door orders, our own solver, and a pilot at a company (ARD §5.2; slide 18 third
    column). It is Semester B work, milestones M6 to M13 (roadmap §2.3). The stars on slide 18 mark the
    mentor's four requests of 10 November (messages, leave at the door, feedback, proof of delivery).
  - **Success criteria** (ARD §5.2, which the deck does not repeat): (1) the demo runs with no step outside the
    product; (2) every solution shown passed the validator, and the validator rejects every case in its
    test catalogue (#135, #158); (3) a synthetic day of 200 stops and 15 vehicles solves within a 45-second
    limit (#135, #190); (4) the geocoding test reports GovMap's match rate on at least 100 real Be'er
    Sheva addresses with known locations (#132); (5) every component starts with one command, and CI
    passes (`just dev`; the 8 required checks).
  - **The demo** (ARD §5.2, which the deck does not repeat): import about 60 orders and 5 vehicles; a bad row shows
    nothing is imported, then fix it; fix a doubtful address by dragging; solve to 5 routes and 1 drop;
    routes on the map with arrival times. It runs locally on a laptop, in the web app, on synthetic data
    from a recorded seed, so every run can be repeated (FR-45).
  - **Why it is narrow:** risk R2, "The scope is larger than four people can deliver" (H/H); mitigation: a
    narrow Alpha, the rest "if time allows" (ARD Table 5.1; slide 16).
- **Where it appears in the deck:** slide 5 (notes: "Version 1.0 work, in Semester B"), slides 17 and 18,
  24 and 25 ("if time allows" in the title), slides 26 to 29.
- **What we use it for:** the proposal to the mentor, "which the syllabus says we set with you at this
  meeting" (slide 2 notes). The Alpha reduces risk by testing the technical core early: OSRM speed,
  OR-Tools quality within 45 s, Hebrew geocoding accuracy, the core/optimizer split and the validator as
  the single judge (ARD §5.2 "How the Alpha reduces risk").
- **Why we chose this slice:** the Alpha "proves the technical core"; the user-facing live features and
  the research build on it (ARD §5.2). In the ARD, risks R2 and R8 (integration of two languages) push for "one solve
  flowing end to end" as the first goal (ARD Table 5.1).
- **Alternatives we rejected, and why:** the roadmap's Alpha definition (14 November) is wider: it
  includes publishing, drivers' browser screens with signatures, live status and the daily summary against
  the baseline as milestone M5 (roadmap §2.2, §4.2). The ARD and slide 18 move those to "if time allows".
  **No recorded reason** for narrowing beyond R2 and the review of the time that four people have.
  Open question: was the roadmap's wider Alpha deliberately narrowed to the ARD's, and should the
  roadmap now say so?
- **Version and when adopted:** the ARD (15 November) fixes the Alpha; customers and orders by form was
  added on 23 November; ADR-139 brought GovMap geocoding in on 25 November. The mentor sets the final scope
  on 1 December (roadmap §4.2; slide 29: "Agree the committed Alpha scope"). If geocoding left the Alpha, a
  new ADR would supersede ADR-139 (slide 29 notes).
- **Revisit when:** on 12 January the weeks the Alpha really took are compared with the plan and the
  Semester B Musts that no longer fit are lowered (R2; Q-63; roadmap §3).
- **Contradictions and cautions to know before the exam:**
  - **Demo size.** The ARD (§5.2) says about 60 orders and 5 vehicles, 5 routes and 1 drop. The
    roadmap's demo script (§4.3) imports 200 synthetic orders, shows a roster of 12 vehicles, 12 drivers
    and two depots, and then publishes, has a driver sign, and shows a daily summary against the
    baseline. The 200-stop, 15-vehicle day is a separate benchmark in the ARD (criterion 3).
  - **What is in the Alpha.** The roadmap (§4.2, M5), DL §4.7 ("In the Alpha: the daily summary and the
    baseline comparison") and TS §20 (the Alpha brings in "Reporting's summary and baseline" and
    "nearest neighbour") treat publishing, drivers' reports and the summary as Alpha; the ARD and
    slide 18 treat them as "if time allows".
  - **The hackathon.** The roadmap says the Alpha "must work by 29 December" and the demo script runs end
    to end by then (roadmap §1). The deck's Gantt shows "Show client" on 24 December, five days before the
    hackathon (slide 27 notes), and its lanes end 30 December (one lane), 4 January, 16 January and
    19 January (the bars of slide 27). Slide 19 says no planning feature runs end to end yet. The ARD's R8
    early warning is "first end-to-end solve not working by 15/12/2026" (ARD Table 5.1). No slide gives a
    date for the first end-to-end solve, so be ready to say what a client sees on 24 December.
  - **Slide 18's first committed item** reads "OR-Tools solve, 45 s, validated". No solver exists yet
    (see the solver entry).
- **Questions Avi may ask:**
  - **Q:** What is in the Alpha and what is not?
    **A:** Committed: fleet and customers and orders by form or CSV, geocoding with flags and hand-placed
    locations, a background OR-Tools solve within 45 seconds on OSRM times with every solution validated,
    drops with reasons, and routes with arrival times on a map. If time allows, in order: sign-in with
    three roles; publishing with a driver's browser screen and signature; summary against the baseline.
    Everything else is Version 1.0 (ARD §5.2; slide 18).
  - **Q:** How will you judge the Alpha done?
    **A:** Five criteria: no step outside the product; every plan passed the validator and the catalogue
    is rejected case by case; a 200-stop, 15-vehicle day solves in 45 seconds; the GovMap test on at
    least 100 Be'er Sheva addresses; one command starts every component and CI passes (ARD §5.2, which the deck does not repeat).
  - **Q:** Is the plan realistic for four people?
    **A:** It is risk R2, rated H/H. At four days a week every lane ends after the 29 December hackathon, so
    we ask you to confirm the narrow scope today and track the pace weekly. On 12 January we compare the
    real weeks with the plan and lower the Semester B Musts that do not fit (the bars of slide 27; slide 28
    and 29 notes; R2).
  - **Q:** Why is leave-at-door (or messages, or photo proof) not in the Alpha when I asked for it?
    **A:** All four requests are in the ARD, and they are Version 1.0 work in Semester B; only a
    signature as proof can arrive in the Alpha, with publishing, if time allows (slide 5 notes; ARD
    §5.2).
  - **Q:** What does "Version 1.0" mean in your plan?
    **A:** The full first release at the end of the course: the Alpha plus the phone app, live tracking,
    re-optimization, offline work, push, messages, leave-at-door orders, our own solver and a pilot at a
    company, planned inside Semester B (ARD glossary and §5.2; slide 28).
  - **Q:** Will you have an end-to-end solve at the hackathon?
    **A:** Not promised. Slide 19 says no planning feature runs end to end yet, and the lanes on slide 27
    end between 30 December and 19 January. The roadmap's goal was a demo that runs end to end by
    29 December (roadmap §1). The plan has a client walk-through on 24 December (slide 27 notes); on 29
    December we show the pieces that exist and ask to confirm the scope today.

### Freeze, hackathon and the semesters

- **What it is** (the course calendar, from `docs/roadmap.md` §1 "course syllabus, Semester A, 2026–27",
  unless another source is named):

  | Date | Event | What it demands of the team |
  |---|---|---|
  | Sun 15 Nov 2026 | ARD submitted, by the end of the day | The requirements (done) |
  | Tue 1 Dec | **Oral exam on the ARD**, graded per student (15%). One or two slides per topic: the Alpha version, set with the mentor at this meeting; each challenge and how the project solves it; a Gantt chart to the end of the project, detailed to the end of the semester | The Alpha definition and the Gantt chart; the walking skeleton running on every laptop (roadmap) |
  | Before 29 Dec | A meeting where each team declares its goals for the hackathon | The demo script as the stated goal; the date of this meeting is not recorded |
  | 15 Dec | R8's early warning date (ARD Table 5.1): "first end-to-end solve not working" | One solve flowing end to end |
  | 21–28 Dec | **Freeze** (a row of the roadmap's milestone table, §2.2, not of its course calendar; no slide mentions it) | Bug fixes only; the demo rehearsed twice; the ADD drafted; done = a full rehearsal on a clean laptop |
  | Thu 24 Dec | **Show client**, a milestone on the Gantt (slide 27), five days before the hackathon | A client sees the system; slide 29 asks for a walk-through before 29/12 |
  | Tue 29 Dec | **Hackathon**: "a working Alpha shown at the end of the day, even if not fully tested" (10%). "A course milestone at which each team's work-in-progress must run" (ARD glossary) | The demo script runs end to end. Attendance at the seminar meetings and the hackathon is mandatory and missing them costs points |
  | Tue 5 Jan 2027 | **Iteration 1**, by the end of the day: the **ADD**; the full Alpha demo; the usability-study plan that walks through every screen, with a questionnaire, and the main flows run to confirm the menus | The ADD (#124, #150, #164) and the study plan (#151) |
  | Tue 12 Jan | Meeting with the mentor: project status and the plan for Semester B; **Alpha demo (40%)**; oral exam on iteration 1 (15%); the customer's impression (20%) | The demo shown to the customer; the review of R2 and Q-63; ARD R2: "Alpha review on 12/01/2027" |
  | 17 Jan | End of Semester A's classes (the deck's axis; BGU calendar, per the Gantt script, not a repository document) | — |
  | 8 Mar – 27 Jun 2027 | **Semester B** (BGU's calendar, per slide 28 notes). Live operations, the phone app, messages, the own solver, the research study, the pilot (M6 to M13) | The Semester B plan, "reviewed on 12 Jan (R2)" |
  | June 2027 | End of the project | The pilot, at a company or staged (FR-47, FR-407) |

  - **The roadmap's freeze:** the roadmap gives it as a milestone, not as a date the course sets:
    "Freeze, 21–28 Dec, bug fixes only; the demo rehearsed twice; the ADD drafted" (roadmap §2.2). No
    slide mentions it. The Gantt on slide 27 marks "Show client" on 24 December and the hackathon on
    29 December.
  - **Hackathon in the ARD:** the ARD glossary dates it 29/12/2026. The goals meeting must be before
    29 December.
  - **Semesters:** Semester A: the Alpha and the ARD/ADD. Semester B: from 8 March to 27 June 2027 per slide
    28; "Sized in weeks. The dates go in once the Semester B calendar is known" (roadmap §2.3, updated 14
    November, so it predates slide 28's dates). "The ARD gives no dates inside Semester B, so these bars are
    the plan" (slide 28 notes).
  - **Grade weights recorded in the roadmap:** oral exam on the ARD 15%, hackathon 10%, Alpha demo 40%,
    oral exam on iteration 1 15%, the customer's impression 20% (roadmap §1). They sum to 100.
- **Where it appears in the deck:** slide 2 (agenda), slide 16 (notes: "R1's [warning] is today"), slide 27
  (Gantt: the markers Exam, Hackathon, "Demo, R2 review", Show client, ADD due), slide 28 (Semester A,
  Semester B, "Alpha demo", "Project end"), slide 29 ("A client walk-through before 29/12").
- **What we use it for:** the plan is laid out by lane from 30 November at four working days a week, in
  the order the blockers allow, holidays not modelled (slide 27 notes). Lanes end: Bentzion 30 December,
  Shai 4 January, Naim 16 January, Moshe 19 January (the bars of slide 27). "A bar that ends more than a week after this plan is
  R2's warning" (slide 27 notes). The board's timeline stays the living chart.
- **Why this plan:** dates are fixed by the course; milestones are placed against them (roadmap §1). The
  Gantt was built because the syllabus asks for "a Gantt chart to the end of the project, detailed to the
  end of the semester" (roadmap §1). The "Show client" milestone sits on 24 December, five days before the hackathon
  (slide 27 notes).
- **Alternatives we rejected, and why:** not recorded. The roadmap says the Alpha is graded as a demo, so
  "its 'done' is a script that runs in front of people, not only a test suite" (roadmap §1).
- **Version and when adopted:** the calendar is in `docs/roadmap.md` (updated 14 November); the Gantt is
  slides 27 and 28 (laid out from 30 November, one bar per parent ticket; the board's timeline is the
  living chart; slide 27 notes).
- **Revisit when:** the mentor changes the scope on 1 December (write it down in the meeting and update
  the Gantt the same day, slide 29 notes); every Alpha step more than a week late (R2); 12 January.
- **Contradictions and cautions to know before the exam:**
  - The roadmap says the Alpha must work by 29 December; the Gantt's lanes end 30 December, 4 January,
    16 January and 19 January (the bars of slide 27), and slide 19 says no planning feature runs end to
    end yet. See the Alpha entry.
  - The roadmap's Semester B section has no dates; slide 28 has 8 March to 27 June (BGU's calendar).
    Quote slide 28.
  - R1's early warning is "no interview by the week-7 meeting (01/12/2026)", so the warning fires today,
    which slide 16's notes say.
  - Slide 29 asks for "a client walk-through before 29/12" and slide 27 puts "Show client" on 24 December,
    while slide 19 says no planning feature runs end to end yet; the walk-through must be of what exists
    then (the notes do not say what). Open question: what will the dispatcher be shown before 29 December?
- **Questions Avi may ask:**
  - **Q:** What are the dates that matter for you?
    **A:** Today the exam on the ARD (15%); the hackathon on 29 December (10%); the ADD, the usability
    plan and the Alpha demo by 5 January; the status meeting and Alpha demo (40%) with the oral exam on
    iteration 1 (15%) and the customer's impression (20%) on 12 January; Semester B from 8 March; the
    project's end in June (roadmap §1; slide 28 notes).
  - **Q:** What is "Show client" on 24 December?
    **A:** A milestone on our Gantt: a client walk-through, five days before the hackathon (slide 27
    notes). Slide 29 asks you to agree a client walk-through before 29/12. What the client sees is not
    recorded; slide 19 says no planning feature runs end to end yet.
  - **Q:** What do you show at the hackathon?
    **A:** A working Alpha, even if not fully tested: the roadmap's goal is the demo script running end
    to end (roadmap §1). On our own plan the lanes end between 30 December and 19 January (slide 27), so on 29
    December we show the parts that exist and say what is missing (slide 19 notes).
  - **Q:** Why is Semester B's plan only a rough bar chart?
    **A:** The ARD gives no dates inside Semester B, so the bars are our plan, ordered by dependency
    (live tracking before re-optimization and messages, the phone app before offline work and push, the
    pilot last). On 12 January we compare the Alpha's real dates with the plan and lower the Musts that
    do not fit (slide 28 notes; R2; Q-63).
  - **Q:** What if you do not find a company?
    **A:** The pilot is staged: five working days on synthetic data with classmates as drivers and a
    stand-in dispatcher, on the team's accounts (FR-407; ADR-080; ARD R1). Today R1's early warning is
    live (slide 16 notes).
  - **Q:** What do you need from me today?
    **A:** Agreement on the committed Alpha scope, and a client walk-through before 29 December (slide 29);
    and, if time allows, whether geocoding stays in the Alpha, the pace, and an introduction to a delivery
    business (slide 29 notes).

## Open questions for the team

The sections above leave an *Open question* wherever no document records a fact or a reason.
This list gathers them, merged and grouped. Settle the first group before the meeting; for the
rest, agree who answers and what they say. "We don't know why" is the worst answer to give.

### Facts to confirm on the morning of 1 December

1. **R1.** Has any company or dispatcher been interviewed or confirmed since 15 November? R1's early
   warning is this meeting. ([slide 1](#slide-1--dispatchflow-title-slide), [slide 16](#slide-16--risks-and-how-we-handle-them), [slide 26](#slide-26--challenges-and-how-we-meet-them))
2. **GovMap.** Has MAPI answered our request of 27 November? Which option do we recommend on slide
   29: keep geocoding in the committed Alpha, on Nominatim as ADR-085 decides, or move it to "if
   time allows"? Can the demo reach the real GovMap from a laptop at all? ([slide 4](#slide-4--context-one-system-its-people-a-few-outside-services), [slide 22](#slide-22--first-gui--fixing-a-doubtful-address), [slide 29](#slide-29--what-we-need-from-you-today))
3. **The first solve.** Does the "before 15 December" target in #113 and #120 still stand? No slide
   gives a date for it now: slide 27 shows "Show client" on 24 December and slide 29 asks for a
   walk-through before 29/12. What will the client see? ([slide 27](#slide-27--gantt-to-the-semesters-end), [slide 29](#slide-29--what-we-need-from-you-today))
4. **SMS cost.** Which estimate do we stand behind: the ARD's NIS 275–680, or NFR-254's ₪550–850?
   Does the costs risk's NIS 680 SMS trigger (R7 on the slides, the ARD's R10) change? ([slide 5](#slide-5--your-requests-from-10-november-now-in-the-ard), [slide 16](#slide-16--risks-and-how-we-handle-them))
5. **The roster.** Do we say "filled from each driver's defaults" on slide 23, or is a
   copy-from-yesterday action intended? No requirement records one. ([slide 23](#slide-23--first-gui--the-fleet-for-a-date))
6. **Time.** Which slides do we skip or speed through if time runs short, and who calls it? ([slide 2](#slide-2--today-two-parts))
7. **Scope.** What do we cut first if the committed scope does not fit? How many person-days
   are left for the committed scope? ([slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver), [slide 27](#slide-27--gantt-to-the-semesters-end))
8. **Pace.** Does each of us agree to 4 working days a week, including the January exam weeks, and
   do we work between 18 January and 7 March, where slide 28's own-solver bar starts? ([slide 27](#slide-27--gantt-to-the-semesters-end),
   [slide 28](#slide-28--gantt-to-the-end-of-the-project-june-2027))
9. **The advisor.** Is "the academic advisor" of Q-29, Q-30 and Q-93, who must agree goal 5's
    targets, the same person as the seminar mentor? ([slide 7](#slide-7--goals-plan-the-day-in-minutes-keep-it-valid-all-day))
10. **The syllabus.** Is its text at hand to quote, if the mentor asks what it requires of these
    slides? ([slide 1](#slide-1--dispatchflow-title-slide))
11. **The ARD's R8 and slide 19.** R8's mitigation in ARD Table 5.1 says "The core's domain layer is
    complete, with its rules tested"; slide 19 shows the domain layer as in progress. How do we
    answer if the mentor sets the two side by side?
    ([Risks: the deck shows seven of the ARD's ten](#risks-the-deck-shows-seven-of-the-ards-ten))
12. **Slide 6.** What made these seven systems the list, and these four columns the claim? Nothing
    but the notes records either. What backs "previewed first" beyond "none advertises it"? Should
    our row say "planned" where the Alpha does not build it, so the ticks do not read as built?
    ([slide 6](#slide-6--similar-systems-and-what-we-add))
13. **Hebrew.** Is the Hebrew interface in the Alpha's web app, or later? ([slide 6](#slide-6--similar-systems-and-what-we-add),
    [slide 20](#slide-20--first-gui--the-planning-workspace))
14. **Risks.** Why does the whole team own R7 (costs), and who watches the bill each month? Which
    owner and early warning cover the spam-law half of the ARD's R10? Should the ARD's R6, R8 and R9
    come back to the deck, or is leaving them out deliberate? ([slide 16](#slide-16--risks-and-how-we-handle-them),
    [slide 26](#slide-26--challenges-and-how-we-meet-them))

### Numbers whose origin no document records

| Number | Slide |
|---|---|
| The goals: 15 minutes, 30 s, 10%, 10 comparable days, 5%, 5 s, 1%; and how 10 days fit a five-day staged pilot | [slide 7](#slide-7--goals-plan-the-day-in-minutes-keep-it-valid-all-day) |
| 45 s as the default solve limit, and what 30 s failed to do | [slide 12](#slide-12--uc-06-planning-the-day), [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver) |
| One hour to confirm an import; at most 200 orders a date | [slide 11](#slide-11--uc-05-loading-the-days-orders) |
| A position every 30 s | [slide 13](#slide-13--uc-08-a-drivers-day-on-the-road) |
| 30 s for the preview, 500 ms for server answers, 5 s for stop updates; p95 over at least 100 samples | [slide 15](#slide-15--main-non-functional-requirements) |
| Ratings: an alert at 1 to 4, replies within 48 hours, the average only as a daily total | [slide 5](#slide-5--your-requests-from-10-november-now-in-the-ard) |
| 3.5 messages a delivery; 150 deliveries a day | [slide 5](#slide-5--your-requests-from-10-november-now-in-the-ard) |
| At least 100 addresses in the geocoding test | [slide 22](#slide-22--first-gui--fixing-a-doubtful-address) |
| Each risk's likelihood and impact | [slide 16](#slide-16--risks-and-how-we-handle-them) |
| Priority 1 as the most important | [slide 10](#slide-10--sample-input-and-output-ard-appendix-a) |
| OSRM answering a 216-point table "well under 5 s" (TS §9); nothing has been measured yet | [OSRM and OpenStreetMap](#osrm-and-openstreetmap) |

### Choices whose reason no document records

| Choice | Where |
|---|---|
| GovMap first rather than Nominatim first (ADR-085 itself says no reason was given) | [slide 4](#slide-4--context-one-system-its-people-a-few-outside-services), [GovMap](#govmap) |
| OSRM and Mantine have no ADR of their own, only `tech_stack.md` rows. Do we want an ADR for OSRM before the ADD? | [slide 4](#slide-4--context-one-system-its-people-a-few-outside-services) |
| No exact method (MIP or CP-SAT) for the daily solve: was one considered? | [slide 3](#slide-3--requirements-ard), [VRPTW and NP-hard](#vrptw-and-np-hard) |
| A source for "the last mile is usually the costliest part" | [slide 3](#slide-3--requirements-ard) |
| Java rather than a Node backend; FastAPI rather than Django; OR-Tools rather than jsprit or another Java VRP library | [Java 25](#java-25), [Python and FastAPI](#python-and-fastapi), [OR-Tools](#or-tools) |
| Nearest neighbour as the baseline rather than savings, and how it picks the next stop and vehicle | [slide 25](#slide-25--first-gui--if-time-allows-reports), [The nearest-neighbour baseline](#the-nearest-neighbour-baseline) |
| Solomon and Gehring–Homberger rather than another benchmark family | [Solomon benchmarks](#solomon-benchmarks) |
| The fleet by forms, not by CSV, in the Alpha | [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver) |
| The "if time allows" order: sign-in, then publishing and driving, then the summary | [slide 18](#slide-18--alpha-a-narrow-slice-we-commit-to-deliver) |
| An Admin can do everything a dispatcher does (FR-03) | [slide 9](#slide-9--actors-and-the-14-use-cases) |
| The loading list in reverse stop order | [slide 13](#slide-13--uc-08-a-drivers-day-on-the-road) |
| A doubtful address never blocks the solve: was a blocking flag considered? | [slide 22](#slide-22--first-gui--fixing-a-doubtful-address) |
| Why these nine functional requirements are the "main" ones; whether MoSCoW and the rule for a Must came from the course template | [slide 14](#slide-14--main-functional-requirements), [Requirement IDs and priorities](#requirement-ids-and-priorities) |
| What a driver sees if neither Waze nor Google Maps is installed | [Waze and Google Maps](#waze-and-google-maps) |

### Documents to bring in line after the exam

These are not exam questions, but the exam will show where the documents trail the deck.

- `docs/roadmap.md`: the Alpha's scope (§4.1, §4.2, M5) and the demo's size (§4.3) to match what
  the mentor decides; the dates in §2.2 to match the Gantt chart; Semester B's dates; and a
  milestone for leave-at-door orders, which no milestone names. Slide 28 also omits M6 and M7.
- A new ADR recording that Nominatim replaces GovMap (ADR-085, ADR-139), with `tech_stack.md` §9
  and §13 and the GovMap rows of `docs/operations/data-inventory.md`, which still say the terms
  are not checked.
- The costs risk's SMS trigger (R7 on the slides, the ARD's R10) against NFR-254's estimate.
- `docs/architecture/architecture.md`, its closing section: the persistence adapters, the V1–V12
  migrations, the database roles and the `migrate` step are in the tree.
- `tech_stack.md` still calls the repository private in §5, §17.3 and §18.
- The speaker notes listed in [Changed since the ARD](#changed-since-the-ard), if the deck is
  shown again.
