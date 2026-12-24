import { Textarea } from '@mantine/core'
import { useController, type FieldValues } from 'react-hook-form'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/** The rows a multi-line field shows before it scrolls: enough for a note to drivers. */
const VISIBLE_ROWS = 3

/**
 * A multi-line text field bound to the form, such as a customer's notes for drivers. Like the
 * one-line field, it asks for no autofill itself, not only through its form (ADR-076).
 */
export function TextAreaField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
}: FieldProps<TValues, string, TParsed>) {
  const { field, fieldState } = useController({ control, name })
  const { pending } = useSchemaFormState()

  return (
    <Textarea
      {...field}
      value={field.value ?? ''}
      readOnly={pending}
      autoComplete="off"
      rows={VISIBLE_ROWS}
      label={label}
      description={description}
      required={required}
      error={useFieldErrorText(fieldState.error)}
    />
  )
}
