import { Fieldset, Input } from '@mantine/core'
import { useId } from 'react'
import {
  get,
  useFormState,
  type FieldError,
  type FieldPathByValue,
  type FieldValues,
} from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { CellFieldProps, FieldProps } from './fieldProps.ts'
import { TimeField } from './TimeField.tsx'
import { useFieldErrorText } from './useFieldErrorText.ts'
import cellError from './cellError.module.css'
import classes from './TimeWindowField.module.css'

/**
 * A time window as the form holds it: its two ends. Each is `HH:mm`, empty for none, or half typed,
 * such as `08:--` (see `TimeField`).
 */
export interface TimeWindowValue {
  readonly start: string
  readonly end: string
}

/** What a time-window field takes: the window's name, and a legend in place of a label. */
export interface TimeWindowFieldProps<TValues extends FieldValues, TParsed = TValues>
  extends Omit<FieldProps<TValues, TimeWindowValue, TParsed>, 'label'>, CellFieldProps {
  /** What the window is for, already translated, such as "Opening hours". */
  readonly legend: string
}

/**
 * A time window bound to the form, from one time to another: a group named by its legend, with a
 * From and a To time field. A refusal of the window as a whole, such as an end before the start or
 * only one of the two ends, shows once under the pair. It describes the group and each of the four
 * boxes, which it marks invalid, so the form's focus lands on the window's first box with the
 * reason. Once the form was sent, a change to either end checks the window again. A hint, such as
 * what leaving the window empty means, shows under the legend and describes the group.
 *
 * In a table's cell the pair stands on one line, from left to right in both languages with a dash
 * between, as a shift is written in a cell that only shows it.
 */
export function TimeWindowField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  legend,
  description,
  required,
  isInCell = false,
}: TimeWindowFieldProps<TValues, TParsed>) {
  const { t } = useTranslation('common')
  const errorId = useId()
  const descriptionId = useId()
  const { errors } = useFormState({ control, name })
  const windowError: FieldError | undefined = get(errors, name)
  const error = useFieldErrorText(windowError)
  // The window's own path joined with an end's key is that end's path in the same form.
  const toFieldName = (key: keyof TimeWindowValue) =>
    `${name}.${key}` as FieldPathByValue<TValues, string>
  const group = { name, errorId: error === undefined ? undefined : errorId }
  // The group is described by its hint and its refusal, each while it shows.
  const describers = [description === undefined ? undefined : descriptionId, group.errorId].filter(
    (id) => id !== undefined,
  )

  return (
    <Fieldset
      // A legend takes room even when it can't be seen, and would push the boxes down the cell.
      legend={isInCell ? undefined : legend}
      aria-label={isInCell ? legend : undefined}
      variant={isInCell ? 'unstyled' : undefined}
      aria-describedby={describers.length === 0 ? undefined : describers.join(' ')}
    >
      {description !== undefined && (
        <Input.Description id={descriptionId} mb="xs">
          {description}
        </Input.Description>
      )}
      <div
        className={classes.ends}
        dir={isInCell ? 'ltr' : undefined}
        data-in-cell={isInCell || undefined}
      >
        <TimeField
          control={control}
          name={toFieldName('start')}
          label={t('timeWindow.start')}
          required={required}
          group={group}
          isInCell={isInCell}
        />
        {isInCell && <span aria-hidden>–</span>}
        <TimeField
          control={control}
          name={toFieldName('end')}
          label={t('timeWindow.end')}
          required={required}
          group={group}
          isInCell={isInCell}
        />
      </div>
      {error !== undefined && (
        <Input.Error id={errorId} mt="xs" className={isInCell ? cellError.error : undefined}>
          {error}
        </Input.Error>
      )}
    </Fieldset>
  )
}
