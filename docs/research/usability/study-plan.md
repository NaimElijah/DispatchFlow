# DispatchFlow — Usability-study plan

How the team checks that a dispatcher can use DispatchFlow: who takes part, what they do, what is
measured, and what happens to the data. It plans [FR-48] (task-based sessions scored with the
SUS) for the Alpha and prepares the later rounds. The course asks for it in Iteration 1 ([roadmap
§1][RM-1]), and ARD §5.2 feeds its "look and feel" goal into it: "the web app's map and route lists
are shown to the dispatcher and to the class, and feed the usability study".

This folder holds the study's Markdown only ([`docs/CLAUDE.md`](../../CLAUDE.md)):

| File | What it is |
|---|---|
| `study-plan.md` | This plan |
| [`tasks/task-1-set-up-the-fleet.md`](tasks/task-1-set-up-the-fleet.md) | Task 1, [UC-03] |
| [`tasks/task-2-add-a-customer-and-place-their-location.md`](tasks/task-2-add-a-customer-and-place-their-location.md) | Task 2, [UC-04] |
| [`tasks/task-3-load-tomorrows-orders.md`](tasks/task-3-load-tomorrows-orders.md) | Task 3, [UC-05] |
| [`tasks/task-4-plan-the-day.md`](tasks/task-4-plan-the-day.md) | Task 4, [UC-06] |
| [`en/questionnaire.md`](en/questionnaire.md), [`he/questionnaire.md`](he/questionnaire.md) | The questionnaire's text, the source of the two Google Forms ([ADR-186]) |
| [`en/consent.md`](en/consent.md), [`he/consent.md`](he/consent.md) | The consent form, signed on paper |

The dry run adds `dry-run.md`, and each round adds its results file (sections 9 and 11).

## 1. Purpose and scope

Round 1 runs on the Alpha: the screens of ARD Table 5.2, on a synthetic day. A screen the ARD
lists "if time allows" joins a task only if it is built by the dry run.

What this round leaves to later rounds (section 12):

- **FR-48's second task, a breakdown.** It needs re-optimization ([UC-10]), which ARD §5.2 keeps out
  of the Alpha.
- **ARD §4.1.5's check that a dispatcher can plan a day after reading the guide.** No Alpha issue
  writes the dispatcher guide ([NFR-79], a Should), so each session starts from its task's card, and
  this round doesn't check the guide.
- **Driver feedback on route stability after re-optimization** ([FR-284]).
- **The usability environment,** a VM on the team's AWS account ([TS §14][TS-14]). [TS §20][TS-20]
  builds it before the pilot.

## 2. What the study must answer

1. **Can a dispatcher who has never seen DispatchFlow finish [UC-03] to [UC-06] on the Alpha's
   screens without help?** Task success, time on task and errors answer it.
2. **Does each screen sit where a dispatcher looks for it?** For each screen a task needs, the study
   records where the participant looked first and every wrong place they tried before finding it.
   This is how the study confirms the menus.
3. **How usable do participants rate DispatchFlow?** The Single Ease Question after each task and
   the System Usability Scale at the end answer it, with no pass mark ([FR-343]).

## 3. Screens and tasks

Every Alpha screen appears in a task. The routes are the ones each screen's ticket names; "for
example" means the ticket leaves the path to its builder. The last column but one is filled in at
the dry run from what was built: every screen's ticket asks that the screen be reachable from the
shell's menu, and that its pull request name the path. The menu on `dev` today holds *Planning*,
*Orders*, *Import*, *Fleet* and *Settings* (`src/frontend/web/src/routes/AppLayout.tsx`).

| Screen | Ticket | Route | Reached from the menu by | Task |
|---|---|---|---|---|
| Depot form | [#207][I-207] | `/fleet/depots` | To confirm at the dry run | 1 |
| Vehicle form | [#217][I-217] | `/fleet/vehicles` | To confirm at the dry run | 1 |
| Driver form | [#218][I-218] | `/fleet/drivers` | To confirm at the dry run | 1 |
| A date's roster | [#226][I-226] | `/fleet/roster/$date` | To confirm at the dry run | 1 |
| Customer form | [#203][I-203] | For example `/customers/new` | To confirm at the dry run | 2 |
| Flagged addresses | [#219][I-219] | `/customers/flagged` | To confirm at the dry run | 2 |
| Place a location by dragging | [#220][I-220] | `/customers/$customerId/location` | #219's *Place location* link | 2 |
| Place a location without dragging | [#227][I-227] | The same screen as #220 | #219's *Place location* link | 2 |
| Import: upload and the rejected rows | [#224][I-224] | For example `/orders/import` | *Import* | 3 |
| Import: confirm or discard | [#231][I-231] | The same screen as #224 | *Import* | 3 |
| Order form | [#212][I-212] | For example `/orders/new` | To confirm at the dry run | 3 |
| Planning: solve and watch the progress | [#225][I-225] | `/plans/$date` | *Planning* | 4 |
| Planning: each route's stop list | [#233][I-233] | `/plans/$date` | *Planning* | 4 |
| Planning: the dropped orders | [#234][I-234] | `/plans/$date` | *Planning* | 4 |
| Planning: the layout around the map | [#235][I-235] | `/plans/$date` | *Planning* | 4 |

Only if built by the dry run:

| Screen | Ticket | Joins |
|---|---|---|
| Sign-in | [#206][I-206] | The start of every session, with a Dispatcher account on the participant's card |
| Publish | [#236][I-236] | A last step of task 4 ([UC-07]) |
| The driver's route and the stop report | [#240][I-240], [#241][I-241] | A task 5 ([UC-08]), written at the dry run |

The interface language is set on *Settings* before each session (section 6), so Settings is part of
the setup, not of a task.

## 4. Participants

- **Five a round: four classmates and one stand-in dispatcher** ([FR-344], [Q-76]). In Nielsen and
  Landauer's model, five comparable users find about 85% of the usability problems. Three rounds of
  five improve the design more than one round of fifteen, because each round tests the fixes of the
  one before (Nielsen 2000). The model holds for comparable users. A problem that only the stand-in dispatcher meets is
  reported as such.
- **Who may take part:**
  - someone not on the team, who has never used DispatchFlow or seen its screens;
  - who reads Hebrew or English;
  - and who agrees to the recording of the screen and their voice. The facilitator takes the notes
    from the recording (section 5), so a person who doesn't agree to it can't take part.
- **The stand-in dispatcher** plays the company's dispatcher: ideally someone who has planned
  deliveries, shifts or schedules for other people. ARD §4.1.5 expects a dispatcher to know their
  business and use spreadsheets, and nothing about route optimization, so no training is given. The
  stand-in gets the same tasks and cards as everyone else.
- **Recruiting:** in person, or in the course's channel. The invitation says:
  - about 60 minutes on a laptop, in person;
  - DispatchFlow is tested, not the person;
  - the screen and voice are recorded;
  - all the data is made up.
- **Codes:** each participant gets the next code, P1 to P5, in session order. The code is written on
  their consent form, the only place a name and a code meet.
- **No ethics approval is needed** ([Q-60]).

## 5. The facilitator

One team member runs every session alone.
- **During the session:** reads the script, hands out the cards, gives hints by the ladder in
  section 7, and keeps time.
- **After each session:** fills in each task's observer sheet from the recording. Allow about 90
  minutes a session.

A round then takes about 13¾ hours: five sessions, each with about 15 minutes of setup, 60 minutes
of session and 90 minutes of notes.

## 6. The study laptop

[FR-344] asks for a separate deployment with synthetic data. For the Alpha, which is local ([TS
§20][TS-20]), that is one laptop that runs `just dev` and serves only the study for the length of the
round. The data is the demo day of [#179][I-179] and [#222][I-222].

Before each session, about 15 minutes:

1. Run `just dev`. The geocoder stays in its default `fake` mode: never set
   `DISPATCHFLOW_GEOCODER_MODE=real` for a session. The fake Esri answers from the demo day's WireMock
   mappings, which #179 writes and #222 tunes, so no address leaves the laptop ([ADR-173]).
2. Empty the database with `just db-reset`. It asks first, and it wipes the database every checkout
   on the laptop shares.
3. Write the demo day's files for tomorrow with the command #179 adds, which takes tomorrow when it
   is given no date. Copy the file with the bad row and its one-row fix file (#222) to the desktop
   as `orders-tomorrow.csv` and `orders-fix.csv`.
4. Enter task 1's starting state through the screens, with the values of #179's fleet file:
   - the depot;
   - vehicles 1 to 4 and drivers 1 to 4;
   - tomorrow's roster with drivers 1 to 4.
5. On *Settings*, set *Interface language* to the language the participant chose.
6. Set up the browser:
   - a new window at 100% zoom;
   - a screen of at least 1366×768 ([#235][I-235]);
   - a mouse plugged in;
   - DispatchFlow open on its home page, which opens tomorrow's plan.
7. In a second browser profile that isn't signed in to Google, open the Google Form in the
   participant's language ([ADR-186]).
8. In OBS Studio, use one scene with the whole screen and the microphone, and no camera. Record ten
   seconds and play it back. Recordings are saved outside the repository's folder.
9. Lay out the printed consent form in the participant's language and the four task cards.

## 7. The session

Sixty minutes, booked as a 75-minute slot. The facilitator speaks the participant's language; each
task file holds its goal in Hebrew and English.

| Minutes | Step |
|---|---|
| 0–5 | Welcome. The participant reads and signs the consent form. The recording starts. |
| 5–8 | The form's background questions |
| 8–10 | Think-aloud practice |
| 10–50 | Tasks 1 to 4, each followed by its questions in the form |
| 50–55 | The SUS, in the form |
| 55–60 | Debrief. The recording stops. |

**What the facilitator says.** In the participant's language, in these words or close to them:

- *Welcome:* "Thank you for coming. DispatchFlow plans delivery routes for a delivery company.
  Today we test DispatchFlow, not you. If something is hard, that is DispatchFlow's problem, and it
  is exactly what we need to find. Everything you'll see is made up: no real customer or driver is
  in it."
- *Think-aloud:* "While you work, please think aloud. Say what you're looking for, what you expect
  to happen, and anything that surprises you. During the tasks I'll mostly stay quiet, because I want
  to see what you would do on your own. If you get stuck, say so."
- *Practice:* "Let's practise thinking aloud. Open the calculator and work out 15% of 240, saying
  what you do as you go."
- *Each task:* hand over the card and read its goal aloud. "Tell me when you think you're done."
- *Neutral prompts only:* "What are you looking for?", "What do you expect to happen?", "What are
  you thinking?" Never name a button or a menu the participant hasn't named first.
- *After each task:* "Please answer the questions for task N in the form."
- *Close:* "Thank you. Your recording and your answers will be deleted within 30 days after this
  round."

**Hints.** When the participant makes no progress for two minutes, or asks for help, the facilitator
goes one step down this ladder at a time:

1. "What are you looking for?"
2. "Where else might it be?"
3. Points to an area of the screen, such as the menu, without naming the item.
4. Finishes the task with the steps in its file, and moves on. The task counts as failed.

Reaching a task's time cap goes straight to step 4. Step 4 also keeps the next task's starting state
true: each task file says exactly what the facilitator does.

**The first session is also the pilot.** If the script changes after it, P1's results are reported
apart from the others'.

## 8. Measures

| Measure | How it is recorded | Answers |
|---|---|---|
| Task success: *unaided*, *assisted* (hint step 1 to 3) or *failed* (step 4, given up, a wrong result, or the time cap) | From the recording, on the task's observer sheet | Question 1 |
| Time on task, from the end of reading the goal to "done", or to the cap | From the recording's timestamps | Question 1 |
| Errors: an action the participant had to undo, or a refusal they caused and had to recover from | From the recording | Question 1 |
| The menu path: for each screen the task needs, where the participant looked first, each wrong place before the right one, and whether they found it unaided | From the recording | Question 2 |
| The Single Ease Question, 1 to 7, after each task (Sauro and Dumas 2009) | The form | Question 3 |
| The System Usability Scale, ten items from 1 to 5 (Brooke 1996), in the revised wording (Bangor, Kortum and Miller 2008) | The form | Question 3 |
| Comments: what the participant says aloud, and the form's open answers | The recording and the form | All three |

## 9. Analysis and reporting

**The SUS score** of each participant follows Brooke (1996):
- each odd item (1, 3, 5, 7, 9) contributes its answer minus 1;
- each even item (2, 4, 6, 8, 10) contributes 5 minus its answer;
- the sum, times 2.5, gives a score from 0 to 100.

The report gives each participant's score, the mean and the range. It gives no pass mark and no
grade or adjective, because five people are too few to judge by ([FR-343]). The Hebrew text is not
a validated translation, so the scores from each language are also listed apart.

**The SEQ:** each answer and the median for each task. A rating below 5 is read with its open
answer.

**Task success:** for each task, how many participants were unaided, assisted and failed, and the
median time.

**The menu path:** for each screen a task needs, how many found it unaided, and the wrong places
tried most often.

**Findings.** Each problem seen is written down with:
- its task and screen;
- the screen's ticket;
- what happened, with the recording's minute;
- how many participants met it (*n* of 5);
- its severity on Nielsen's scale (Nielsen 1994).

| Severity | Meaning |
|---|---|
| 0 | Not a usability problem at all |
| 1 | Cosmetic only: fix it if time allows |
| 2 | Minor: fixing it has a low priority |
| 3 | Major: important to fix, with a high priority |
| 4 | A usability catastrophe: fix it before the product is released |

One rater's severities are rough (Nielsen 1994), so a screen's owner may rate a finding again when
it is filed. Each finding is filed on its screen's ticket: as a comment while the ticket is open, or
as a new issue labelled `concern: usability` once it is closed. So the results feed the next changes
to the screens ([FR-285]).

The round's results go to `results-round-1.md` in this folder. It holds:
- the codes, scores, ratings, success levels and times;
- the findings.

It never holds a name, an answer that could name someone, or a recording.

## 10. Data handling

| What | Where | Kept until |
|---|---|---|
| This plan, the task files, the questionnaire, the consent text, and each round's results with codes and scores | This folder, which tracks Markdown only (`.gitignore`) | Kept |
| The form's responses: a code, ratings and short comments | Google Forms, on Google's servers, which may be outside Israel ([ADR-186]) | Deleted once the round's results merge, and at the latest 30 days after the round's last session |
| The recordings, of the screen and the voice with no camera, and the filled observer sheets | The study laptop, outside the repository's folder | The same |
| The signed consent forms, the only place a name meets a code | On paper, with the facilitator | The same, then shredded |
| The product's data | Synthetic, from #179's generator, with the fake geocoder | Wiped with `just db-reset` after the round |

- **Nothing personal enters the repository** ([NFR-50], [Q-60]), and the `.gitignore` allowlist lets
  only Markdown through.
- **A participant may ask for their recording and answers to be deleted** at any time before the
  round's results merge. Once the consent forms are shredded, a code's scores identify no one.

## 11. The dry run

**When:** see the *Iteration 1* row of [roadmap §2.2][RM-22]. It must be done before the study plan
is submitted.

**Who and how:** the facilitator runs it alone, on the study laptop set up as in section 6, with
whatever screens have merged by then. They:

1. Run each task from its card, as a participant would, thinking aloud into a recording.
2. For each screen a task needs, write down where they looked first.
3. Fill in what this plan leaves to the dry run:
   - the *Reached from the menu by* column of section 3;
   - each card's values, from #179's fleet file and #222's notes;
   - the steps for the stretch screens, if they are built.

**What it produces:**
- **`dry-run.md`** in this folder. It lists each menu or screen that misled, as a finding with its
  ticket.
- **The findings, filed** on their tickets.
- **The issue's checks:** every Alpha screen appears in a task, and every task has a success
  criterion.

**Before round 1 starts:**

- **The two Google Forms** are built from [`en/questionnaire.md`](en/questionnaire.md) and
  [`he/questionnaire.md`](he/questionnaire.md), with [ADR-186]'s settings.
- **The Hebrew text is checked by back-translation.** A bilingual person who hasn't seen the English
  translates the Hebrew questionnaire and consent back into English. Each difference in meaning is
  settled in the Hebrew files.

**The dates of round 1** are in [roadmap §2.2][RM-22].

## 12. Later rounds

- **With the company's dispatcher** ([FR-344]), once a company is confirmed. [ADR-186]'s first
  trigger moves that round off Google Forms before it starts.
- **FR-48's breakdown task,** once re-optimization is built ([UC-10]).
- **ARD §4.1.5's guide check,** once the dispatcher guide exists ([NFR-79]). One session then starts
  by reading it.
- **Driver feedback on route stability** ([FR-284]), with re-optimization and the phone app.
- **On the usability VM** ([TS §14][TS-14]), once [TS §20][TS-20] builds it before the pilot.

Each round gets its own results file, and its dates go in the roadmap.

## 13. Decisions

Decided on 2026-12-10.

| Decision | Why | Revisit when |
|---|---|---|
| Five participants a round: four classmates and one stand-in dispatcher | About 85% of the problems, for about 13¾ hours of one person's time (section 5) | New problems still turn up in a round's fifth session, or a round must cover two distinct groups, such as dispatchers and drivers |
| One facilitator, who takes the notes from the recording | No other team member's time during the sessions | A participant won't be recorded, or the notes fall more than one session behind |
| The questionnaire in Google Forms, holding a code and never a name | [ADR-186] | [ADR-186]'s triggers |
| Consent on paper, and the code written only on it | A name never enters a form or the repository | — |
| Recordings, responses and paper deleted within 30 days | The least exposure that still leaves time to analyse | Results are not merged within 30 days of a round |
| Round 1 runs on `just dev` on one laptop | The Alpha is local ([TS §20][TS-20]). A laptop that serves only the study is [FR-344]'s separate deployment for this round | The usability VM is built |
| Each participant picks Hebrew or English | Each screen's ticket asks for both languages, and a dispatcher in Israel likely works in Hebrew | — |
| The Hebrew SUS is the team's own translation, checked by back-translation and not validated | No published Hebrew version was found: the SUS toolkit lists 20 versions and the extras it knows, and none is Hebrew | A validated Hebrew version is published |

## References

- Bangor, A., Kortum, P. T., and Miller, J. T. (2008). An empirical evaluation of the System
  Usability Scale. *International Journal of Human–Computer Interaction*, 24(6), 574–594.
  <https://doi.org/10.1080/10447310802205776>
- Brooke, J. (1996). SUS: A "quick and dirty" usability scale. In *Usability Evaluation in
  Industry*. Taylor & Francis. The SUS is free to use if a published report names this source.
- Nielsen, J. (1994). *Severity ratings for usability problems*. Nielsen Norman Group.
  <https://www.nngroup.com/articles/how-to-rate-the-severity-of-usability-problems/>
- Nielsen, J. (2000). *Why you only need to test with 5 users*. Nielsen Norman Group.
  <https://www.nngroup.com/articles/why-you-only-need-to-test-with-5-users/>
- Nielsen, J., and Landauer, T. K. (1993). A mathematical model of the finding of usability problems.
  *Proceedings of INTERCHI '93*, 206–213.
- Sauro, J., and Dumas, J. S. (2009). Comparison of three one-question, post-task usability
  questionnaires. *Proceedings of CHI 2009*. <https://doi.org/10.1145/1518701.1518946>
- The SUS toolkit's catalogue of translations: <https://github.com/jblattgerste/sus-pdf-generator>

[ADR-173]: ../../ADRs/ADR-173-esri-arcgis-geocodes-in-stored-mode-with-nominatim-as-the-fallback.md
[ADR-186]: ../../ADRs/ADR-186-the-usability-questionnaire-runs-in-google-forms-and-collects-only-a-participant-code.md
[FR-48]: ../../requirements/requirements.md#research-and-evaluation
[FR-284]: ../../requirements/requirements.md#research-and-evaluation
[FR-285]: ../../requirements/requirements.md#research-and-evaluation
[FR-343]: ../../requirements/requirements.md#research-and-evaluation
[FR-344]: ../../requirements/requirements.md#research-and-evaluation
[NFR-50]: ../../requirements/requirements.md#nfr-50
[NFR-79]: ../../requirements/requirements.md#nfr-79
[Q-60]: ../../requirements/requirements.md#open-questions
[Q-76]: ../../requirements/requirements.md#open-questions
[UC-03]: ../../requirements/use-cases.md#uc-03-set-up-the-fleet
[UC-04]: ../../requirements/use-cases.md#uc-04-keep-customers-current
[UC-05]: ../../requirements/use-cases.md#uc-05-load-the-days-orders
[UC-06]: ../../requirements/use-cases.md#uc-06-plan-the-day
[UC-07]: ../../requirements/use-cases.md#uc-07-publish-the-plan
[UC-08]: ../../requirements/use-cases.md#uc-08-drive-the-route
[UC-10]: ../../requirements/use-cases.md#uc-10-recover-from-a-disruption
[RM-1]: ../../roadmap.md#1-the-course-calendar
[RM-22]: ../../roadmap.md#22-alpha-track
[TS-14]: ../../architecture/tech_stack.md#14-environments
[TS-20]: ../../architecture/tech_stack.md#20-adoption-order
[I-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[I-203]: https://github.com/NaimElijah/DispatchFlow/issues/203
[I-206]: https://github.com/NaimElijah/DispatchFlow/issues/206
[I-207]: https://github.com/NaimElijah/DispatchFlow/issues/207
[I-212]: https://github.com/NaimElijah/DispatchFlow/issues/212
[I-217]: https://github.com/NaimElijah/DispatchFlow/issues/217
[I-218]: https://github.com/NaimElijah/DispatchFlow/issues/218
[I-219]: https://github.com/NaimElijah/DispatchFlow/issues/219
[I-220]: https://github.com/NaimElijah/DispatchFlow/issues/220
[I-222]: https://github.com/NaimElijah/DispatchFlow/issues/222
[I-224]: https://github.com/NaimElijah/DispatchFlow/issues/224
[I-225]: https://github.com/NaimElijah/DispatchFlow/issues/225
[I-226]: https://github.com/NaimElijah/DispatchFlow/issues/226
[I-227]: https://github.com/NaimElijah/DispatchFlow/issues/227
[I-231]: https://github.com/NaimElijah/DispatchFlow/issues/231
[I-233]: https://github.com/NaimElijah/DispatchFlow/issues/233
[I-234]: https://github.com/NaimElijah/DispatchFlow/issues/234
[I-235]: https://github.com/NaimElijah/DispatchFlow/issues/235
[I-236]: https://github.com/NaimElijah/DispatchFlow/issues/236
[I-240]: https://github.com/NaimElijah/DispatchFlow/issues/240
[I-241]: https://github.com/NaimElijah/DispatchFlow/issues/241
