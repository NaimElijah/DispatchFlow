import { TimePicker } from '@mantine/dates'
import { useId, useLayoutEffect, useRef, useState, useSyncExternalStore } from 'react'
import { useController, type FieldPath, type FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { CellFieldProps, FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'

/** A group around a time field, such as its time window, whose own refusal covers the field. */
export interface TimeFieldGroup<TValues extends FieldValues> {
  /** The group's path, checked again as the field changes once the form was first sent. */
  readonly name: FieldPath<TValues>
  /** The ID of the group's refusal while it has one, which marks the field invalid and says why. */
  readonly errorId: string | undefined
}

/** What a time field takes beyond every field's props. */
export interface TimeFieldProps<TValues extends FieldValues, TParsed = TValues>
  extends FieldProps<TValues, string, TParsed>, CellFieldProps {
  /** The group the field sits in, if any, which can be refused as a whole. */
  readonly group?: TimeFieldGroup<TValues>
}

/** What stands for a box with nothing in it, in a half-typed time such as `08:--`. */
const EMPTY_BOX = '--'

/**
 * What the form holds of a time with only one of its boxes filled, such as `08:--`: no time, so the
 * schema refuses it. `undefined` when both boxes are filled or both are empty.
 */
function incompleteTimeText(hours: string, minutes: string): string | undefined {
  return (hours === '') === (minutes === '')
    ? undefined
    : `${hours || EMPTY_BOX}:${minutes || EMPTY_BOX}`
}

/**
 * A time of day bound to the form, on a 24-hour clock in both languages (NFR-68): Mantine's time
 * picker, with a box for the hours and one for the minutes. Typing `0830` fills both, and the arrow
 * keys step each. The form holds `HH:mm`, an empty text while both boxes are empty, or a text such as
 * `08:--` while only one is filled, which the schema refuses, so a half-typed time is never lost.
 *
 * The boxes run hours then minutes from left to right in both directions, as a clock is read:
 * Mantine sets the boxes' `dir` to `ltr` itself. Each box is named after the field, and both are
 * tied to the field's error, which Mantine itself ties only to the picker's outer element, and to
 * the refusal of the group it sits in.
 *
 * The form it sits in, a `SchemaForm` or a table row's, also tells it of the form's resets, so each
 * reset that reaches the field empties or refills the boxes even when it changes no value.
 */
export function TimeField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
  group,
  isInCell = false,
}: TimeFieldProps<TValues, TParsed>) {
  const { t } = useTranslation('common')
  const id = useId()
  const {
    field: { ref, value, onChange, onBlur },
    fieldState,
  } = useController({
    control,
    name,
    // Once the form was sent, a change re-checks the group, so its refusal goes once put right.
    rules: group === undefined ? undefined : { deps: group.name },
  })
  // Mantine's picker sends an empty text as soon as one box is emptied, and reads an empty text
  // coming back as a reset that empties every box. While the empty text is the picker's own, it
  // gets none back, so the other box keeps what was typed.
  const [sentEmpty, setSentEmpty] = useState(false)
  // The picker remounts, on the form's value, on each reset that reaches the field; focus that was
  // in it moves to the new hours box, whose id stays the same so a notice can find it again.
  const { pending, resets, formId } = useSchemaFormState()
  const resetCount = useSyncExternalStore(resets.subscribe, () => resets.countFor(name))
  const hoursId = `${id}-hours`
  const [resetsSeen, setResetsSeen] = useState(resetCount)
  if (resetsSeen !== resetCount) {
    setResetsSeen(resetCount)
    setSentEmpty(false)
  }
  const focused = useRef(false)
  const hoursBox = useRef<HTMLInputElement | null>(null)
  const minutesBox = useRef<HTMLInputElement | null>(null)
  useLayoutEffect(() => {
    if (focused.current) {
      hoursBox.current?.focus()
    }
  }, [resetCount])
  const time: string = value ?? ''
  const isHalfTyped = time.includes(EMPTY_BOX)
  // The picker reports only a whole time, so what one box holds is read from the boxes themselves:
  // as a key is let go, and also before the next key acts and as focus leaves the picker, since in
  // fast typing the next key or click comes first, and the box then never sees the key let go.
  const putOrClearIncompleteTime = () => {
    const half = incompleteTimeText(hoursBox.current?.value ?? '', minutesBox.current?.value ?? '')
    if (half !== undefined && half !== time) {
      onChange(half)
    } else if (half === undefined && isHalfTyped && hoursBox.current?.value === '') {
      setSentEmpty(true)
      onChange('')
    }
  }
  const error = useFieldErrorText(fieldState.error)
  // Mantine's own ids for the error and the description, from the id given to the picker.
  const groupErrorId = group?.errorId
  const describedBy =
    [
      error === undefined ? undefined : `${id}-error`,
      groupErrorId,
      description && `${id}-description`,
    ]
      .filter(Boolean)
      .join(' ') || undefined
  const invalid = error !== undefined || groupErrorId !== undefined
  const boxProps = {
    'aria-describedby': describedBy,
    'aria-invalid': invalid,
    // Mantine keeps a read-only picker's boxes from changing but marks neither.
    'aria-readonly': pending,
    form: formId,
    onKeyUp: putOrClearIncompleteTime,
    // The capture handler, because Mantine's boxes have an `onKeyDown` this would replace.
    onKeyDownCapture: putOrClearIncompleteTime,
  }

  return (
    <TimePicker
      key={resetCount}
      id={id}
      label={isInCell ? undefined : label}
      size={isInCell ? 'xs' : undefined}
      description={description}
      required={required}
      error={error ?? invalid}
      value={isHalfTyped || (time === '' && sentEmpty) ? undefined : time}
      onChange={(next: string) => {
        setSentEmpty(next === '')
        onChange(next)
      }}
      readOnly={pending}
      onFocus={() => {
        focused.current = true
      }}
      onBlur={() => {
        focused.current = false
        putOrClearIncompleteTime()
        onBlur()
      }}
      hoursRef={(box: HTMLInputElement | null) => {
        hoursBox.current = box
        ref(box)
      }}
      minutesRef={minutesBox}
      hoursInputLabel={t('timeOfDay.hours', { label })}
      minutesInputLabel={t('timeOfDay.minutes', { label })}
      hoursInputProps={{ ...boxProps, id: hoursId }}
      labelProps={{ htmlFor: hoursId }}
      minutesInputProps={boxProps}
    />
  )
}
