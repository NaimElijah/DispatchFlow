import { withoutDirectionMarks } from '@dispatchflow/schemas'
import { TextInput } from '@mantine/core'
import { useController, type FieldValues } from 'react-hook-form'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/** What a text field takes beyond every field's props. */
export interface TextFieldProps<TValues extends FieldValues, TParsed = TValues> extends FieldProps<
  TValues,
  string,
  TParsed
> {
  /**
   * The text's own direction, for a code that may start or end with a sign: `auto` takes it from
   * the text, so `*1234` keeps its star in front in Hebrew too (NFR-136). The interface's direction
   * when left out. A text that is always `ltr`, such as a licence plate, leaves out the invisible
   * direction marks a pasted one may carry, which would draw its groups in another order.
   */
  readonly dir?: 'ltr' | 'rtl' | 'auto'
}

/**
 * A one-line text field bound to the form. Its label names it, and its error, under it, is tied to
 * it through `aria-describedby` and marks it invalid (NFR-46). It asks for no autofill itself, not
 * only through its form: a browser reads a field named `name` as the user's own, and would keep
 * what it saw, a customer's record the server sent (ADR-076).
 */
export function TextField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
  dir,
}: TextFieldProps<TValues, TParsed>) {
  const { field, fieldState } = useController({ control, name })
  const { pending } = useSchemaFormState()

  return (
    <TextInput
      {...field}
      value={field.value ?? ''}
      onChange={({ currentTarget: { value } }) =>
        field.onChange(dir === 'ltr' ? withoutDirectionMarks(value) : value)
      }
      readOnly={pending}
      autoComplete="off"
      // On the input itself: Mantine's own `dir` goes to the box around it, whose `auto` sees no text.
      attributes={{ input: { dir } }}
      label={label}
      description={description}
      required={required}
      error={useFieldErrorText(fieldState.error)}
    />
  )
}
