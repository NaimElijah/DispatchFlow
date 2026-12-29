import { useController, type FieldValues } from 'react-hook-form'
import { CalendarDateInput } from '../../CalendarDateInput.tsx'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/** What a date field takes beyond every field's props. */
export interface DateFieldProps<TValues extends FieldValues, TParsed = TValues> extends FieldProps<
  TValues,
  string,
  TParsed
> {
  /** The first date the month offers, `YYYY-MM-DD`, such as today for a delivery date. */
  readonly minDate?: string
  /** The last date the month offers, `YYYY-MM-DD`, such as a year after today. */
  readonly maxDate?: string
}

/**
 * A calendar date bound to the form, such as a delivery date, chosen in `CalendarDateInput`'s month.
 * The form holds the date as the API takes it, `YYYY-MM-DD`, or an empty text before one is chosen.
 * A range offers only its dates to choose from; the server stays the authority on which it takes.
 */
export function DateField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
  minDate,
  maxDate,
}: DateFieldProps<TValues, TParsed>) {
  const { field, fieldState } = useController({ control, name })
  const { pending } = useSchemaFormState()

  return (
    <CalendarDateInput
      {...field}
      value={field.value ?? ''}
      readOnly={pending}
      label={label}
      description={description}
      required={required}
      minDate={minDate}
      maxDate={maxDate}
      error={useFieldErrorText(fieldState.error)}
    />
  )
}
