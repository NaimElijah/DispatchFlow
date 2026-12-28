# ADR-229: The flagged-addresses page polls the geocoding backlog

- **Status:** Accepted
- **Date:** 2026-12-28

## Context

The flagged-addresses page lists the customers whose address needs a check before a solve ([FR-63]).
An address whose geocoding lookup still waits may yet be flagged, so the list is complete only once
none waits. The page says how many wait, and at the day's limit of 1,000 lookups that they wait until
tomorrow ([FR-64], [NFR-135], [#396][ISSUE-396]). The count comes from `getGeocodingBacklog`.

Lookups end in the background: the core's geocoding job runs every 10 seconds. A page that read the
count once would go on saying "4 address lookups waiting" after the last one ended.

[ADR-202] decision 4 says that nothing but the planning page polls: a list waits for the event stream
or is read again when the dispatcher acts. Its *Revisit when* names a second screen that needs to poll,
and this is that screen. The stream is [#193][ISSUE-193], which is stretch work and has no event for a
lookup that ends.

## Decision

Decided on 2026-12-28. This amends [ADR-202] decision 4: nothing polls but a solve and this count.

1. **The page reads `getGeocodingBacklog` every 5 seconds while a lookup may end,** and every minute
   when none waits or the day's limit is reached. After a failed read it tries again in 5 seconds. A
   count that was never read waits for *Try again*.
2. **It stops when the core refuses the read,** and pauses while the browser's tab is hidden.
3. **It reads the flagged list again only when the number changed, when none waits, or when the list's
   last read failed.** The list is read before the new count shows, so the page never says that no
   lookup waits beside a list that lacks what the last one flagged. A list whose first read failed
   waits for *Try again*.

## Consequences

- **Easy:** a dispatcher, and the demo's script ([#259][ISSUE-259]), learn that the list is complete
  without reloading the page.
- **Easy:** the read takes no lock, so it never holds up the geocoding job, and it answers two values
  with no personal data.
- **Hard:** when one lookup ends as another starts, the number stays the same, and the list waits for
  the next change. The page never says that none waits then.
- **Hard:** while none waits, a lookup that starts elsewhere shows only after up to a minute.
- **Cost:** 12 small requests a minute for each visible page while a lookup may end. Opening the page
  reads the list twice, and while none waits the list is read once a minute.

## Alternatives considered

- **Read the count only when the page opens or the dispatcher asks.** No polling. Rejected: the
  dispatcher and the demo's script would have to reload the page to learn that the list is complete.
- **Wait for [#193][ISSUE-193]'s stream.** Rejected: it is stretch work, and it has no event for a
  lookup that ends.

## Revisit when

- a third screen needs to poll; or
- [#193][ISSUE-193]'s stream is on `dev`.

[ADR-202]: ADR-202-the-web-app-polls-a-solve-until-the-event-stream-is-built.md
[FR-63]: ../requirements/requirements.md#geocoding
[FR-64]: ../requirements/requirements.md#geocoding
[ISSUE-193]: https://github.com/NaimElijah/DispatchFlow/issues/193
[ISSUE-259]: https://github.com/NaimElijah/DispatchFlow/issues/259
[ISSUE-396]: https://github.com/NaimElijah/DispatchFlow/issues/396
[NFR-135]: ../requirements/requirements.md#nfr-135
