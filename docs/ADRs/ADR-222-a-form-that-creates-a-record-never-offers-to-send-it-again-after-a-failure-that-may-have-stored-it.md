# ADR-222: A form that creates a record never offers to send it again after a failure that may have stored it

- **Status:** Proposed; would amend ADR-153 and ADR-154
- **Date:** 2026-12-24

## Context

The web app's shared form was built for changes to a record that exists ([ADR-153], [ADR-154]).
Such a save sends the version it read as `If-Match` ([ADR-057]), so a second send of the same
change is refused as stale once the first was stored. On that basis the form offers two actions
after a failure:

- **Try again** ([ADR-153] decision 5) resends the same values after a busy core or a lost
  connection.
- **Reload** ([ADR-154] decision 3) follows an unexpected failure of a write, because the change may
  be stored all the same, and reading the record again shows whether it was.

The customer form ([#203][ISSUE-203]) is the first form that creates a record. `registerCustomer`
takes no precondition header, and nothing in the contract tells a second registration of the same
customer from a new one. The review of #466 showed what follows. The core stored a customer, and
its answer was then lost. The form said "The server could not be reached", and one press of
*Try again* stored a second, identical customer. After a 500, "Reload the page to check" only empties
the form: no screen lists the customers yet, and no screen can remove the second one.

The order form ([#212][ISSUE-212]) will create records the same way, and copies this form.

## Decision

Decided on 24 December 2026. This amends [ADR-153] decision 5, where Try again resends the same
values after any failure on the way, and [ADR-154] decision 3, where `SchemaForm` passes `write`
and a write offers Reload after an unexpected failure.

1. **`SchemaForm` takes an `operation`: `write`, the default, or `create`.** It passes it to
   `ProblemMessage`, whose `operation` is now `read`, `write` or `create`. Every form that exists
   stays a `write`.
2. **A `create` that got no answer, or an unexpected one, offers no action.** It says the record may
   already be saved, and that saving again may store it twice: "No answer came from the server, so
   this may already be saved. Check the internet connection. Saving again may store it twice."
   After an unexpected failure it gives the reference too, when there is one. It has neither
   Try again nor Reload. The values stay in the form, so nothing typed is lost while the dispatcher
   decides whether to save again.
3. **A busy core (503 `TRY_AGAIN_LATER`) keeps Try again**, because it stored nothing. A refusal is
   unchanged: it shows on its field or in the summary, and the record was not made.
4. **A real guard against a second record, such as a request key in the contract, is a separate
   decision.** This ADR only stops the form from inviting the second send.

## Consequences

- **Easy:** a create's failure no longer leads the dispatcher to a duplicate customer or order, and
  a form says what it does with one prop.
- **Easy:** the wording is the `problems` namespace's `create.network` and `create.unexpected`, in
  both languages, so the order form reuses it.
- **Hard:** after a lost answer, the web app cannot tell the dispatcher whether the customer was
  stored: no screen lists or searches customers yet. Only the API's `searchCustomers` can tell.
- **Cost:** four more strings in each language, and two more branches in `ProblemMessage`, which its
  tests cover.
- **Risk:** a form that creates a record but leaves `operation` out still offers Try again. A
  reviewer has to check it, since nothing in the types tells a create from a change.

## Alternatives considered

- **Keep Try again, and let the dispatcher remove a duplicate.** No screen can remove a customer, and
  an order placed twice takes up two of its date's places.
- **A request key in the contract**, which the core would answer the same way twice. It is the real
  guard, but it changes the contract, the core and every client. It is left for its own ADR.
- **Search for the customer after a lost answer, and say whether it was stored.** The search matches
  by name, phone and address, which two real customers may share, so the answer would be a guess.
- **Disable the save after such a failure until the page reloads.** It loses the values the
  dispatcher typed, which [ADR-153] decision 5 keeps whatever the failure.

## Revisit when

- the contract gains a request key for creates, which would let a create be sent again safely; or
- a screen lists or searches customers, so the message can point to where to check.

[ADR-057]: ADR-057-concurrent-changes-to-a-plan-use-optimistic-locking.md
[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ISSUE-203]: https://github.com/NaimElijah/DispatchFlow/issues/203
[ISSUE-212]: https://github.com/NaimElijah/DispatchFlow/issues/212
