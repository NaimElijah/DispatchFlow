# Shared components

## Rules

- A field ([ADR-153], [ADR-154]) takes the form's `control`, a `name` typed with `FieldPathByValue`
  so it binds only its own kind of value, and a translated `label`. Mantine ties a plain input's
  error through `aria-describedby`; a composite one ties it to each of its own inputs, as
  `TimeField` does. While refused, a field marks each focusable input `aria-invalid`: `SchemaForm`
  focuses the first in reading order (`fields.test.tsx`).
- A field shows `useFieldErrorText(fieldState.error)`, never the error's own message, which holds a
  refusal's code and values so that a change of language words it anew (ADR-216).
- A field never changes the form's value as the user leaves it: that re-runs the field's check and
  wipes a refusal the server gave. Write a value out for display only, as `PhoneField` does, and
  keep Mantine from clamping or rewriting it, as `NumberField` does.
- A field is read-only, never disabled, while its form's save is on its way, or an edit made
  meanwhile is lost: pass `pending` from `useSchemaFormState()` as `readOnly`. Mantine's inputs
  honour it only in part: `NumberField` stops a paste, `CalendarDateInput` a press, and `TimeField`
  tells a screen reader. Read the input's source, and add the field to `lockedFields.test.tsx`.
- A save button stands at its form's start side: `SavedNotices` shows the saved notice at the end
  side, and at the top of a narrow window, so that it covers no save button.
- Pass a field's props by spreading `field`, as `TextField` does, or destructure `ref` from it, as
  `TimeField` does. A component that reads `field.ref` as a member fails ESLint's
  `react-hooks/refs` on every other member it reads.

[ADR-153]: ../../../../../docs/ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ../../../../../docs/ADRs/ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
