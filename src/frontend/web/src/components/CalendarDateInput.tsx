import { DatePickerInput, type DatePickerInputProps } from '@mantine/dates'
import type { Ref } from 'react'
import { useTranslation } from 'react-i18next'
import classes from './CalendarDateInput.module.css'

/** How a date is written: DD/MM/YYYY in both languages (NFR-68), in Day.js's tokens. */
const SHOWN_AS = 'DD/MM/YYYY'

/** Mantine's own props, without the ones this component sets or types itself. */
type PickerProps = Omit<
  DatePickerInputProps,
  | 'type'
  | 'value'
  | 'defaultValue'
  | 'onChange'
  | 'valueFormat'
  | 'ariaLabels'
  | 'label'
  | 'classNames'
  | 'aria-label'
  | 'aria-disabled'
  | 'onClickCapture'
>

/**
 * What names the date, already translated: a label shown above it, or, where there is no room for
 * one, an `aria-label`, which must hold the date as shown (WCAG 2.2 SC 2.5.3).
 */
type DateName =
  | { readonly label: string; readonly 'aria-label'?: undefined }
  | { readonly label?: undefined; readonly 'aria-label': string }

/** A date, and what to do with the one the user picks. */
export type CalendarDateInputProps = DateName & DateProps

interface DateProps extends PickerProps {
  /** The date as the API carries it, `YYYY-MM-DD`, or an empty text for none. */
  readonly value: string
  /** Takes the chosen date as `YYYY-MM-DD`, or an empty text once it is cleared. */
  readonly onChange: (date: string) => void
  /** A class for the button, for a date that sits in a control of its own. */
  readonly buttonClassName?: string
  readonly ref?: Ref<HTMLButtonElement>
}

/**
 * A button that shows a calendar date as DD/MM/YYYY and opens a month to choose another from, by
 * mouse or with the arrow keys. Its months are named in the interface language, with Israel's week
 * (`DatesLanguage`). A calendar date has no time and no zone, so none is applied to it.
 *
 * While `readOnly`, it can still take the focus, says through `aria-disabled` that it can't be
 * changed, and ignores a press.
 *
 * In a form, use `DateField`, which binds it to the form's value and its refusals.
 */
export function CalendarDateInput({
  value,
  onChange,
  buttonClassName,
  readOnly = false,
  ...props
}: CalendarDateInputProps) {
  const { t } = useTranslation('common')

  return (
    <DatePickerInput
      {...props}
      readOnly={readOnly}
      aria-disabled={readOnly}
      // Mantine keeps a read-only date's calendar out of sight but remembers a press, and would open
      // the calendar by itself once the date can be changed again. So the press never reaches it.
      onClickCapture={(event) => {
        if (readOnly) {
          event.stopPropagation()
        }
      }}
      value={value === '' ? null : value}
      onChange={(chosen) => onChange(chosen ?? '')}
      valueFormat={SHOWN_AS}
      classNames={{ input: buttonClassName, day: classes.day }}
      ariaLabels={{
        monthLevelControl: t('calendar.monthLevelControl'),
        yearLevelControl: t('calendar.yearLevelControl'),
        nextMonth: t('calendar.nextMonth'),
        previousMonth: t('calendar.previousMonth'),
        nextYear: t('calendar.nextYear'),
        previousYear: t('calendar.previousYear'),
        nextDecade: t('calendar.nextDecade'),
        previousDecade: t('calendar.previousDecade'),
      }}
    />
  )
}
