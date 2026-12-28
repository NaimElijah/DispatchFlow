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
- Put a save button at its form's start side: the saved notice takes the end side, or the top of a
  narrow window (`SavedNotices.test.tsx`).
- The first form that passes `useNotifySaved` an `action` also gives the page room for its notice on
  a narrow window, and closes the earlier notice first. Such a notice stays until closed: it hides
  the top bar's controls from a keyboard user, and several outgrow the scroll padding (WCAG 2.4.11).
- Pass a field's props by spreading `field`, as `TextField` does, or destructure `ref` from it, as
  `TimeField` does. A component that reads `field.ref` as a member fails ESLint's
  `react-hooks/refs` on every other member it reads.

[ADR-153]: ../../../../../docs/ADRs/ADR-153-the-web-apps-shared-form-refusal-and-table-pieces.md
[ADR-154]: ../../../../../docs/ADRs/ADR-154-the-audit-of-the-shared-web-pieces-amends-how-a-call-fails-a-notice-closes-and-a-range-reads.md
