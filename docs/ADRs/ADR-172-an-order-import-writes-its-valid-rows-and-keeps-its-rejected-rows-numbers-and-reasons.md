# ADR-172: An order import writes its valid rows and keeps its rejected rows' numbers and reasons

- **Status:** Accepted; extended by ADR-228
- **Date:** 2026-12-04

## Context

[ADR-086] made an order import all or nothing: a file with any rejected row imports nothing
([FR-204]). It rejected the other way on 2026-10-10 ([Q-10]): "Import the valid rows and report the
rest". Two things were settled with it:

- a dispatcher sees every problem of a file at once, in the preview ([FR-203]);
- a confirmed import keeps no rows, because its orders and customers hold what came in
  ([ADR-102] decision 8, [NFR-31]).

[Issue #339][ISSUE-339] asks for the other behaviour: an invalid line should not fail the import.
The import should create every order it can and report the invalid lines. Working out what that
means met these forces:

- **What a confirmation does with a row that changed.** `ImportBatch.confirm` checks every row again
  against the current customers, references and date capacities ([ADR-086]). A row that was fine in
  the preview can fail then, for example when a colleague's import filled its date.
- **A file with no valid row.** Confirming it would create nothing.
- **A shared reference.** Two rows that give one reference to one date can't both import
  ([FR-211]). Nothing says which one goes.
- **What counts toward a limit or a reference.** The check across rows counted every row that
  reached it, including a row refused for another reason. With a partial import, such a row would
  take a place in its date's limit ([BR-101], [BR-113]) or a reference that it never uses, and a
  later valid row would be refused for it.
- **Which number names a row.** `RowNumber` is "from 1", and the file reader that numbers rows is
  not built. A dispatcher reads the number in a spreadsheet, where the header is row 1, and where an
  empty line or a line of only commas shows as an empty row.
- **A row the reader can't split.** A cell that holds a comma is quoted, and a quote mark inside it
  is doubled. Hebrew abbreviations hold one (ת"א), so a hand-edited file can leave a quote open or
  undoubled. Tried on Commons CSV 1.12.0, the version PR #317 pins: strict reading stops at that
  row, and the lenient settings either change the cell (`"Herzl 5, ת"א"` reads as `Herzl 5, תא"`)
  or, for a quote never closed, swallow every later line into one cell. Strict reading misses one
  case: a quote left open is closed by a later quote mark that stands before a comma or a line end,
  such as an inch mark (`TV 55"`). The rows between then read as one cell, with no error: their
  orders vanish without being listed, and a note may hold their names and phones. No reader can
  tell that case from a cell that really holds a line break.
- **Where the left-out rows are kept.** A confirmation deletes the preview's rows, which hold
  names, phones and entrance codes ([ADR-086], [NFR-31]). The left-out rows' numbers and reasons are
  what the dispatcher needs to fix them. A reason is a `DomainError` record, stored as JSON text
  through one converter ([ADR-127] decision 7). That decision's consequence is that renaming such a
  record needs a migration for the previews stored then, which last at most two hours ([FR-399]).
  Its revisit trigger reads "A stored preview error must outlive its preview".
- **The Alpha's demo.** [ARD §5.2][ARD] imports a day of about 60 orders from a file with one row
  deliberately invalid, "to show that nothing is imported, then fixed".

## Decision

Confirming an import creates the orders, and the customers they need, of every row that passes its
checks at that moment. Every other row is left out and listed by its row number with its reasons
([FR-204]). This replaces [ADR-086]'s rule that confirming writes everything or nothing.

Decided on 2026-12-04, with eleven decisions for the cases that rule leaves open:

1. **A confirmation in which every row is rejected is refused** ([FR-413]). It throws
   `RuleViolations` with the summary `NothingToImport`, with the count of rejected rows and a
   `RowRefused` for each error of each row, in row order, and the web adapter answers it with
   status 422. A batch with no row at all is refused as a single
   `RuleViolation(NothingToImport(0))`, with no list of row refusals. `NothingToImport` is the old
   `ImportHasErrors` under a name that says what it now means. The batch stays *previewed*, so the
   preview stays until the dispatcher discards it or its hour passes ([FR-399]).
2. **A row that was fine in the preview and fails the check at confirmation is left out like any
   other.** The rest import. The answer lists it with the reasons of the check that ran at
   confirmation, not the preview's.
3. **Of two valid rows that give one reference to one date, the first imports and the later is
   rejected** with `DuplicateOrderReference` ([FR-211]), as a row is when the date already holds the
   reference. "First" is the lower row number.
4. **A rejected row is named by its row number as a spreadsheet shows it:** the header is row 1 and
   the first data row is row 2 ([FR-412]). An empty row keeps its place, so the rows below it keep
   their numbers (decision 10). A cell never spans two rows, since a line break inside a cell
   refuses the file (decision 11). The file reader numbers the rows so. `RowNumber`'s minimum
   becomes 2, since every import file has a header row ([FR-309]), so a reader that numbered the
   first data row 1 fails at once instead of misnumbering every rejected row; V14 checks
   `row_number >= 2`.
5. **A confirmed import keeps each rejected row's number and reasons, and never its cells' text**
   ([FR-414], [FR-417]).
   - `ImportBatch.confirm` returns them in `ImportResult.rejected` as `RejectedRow(row, errors)`
     values, and the batch holds them for good as `ImportBatch.rejectedRows()`.
   - They are stored in a new table, `orders.import_rejected_row`, made by migration
     `V14__import_rejected_rows.sql`: `import_batch_id`, `position` from 0, `row_number` of 2 or
     more, and `errors` as JSON text through the same converter as `import_row.errors`
     ([ADR-127] decision 7). They are stored as [ADR-127] decision 3 stores a child with no ID of
     its own: a list of values with an order column, in a stored form `StoredRejectedRow`. `app`
     gets `SELECT` and `INSERT` on the table, and `DatabaseRolesIT` keeps it to those two.
   - They hold no personal value: IDs, dates and codes only (an `AmbiguousAddress` holds customer
     IDs), as the event publication table holds, because an error never holds text ([ADR-106]). A
     customer ID stops pointing to anyone once the customer is anonymized ([NFR-260]). They live as
     long as the batch, which nothing deletes ([ADR-102], [NFR-31]).
   - The use case's answer, `ConfirmOrderImport.ImportOutcome(orders, newCustomers, rejected)`,
     carries them with the IDs of what it created.
6. **The demo does the same.** The file with one bad row is uploaded and confirmed: 59 of its 60
   orders import, and the bad row is listed with its reason. Then a one-row file holding that row
   fixed is uploaded, and the 60th order imports ([ARD §5.2][ARD]). The generator writes the bad
   file and the one-row fix file, never a full fixed twin, because uploading the whole fixed file
   again would bring the 59 imported rows back as duplicate-reference rejections ([FR-211]).
7. **The customer import follows the same rule** ([FR-210]): every valid row imports, and every
   rejected row is listed with its reason. No Alpha ticket builds it.
8. **Within an import, only a row that imports takes a place in its date's limit or claims its
   reference, in row order** ([BR-137]). A row refused for another reason takes neither. A file that
   fills a date imports its first rows up to the limit, and the later rows are rejected with
   `DateFull` ([BR-101], [BR-113]). Rows whose addresses normalize alike still share one new
   customer, now made from the first of them that imports.
9. **An import file holds at most 1,000 data rows, and a longer file is refused at upload** with
   the reason, naming the limit, as a file over 5 MB is ([NFR-287], [NFR-37]).
   - The file reader refuses the whole file before it checks any row, with a new
     `FileRefusal.Reason.TOO_MANY_ROWS`: code `IMPORT_FILE_TOO_MANY_ROWS`, in the `IMPORT_FILE_`
     family PR #317 proposes for the reader's refusals and #140 records, param `limit` ([issue
     #141][ISSUE-141]). The domain does not change.
   - Why 1,000: a date holds at most 200 orders ([BR-101]), so 1,000 rows are five full days. And
     since a confirmed import keeps every rejected row for good (decision 5), the cap bounds what
     one import can store, at most 999 rejected rows, and how long the check holds the dates' locks.
   - It applies to the order import and to the customer import ([FR-210]).
10. **A row whose every cell is empty or only spaces is not an order** ([FR-415]): an empty line, or
    a line of only commas, which a spreadsheet writes for an empty row. The file reader skips it
    after numbering, and drops it as it reads it, so it never holds more than the 1,000 data rows:
    it is never listed, never kept, and not counted toward the 1,000 rows of decision 9. The header
    is the file's first line, so a file that starts with an empty row has no header and is refused
    ([FR-309], [issue #141][ISSUE-141]). A file with no other data row is refused as empty, by the
    reader's refusal of a file with no data row ([issue #141][ISSUE-141]). A row with some cell
    filled is a data row, and its checks decide whether it imports.
11. **A CSV file with a quote mark left open, a quote mark not doubled inside a quoted cell, or a
    line break inside a cell is refused whole, at upload, naming the row** ([FR-416], [FR-418]): the
    row where the quote breaks, which is the row after the last one the reader could read, or the
    row whose cell holds the line break. A quote mark inside an unquoted cell (`הרצל 5 ת"א`) is read
    as written. The refusal is the reader's `FileRefusal.Reason.MALFORMED`, code
    `IMPORT_FILE_MALFORMED`, with the row's number in a `row` param and never its text ([issue
    #141][ISSUE-141]). A line break refuses the file, even in a note that may hold one when typed in
    the order form ([ADR-106]), because a quote left open and closed rows later reads exactly like
    it, and would merge those rows into one cell without an error. An Excel workbook has no quote
    marks to break, and the Alpha refuses one ([issue #141][ISSUE-141]). These are the row-level
    faults that refuse the file, because past them nothing tells where a row ends. The reader
    refuses at whichever it meets first as it reads: one of these, or a 1,001st data row. Every
    check of a row's fields stays a rejection of that row alone. A row with fewer cells than the
    header, or with a filled cell past the header's last column, is read, and its row is rejected by
    its number ([issue #183][ISSUE-183]).

**What this amends.**

- **[ADR-086]:** confirming imports the valid rows instead of writing everything or nothing
  (its first Decision bullet), and so its Easy bullet "nothing is half imported" no longer holds. The
  alternative "Import the valid rows and report the rest" is taken, and the reasons for rejecting it
  are answered below. The rest stands: two calls, the fixed reading order, the one-hour preview,
  and the re-check at confirmation.
- **[ADR-102]:** a refused row is listed as a `RowRefused` under `NothingToImport`, not
  `ImportHasErrors` (decision 5). A confirmed import keeps its rejected rows' numbers and reasons,
  not its rows' contents (decision 8). Its Hard bullet that a dispatcher can't reopen a confirmed
  import's rows still holds for the rows' contents: the dispatcher fixes a rejected row from the
  original file, with the number and reasons the import kept. The new customer that rows with
  alike addresses share is made from the first of them that imports, not the first of them
  ("Readings this ADR settles").
- **[ADR-127]:** decision 7's list of JSON columns gains `import_rejected_row.errors`, and its
  consequence about renames changes: see Consequences. The revisit trigger "A stored preview error
  must outlive its preview" has fired, and this ADR is the answer to it: the errors stay, through
  the same converter.

## Consequences

- **Easy:** a file with one bad row no longer holds back the rest of the day's orders. The
  dispatcher fixes only the rejected rows, in a file of their own.
- **Easy:** the answer to a confirmation says what was left out and why, by the number the
  dispatcher sees in a spreadsheet.
- **Easy:** the left-out rows stay on record with the batch, so a later screen or report can show
  them.
- **Easy:** a rejected row can't spoil a valid one: it takes no place in a date's limit and claims
  no reference ([BR-137]).
- **Hard:** a dispatcher who uploads the whole file again after a partial import brings the imported
  rows back. A row with a reference is rejected as a duplicate ([FR-211]). A row without one imports
  as a second order, because nothing else catches it.
- **Hard:** renaming or moving a `DomainError` record an import can raise, its enclosing interface,
  or one of its components, kernel records included, now needs a migration that rewrites
  `orders.import_rejected_row.errors` too, for as long as the table exists. The golden test
  `RowErrorsConverterTest.GivenTheStoredFormOfAnErrorAnImportKeeps_WhenRead_ThenItIsThatError` fails
  the build until it is written. [ADR-127] expected such a rename to meet only the previews stored
  when it deploys. A stored rejected row that names a record that no longer exists fails to load
  (`StoredStateInvalid`), and so would its batch.
- **Hard:** a confirmation can leave out a row the preview showed as fine, so the dispatcher can't
  trust the preview's list alone. The answer to the confirmation is the list that counts.
- **Hard:** a caller of `ConfirmOrderImport` now reads two lists, what was created and what was left
  out, and a confirmation that creates nothing is refused instead of confirmed.
- **Hard:** an imported note can't hold a line break (decision 11); one typed in the order form
  still can.
- **Cost:** a table, a migration with its grant, a stored form, and tests of the confirmation,
  the table and the converter. A confirmation writes at most one stored row for each row of its
  file.
- **Risk:** a dispatcher confirms, reads that most orders came in, and never uploads the file for
  the rejected rows. The day is then planned without those orders, and nothing in the plan says they
  are missing.
- **Risk:** the stored rejected rows keep no personal value only as long as an error never holds
  text from a row. `DomainShapeRules` refuses text only in an error's own fields and type
  arguments, and inside a DispatchFlow type looks only for `PersonalData` markers (by design: "its
  own type decides what it may hold"). So an unmarked wrapper holding a cell's text would pass and
  be kept for good, in a table that nothing deletes. The import's field errors therefore hold only
  enums and values (#183).
- **Risk:** a file of 1,000 rows with one valid row keeps 999 rejected rows for good, and loading
  that batch reads them all. The cap of decision 9 bounds this; a file past it is refused at
  upload.
- **Hard:** one quote mark left open in a 200-row file holds back all 200 rows until the dispatcher
  fixes it and uploads again (decision 11). The refusal names the row, so the fix is one cell.

## Alternatives considered

- **Keep all or nothing** ([ADR-086]). Rejected: [issue #339][ISSUE-339] asks for the other
  behaviour, and a typo in one row of a 200-row file holds back all 199 others until the dispatcher
  has fixed it and uploaded the whole file again. The rule's benefit, that nothing is half imported,
  is met by the list of left-out rows in the answer and in the table.
- **Refuse a confirmation whose results changed since the preview.** Rejected: it would bring all
  or nothing back for exactly the case it exists for, since a colleague's import that fills a date
  would block the whole file. Decision 2 leaves out only the rows that changed.
- **Leave both rows of a shared reference out.** Rejected: the day then lacks an order that is
  probably wanted, and the dispatcher can't tell which of the two is right from the file alone. The
  first row imports, as an order already on the date wins over a new one ([FR-211]), and the
  later row is listed with its number and `DuplicateOrderReference`.
- **Return the rejected rows only in the confirmation's answer, and store nothing.** Rejected:
  the preview's rows are deleted at confirmation, so a dispatcher who loses the answer, by closing
  the page or on a failed connection, can't learn what was left out. Cost accepted: one table, and
  [ADR-127]'s rename migration stays needed for it.
- **Store each rejected row's errors under a stable code that a registry maps to its record**
  ([ADR-127]'s alternative). Rejected: each error's code is already derived from its record's name
  and pinned in tests and the contract, so a rename already changes the public contract and needs
  care. The golden test makes the stored-name cost visible at build time. Revisit as already
  listed below.
- **Count rows from the first data row as 1.** Rejected: a dispatcher finds a row in a spreadsheet,
  where the data rows start at 2, and a number one lower sends them to the wrong line.
- **Confirm a file with no valid row as an empty confirmed import.** Rejected: confirmed reads as
  success, the preview's rows are deleted, and the dispatcher is left with a confirmed import that
  created nothing and a list they can no longer check against the preview. Refusing keeps the
  preview, and the refusal has the same shape as the one it replaces.
- **List an empty row as a rejected row.** Rejected: it carries no order, so it adds a line with a
  reason for every required column, kept for good, and a file with rows cleared at its bottom would
  reach the cap of decision 9 with no order in them.
- **Read a row with a broken quote leniently, or split the rows by hand, and reject only that row.**
  Rejected: Commons CSV's lenient reading changes the cell's text, so the row can import with an
  address that is not the one written, and for a quote never closed it swallows every later row
  into one cell, so those orders vanish without being listed. Splitting by hand guesses where the
  row ends. Refusing the file, together with refusing any line break inside a cell, never imports a
  changed row and never loses one.
- **Keep line breaks inside imported cells, and reject only the row that holds one, or accept the
  risk.** Rejected: a quote left open and closed rows later merges those rows into one cell, so
  rejecting the merged row still loses the rows swallowed into it, unlisted, and accepting the
  risk can also put one customer's name and phone in another's note.
- **No cap, and revisit when a batch grows slow to load.** Rejected: a mistaken export of a
  year's orders would be checked in full under the dates' locks and, once confirmed, would keep
  tens of thousands of rejected rows for good. A cap taken after that has happened can't remove
  the rows already kept.

## Revisit when

- Pilot dispatchers lose rejected rows, or bring orders in twice by uploading whole files again.
  Make a partial import say so on the preview, or show the kept list on the date.
- The kept lists need a purge, because the table grows or an error holds text it should not.
- Import error records are renamed so often that rewriting `import_rejected_row.errors` each time
  costs more than a registry that maps a code to its record ([ADR-127], decision 7).
- A pilot dispatcher is caught out by a row dropped at confirmation that the preview showed as
  fine. Show the preview again after the re-check, before anything is written.
- A real company's file needs more than 1,000 rows: raise the cap.
- Pilot companies need multi-line notes in their files: find a reading that tells a real line break
  from a quote left open.
- Pilot dispatchers' files are refused for broken quotes often enough to slow the day down. Find a
  reading that rejects only that row and still never changes a cell.

[ISSUE-339]: https://github.com/NaimElijah/DispatchFlow/issues/339
[ISSUE-141]: https://github.com/NaimElijah/DispatchFlow/issues/141
[ISSUE-183]: https://github.com/NaimElijah/DispatchFlow/issues/183
[ARD]: ../requirements/ARD/DispatchFlow_ARD.pdf
[ADR-086]: ADR-086-csv-imports-upload-then-confirm-within-an-hour.md
[ADR-102]: ADR-102-order-references-are-checked-on-every-move-to-a-date.md
[ADR-106]: ADR-106-free-text-is-normalized-and-capped-by-one-kernel-rule.md
[ADR-127]: ADR-127-how-the-aggregates-are-mapped-and-where-their-stored-state-is-tested.md
[BR-101]: ../requirements/requirements.md#time-and-limits
[BR-113]: ../requirements/requirements.md#time-and-limits
[BR-137]: ../requirements/requirements.md#time-and-limits
[FR-203]: ../requirements/requirements.md#customers-and-orders
[FR-204]: ../requirements/requirements.md#customers-and-orders
[FR-210]: ../requirements/requirements.md#customers-and-orders
[FR-211]: ../requirements/requirements.md#customers-and-orders
[FR-309]: ../requirements/requirements.md#customers-and-orders
[FR-399]: ../requirements/requirements.md#customers-and-orders
[FR-412]: ../requirements/requirements.md#customers-and-orders
[FR-413]: ../requirements/requirements.md#customers-and-orders
[FR-414]: ../requirements/requirements.md#customers-and-orders
[FR-415]: ../requirements/requirements.md#customers-and-orders
[FR-416]: ../requirements/requirements.md#customers-and-orders
[FR-417]: ../requirements/requirements.md#customers-and-orders
[FR-418]: ../requirements/requirements.md#customers-and-orders
[NFR-31]: ../requirements/requirements.md#nfr-31
[NFR-37]: ../requirements/requirements.md#nfr-37
[NFR-260]: ../requirements/requirements.md#nfr-260
[NFR-287]: ../requirements/requirements.md#nfr-287
[Q-10]: ../requirements/requirements.md#open-questions
