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
`.gitignore` tracks this folder's files by name, so a new file, such as a later round's results or a
task added at the dry run, adds its own line there.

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

1. **Can a dispatcher who has never used DispatchFlow finish [UC-03] to [UC-06] on the Alpha's
   screens without help?** Task success, time on task and errors answer it.
2. **Does each screen sit where a dispatcher looks for it?** For each screen a task needs, the study
   records where the participant looked first and every wrong place they tried before finding it.
   This is how the study confirms the menus.
3. **How usable do participants rate DispatchFlow?** The Single Ease Question after each task and
   the System Usability Scale at the end answer it, with no pass mark ([FR-343]).

## 3. Screens and tasks

Every Alpha screen appears in a task. The routes are the ones each screen's ticket names; "for
example" means the ticket leaves the path to its builder. The menu on `dev` today is a top bar with
*Plan*, *Orders*, *Customers* and *Fleet*, and a row under it that lists an area's pages when it has
several (`src/frontend/web/src/routes/areas.ts`, [ADR-216]). *Orders* opens on *All orders*, with
*New order* and *Import* in its row, *Customers* on *All customers*, with *Flagged addresses* and
*New customer* in its row, and *Fleet* on the depots, with *Vehicles*, *Drivers* and *Roster* in its
row. Neither list has a task of its own: a participant passes through *All customers* in task 2
and *All orders* in task 3.

- **Seven tickets ask for a menu entry.** #203, #207, #212, #217, #218, #219 and #226 ask that their
  screen be reachable from the shell's menu, and that their pull request name the path (decided on
  2026-12-10).
- **The rest are reached already:** through *Orders*, *Plan*, or #219's *Place location* link.
- **The dry run checks the last column but one** against what was built.

| Screen | Ticket | Route | Reached from the menu by | Task |
|---|---|---|---|---|
| Depot form | [#207][I-207] | `/fleet/depots` | *Fleet* | 1 |
| Vehicle form | [#217][I-217] | `/fleet/vehicles` | *Fleet*, then *Vehicles* | 1 |
| Driver form | [#218][I-218] | `/fleet/drivers` | *Fleet*, then *Drivers* | 1 |
| A date's roster | [#226][I-226] | `/fleet/roster/$date` | *Fleet*, then *Roster* | 1 |
| Customer form | [#203][I-203] | `/customers/new` | *Customers*, then *New customer* | 2 |
| All customers | [#534][I-534] | `/customers/all` | *Customers* | Passed through in 2 |
| Flagged addresses | [#219][I-219] | `/customers/flagged` | *Customers*, then *Flagged addresses* | 2 |
| Place a location by dragging | [#220][I-220] | `/customers/$customerId/location` | #219's *Place location* link | 2 |
| Place a location without dragging | [#227][I-227] | The same screen as #220 | #219's *Place location* link | 2 |
| Import: upload and the rejected rows | [#224][I-224] | For example `/orders/import` | *Orders*, then *Import* | 3 |
| Import: confirm or discard | [#231][I-231] | The same screen as #224 | *Orders*, then *Import* | 3 |
| All orders | [#533][I-533] | `/orders/all` | *Orders* | Passed through in 3 |
| Order form | [#212][I-212] | `/orders/new` | *Orders*, then *New order* | 3 |
| Planning: solve and watch the progress | [#225][I-225] | `/plans/$date` | *Plan* | 4 |
| Planning: each route's stop list | [#233][I-233] | `/plans/$date` | *Plan* | 4 |
| Planning: the dropped orders | [#234][I-234] | `/plans/$date` | *Plan* | 4 |
| Planning: the layout around the map | [#235][I-235] | `/plans/$date` | *Plan* | 4 |

Only if built by the dry run:

| Screen | Ticket | Joins |
|---|---|---|
| Sign-in | [#206][I-206] | The start of every session, with a Dispatcher account on the participant's card |
| Publish | [#236][I-236] | A last step of task 4 ([UC-07]) |
| The driver's route and the stop report | [#240][I-240], [#241][I-241] | A task 5 ([UC-08]), written at the dry run |
| Stops change colour as reports arrive | [#242][I-242] | Task 5, on the dispatcher's screen |
| The daily summary | [#237][I-237] | A last step after task 5 ([UC-12]), written at the dry run |

A step or task added at the dry run gets its own section in both forms and its own observer sheet.
It must still fit section 7's 75 minutes, and its Hebrew text joins the back-translation (section
11). The interface language is set in the top bar before each session (section 6), so the switch is
part of the setup, not of a task.

## 4. Participants

- **Five a round: four classmates and one stand-in dispatcher** ([FR-344], [Q-76]).
  - **Why five:** in Nielsen and Landauer's model, five comparable users find about 85% of the
    usability problems.
  - **Why several small rounds:** three rounds of five improve the design more than one round of
    fifteen, because each round tests the fixes of the one before (Nielsen 2000).
- **Who may take part:**
  - someone not on the team, who has never used DispatchFlow (seeing it shown, for example at the
    hackathon, is allowed, and a background question records it);
  - who reads Hebrew or English;
  - and who agrees to the recording of the screen and their voice. The facilitator takes the notes
    from the recording (section 5), so a person who doesn't agree to it can't take part.
- **The stand-in dispatcher** plays the company's dispatcher: ideally someone who has planned
  deliveries, shifts or schedules for other people. ARD §4.1.5 expects a dispatcher to know their
  business and use spreadsheets, and nothing about route optimization, so no training is given. The
  stand-in gets the same tasks and cards as everyone else.
- **Recruiting:** in person, or in the course's channel. The invitation says:
  - about an hour on a laptop, at most 75 minutes, in person;
  - DispatchFlow is tested, not the person;
  - the screen and voice are recorded;
  - the names and phones are made up.
- **Codes:**
  - Before the round, the facilitator shuffles eight cards, P1 to P8, and draws one for each
    participant. So a code says nothing about the order of the sessions.
  - The code is written on the participant's consent form, the only place a name and a code meet.
  - Codes no one drew are left for replacements.
- **A participant who stops, or withdraws before the results are published,** is left out. Everything
  recorded of their session is deleted (section 10), and, if the round's dates allow, a new
  participant takes an unused code.
- **No ethics approval is needed** ([Q-60]).

## 5. The facilitator

One team member runs every session alone.
- **During the session:** reads the script, hands out the cards, gives hints by the ladder in
  section 7, and keeps time.
- **After each session:** fills in each task's observer sheet from the recording. Allow about 90
  minutes a session.

A round then takes about 14 hours: five sessions, each with about 15 minutes of setup, up to 65
minutes of session and 90 minutes of notes.

The facilitator owns the Google Forms on their own Google account, with 2-step verification on and
no collaborators ([ADR-186]).

## 6. The study laptop

[FR-344] asks for a separate deployment with synthetic data. For the Alpha, which is local ([TS
§20][TS-20]), that is one laptop that runs `just dev` and serves only the study for the length of the
round. The data is the demo day of [#179][I-179] and [#222][I-222].

Before each session, about 15 minutes:

1. **Empty the database** with `just db-reset`. It asks first, stops the stack, and wipes the
   database every checkout on the laptop shares.
2. **Check that `infra/deploy/.env` doesn't set `DISPATCHFLOW_GEOCODER_MODE=real`.** The demo's
   rehearsals set it ([#222][I-222]), so remove that line if it is there.
   - The geocoder then stays in its default `fake` mode, and the fake Esri answers from the demo
     day's WireMock mappings, which #179 writes and #222 tunes.
   - So no address leaves the laptop ([ADR-173]).
3. **Start the stack** with `just dev`, and wait until it prints where each service listens.
   - The core seeds its accounts as it starts, `driver-5@dispatchflow.test` among them
     ([#181][I-181]).
   - `just dev` then keeps watching for edits. Ctrl+C stops only the watch and leaves the stack
     running.
4. **Write the demo day's files** for tomorrow: from `src/research`, run
   `mise exec -- uv run --locked python -m dispatchflow_research.generator.demo_day`. It takes tomorrow
   when it is given no date, and writes into the root `data/demo/`. Copy the file with the bad row and its one-row fix file (#222) to the desktop
   as `orders-tomorrow.csv` and `orders-fix.csv`.
5. **Enter task 1's starting state through the screens,** with the values of #179's fleet file:
   - the depot;
   - vehicles 1 to 4 and drivers 1 to 4;
   - tomorrow's roster with drivers 1 to 4.
6. **Set the language:** in the top bar, press *EN* or *עב*, the language the participant chose.
7. **Set up the browser:**
   - a new window at 100% zoom;
   - a screen of at least 1366×768 ([#235][I-235]);
   - a mouse plugged in;
   - DispatchFlow open on its home page, which opens tomorrow's plan.
8. **Open the form.**
   - Draw the participant's code.
   - In a second browser profile that isn't signed in to Google, open the Google Form in the
     participant's language through that code's pre-filled link, so the participant never picks a
     code. Check that the form shows that code.
   - Turn the form's *Accepting responses* on. Turn it off after the session ([ADR-186]).
9. **Set up OBS Studio.**
   - Use one scene with the whole screen and the microphone, and no camera.
   - Save to a local folder outside the repository's folder that no cloud-sync client backs up
     (not OneDrive, Google Drive, Dropbox or iCloud), and that no local backup, such as File History
     or Time Machine, copies.
   - The laptop's disk should have full-disk encryption on. Where the laptop can't encrypt its disk,
     delete each recording as soon as its observer sheets are filled in.
   - Turn on the system's do-not-disturb mode, so no notification is recorded.
   - Record ten seconds and play them back.
10. **Lay out the papers:**
    - the printed consent form in the participant's language, and an unsigned copy for them to keep,
      with the facilitator's name and phone filled in;
    - the four task cards in that language;
    - if sign-in ([#206][I-206]) is built, a card with the Dispatcher account to sign in with.

## 7. The session

About an hour, and at most 75 minutes, the length of the booked slot. The facilitator speaks the
participant's language, in the words below or close to them.

| Minutes, about | Step |
|---|---|
| 0–5 | Welcome. The participant reads and signs the consent form and keeps the copy. The recording starts. |
| 5–8 | The form's background questions |
| 8–10 | Think-aloud practice |
| 10–55 | Tasks 1 to 4, each followed by its questions in the form. Their time caps add up to 38 minutes. |
| 55–60 | The SUS, in the form |
| 60–65 | Debrief. The recording stops. |

**What the facilitator says:**

- *Welcome:*
  - "Thank you for coming. DispatchFlow plans delivery routes for a delivery company. Today we test
    DispatchFlow, not you. If something is hard, that is DispatchFlow's problem, and it is exactly
    what we need to find. The names and phones in it are made up, and its addresses are real street
    addresses from a public map where no real customer lives."
  - "תודה שבאת. DispatchFlow מתכננת מסלולי משלוח עבור חברת משלוחים. היום אנחנו בודקים את
    DispatchFlow, לא אותך. אם משהו קשה, זו בעיה של DispatchFlow, ובדיוק את זה אנחנו מחפשים. השמות
    והטלפונים בה מומצאים, והכתובות הן כתובות רחוב אמיתיות ממפה ציבורית, שאף לקוח אמיתי לא גר בהן."
- *Think-aloud:*
  - "While you work, please think aloud. Say what you're looking for, what you expect to happen, and
    anything that surprises you. During the tasks I'll mostly stay quiet, because I want to see what
    you would do on your own. If you get stuck, say so."
  - "בזמן העבודה, נא לחשוב בקול רם: להגיד מה את/ה מחפש/ת, מה את/ה מצפה שיקרה, וכל דבר שמפתיע אותך.
    במהלך המשימות אשתוק רוב הזמן, כי אני רוצה לראות מה היית עושה לבד. אם נתקעת, תגיד/י."
- *Practice:*
  - "Let's practise thinking aloud. Open the calculator and work out 15% of 240, saying what you do
    as you go."
  - "בוא/י נתרגל חשיבה בקול רם. פתח/י את המחשבון וחשב/י 15% מ־240, ותאר/י מה את/ה עושה תוך כדי."
- *Each task:* hand over the card, read its goal aloud, then say:
  - "Tell me when you think you're done."
  - "תגיד/י לי כשנראה לך שסיימת."
- *Neutral prompts, the only words said during a task outside the hints:*
  - "What do you expect to happen?" / "מה את/ה מצפה שיקרה?"
  - "What are you thinking?" / "על מה את/ה חושב/ת עכשיו?"
  - "Please keep talking." / "תמשיך/י לדבר, בבקשה."

  Never name a button or a menu the participant hasn't named first.
- *After each task:*
  - "Please answer the questions for task N in the form."
  - "נא לענות בטופס על השאלות של משימה N."

  After task 3, also ask: "Which row was left out, and why?" / "איזו שורה לא נטענה, ולמה?"
- *Close:*
  - "Thank you. Your recording and your answers will be deleted once this round's results are
    published, and at the latest 30 days after the round."
  - "תודה רבה. ההקלטה והתשובות שלך יימחקו אחרי שתוצאות הסבב יפורסמו, ולכל המאוחר 30 יום אחרי
    הסבב."

**Hints.** A hint is given when the participant asks for help, or makes no progress: two minutes
without a click or a keystroke that changes the screen, while they are neither reading the screen
nor thinking aloud about the task. The facilitator starts each hint with the
word "Hint" ("רמז"), so the recording shows it, and goes one step down this ladder at a time:

1. "Hint: what are you trying to do right now?" / "רמז: מה את/ה מנסה לעשות עכשיו?"
2. "Hint: where else could it be?" / "רמז: איפה עוד זה יכול להיות?"
3. "Hint: have a look here." / "רמז: כדאי להסתכל כאן." The facilitator points to an area of the
   screen, such as the menu, without naming the item.
4. The facilitator finishes the task with the steps in its file, and moves on. The task counts as
   failed.

**The caps and the end state:**
- Reaching a task's time cap goes straight to step 4.
- Step 4 also makes the data match the next task's stated starting state: each task file says
  exactly what the facilitator does.

**A session that stops:** if the participant stops, the facilitator thanks them, stops the
recording, and doesn't send the form. Section 4 says what follows.

**The first session is also the pilot.** If the script changes after it, that session is left out of
the results, which say only that one session was a pilot.

## 8. Measures

| Measure | How it is recorded | Answers |
|---|---|---|
| Task success: *unaided*; *assisted* (hint step 1 to 3); *failed* (step 4, given up, a wrong result, or the time cap); or *not scored* (DispatchFlow failed so that the task couldn't go on, such as a solve that failed twice) | From the recording, on the task's observer sheet | Question 1 |
| Time on task, from the end of reading the goal to "done", or to the cap. Task 4's time includes the solve's own run | From the recording's timestamps | Question 1 |
| Errors: how many actions the participant had to undo, plus refusals they caused and had to recover from, each described on the sheet | From the recording | Question 1 |
| The menu path: for each screen the task needs, where the participant looked first, each wrong place before the right one, and whether they found it unaided | From the recording | Question 2 |
| The Single Ease Question, 1 to 7, after each task (Sauro and Dumas 2009) | The form | Question 3 |
| The System Usability Scale, ten items from 1 to 5 (Brooke 1996), in the revised wording (Bangor, Kortum and Miller 2008) | The form | Question 3 |
| Comments: what the participant says aloud, and the form's open answers | The recording and the form | All three |

## 9. Analysis and reporting

**Working figures, kept on the laptop.** The facilitator scores each participant on a scoring sheet
kept with the recordings, outside the repository (section 10). It is deleted with them.

- **The SUS score** follows Brooke (1996):
  - each odd item (1, 3, 5, 7, 9) contributes its answer minus 1;
  - each even item (2, 4, 6, 8, 10) contributes 5 minus its answer;
  - the sum, times 2.5, gives a score from 0 to 100.

  The form requires all ten answers, so every sent form has a score.
- **The SEQ, success level, time, errors and menu path** of each task come from the form and the
  observer sheets.
- **Before scoring,** check that each response's sending time falls inside its own session, and
  drop any that doesn't ([ADR-186]). The results say how many were dropped.

**The published results** go to `results-round-1.md` in this folder. They hold group figures and
paraphrases only, never a row, a code or a verbatim quote of one participant. A figure that could
give away one person's answer is not published: a range, a figure over fewer than three people, or a
group of one reported apart.

- **SUS:** the mean, and how many scores it rests on. No pass mark and no grade or adjective, because
  five people are too few to judge by ([FR-343]).
- **The Hebrew and English means apart,** only when each language had at least three participants,
  because the Hebrew text is not a validated translation.
- **For each task:**
  - the SEQ's median;
  - how many participants were unaided, assisted, failed and not scored;
  - the median time of the unaided and assisted attempts, with failed attempts counted at the cap,
    when it rests on at least three attempts. Otherwise the results say "too few to report".
  - A *not scored* task is left out of its task's figures and listed apart, with its cause.
- **For each screen a task needs:** how many found it unaided, and the wrong places tried most often.
- **Findings.** Each problem seen is written down with:
  - its task and screen;
  - the screen's ticket;
  - what happened, in a paraphrase;
  - how many of the scored sessions met it (*n* of *m*);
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
as a new issue labelled `concern: usability` once it is closed. A filed finding gives *n* of *m* and a
paraphrase, never a code or a verbatim quote. So the results feed the next changes to the screens
([FR-285]).

## 10. Data handling

A round's results are *published* when their results file merges into `dev`.

| What | Where | Kept until |
|---|---|---|
| This plan, the task files, the questionnaire, the consent text, the dry run's findings and each round's published results | This folder, whose `.gitignore` allowlist tracks only these files | Kept |
| The form's responses: a code, the background answers, ratings, short comments and the time each form was sent | Google Forms, on the facilitator's account, on Google's servers, which may be outside Israel ([ADR-186]) | Deleted once the round's results are published, and at the latest 30 days after the round's last session |
| The recordings, of the screen and the voice with no camera; the filled observer sheets; the scoring sheet; and any download of the responses | The study laptop, in a folder outside the repository's folder that no cloud-sync client backs up | The same |
| The signed consent forms, the only place a name meets a code | On paper, with the facilitator | The same, then shredded |
| The product's data | Synthetic, from #179's generator, with the fake geocoder | Wiped with `just db-reset` after the round |

- **Deletion is permanent.** The facilitator empties the laptop's Recycle Bin, deletes the responses
  in the form and any sheet linked to it, and then empties Google Drive's trash.
- **The date is recorded.** The pull request that publishes the results states the date of the
  deletion and the shredding, or a comment on its issue adds it.
- **Nothing per person enters the repository or an issue** ([NFR-50], [Q-60]). A filled observer
  sheet is Markdown too, so it is kept in the laptop's folder above, never in this one.
- **The form's link never goes into the repository** or a chat. Responses are accepted only while a
  session runs.
- **A participant may ask for their recording and answers to be deleted** at any time before the
  round's results are published. A participant who stops is deleted at once (section 4).

## 11. The dry run

**When:** see the *Iteration 1* row of [roadmap §2.2][RM-22]. It must be done before the study plan
is submitted.

**Who and how:** the facilitator runs it alone, on the study laptop set up as in section 6, with
whatever screens have merged by then. They:

1. Run each task from its card, as a participant would, thinking aloud into a recording.
2. For each screen a task needs, write down where they looked first.
3. Fill in what this plan leaves to the dry run:
   - the *Reached from the menu by* column of section 3;
   - each card's values, from #179's fleet file and #222's notes, with task 2's circle and task 4's
     customer;
   - the steps for the stretch screens, if they are built.
4. Check that the demo day's data behaves as #222 tunes it:
   - the bad file imports all but one row and names that row's reason;
   - the typed-in customer gets an address flag;
   - the solve gives five routes and one drop for capacity.

**What it produces:**
- **`dry-run.md`** in this folder. It lists each menu or screen that misled, as a finding with its
  ticket.
- **The findings, filed** on their tickets.
- **The issue's checks:** every Alpha screen appears in a task, and every task has a success
  criterion.

**Before round 1 starts:**

- **The two Google Forms** are built from [`en/questionnaire.md`](en/questionnaire.md) and
  [`he/questionnaire.md`](he/questionnaire.md), with [ADR-186]'s settings, and with one pre-filled
  link for each code.
- **The Hebrew text is checked by back-translation.** A bilingual person who hasn't seen the English
  translates the Hebrew back into English. That covers the questionnaire, the consent form, the
  tasks' goals and cards, and section 7's Hebrew lines. Each difference in meaning is settled in the
  Hebrew text.

**The dates of round 1** are in [roadmap §2.2][RM-22].

## 12. Later rounds

- **With the company's dispatcher** ([FR-344]), once a company is confirmed. That dispatcher is one
  known person, so a code can't hide them, and the round changes three things first:
  - it waits for [Q-42]'s legal advice on personal data;
  - [ADR-186]'s first trigger moves it off Google Forms;
  - it publishes no figure that rests on that person alone. Only the screens' findings are filed,
    with no score and no quote.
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
| Five participants a round: four classmates and one stand-in dispatcher | About 85% of the problems, for about 14 hours of one person's time (section 5) | New problems still turn up in a round's fifth session, or a round must cover two distinct groups, such as dispatchers and drivers |
| One facilitator, who takes the notes from the recording | No other team member's time during the sessions | A participant won't be recorded, or the notes fall more than one session behind |
| The questionnaire in Google Forms, holding a code and never a name | [ADR-186] | [ADR-186]'s triggers |
| Codes drawn at random, and written only on the paper consent form | A code says nothing about who or when, and a name never enters a form or the repository | — |
| Published results are group figures and paraphrases only, with no range and no figure over fewer than three people | The class knows who took part, so a row per code, a range or a small group could be read back to a person | A round is large enough for a smaller group to stay hidden |
| Recordings, responses and paper deleted within 30 days | The least exposure that still leaves time to analyse | Results are not published within 30 days of a round |
| Round 1 runs on `just dev` on one laptop | The Alpha is local ([TS §20][TS-20]). A laptop that serves only the study is [FR-344]'s separate deployment for this round | The usability VM is built |
| Each participant picks Hebrew or English, and the Hebrew text uses DL §17's terms | Each screen's ticket asks for both languages, and the Hebrew screens use those terms | — |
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
[ADR-216]: ../../ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md
[FR-48]: ../../requirements/requirements.md#research-and-evaluation
[FR-284]: ../../requirements/requirements.md#research-and-evaluation
[FR-285]: ../../requirements/requirements.md#research-and-evaluation
[FR-343]: ../../requirements/requirements.md#research-and-evaluation
[FR-344]: ../../requirements/requirements.md#research-and-evaluation
[NFR-50]: ../../requirements/requirements.md#nfr-50
[NFR-79]: ../../requirements/requirements.md#nfr-79
[Q-42]: ../../requirements/requirements.md#open-questions
[Q-60]: ../../requirements/requirements.md#open-questions
[Q-76]: ../../requirements/requirements.md#open-questions
[UC-03]: ../../requirements/use-cases.md#uc-03-set-up-the-fleet
[UC-04]: ../../requirements/use-cases.md#uc-04-keep-customers-current
[UC-05]: ../../requirements/use-cases.md#uc-05-load-the-days-orders
[UC-06]: ../../requirements/use-cases.md#uc-06-plan-the-day
[UC-07]: ../../requirements/use-cases.md#uc-07-publish-the-plan
[UC-08]: ../../requirements/use-cases.md#uc-08-drive-the-route
[UC-10]: ../../requirements/use-cases.md#uc-10-recover-from-a-disruption
[UC-12]: ../../requirements/use-cases.md#uc-12-review-the-day
[RM-1]: ../../roadmap.md#1-the-course-calendar
[RM-22]: ../../roadmap.md#22-alpha-track
[TS-14]: ../../architecture/tech_stack.md#14-environments
[TS-20]: ../../architecture/tech_stack.md#20-adoption-order
[I-179]: https://github.com/NaimElijah/DispatchFlow/issues/179
[I-181]: https://github.com/NaimElijah/DispatchFlow/issues/181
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
[I-237]: https://github.com/NaimElijah/DispatchFlow/issues/237
[I-240]: https://github.com/NaimElijah/DispatchFlow/issues/240
[I-241]: https://github.com/NaimElijah/DispatchFlow/issues/241
[I-242]: https://github.com/NaimElijah/DispatchFlow/issues/242
[I-533]: https://github.com/NaimElijah/DispatchFlow/issues/533
[I-534]: https://github.com/NaimElijah/DispatchFlow/issues/534
