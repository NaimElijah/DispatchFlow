# ADR-230: An import's confirmation is kept until its end was seen

- **Status:** Accepted
- **Date:** 2026-12-28

## Context

A confirmation of an import preview answers with what came in and which rows were left out
([FR-204]). A dispatcher who left the import screen while it was on its way came back to an empty
upload step, as if nothing had happened, and never saw the rows left out ([#515][ISSUE-515]). Taking
that for a failure and uploading the file again adds every order without a reference a second time,
and nothing catches it ([ADR-172]).

A confirmation's answer can also be lost while the core still stores it. Reading the import doesn't
always tell: past the preview's hour ([FR-399]) the core's read calls the preview gone, even while a
confirmation that was in time is still being stored, because the read measures the hour itself.

## Decision

Decided on 2026-12-28.

1. **The web app keeps a confirmation in memory until the import screen has shown its end,** with no
   time limit, in TanStack Query's own memory of calls. It holds IDs, the preview's version, an
   instant of the browser's clock, and row numbers with their reasons as [FR-417] allows them, or
   how the call failed, and never a name, an address or the file's name ([NFR-230]). Clearing the
   app's memory when a session ends drops it ([NFR-269]). Its end is shown once.
2. **After a confirmation got no answer, the core alone settles it:** by its answer to another
   confirmation or to *Discard*, or by a read that says "confirmed". A read that says "gone" proves
   nothing. *Try again* sends the same confirmation with the same version. The core takes the
   confirmations' lock, then compares the version, then checks the hour. So a success, a moved
   version or a rule's refusal says what became of the first one; a busy core, or any other refusal,
   says nothing of it. Unlike a create sent again ([ADR-222]), it can import nothing twice. A
   discard that the core carries out names the same version, so the first one was not stored, and
   never will be.
3. **Until then the screen says that the orders may be in already, and nothing can be uploaded.** A
   file chosen before is held. Once an import is in, a file chosen before it is forgotten.

## Consequences

- **Easy:** a dispatcher who left finds the result on coming back, however long after.
- **Easy:** a lost answer is settled with the calls the contract already has.
- **Hard:** the web app now relies on the order inside the core's confirmation: the lock, the
  version, then the hour. Changing that order, or the lock, breaks decision 2, and no test of the
  web app would notice, since its tests answer in the core's place. This is the main reason for this
  record.
- **Hard:** a dispatcher whose confirmation got no answer can upload nothing, not even another file,
  until the core answers. While the core is out of reach, that is until it is back.
- **Hard:** a reload or a closed tab still loses the result, and the warning with it.
- **Hard:** a dispatcher who comes back sees the left-out rows by their numbers and reasons only,
  since the preview's rows left memory with the screen.
- **Cost:** this call is an exception, on purpose. The other calls keep their results for no time
  (`gcTime: 0`) or for the library's five minutes.

## Alternatives considered

- **Keep it for the library's five minutes.** Rejected: a dispatcher may be away longer, and the
  screen would open empty.
- **A store of our own.** Rejected: it is a second place for state that TanStack Query already
  holds.
- **Ask before the dispatcher leaves the page.** Rejected: it holds them up for seconds, and a
  closed laptop doesn't ask.
- **A notice on every page.** Rejected: it is more to build, and the rows left out need a page to
  stand on.
- **Keep it in the browser's storage,** which would outlive a reload. Rejected: [NFR-230] forbids
  it.
- **A new operation of the core that says what became of a confirmation.** Rejected: it changes the
  contract for a case that sending the confirmation again already settles.

## Revisit when

- dispatchers in the pilot lose results by reloading;
- the core's confirmation stops taking the lock before the version and the hour, or gets an
  idempotency key; or
- the event stream ([#193][ISSUE-193]) can tell the web app how an import ended.

[ADR-172]: ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md
[ADR-222]: ADR-222-a-form-that-creates-a-record-never-offers-to-send-it-again-after-a-failure-that-may-have-stored-it.md
[FR-204]: ../requirements/requirements.md#customers-and-orders
[FR-399]: ../requirements/requirements.md#customers-and-orders
[FR-417]: ../requirements/requirements.md#customers-and-orders
[ISSUE-193]: https://github.com/NaimElijah/DispatchFlow/issues/193
[ISSUE-515]: https://github.com/NaimElijah/DispatchFlow/issues/515
[NFR-230]: ../requirements/requirements.md#nfr-230
[NFR-269]: ../requirements/requirements.md#nfr-269
