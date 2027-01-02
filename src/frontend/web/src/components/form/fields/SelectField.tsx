import { Select, VisuallyHidden } from '@mantine/core'
import { useEffect, useId, useMemo, useReducer, useState } from 'react'
import { useController, type FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { useSchemaFormState } from '../schemaFormState.ts'
import type { CellFieldProps, FieldProps } from './fieldProps.ts'
import { useFieldErrorText } from './useFieldErrorText.ts'
import cellError from './cellError.module.css'

/** One choice of a select field: the value the form holds, and the words the user sees. */
export interface SelectOption {
  readonly value: string
  /** Already translated, or the record's own name, such as a depot's. */
  readonly label: string
}

/** What a select field takes beyond every field's props. */
export interface SelectFieldProps<TValues extends FieldValues, TParsed = TValues>
  extends FieldProps<TValues, string, TParsed>, CellFieldProps {
  /** The choices, in the order the list shows them until the user types to narrow it. */
  readonly options: readonly SelectOption[]
  /** What it says while nothing is chosen, already translated. */
  readonly placeholder?: string
}

/** Whether the text is the option's name, whatever its case and the spaces around it. */
function isNamed({ label }: SelectOption, text: string): boolean {
  return label.toLowerCase() === text.trim().toLowerCase()
}

/**
 * The options whose names hold the text, with what Enter should take first: one named exactly so,
 * so `V1` comes before `V10`, then the current choice, then the rest in their order.
 */
function optionsMatching(
  options: readonly SelectOption[],
  text: string,
  choice: string,
): SelectOption[] {
  const rank = (option: SelectOption) =>
    (isNamed(option, text) ? 0 : 2) + (option.value === choice ? 0 : 1)
  return options
    .filter(({ label }) => label.toLowerCase().includes(text.trim().toLowerCase()))
    .sort((one, other) => rank(one) - rank(other))
}

/**
 * A choice from a list, bound to the form, such as a vehicle's depot. The user can type to narrow
 * the list, and walks it with the arrow keys. Focus alone opens nothing: a refused save moves focus
 * here, and an open list would hide why it was refused.
 *
 * A name typed in full is the choice at once, however the user then leaves the box. Any other text
 * is not: Enter takes the highlighted match, if there is one, or opens a list that Escape closed,
 * and doesn't submit the form, which would save a choice the box doesn't show. Leaving the box
 * brings the choice back.
 *
 * Each option's words sit in `<bdi>`, since a name may mix Hebrew with numbers or Latin letters
 * (NFR-136). The form holds the chosen value, or an empty text before one is chosen.
 */
export function SelectField<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
  options,
  placeholder,
  isInCell = false,
}: SelectFieldProps<TValues, TParsed>) {
  const { t } = useTranslation('common')
  const id = useId()
  const { field, fieldState } = useController({ control, name })
  const { pending, formId } = useSchemaFormState()
  const data = useMemo(() => options.map(({ value, label }) => ({ value, label })), [options])
  const { onChange, onBlur } = field
  const value: string = field.value ?? ''

  const findOptionName = (chosen: string) =>
    options.find((option) => option.value === chosen)?.label
  const [text, setText] = useState(findOptionName(value) ?? '')
  // The choice the user began to type on, while they type. Any text but a full name goes back to
  // it, and Mantine is given it until they are done, since Mantine answers a new value by rewriting
  // the box and dropping the highlight, some keys late.
  const [choiceBefore, setChoiceBefore] = useState<string>()
  const isTyping = choiceBefore !== undefined
  const choice = choiceBefore ?? value
  const listed = isTyping ? optionsMatching(data, text, choice) : data

  function endTyping(chosen: string) {
    setChoiceBefore(undefined)
    // A choice that has left the options has no name here, and Mantine puts back the one it knew.
    setText((shown) => findOptionName(chosen) ?? shown)
  }

  // Mantine tells a screen reader of an option the arrow keys highlight, but not of one that typing
  // does, and keeps the highlight in the page only. So it is read there after each key.
  const [, highlightMoved] = useReducer((moves: number) => moves + 1, 0)
  useEffect(() => {
    const box = document.getElementById(id)
    const listId = box?.getAttribute('aria-controls')
    const highlighted = document.querySelector(`[id="${listId}"] [data-combobox-selected]`)
    if (highlighted === null) {
      box?.removeAttribute('aria-activedescendant')
    } else {
      box?.setAttribute('aria-activedescendant', highlighted.id)
    }
  })

  return (
    <>
      <Select
        {...field}
        id={id}
        value={choice === '' ? null : choice}
        // Taking an option is told by `onOptionSubmit`, the choice already made included.
        onChange={undefined}
        readOnly={pending}
        data={data}
        searchable
        searchValue={text}
        onSearchChange={setText}
        onInput={(event) => {
          const typed = event.currentTarget.value
          setChoiceBefore(choice)
          const [first] = optionsMatching(data, typed, choice)
          const chosen = first !== undefined && isNamed(first, typed) ? first.value : choice
          if (chosen !== value) {
            onChange(chosen)
          }
        }}
        onOptionSubmit={(taken) => {
          onChange(taken)
          endTyping(taken)
        }}
        onBlur={() => {
          endTyping(value)
          onBlur()
        }}
        filter={() => listed}
        selectFirstOptionOnChange={isTyping}
        selectFirstOptionOnDropdownOpen={isTyping}
        onKeyDown={(event) => {
          highlightMoved()
          if (event.key === 'Enter' && isTyping) {
            event.preventDefault()
            // A click opens a list that Escape closed, which then shows what the next Enter takes, or
            // that nothing matches.
            event.currentTarget.click()
          }
        }}
        openOnFocus={false}
        allowDeselect={false}
        nothingFoundMessage={t('select.nothingFound')}
        renderOption={({ option }) => <bdi>{option.label}</bdi>}
        label={isInCell ? undefined : label}
        aria-label={isInCell ? label : undefined}
        size={isInCell ? 'xs' : undefined}
        placeholder={placeholder}
        // Mantine gives its own `form` to a hidden input alone.
        attributes={{ input: { form: formId } }}
        description={description}
        required={required}
        error={useFieldErrorText(fieldState.error)}
        errorProps={isInCell ? { className: cellError.error } : undefined}
      />
      <VisuallyHidden role="status">
        {isTyping && listed.length === 0 ? t('select.nothingFound') : ''}
      </VisuallyHidden>
    </>
  )
}
