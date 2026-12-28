# Feature areas

- **A screen's look** ([ADR-216]) comes from its picture in `docs/design/`, whose `README.md` says
  how to build one from the shared pieces. Never write a colour in a screen: take the theme's, and a
  route's from `routeColour(index)`; a map layer reads the theme's through `themeColour`.
- **A page the menu leads to** joins `src/routes/areas.ts`, and its name the `navigation` strings. The
  top bar shows the delivery date by itself on a route with a `$date` parameter, so the page has no
  picker.
- **A form** ([ADR-153], [ADR-154]) is a schema from `@dispatchflow/schemas`, `useSchemaForm`, the
  fields of `components/form/fields/` in a `SchemaForm`, and a save whose `onSubmit` returns its
  promise, such as `useVersionedSave`'s `mutateAsync`, so a second press waits for the first and the
  fields stay read-only until then. A refusal outside a form shows in `ProblemMessage`, a row list in
  `DataTable`, a stored change through `useNotifySaved`, whose text names the kind of record and
  never a person: a notice with an action stays until closed, past the session it was shown in.
- **A form saves at the version its values were read with** ([ADR-227]), as `src/test/ExampleForm.tsx`
  does, or it silently overwrites a change nobody saw. Once edited, it takes no `ETag` from a read in
  the background. It takes a save's `ETag` only if it was at the version that save sent, so never the
  roster fill's, which sends none. A Reload replaces its values and its version from one read. An
  action that shows none of the record's values, such as a solve, sends the version on the screen.
  Every such form's test reads the view again before it saves.
- `SchemaForm` marks the field that a refused text or phone names, so `fieldFor` maps only the other
  codes (ADR-215).
- A form that creates a record, such as the customer form, passes `operation="create"` to
  `SchemaForm`: nothing stops a second send from storing it twice, so a failure that may have
  stored it offers no Try again (ADR-222).
- A failed read shows in `ProblemMessage` with `operation="read"`, a write's with `"write"` and a
  create's with `"create"`. An upload that only stores a preview, which imports nothing and expires
  within the hour, shows as a read's failure and offers Try again (`UploadStep`), and so does
  discarding a preview. Confirming an import offers Try again though it creates orders, unlike
  ADR-222's create: its `If-Match` refuses a second send of one that was stored
  (`ConfirmStep.test.tsx`).

[ADR-153]: ../../../../../docs/ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ../../../../../docs/ADRs/ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-216]: ../../../../../docs/ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md
[ADR-227]: ../../../../../docs/ADRs/ADR-227-a-form-saves-at-the-version-its-values-were-read-with.md
