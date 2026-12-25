# ADR-227: A form saves at the version its values were read with, not the newest one the app knows

- **Status:** Accepted
- **Date:** 2026-12-25

## Context

A versioned save sends the version it was made from as `If-Match`, and the core refuses one that is no
longer current ([ADR-057]). That is how two dispatchers never overwrite each other's changes silently
([BR-76]).

[ADR-154] decision 9 says which version that is: the newest one the screen knows, "the `ETag` each save
returns, or the one its view hands it once read again". The shared example form did so, and a test held
it to that.

For a form that shows a record's values, the rule defeats the check. TanStack Query reads a view again
by itself, for instance whenever the browser's tab is shown again. The form then holds the new version
beside the old values:

1. A dispatcher opens a vehicle at version 5.
2. Someone else changes its capacity, which makes version 6, and the app reads the list again.
3. The dispatcher corrects the name and saves at version 6. The core accepts it, and the old capacity
   overwrites the new one. Nobody is told.

No merged form changes a record's values this way yet. The location page keeps the version its marker
was first dropped at, as [ADR-121] P22 asks: the view a write is made from carries the version the
write sends. The review of the depot form ([#490][PR-490]) found that the form was right and this rule
wrong, before the vehicle, driver and roster forms ([#217][ISSUE-217], [#218][ISSUE-218],
[#226][ISSUE-226]) could copy the rule.

## Decision

Decided on 25 December 2026. This amends [ADR-154] decision 9.

1. **A form that shows a record's values sends the version those values were read with.** The two
   always move together. From the user's first edit, a read in the background moves neither. A form
   nobody has edited yet, such as an untouched row of the roster, may follow each read, with its values
   and its version.
2. **An edited form moves to a newer version in two ways only:**
   - **A save of the same screen.** The `ETag` a save returns goes to a form that was at the version
     that save sent, and to no other: only then did nothing else change in between. A call that sent no
     version, such as the roster's fill, moves no edited form.
   - **A Reload after a refused save.** It replaces the form's values and its version from one read, and
     the user makes the change again. Keeping what was typed is allowed only for a single value shown
     beside the stored one, as the location page does: after a refusal it keeps the marker, shows the
     stored place on the map, and sends the version last read.
3. **A form that adds a record at its list's version, such as a depot, sends the version it opened
   with.** It shows no stored values, so its Reload takes the new version and keeps what was typed. The
   first save after a lost answer is then refused as stale. One after the Reload is not, so
   [ADR-222] still applies.
4. **No version yet is held the same way.** A form that opened before the record was first stored sends
   `If-None-Match: *` ([ADR-157]), even once a read finds a version.
5. **An action that shows none of the record's values sends the version on the screen.** Asking for a
   solve is one: it holds only its own time limit, beside the plan as it was last read.

The example form holds the version it opened with, and its test reads the view again before it saves.

## Consequences

- **Easy:** a form can't overwrite a change its user never saw, whatever is read in the background.
- **Easy:** a form that opens at a press, such as the depot's, needs one line for it: the version is
  state that starts with the form.
- **Hard:** a dispatcher who leaves a form open while others work is refused more often, and has to
  reload. That refusal is the point of [BR-76].
- **Cost:** every depot and vehicle shares the fleet register's version, so a change to one makes an
  open form of another stale, though the two don't conflict.
- **Risk:** nothing in the types ties a version to its values, so a form that takes a newer `etag` still
  compiles. Its test has to read the view again before it saves, as the example form's does.

## Alternatives considered

- **Keep decision 9, and show the new values too when the view is read again.** Rejected for a form
  someone has edited: it would wipe what they typed, with no action of theirs.
- **Take the new version when the fields the user left alone didn't change.** Rejected: the form would
  need to merge two versions field by field. A refusal and a reload do the same job, and the user sees
  what changed.
- **No background read while a form is open.** Rejected: the list beside the form would go stale, and
  the next form would forget the setting.

## Revisit when

- Dispatchers on pilot days are refused two or more times a day, as in [ADR-057]'s own trigger, for a
  change that didn't conflict with theirs, such as another depot's. Weigh a version per record, or the
  merge above.

[ADR-057]: ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md
[ADR-121]: ADR-121-the-application-skeletons-review-settles-its-seams-conflicts-retention-and-scoring-inputs.md
[ADR-154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-157]: ADR-157-an-if-match-is-exactly-one-strong-tag-the-core-sent-and-the-proxy-leaves-the-apis-tags-alone.md
[ADR-222]: ADR-222-a-form-that-creates-a-record-never-offers-to-send-it-again-after-a-failure-that-may-have-stored-it.md
[BR-76]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[ISSUE-217]: https://github.com/NaimElijah/DispatchFlow/issues/217
[ISSUE-218]: https://github.com/NaimElijah/DispatchFlow/issues/218
[ISSUE-226]: https://github.com/NaimElijah/DispatchFlow/issues/226
[PR-490]: https://github.com/NaimElijah/DispatchFlow/pull/490
