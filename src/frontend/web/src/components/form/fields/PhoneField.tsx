import { withoutDirectionMarks } from '@dispatchflow/schemas'
import { TextInput } from '@mantine/core'
import { useLayoutEffect, useRef, useState } from 'react'
import { useController, type FieldValues } from 'react-hook-form'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'
import { formatPhoneNumber } from './formatPhoneNumber.ts'

/**
 * A phone number bound to the form, written left to right in both languages, so a `+972` keeps its
 * plus sign in front. While the user types, it shows the number as typed, so the cursor never
 * jumps; once they leave the field, it shows a valid number written out properly. The form holds
 * the number as typed: writing it out changes how it looks, not the value, so it never re-runs the
 * field's check and never wipes a refusal the server gave. Tab selects the whole number, and the
 * field keeps it selected as it goes back to the number as typed, which would otherwise drop the
 * selection, so what is typed next replaces the old number and never joins it. It leaves out the
 * invisible direction marks a pasted number may carry, which could draw its groups in another order.
 * The server parses the number again and is the authority on it (FR-377, TS §10).
 *
 * It asks for no autofill itself, not only through its form: `tel` means the user's own number, so
 * the browser would offer the dispatcher's own in a customer's field, and keep the customers' it saw.
 */
export function PhoneField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
}: FieldProps<TValues, string, TParsed>) {
  const { field, fieldState } = useController({ control, name })
  const { pending } = useSchemaFormState()
  const { onBlur } = field
  const [editing, setEditing] = useState(false)
  const value: string = field.value ?? ''
  const selectedWhole = useRef<HTMLInputElement>(null)
  useLayoutEffect(() => {
    if (editing) {
      selectedWhole.current?.select()
      selectedWhole.current = null
    }
  }, [editing])

  return (
    <TextInput
      {...field}
      value={editing ? value : formatPhoneNumber(value)}
      onChange={({ currentTarget: box }) => field.onChange(withoutDirectionMarks(box.value))}
      onFocus={({ currentTarget: box }) => {
        const isSelectedWhole = box.selectionStart === 0 && box.selectionEnd === box.value.length
        selectedWhole.current = isSelectedWhole ? box : null
        setEditing(true)
      }}
      onBlur={() => {
        setEditing(false)
        onBlur()
      }}
      readOnly={pending}
      type="tel"
      inputMode="tel"
      autoComplete="off"
      dir="ltr"
      label={label}
      description={description}
      required={required}
      error={useFieldErrorText(fieldState.error)}
    />
  )
}
