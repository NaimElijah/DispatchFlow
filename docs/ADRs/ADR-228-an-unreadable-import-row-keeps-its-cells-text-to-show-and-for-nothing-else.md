# ADR-228: An unreadable import row keeps its cells' text to show, and for nothing else

- **Status:** Accepted
- **Date:** 2026-12-27

## Context

An order import's preview lists every row, and each rejected row with its reasons ([FR-203]). A row
whose every cell could be read comes with its values. A row with one cell that couldn't be read, or was
refused, came with its number and its errors alone: `ImportRow.Unreadable` kept nothing else, and
neither did the table or the contract.

The import screen ([#224][ISSUE-224]) showed what that means. For the demo's own rejected row, a window
that ends before it starts ([ARD §5.2][ARD]), the table has a number and six empty cells. The
dispatcher has to open the file and count to row 17 to learn whose order it is and what stands in the
cell. The screen's picture, `docs/design/import.png`, shows that row with its customer, its address and
the wrong time in red.

Two earlier decisions stand in the way of showing the wrong cell:

- [ADR-106] sends every free text through one kernel value, `PlainText`. A cell that failed its own
  check has no such value: that is why it is at fault.
- [ADR-127] decision 7 keeps the errors of an import row as the only JSON columns.

## Decision

Decided on 27 December 2026. This amends [ADR-106] and [ADR-127] decision 7, and extends [ADR-172].

1. **An unreadable row keeps the text of each filled cell as the file has it,** without the spaces
   around it, the cell at fault included ([FR-420]). `CellTexts` holds them by column. A blank cell has
   none. A row whose cells don't line up with the header has none at all, because each may stand under
   another column ([ADR-172] decision 11). A row that was read whole keeps its values, as before, and no
   texts.
2. **The text is only shown.** No rule reads it, no customer or order is made from it, and no error,
   event, audit record or log line carries it ([NFR-19]). This is the one exception to [ADR-106], whose
   rule guards text the business keeps and compares. `CellTexts` is `PersonalData` and prints redacted.
3. **It is stored as one JSON object,** from a column's name to its text, in `orders.import_row.cell_texts`
   (V23), through a converter that names only the 18 columns and never quotes what it can't read. A
   check in the table refuses it on a row that was read whole. It is a personal column ([ADR-181]).
4. **It goes with the preview's rows:** at once when the import is confirmed or discarded, and at the
   sweep after its hour ([FR-399]). A confirmed import keeps a rejected row's number and reasons, and
   none of its text, as before ([FR-414], [FR-417]).
5. **The contract gives it as `cellTexts`,** on every row: empty where there is nothing to show, as
   `errors` is. A client shows it as text, isolated from the text around it ([NFR-136]).

## Consequences

- **Easy:** the screen shows whose row it is, and the wrong value where the picture has it. `12 kg` in
  red says more than "Weight can't be read".
- **Easy:** the file's own limits bound it: 5 MB, 1,000 rows and 16,384 characters a line ([NFR-37],
  [NFR-287]). JSON writes a control character as six, so a 5 MB file made of them stores about 31 MB for
  its two hours. Only a dispatcher can upload one, and a real file has none, so there is no cap of its own.
- **Hard:** a client must take care with it, since it was never checked: it may be long, or hold
  characters that a stored name can't. The screen that shows it ([#224][ISSUE-224]) has to show it as
  text, inside `<bdi>`.
- **Hard:** renaming an `ImportColumn` needs a migration for `import_row.cell_texts` too, as it does for
  the errors ([ADR-172]). Without it, a preview open at the deploy can't be loaded, so it can't be
  confirmed, discarded or expired, and its rows stay. Setting the column to null is enough, since the
  text is only shown.
- **Cost:** up to two hours, the database holds text of rows that will never be imported. The rows beside
  them hold the same kinds of personal data for the same time, for the same readers.
- **Risk:** a client that shows the text as markup, or without isolating it, lets a file's content run in
  the page or reorder the text around it.

## Alternatives considered

- **Send the values that could be read, and leave the wrong cell empty.** No exception to [ADR-106], and
  the columns are there already. Rejected: it hides the one value the dispatcher has to fix. For the
  demo's row it would hide both times, since a window that ends before it starts is no `TimeWindow`.
- **Answer the texts at the upload and store nothing.** Rejected: reading the preview again would then
  show less than the upload did, and the contract says the two are the same.
- **Keep only the cells that name the row, and the one at fault.** Less personal data: a row with a bad
  weight would keep no entrance code. Rejected: the good rows beside it keep theirs for the same time and
  the same readers, so it would protect little, and the core would have to know which cells name a row.
- **A table of cells, a row for each.** Rejected: up to 18,000 rows for a file, read and deleted only
  together, and never searched.
- **Let the web app read the file itself.** Rejected: a second CSV reader, with its own idea of where a
  row ends, could show another row's cells beside the core's errors.

## Revisit when

- another reader or rule wants to use the text, for instance to suggest a correction; or
- the Excel import is built ([FR-213]), whose cells have a value and a format, not only a text.

[ADR-106]: ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[ADR-172]: ADR-172-an-order-import-writes-its-valid-rows-and-keeps-its-rejected-rows-numbers-and-reasons.md
[ADR-181]: ADR-181-each-personal-column-is-marked-and-the-inventory-lists-it.md
[ARD]: ../requirements/ARD/DispatchFlow_ARD.pdf
[FR-203]: ../requirements/requirements.md#customers-and-orders
[FR-213]: ../requirements/requirements.md#customers-and-orders
[FR-399]: ../requirements/requirements.md#customers-and-orders
[FR-414]: ../requirements/requirements.md#customers-and-orders
[FR-417]: ../requirements/requirements.md#customers-and-orders
[FR-420]: ../requirements/requirements.md#customers-and-orders
[ISSUE-224]: https://github.com/NaimElijah/DispatchFlow/issues/224
[NFR-19]: ../requirements/requirements.md#nfr-19
[NFR-37]: ../requirements/requirements.md#nfr-37
[NFR-136]: ../requirements/requirements.md#nfr-136
[NFR-287]: ../requirements/requirements.md#nfr-287
