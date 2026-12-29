# ADR-233: A table's row may be a form, and its refusal shows in a row under it

- **Status:** Accepted
- **Date:** 2026-12-29

## Context

[ADR-153] built the web app's forms and lists apart. A form is a `SchemaForm`, whose message shows at
its top (decision 5), a list is a `DataTable`, whose cells show values (decision 9), and "table rows"
use the save and the message "without a form".

The roster page ([#226][ISSUE-226]) needs both at once. A dispatcher corrects tomorrow's shifts and
vehicles for several drivers, one after the other, and compares them as they go ([FR-54]). Each
driver's row has fields, their refusals and a save of its own ([BR-76]). Two things stand in the way:

- HTML allows no `<form>` around a table's row, so `SchemaForm` can't hold one.
- A message at the top of the table doesn't say which row it is about, and may be out of sight.

## Decision

Decided on 29 December 2026. This amends [ADR-153] decisions 5 and 9 and its line on table rows.

1. **A row whose fields are saved together is a form.** `useFormSending`, taken out of `SchemaForm`,
   sends both, so a row checks its values, places a refusal and holds a second press as every form
   does. A row that only shows values, or has a single button, stays without one.
2. **The `<form>` stands in the cell with the row's save button, and each field names it by its ID.**
   Enter in a field then sends its own row. Only `SelectField` and `TimeField` name it today. A field
   that a row uses next has to as well.
3. **A refusal of a value shows on its field, and the rest in a row of the table under the driver's,**
   as wide as the table. `DataTable`'s `aroundRow` lets the page put it there.
4. **A row's save never takes the focus from another row.** A refusal's message, or a driver who was
   just added, gets it only while it is still in that row, or nowhere. A Reload, which the dispatcher
   presses in the row, moves it to the row's first field.
5. **`ProblemMessage` takes a row's own `words` and `headline`.** `words` replace a general text that
   names a step a row doesn't have, such as loading the whole page again. A `headline` is what matters
   more than the failure, such as a driver left with no vehicle, and takes the title's place.

The row's form is `features/fleet/roster/row/RowForm.tsx`. It moves to `components/form/` when a second
page needs it.

## Consequences

- **Easy:** a dispatcher works down the roster without opening a form for each driver, and what is
  typed in one row stays while another is saved.
- **Easy:** a row's refusals and texts are the forms' own.
- **Hard:** the rows stay in place while the table is read again. New columns or a new row component
  would build every cell anew, and lose the focus and the digits in one. `RosterRow.test.tsx` covers
  this for the roster.
- **Cost:** two more props on `ProblemMessage`, one on `DataTable`, and an ID passed to each field.
- **Risk:** a field used in a row without naming the form works but for Enter, and no type or lint
  rule says so.

## Alternatives considered

- **A form for each driver, opened from its row,** as the vehicles and drivers have. Rejected: a date's
  roster is corrected for several drivers at once, side by side.
- **One form and one save for the whole table.** Rejected: one stale or refused driver would hold back
  all the others, and the contract changes one driver at a time.
- **Each field saved as it is left.** Rejected: a shift would be sent with only its start changed, and
  nothing would say what is stored.
- **The refusal at the top of the table.** Rejected: it would have to name the driver, and with many
  rows it is out of sight.

## Revisit when

- A second page needs rows that are forms: move `RowForm` to `components/form/`.
- A row needs a field other than a select or a time.
- A date's roster has so many drivers that keeping a form for each slows the page.

[ADR-153]: ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[BR-76]: ../requirements/requirements.md#plan-lifecycle-and-publishing
[FR-54]: ../requirements/requirements.md#fleet-depots-and-shifts
[ISSUE-226]: https://github.com/NaimElijah/DispatchFlow/issues/226
