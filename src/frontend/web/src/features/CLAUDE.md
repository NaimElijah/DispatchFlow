# Feature areas

- **A screen's look** ([ADR-216]) comes from its picture in `docs/design/`, whose `README.md` says
  how to build one: `PageHeader`, `Card`, `StatusBadge`, `NumberTiles` and `DataTable`, and colours
  from `theme.css`'s `--app-color-*`, never a value written in a screen. A new text colour or
  background joins `src/styles/themeContrast.test.ts`. A route's colour is `routeColour(index)` from
  `@dispatchflow/map-style`, always beside its label (FR-240).
- **A page the menu leads to** is one line in `src/routes/areas.ts`. The top bar shows its delivery
  date by itself on a route with a `$date` parameter.
- **A form** ([ADR-153], [ADR-154]) is a schema from `@dispatchflow/schemas`, `useSchemaForm`, the
  fields of `components/form/fields/` in a `SchemaForm`, and a save whose `onSubmit` returns its
  promise, such as `useVersionedSave`'s `mutateAsync`, so a second press waits for the first. The
  screen keeps the `ETag` each save returns, or reads its view again, so its next save sends it, as
  `src/test/ExampleForm.tsx` does. A refusal outside a form shows in `ProblemMessage`, a row list in
  `DataTable`, a stored change through `useNotifySaved`, whose text names the kind of record and
  never a person: a notice with an action stays until closed, past the session it was shown in.
- `SchemaForm` marks the field that a refused text or phone names, so `fieldFor` maps only the other
  codes (ADR-215).
- A failed read shows in `ProblemMessage` with `operation="read"`, a write's with `"write"`.

[ADR-153]: ../../../../../docs/ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ../../../../../docs/ADRs/ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
[ADR-216]: ../../../../../docs/ADRs/ADR-216-the-web-app-takes-the-exam-mockups-design-through-one-theme-a-top-bar-and-shared-pieces.md
