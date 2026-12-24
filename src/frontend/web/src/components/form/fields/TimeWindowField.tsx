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
import type { FieldProps } from './fieldProps.ts'
import { TimeField } from './TimeField.tsx'
import { useFieldErrorText } from './useFieldErrorText.ts'
import classes from './TimeWindowField.module.css'

/** A time window as the form holds it: its two ends, `HH:mm` each, or empty for none. */
export interface TimeWindowValue {
  readonly start: string
  readonly end: string
}

/** What a time-window field takes: the window's name, and a legend in place of a label. */
export interface TimeWindowFieldProps<TValues extends FieldValues, TParsed = TValues> extends Omit<
  FieldProps<TValues, TimeWindowValue, TParsed>,
  'label'
> {
  /** What the window is for, already translated, such as "Opening hours". */
  readonly legend: string
}

/**
 * A time window bound to the form, from one time to another: a group named by its legend, with a
 * From and a To time field. A refusal of the window as a whole, such as an end before the start or
 * only one of the two ends, shows once under the pair. It describes the group and each of the four
 * boxes, which it marks invalid, so the form's focus lands on the window's first box with the
 * reason. Once the form was sent, a change to either end checks the window again. A hint, such as
 * what leaving the window empty means, shows under the legend and describes the group. Like its
 * time fields, it sits in a `SchemaForm`, and throws outside one.
 */
export function TimeWindowField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  legend,
  description,
  required,
}: TimeWindowFieldProps<TValues, TParsed>) {
  const { t } = useTranslation('common')
  const errorId = useId()
  const descriptionId = useId()
  const { errors } = useFormState({ control, name })
  const windowError: FieldError | undefined = get(errors, name)
  const error = useFieldErrorText(windowError)
  // The window's own path joined with an end's key is that end's path in the same form.
  const end = (key: keyof TimeWindowValue) => `${name}.${key}` as FieldPathByValue<TValues, string>
  const group = { name, errorId: error === undefined ? undefined : errorId }
  // The group is described by its hint and its refusal, each while it shows.
  const describers = [description === undefined ? undefined : descriptionId, group.errorId].filter(
    (id) => id !== undefined,
  )

  return (
    <Fieldset
      legend={legend}
      aria-describedby={describers.length === 0 ? undefined : describers.join(' ')}
    >
      {description !== undefined && (
        <Input.Description id={descriptionId} mb="xs">
          {description}
        </Input.Description>
      )}
      <div className={classes.ends}>
        <TimeField
          control={control}
          name={end('start')}
          label={t('timeWindow.start')}
          required={required}
          group={group}
        />
        <TimeField
          control={control}
          name={end('end')}
          label={t('timeWindow.end')}
          required={required}
          group={group}
        />
      </div>
      {error !== undefined && (
        <Input.Error id={errorId} mt="xs">
          {error}
        </Input.Error>
      )}
    </Fieldset>
  )
}
