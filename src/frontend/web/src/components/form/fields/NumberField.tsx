import { unitSymbol, type Unit } from '@dispatchflow/formatters'
import { NumberInput } from '@mantine/core'
import { useState } from 'react'
import { useController, type FieldPath, type FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useLanguage } from '../../useLanguage.ts'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { FieldProps, NumberFieldPath } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/** What a number field takes beyond every field's props. */
export interface NumberFieldProps<TValues extends FieldValues, TParsed = TValues> extends Omit<
  FieldProps<TValues, number, TParsed>,
  'name'
> {
  /** A required number's path, or an optional one's that takes `null` (`optionalNumber`). */
  readonly name: NumberFieldPath<TValues>
  /** The value's unit, named with the label, such as kilograms for a weight. */
  readonly unit?: Unit
  /**
   * The most decimals the box takes: 2 for a weight or a volume. Leave it out for a whole number,
   * such as a count or a duration: the schema, not the box, refuses one with decimals.
   */
  readonly decimals?: number
  /** The smallest value the arrow keys step to; the schema, not the box, refuses one below it. */
  readonly min?: number
  /** The largest value the arrow keys step to; the schema, not the box, refuses one above it. */
  readonly max?: number
  /**
   * Whether an arrow key steps the value by one, as it does by default. A coordinate turns it off: a
   * stray key would move the place by a whole degree, some 100 km, and nothing on screen would say so.
   */
  readonly arrowKeysStep?: boolean
  /**
   * Whether a comma is read as the decimal point. By default it only groups thousands, as in the
   * `1,200` the app itself writes. A coordinate turns it on: it never reaches 1,000, so the comma in
   * `31,25` can only be a decimal one.
   */
  readonly commaIsDecimalPoint?: boolean
  /**
   * Another field whose refusal this one can put right, such as the window a service time needs:
   * once the form was first sent, a change here checks it again.
   */
  readonly rechecks?: FieldPath<TValues>
}

const DECIMAL_POINT = '.'
const COMMA = ','

/** What Mantine reports for the input: a number, or text without its commas, such as `12.` or `0.0`. */
type Typed = number | string

/**
 * The number a typed value means: `12.` means 12, and an empty box means `null`. Not `undefined`:
 * React Hook Form reads a field holding `undefined` back as its default value, so a box emptied and
 * typed again with that same number would never reach the form.
 */
function parseTypedNumber(typed: Typed): number | null {
  if (typeof typed === 'number') {
    return typed
  }
  const value = typed.trim() === '' ? Number.NaN : Number(typed)
  return Number.isFinite(value) ? value : null
}

/**
 * A number field bound to the form: a weight in kilograms, a volume in litres, a duration, or a
 * plain whole number. The unit is part of its label, so a screen reader reads it with the field. It
 * takes no negative number, and it groups thousands with commas, `1,200`, unless
 * `commaIsDecimalPoint`. It drops any decimals past `decimals`, but a whole-number box keeps what was
 * typed, for the schema to refuse.
 *
 * The form holds the number, or nothing while the box is empty. The box keeps what the user typed
 * while it still means the form's number, so `12.` stays on screen on the way to `12.5`. Only a new
 * number reaches the form: Mantine rewrites `1.50` as `1.5` when the user leaves the box, and that
 * must not re-run the field's check and wipe a refusal the server gave. For the same reason the box
 * never clamps a value to `min` or `max` as the user leaves it: it keeps what was typed, and the
 * schema says it is out of range.
 */
export function NumberField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
  unit,
  decimals = 0,
  min,
  max,
  arrowKeysStep = true,
  commaIsDecimalPoint = false,
  rechecks,
}: NumberFieldProps<TValues, TParsed>) {
  const { t } = useTranslation('common')
  const language = useLanguage()
  const { field, fieldState } = useController({
    control,
    name,
    rules: rechecks === undefined ? undefined : { deps: rechecks },
  })
  const { pending } = useSchemaFormState()
  const [typed, setTyped] = useState<Typed>('')
  const value: number | null = field.value ?? null
  const shown = typed !== '' && parseTypedNumber(typed) === value ? typed : (value ?? '')

  return (
    <NumberInput
      {...field}
      value={shown}
      onChange={(next) => {
        setTyped(next)
        const number = parseTypedNumber(next)
        if (number !== value) {
          field.onChange(number)
        }
      }}
      readOnly={pending}
      // Mantine enters a pasted number it rewrites, such as `1.234.567`, by itself, in a read-only
      // box too.
      onPasteCapture={(event) => {
        if (pending) {
          event.stopPropagation()
        }
      }}
      label={
        unit === undefined ? label : t('withUnit', { label, unit: unitSymbol(unit, language) })
      }
      description={description}
      required={required}
      error={useFieldErrorText(fieldState.error)}
      // A whole-number box that dropped the dot would save `1.5` as 15, or as 1 when pasted.
      decimalScale={decimals > 0 ? decimals : undefined}
      // Mantine reads a comma as a decimal point too unless told not to, which saves `1,200` as 1.2.
      allowedDecimalSeparators={commaIsDecimalPoint ? [DECIMAL_POINT, COMMA] : [DECIMAL_POINT]}
      thousandSeparator={commaIsDecimalPoint ? undefined : COMMA}
      allowNegative={false}
      min={min}
      max={max}
      withKeyboardEvents={arrowKeysStep}
      clampBehavior="none"
      hideControls
    />
  )
}
