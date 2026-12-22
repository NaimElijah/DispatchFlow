# ADR-215: The use case names the field whose text or phone was refused

- **Status:** Accepted
- **Date:** 2026-12-22

## Context

[ADR-106] keeps the refused text out of `TextTooLong` and `TextHasForbiddenCharacters`, whose only
fields are the text's kind and a number. It left the rest to the web layer: "The web adapter attaches
the name of the refused field to them, and to `InvalidPhoneNumber` the same way, so the message names
the field. The core maps none of them yet."

That did not matter while a form had one text of each kind. `placeOrder` ([#432][PR-432]) has five of
the kind `NAME`: the reference, the recipient's name, the floor, the apartment and the entrance code.
A forbidden character in any of them answers the same, so no form can mark the right field
([#439][ISSUE-439]):

```json
{ "code": "TEXT_HAS_FORBIDDEN_CHARACTERS", "params": { "kind": "NAME" } }
```

The web adapter can't work the name out. [ADR-160] decision 8 has the use case build each value that
only the domain can refuse, so that the refusal is recorded. The handler that answers sees the error
alone, and only the use case knows which value it was building.

## Decision

Decided on 2026-12-22. This extends [ADR-097]: the kernel's `RuleViolation` can now carry a field's
name beside its error. It amends [ADR-106], where the web adapter was to name the field, and, in its
decision 6, [ADR-153] decision 5, where only the form's own map placed a 422.

1. **The use case names the field, and the web adapter writes it.** `RuleViolation.inField(field,
   build)` runs the code that builds one value, and gives a refusal that leaves it the field's name.
   `Problems` adds that name to the answer's `params`, as `field`.
2. **The name is that of the request's property,** such as `recipientName`. For a text or a phone the
   use case's command uses the same name; where the two differ, as with the command's
   `weightKilograms` for the request's `weight`, the property's name counts, because the form looks its
   field up by it. The use case so knows one name of the contract, but not the body's shape. The
   endpoint's integration tests send a refused value under each property and expect that property's
   name back, so the two can't drift apart unseen.
3. **Every text and phone that a use case builds from a request is built this way:** today those of
   `placeOrder`, `registerCustomer`, `addDepot` and `changeDepot`. Any refusal of such a value names
   its field, so a blank one (`BLANK_CONTACT_NAME`, `BLANK_ADDRESS`, `BLANK_DEPOT_NAME`) does too.
4. **The error records, the audit trail and the logs stay as they are.** The name sits on the
   exception, beside the error. An audit record and a log line keep the code alone, and no refused text
   goes anywhere ([ADR-043], [NFR-19]).
5. **No error may have a component named `field`,** which the name would overwrite. A test reads every
   error's components.
6. **The web app's shared form puts such a refusal on its field.** `planProblem` uses `params.field`
   when the form's schema has that field, and otherwise the form's own map from a code to a field.

## Consequences

- **Easy:** a dispatcher sees which field to correct. A form needs no map for its texts and phones, and
  two fields of one kind stay apart.
- **Easy:** the change is additive. `params` is an open object in the contract, and a client that
  doesn't read `field` works as before.
- **Hard:** a use case that builds a new text or phone has to name it, and only a test of that endpoint
  notices one that doesn't. `src/backend/core/CLAUDE.md` states the rule.
- **Hard:** the name sits on a kernel type that every module's domain can reach, because it has to
  travel with the refusal from the use case to the handler. Only a use case calls `inField`, which
  review checks.
- **Cost:** renaming a request's property now means renaming its field name too. The test of decision 2
  fails until it is done.

## Alternatives considered

- **A second exception that wraps the refusal,** in `shared.application`. Rejected: `Refusals` would
  record it only if it were an `ApplicationRefusal`, and [ADR-150] decision 1 keeps that for what the
  application layer itself refuses, while this is the domain's refusal. It would also need an
  exception handler of its own, which has to answer exactly as the one for a `RuleViolation` does.
- **The name as a component of the error records.** Rejected: an error's components may hold no text
  ([ADR-106]), and the import, which stores errors as JSON, would need a migration of its stored rows.
- **A JSON pointer beside `code`, as a 400's items have.** Rejected: a 400 comes from reading the body,
  which knows its pointers. A pointer from a use case would put the body's shape in the application
  layer. [ADR-106] also decided on a name.
- **The web adapter works it out,** by building each text a second time. Rejected: it would repeat the
  use case's rules and order in every controller.
- **A name on every value of a form.** Rejected: a weight or a volume already says its `measure`, and
  the window's, the priority's and the date's codes each belong to one field. A window is also no single
  box, so a form couldn't show a refusal on it.

## Revisit when

- **A form has two single values that share a code and aren't texts or phones,** such as two counts.
  Build them through `inField` too.
- **A value to be named sits inside a list or an object of the request,** or is an object itself, such
  as a window. One name can't say which part it was, so weigh a pointer again.
- **An operation lists several refusals at once** (`RuleViolations`) and one is a text's or a phone's.
  That exception carries errors, not fields.

[ADR-043]: ADR-043-generated-code-from-both-contracts-and-problem-details-errors.md
[ADR-097]: ADR-097-the-shared-kernel-holds-the-domains-building-blocks.md
[ADR-106]: ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[ADR-150]: ADR-150-one-audit-helper-records-the-refusals-a-use-case-sees-and-the-contracts-handler-records-a-changing-call-it-refuses.md
[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-160]: ADR-160-the-cores-generated-interfaces-take-a-dto-suffix-leave-absent-fields-out-and-are-served-under-a-literal-api-v1-prefix.md
[ISSUE-439]: https://github.com/NaimElijah/DispatchFlow/issues/439
[NFR-19]: ../requirements/requirements.md#nfr-19
[PR-432]: https://github.com/NaimElijah/DispatchFlow/pull/432
