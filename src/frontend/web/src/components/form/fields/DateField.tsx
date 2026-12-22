import { useController, type FieldValues } from 'react-hook-form'
import { CalendarDateInput } from '../../CalendarDateInput.tsx'
import type { FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/**
 * A calendar date bound to the form, such as a delivery date, chosen in `CalendarDateInput`'s month.
 * The form holds the date as the API takes it, `YYYY-MM-DD`, or an empty text before one is chosen.
 */
export function DateField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
}: FieldProps<TValues, string, TParsed>) {
  const { field, fieldState } = useController({ control, name })

  return (
    <CalendarDateInput
      {...field}
      value={field.value ?? ''}
      label={label}
      description={description}
      required={required}
      error={useFieldErrorText(fieldState.error)}
    />
  )
}
