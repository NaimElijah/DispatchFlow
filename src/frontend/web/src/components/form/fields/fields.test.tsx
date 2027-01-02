import {
  localDate,
  optionalTimeWindow,
  serviceTimeMinutes,
  timeOfDay,
  weightKg,
  wholeNumber,
} from '@dispatchflow/schemas'
import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { useEffect, useState } from 'react'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { z } from 'zod'
import { ExampleForm } from '../../../test/ExampleForm.tsx'
import { EXAMPLE_DEPOTS, EXAMPLE_STRINGS } from '../../../test/exampleFormData.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { SaveButton } from '../SaveButton.tsx'
import { SchemaForm } from '../SchemaForm.tsx'
import { useSchemaForm } from '../useSchemaForm.ts'
import { DateField } from './DateField.tsx'
import { NumberField } from './NumberField.tsx'
import { SelectField, type SelectOption } from './SelectField.tsx'
import { TimeField } from './TimeField.tsx'
import { TimeWindowField } from './TimeWindowField.tsx'

type User = ReturnType<typeof userEvent.setup>

const REQUIRED = 'This is required. Fill it in.'

const NOT_WHOLE = {
  en: 'This must be a whole number. Enter a number with no decimals.',
  he: 'נדרש מספר שלם. יש להזין מספר בלי ספרות אחרי הנקודה.',
} as const

const strings = EXAMPLE_STRINGS.en

const timesSchema = z.object({
  opensAt: timeOfDay,
  window: optionalTimeWindow,
  weightKg,
  date: localDate,
})

/** A form of a time, a window, a weight and a date, to probe how each is wired. */
function TimesForm({
  date = '',
  windowHint,
}: {
  readonly date?: string
  readonly windowHint?: string
}) {
  const form = useSchemaForm(timesSchema, {
    defaultValues: { opensAt: '', window: { start: '', end: '' }, date },
  })
  const { control } = form

  return (
    <SchemaForm
      form={form}
      schema={timesSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async () => undefined}
    >
      <TimeField control={control} name="opensAt" label="Opens at" required />
      <TimeWindowField
        control={control}
        name="window"
        legend="Delivery window"
        description={windowHint}
      />
      <NumberField control={control} name="weightKg" label="Weight" unit="kg" decimals={2} />
      <DateField control={control} name="date" label="Delivery date" />
      <SaveButton />
    </SchemaForm>
  )
}

const noteAndTimeSchema = z.object({ note: z.string(), opensAt: z.string() })

/**
 * A form whose values are a note and a time, with a field for the time only, and a button that
 * resets each value on its own.
 */
function TwoFieldForm() {
  const form = useSchemaForm(noteAndTimeSchema, { defaultValues: { note: '', opensAt: '' } })

  return (
    <SchemaForm
      form={form}
      schema={noteAndTimeSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async () => undefined}
    >
      <TimeField control={form.control} name="opensAt" label="Opens at" />
      <button type="button" onClick={() => form.resetField('note')}>
        Reset the note
      </button>
      <button type="button" onClick={() => form.resetField('opensAt')}>
        Reset the time
      </button>
    </SchemaForm>
  )
}

/** A screen that puts its view into the form in an effect on the form, as the hooks lint asks. */
function ReadIntoForm({ onReset }: { readonly onReset: () => void }) {
  const form = useSchemaForm(noteAndTimeSchema)
  const [view] = useState({ note: 'Ring twice', opensAt: '08:30' })
  useEffect(() => {
    form.reset(view)
    onReset()
  }, [view, form, onReset])

  return (
    <SchemaForm
      form={form}
      schema={noteAndTimeSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async () => undefined}
    >
      <TimeField control={form.control} name="opensAt" label="Opens at" />
    </SchemaForm>
  )
}

// Any text passes, so a half-typed time, which the form holds as `08:--`, can be saved.
const openingSchema = z.object({ opensAt: z.string() })

/**
 * A form of one time, a button that resets it, as a screen does after a reload, and a save that
 * resets it once done, as a screen does to take the next record.
 */
function ResettableTimeForm() {
  const form = useSchemaForm(openingSchema, { defaultValues: { opensAt: '' } })

  return (
    <SchemaForm
      form={form}
      schema={openingSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async () => form.reset()}
    >
      <TimeField control={form.control} name="opensAt" label="Opens at" />
      <button type="button" onClick={() => form.reset()}>
        Reset
      </button>
      <SaveButton />
    </SchemaForm>
  )
}

const amountsSchema = z.object({ weight: z.number(), seconds: wholeNumber(1, 2_000_000) })

type Amounts = z.infer<typeof amountsSchema>

/** A form of a number with decimals and a whole one, whose save hands over what the form holds. */
function AmountsForm({
  weight,
  onSave,
}: {
  readonly weight?: number
  readonly onSave: (amounts: Amounts) => void
}) {
  const form = useSchemaForm(amountsSchema, { defaultValues: { weight, seconds: 30 } })

  return (
    <SchemaForm
      form={form}
      schema={amountsSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async (amounts) => onSave(amounts)}
    >
      <NumberField control={form.control} name="weight" label="Weight" decimals={2} />
      <NumberField control={form.control} name="seconds" label="Time limit" />
      <SaveButton />
    </SchemaForm>
  )
}

const vehicleChoiceSchema = z.object({ vehicle: z.string() })

const VEHICLES: readonly SelectOption[] = [
  { value: 'v1', label: 'V01' },
  { value: 'v2', label: 'V02' },
  { value: 'v3', label: 'V03' },
]

const NAMES_THAT_BEGIN_ALIKE: readonly SelectOption[] = [
  { value: 'v1', label: 'V01' },
  { value: 'v10', label: 'Van 10' },
  { value: 'v11', label: 'Van 1' },
]

/**
 * A form of one choice, whose save hands over the choice the form holds, with buttons that change
 * the choice or its options from outside the box.
 */
function VehicleChoiceForm({
  chosen,
  vehicles: openingVehicles,
  onSave,
}: {
  readonly chosen: string
  readonly vehicles: readonly SelectOption[]
  readonly onSave: (vehicle: string) => void
}) {
  const form = useSchemaForm(vehicleChoiceSchema, { defaultValues: { vehicle: chosen } })
  const [vehicles, setVehicles] = useState(openingVehicles)
  const [first, ...others] = vehicles

  return (
    <SchemaForm
      form={form}
      schema={vehicleChoiceSchema}
      save={{ isPending: false, error: null, reset: () => undefined }}
      onSubmit={async ({ vehicle }) => onSave(vehicle)}
    >
      <SelectField control={form.control} name="vehicle" label="Vehicle" options={vehicles} />
      <SaveButton />
      <button type="button" onClick={() => setVehicles(others)}>
        Retire the first
      </button>
      <button type="button" onClick={() => setVehicles([{ ...first, label: 'New' }, ...others])}>
        Rename the first
      </button>
      <button type="button" onClick={() => form.reset({ vehicle: '' })}>
        Choose none
      </button>
    </SchemaForm>
  )
}

/**
 * Opens a form on a chosen vehicle, or on none for an empty text, with the focus in its box and the
 * box's text selected.
 */
async function openVehicleChoice(chosen: string, vehicles = VEHICLES) {
  const user = userEvent.setup()
  const onSave = vi.fn<(vehicle: string) => void>()
  renderComponent(<VehicleChoiceForm chosen={chosen} vehicles={vehicles} onSave={onSave} />)
  const vehicle = screen.getByRole<HTMLInputElement>('combobox', { name: 'Vehicle' })
  await user.tab()
  expect(document.activeElement).toBe(vehicle)
  return { user, vehicle, onSave }
}

const press = (user: User, button: string) =>
  user.click(screen.getByRole('button', { name: button }))

/** The names the list holds, in its order. */
const listedVehicles = () =>
  [...document.querySelectorAll('[role="option"]')].map((option) => option.textContent)

/** The option a screen reader is told is highlighted, or nothing when it is told of none. */
const highlightedOption = (box: HTMLElement) => {
  const optionId = box.getAttribute('aria-activedescendant')
  return optionId === null ? undefined : document.getElementById(optionId)?.textContent
}

/** Two ways to put a number into a box that has the focus: typed and pasted. */
const WAYS_IN = {
  typed: (user: ReturnType<typeof userEvent.setup>, text: string) => user.keyboard(text),
  pasted: (user: ReturnType<typeof userEvent.setup>, text: string) => user.paste(text),
} as const

describe('fields', () => {
  test('GivenAFieldWithAnError_WhenRendered_ThenTheErrorIsTiedToTheField', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)

    await user.click(screen.getByRole('button', { name: 'Save' }))

    for (const name of [strings.name, strings.phone, 'Weight (kg)', 'Volume (L)']) {
      const field = await screen.findByRole('textbox', { name, description: REQUIRED })
      expect(field.getAttribute('aria-invalid'), name).toBe('true')
    }
    expect(
      screen.getByRole('combobox', { name: strings.depot, description: REQUIRED }),
    ).toBeDefined()
  })

  test('GivenARequiredTimeLeftEmpty_WhenSaved_ThenBothItsBoxesCarryTheError', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)

    await user.click(screen.getByRole('button', { name: 'Save' }))

    for (const name of ['Opens at, hours', 'Opens at, minutes']) {
      const box = await screen.findByRole('spinbutton', { name, description: REQUIRED })
      expect(box.getAttribute('aria-invalid'), name).toBe('true')
    }
    expect(
      screen.getByRole('button', { name: 'Delivery date', description: REQUIRED }),
    ).toBeDefined()
  })

  test('GivenANoteLongerThanItsLimit_WhenSaved_ThenTheMultiLineFieldSaysWhy', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)

    await user.click(screen.getByRole('textbox', { name: strings.notes }))
    await user.paste('x'.repeat(501))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('textbox', {
        name: strings.notes,
        description: 'This text is too long. Shorten it to 500 characters or fewer.',
      }),
    ).toBeDefined()
  })

  test('GivenAWindowWithOnlyItsStart_WhenSaved_ThenTheGroupSaysBothOrNeither', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)

    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    const group = await screen.findByRole('group', {
      name: 'Delivery window',
      description:
        'The window has only one of its two times. Fill in both times, or leave both empty.',
    })
    for (const box of within(group).getAllByRole('spinbutton')) {
      expect(box.getAttribute('aria-invalid')).toBe('true')
    }
  })

  test('GivenAWindowWithAHint_WhenShownThenRefused_ThenTheGroupIsDescribedByTheHintThenTheReason', async () => {
    const user = userEvent.setup()
    const hint = 'Leave both empty for the usual window.'
    renderComponent(<TimesForm windowHint={hint} />)

    expect(screen.getByRole('group', { name: 'Delivery window', description: hint })).toBeDefined()
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: `${hint} The window has only one of its two times. Fill in both times, or leave both empty.`,
      }),
    ).toBeDefined()
  })

  test('GivenAFilledTime_WhenItsMinutesAreDeleted_ThenItsHoursStay', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)
    const hours = screen.getByRole('spinbutton', { name: 'Opens at, hours' })
    const minutes = screen.getByRole('spinbutton', { name: 'Opens at, minutes' })
    await user.type(hours, '0830')
    expect(document.activeElement).toBe(minutes)

    await user.keyboard('{Backspace}')

    expect(minutes).toHaveProperty('value', '')
    expect(hours).toHaveProperty('value', '08')
  })

  test('GivenAFilledTime_WhenTheFormIsReset_ThenBothItsBoxesEmpty', async () => {
    const user = userEvent.setup()
    renderComponent(<ResettableTimeForm />)
    const hours = screen.getByRole('spinbutton', { name: 'Opens at, hours' })
    await user.type(hours, '0830')

    await user.click(screen.getByRole('button', { name: 'Reset' }))

    // A reset remounts the picker, so its boxes are looked up again.
    for (const name of ['Opens at, hours', 'Opens at, minutes']) {
      expect(screen.getByRole('spinbutton', { name }), name).toHaveProperty('value', '')
    }
  })

  test('GivenAWindowWithOnlyItsStart_WhenSaved_ThenFocusMovesToItAndEachBoxSaysWhy', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)
    const bothOrNeither =
      'The window has only one of its two times. Fill in both times, or leave both empty.'

    await user.type(screen.getByRole('spinbutton', { name: 'Opens at, hours' }), '0900')
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    // The weight and the date are refused too, but the window comes first in reading order.
    await waitFor(() =>
      expect(document.activeElement).toBe(
        screen.getByRole('spinbutton', { name: 'From, hours', description: bothOrNeither }),
      ),
    )
    for (const name of ['From, minutes', 'To, hours', 'To, minutes']) {
      expect(screen.getByRole('spinbutton', { name, description: bothOrNeither })).toBeDefined()
    }
  })

  test('GivenARefusedSaveWhoseFirstRefusalIsAChoice_WhenSaved_ThenFocusMovesToTheChoice', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    await user.type(screen.getByRole('textbox', { name: strings.name }), 'Ada')
    await user.type(screen.getByRole('textbox', { name: strings.phone }), '0501234567')

    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() =>
      expect(document.activeElement).toBe(
        screen.getByRole('combobox', { name: strings.depot, description: REQUIRED }),
      ),
    )
  })

  test('GivenARefusedSaveWhoseFirstRefusalIsADate_WhenSaved_ThenFocusMovesToTheDate', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)
    await user.type(screen.getByRole('spinbutton', { name: 'Opens at, hours' }), '0900')
    await user.type(screen.getByRole('textbox', { name: 'Weight (kg)' }), '3')

    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() =>
      expect(document.activeElement).toBe(
        screen.getByRole('button', { name: 'Delivery date', description: REQUIRED }),
      ),
    )
  })

  test('GivenAFreshForm_WhenOnlyAWindowsStartIsTyped_ThenNoRefusalShowsBeforeTheFirstSave', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)

    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
    await user.tab()

    // The window is checked as it changes only once the form was first sent.
    const group = screen.getByRole('group', { name: 'Delivery window' })
    expect(within(group).queryByText(/only one of its two times/)).toBeNull()
    for (const box of within(group).getAllByRole('spinbutton')) {
      expect(box.getAttribute('aria-invalid')).toBe('false')
    }
  })

  test('GivenAWindowRefusedForHavingOnlyItsStart_WhenItsEndIsFilledIn_ThenTheRefusalGoes', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
    await user.click(screen.getByRole('button', { name: 'Save' }))
    const group = await screen.findByRole('group', { name: 'Delivery window' })
    expect(within(group).getByText(/only one of its two times/)).toBeDefined()

    await user.type(screen.getByRole('spinbutton', { name: 'To, hours' }), '1200')

    await waitFor(() => expect(within(group).queryByText(/only one of its two times/)).toBeNull())
    for (const box of within(group).getAllByRole('spinbutton')) {
      expect(box.getAttribute('aria-invalid')).toBe('false')
    }
  })

  test('GivenATimeWithOneBoxEmptied_WhenTheFormIsReset_ThenBothItsBoxesEmpty', async () => {
    const user = userEvent.setup()
    renderComponent(<ResettableTimeForm />)
    const hours = screen.getByRole('spinbutton', { name: 'Opens at, hours' })
    await user.type(hours, '0830')
    await user.keyboard('{Backspace}')

    await user.click(screen.getByRole('button', { name: 'Reset' }))

    // A reset remounts the picker, so its boxes are looked up again.
    for (const name of ['Opens at, hours', 'Opens at, minutes']) {
      expect(screen.getByRole('spinbutton', { name }), name).toHaveProperty('value', '')
    }
  })

  test('GivenATimeWithOnlyItsHoursTyped_WhenTheFormIsReset_ThenItsHoursEmpty', async () => {
    const user = userEvent.setup()
    renderComponent(<ResettableTimeForm />)
    const hours = screen.getByRole('spinbutton', { name: 'Opens at, hours' })
    await user.type(hours, '08')

    await user.click(screen.getByRole('button', { name: 'Reset' }))

    // A reset remounts the picker, so its box is looked up again.
    expect(screen.getByRole('spinbutton', { name: 'Opens at, hours' })).toHaveProperty('value', '')
  })

  test('GivenAHalfTypedTimeSavedWithEnter_WhenTheSaveResetsTheForm_ThenItsBoxEmptiesAndKeepsFocus', async () => {
    const user = userEvent.setup()
    renderComponent(<ResettableTimeForm />)

    // The field is never left, so nothing marks it touched before the reset.
    await user.type(screen.getByRole('spinbutton', { name: 'Opens at, hours' }), '08{Enter}')

    await waitFor(() =>
      expect(screen.getByRole('spinbutton', { name: 'Opens at, hours' })).toHaveProperty(
        'value',
        '',
      ),
    )
    expect(document.activeElement).toBe(screen.getByRole('spinbutton', { name: 'Opens at, hours' }))
  })

  test('GivenAHalfTypedTime_WhenAnotherFieldIsReset_ThenItKeepsWhatWasTyped', async () => {
    const user = userEvent.setup()
    renderComponent(<TwoFieldForm />)
    await user.type(screen.getByRole('spinbutton', { name: 'Opens at, hours' }), '08')

    await user.click(screen.getByRole('button', { name: 'Reset the note' }))
    expect(screen.getByRole('spinbutton', { name: 'Opens at, hours' })).toHaveProperty(
      'value',
      '08',
    )
    await user.click(screen.getByRole('button', { name: 'Reset the time' }))

    expect(screen.getByRole('spinbutton', { name: 'Opens at, hours' })).toHaveProperty('value', '')
  })

  test('GivenAScreenThatResetsInAnEffectOnItsForm_WhenItRenders_ThenItResetsOnceAndSettles', async () => {
    const onReset = vi.fn()
    renderComponent(<ReadIntoForm onReset={onReset} />)

    await waitFor(() =>
      expect(screen.getByRole('spinbutton', { name: 'Opens at, hours' })).toHaveProperty(
        'value',
        '08',
      ),
    )
    // A form whose identity changed with each reset would reset again on every render.
    expect(onReset).toHaveBeenCalledOnce()
  })

  test('GivenHebrew_WhenATimeIsShown_ThenItsBoxesStillRunHoursThenMinutesLeftToRight', () => {
    renderComponent(<TimesForm />, { language: 'he' })

    const hours = screen.getByRole('spinbutton', { name: 'Opens at, שעות' })
    const minutes = screen.getByRole('spinbutton', { name: 'Opens at, דקות' })
    expect(hours.closest('[dir="ltr"]')).not.toBeNull()
    expect(hours.compareDocumentPosition(minutes) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  test('GivenADecimalOnItsWay_WhenTyped_ThenTheNumberFieldKeepsWhatWasTyped', async () => {
    const user = userEvent.setup()
    renderComponent(<TimesForm />)
    const weight = screen.getByRole('textbox', { name: 'Weight (kg)' })

    await user.type(weight, '12.')

    expect(weight).toHaveProperty('value', '12.')
    await user.type(weight, '5')
    expect(weight).toHaveProperty('value', '12.5')
  })

  test.each([
    { text: '1,200', way: 'typed', shown: '1,200', held: 1200 },
    { text: '1,200', way: 'pasted', shown: '1,200', held: 1200 },
    { text: '1,234.5', way: 'typed', shown: '1,234.5', held: 1234.5 },
    { text: '1,234.5', way: 'pasted', shown: '1,234.5', held: 1234.5 },
    { text: '1,234,567', way: 'typed', shown: '1,234,567', held: 1234567 },
    { text: '1,234,567', way: 'pasted', shown: '1,234,567', held: 1234567 },
    { text: '1200', way: 'typed', shown: '1,200', held: 1200 },
    // A comma has one meaning here, so it is no decimal point, and the box shows what it took.
    { text: '12,5', way: 'typed', shown: '125', held: 125 },
    { text: '12,5', way: 'pasted', shown: '125', held: 125 },
  ] as const)(
    'GivenANumber_WhenEnteredInABoxWithDecimals_ThenTheFormHoldsItAndTheBoxGroupsItsThousands ($text, $way)',
    async ({ text, way, shown, held }) => {
      const user = userEvent.setup()
      const onSave = vi.fn()
      renderComponent(<AmountsForm onSave={onSave} />)
      const weight = screen.getByRole('textbox', { name: 'Weight' })

      await user.click(weight)
      await WAYS_IN[way](user, text)

      expect(weight).toHaveProperty('value', shown)
      await user.click(screen.getByRole('button', { name: 'Save' }))
      await waitFor(() => expect(onSave).toHaveBeenCalledWith({ weight: held, seconds: 30 }))
    },
  )

  test.each([
    { text: '1,200', way: 'typed', shown: '1,200', held: 1200 },
    { text: '1,200', way: 'pasted', shown: '1,200', held: 1200 },
    { text: '1,234,567', way: 'typed', shown: '1,234,567', held: 1234567 },
    { text: '1,234,567', way: 'pasted', shown: '1,234,567', held: 1234567 },
    { text: '12,5', way: 'pasted', shown: '125', held: 125 },
    { text: '15.0', way: 'typed', shown: '15.0', held: 15 },
    { text: '15.0', way: 'pasted', shown: '15.0', held: 15 },
  ] as const)(
    'GivenANumber_WhenEnteredInAWholeNumberBox_ThenTheFormHoldsItAndTheBoxGroupsItsThousands ($text, $way)',
    async ({ text, way, shown, held }) => {
      const user = userEvent.setup()
      const onSave = vi.fn()
      renderComponent(<AmountsForm weight={3} onSave={onSave} />)
      const seconds = screen.getByRole('textbox', { name: 'Time limit' })

      await user.clear(seconds)
      await WAYS_IN[way](user, text)

      expect(seconds).toHaveProperty('value', shown)
      await user.click(screen.getByRole('button', { name: 'Save' }))
      await waitFor(() => expect(onSave).toHaveBeenCalledWith({ weight: 3, seconds: held }))
    },
  )

  test.each([
    { text: '1.5', way: 'typed', language: 'en' },
    { text: '1.5', way: 'pasted', language: 'en' },
    { text: '1,234.5', way: 'typed', language: 'en' },
    { text: '1,234.5', way: 'pasted', language: 'en' },
    { text: '1.5', way: 'typed', language: 'he' },
  ] as const)(
    'GivenANumberWithDecimals_WhenEnteredInAWholeNumberBoxAndSaved_ThenTheBoxKeepsItAndSaysWhyItIsRefused ($text, $way, $language)',
    async ({ text, way, language }) => {
      const user = userEvent.setup()
      const onSave = vi.fn()
      renderComponent(<AmountsForm weight={3} onSave={onSave} />, { language })
      const seconds = screen.getByRole('textbox', { name: 'Time limit' })

      await user.clear(seconds)
      await WAYS_IN[way](user, text)

      expect(seconds).toHaveProperty('value', text)
      await user.keyboard('{Enter}')
      expect(
        await screen.findByRole('textbox', {
          name: 'Time limit',
          description: NOT_WHOLE[language],
        }),
      ).toBeDefined()
      expect(onSave).not.toHaveBeenCalled()
    },
  )

  test('GivenAFormThatOpensOnANumberOverAThousand_WhenRendered_ThenTheBoxGroupsIt', () => {
    renderComponent(<AmountsForm weight={1234.5} onSave={() => undefined} />)

    expect(screen.getByRole('textbox', { name: 'Weight' })).toHaveProperty('value', '1,234.5')
  })

  test('GivenANumberWhoseSchemaTakesNoNull_WhenBoundToANumberField_ThenTheFormDoesNotCompile', () => {
    // `tsc -b` checks this: the field writes `null` to an emptied box, which `.optional()` alone
    // refuses as missing. The render only keeps the form in use.
    const minutesSchema = z.object({ minutes: serviceTimeMinutes.optional() })
    function MinutesForm() {
      const form = useSchemaForm(minutesSchema)
      return (
        <SchemaForm
          form={form}
          schema={minutesSchema}
          save={{ isPending: false, error: null, reset: () => undefined }}
          onSubmit={async () => undefined}
        >
          <NumberField
            control={form.control}
            // @ts-expect-error a number that takes no `null` is no number field's
            name="minutes"
            label="Minutes"
          />
        </SchemaForm>
      )
    }
    renderComponent(<MinutesForm />)

    expect(screen.getByRole('textbox', { name: 'Minutes' })).toBeDefined()
  })

  test('GivenAUnit_WhenTheFieldIsShownInHebrew_ThenItsLabelNamesTheUnitInHebrew', () => {
    renderComponent(<TimesForm />, { language: 'he' })

    expect(screen.getByRole('textbox', { name: 'Weight (ק״ג)' })).toBeDefined()
  })

  test('GivenAPhoneTypedPlainly_WhenTheUserLeavesIt_ThenItIsShownWrittenOutAndTypedAsItWasWhenBack', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const phone = screen.getByRole('textbox', { name: strings.phone })

    await user.type(phone, '+972501234567')
    expect(phone).toHaveProperty('value', '+972501234567')
    await user.tab()
    expect(phone).toHaveProperty('value', '050-123-4567')
    expect(phone.closest('[dir="ltr"]')).not.toBeNull()
    await user.click(phone)
    expect(phone).toHaveProperty('value', '+972501234567')
  })

  test('GivenAPhoneCopiedWithInvisibleDirectionMarks_WhenPasted_ThenTheFieldHoldsItWithoutThem', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const phone = screen.getByRole('textbox', { name: strings.phone })

    await user.click(phone)
    await user.paste('\u200f+972 50 123 4567\u200e')

    expect(phone).toHaveProperty('value', '+972 50 123 4567')
  })

  test('GivenAPhoneSelectedWhole_WhenItTakesFocus_ThenItIsStillSelectedAsItWasTyped', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const phone = screen.getByRole<HTMLInputElement>('textbox', { name: strings.phone })
    await user.type(phone, '+972501234567')
    await user.tab()

    // As Chrome does for Tab, which selects the text before the field hears of the focus.
    phone.select()
    act(() => phone.focus())

    // What is typed next takes the old number's place.
    expect(phone.value).toBe('+972501234567')
    expect([phone.selectionStart, phone.selectionEnd]).toEqual([0, phone.value.length])
  })

  test('GivenTheTextFields_WhenRendered_ThenEachAsksForNoAutofillItselfAndSoDoesTheForm', () => {
    renderComponent(<ExampleForm etag={null} />)

    const phone = screen.getByRole('textbox', { name: strings.phone })
    expect(phone.closest('form')?.getAttribute('autocomplete')).toBe('off')
    // The text fields ask too, not only their form: a browser reads `tel` or a field named `name`
    // as the user's own, and would offer the dispatcher's in a customer's field.
    for (const name of [strings.phone, strings.name, strings.notes]) {
      expect(screen.getByRole('textbox', { name }).getAttribute('autocomplete'), name).toBe('off')
    }
  })

  test('GivenAForm_WhenRendered_ThenItAsksForNoSpellCheck', () => {
    renderComponent(<ExampleForm etag={null} />)

    // Some browsers send what is typed to a cloud spell checker abroad (NFR-209).
    const form = screen.getByRole('textbox', { name: strings.name }).closest('form')
    expect(form?.getAttribute('spellcheck')).toBe('false')
  })

  test('GivenAForm_WhenRendered_ThenItAsksForNoTextPrediction', () => {
    renderComponent(<ExampleForm etag={null} />)

    // With its text prediction on, Edge sends what is typed to Microsoft's cloud (NFR-209).
    const form = screen.getByRole('textbox', { name: strings.name }).closest('form')
    expect(form?.getAttribute('writingsuggestions')).toBe('false')
  })

  test('GivenANoteOnTwoLines_WhenTyped_ThenItKeepsTheLineBreakAndTheFormIsNotSent', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const notes = screen.getByRole('textbox', { name: strings.notes })

    await user.type(notes, 'Gate 2{Enter}Ring twice')

    expect(notes.tagName).toBe('TEXTAREA')
    expect(notes).toHaveProperty('value', 'Gate 2\nRing twice')
    // Enter in a note adds a line: had it sent the form, the empty required fields would say so.
    expect(screen.queryAllByText(REQUIRED)).toHaveLength(0)
  })

  test('GivenAForeignPhone_WhenTheUserLeavesIt_ThenItIsShownInItsInternationalForm', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const phone = screen.getByRole('textbox', { name: strings.phone })

    await user.type(phone, '+442079460958')
    await user.tab()

    expect(phone).toHaveProperty('value', '+44 20 7946 0958')
  })

  test('GivenALabelPastedWithItsPhone_WhenTheUserLeavesTheField_ThenItShowsWhatWasPasted', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const phone = screen.getByRole('textbox', { name: strings.phone })
    await user.click(phone)

    await user.paste('טל: 050-0000008')
    await user.tab()

    // Shown as the number alone, it would look right and still be refused.
    expect(phone).toHaveProperty('value', 'טל: 050-0000008')
  })

  test('GivenASelect_WhenItTakesFocus_ThenItsListStaysClosedUntilAskedFor', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)
    const select = screen.getByRole('combobox', { name: strings.depot })

    act(() => select.focus())
    expect(select.getAttribute('aria-expanded')).not.toBe('true')
    await user.keyboard('{ArrowDown}')

    expect(select.getAttribute('aria-expanded')).toBe('true')
  })

  test('GivenTheSelectsOptions_WhenOpened_ThenEachSitsInABdi', async () => {
    const user = userEvent.setup()
    renderComponent(<ExampleForm etag={null} />)

    await user.click(screen.getByRole('combobox', { name: strings.depot }))

    // As with the calendar, jsdom keeps the opening list out of the accessibility tree.
    for (const { label } of EXAMPLE_DEPOTS) {
      const shown = await screen.findByText(label)
      expect(shown.tagName, label).toBe('BDI')
      expect(shown.closest('[role="option"]'), label).not.toBeNull()
    }
  })

  test('GivenAChosenVehicle_WhenAPartOfAnotherIsTypedAndEntered_ThenTheBoxShowsItAndOnlyTheNextEnterSavesIt', async () => {
    const { user, vehicle, onSave } = await openVehicleChoice('v1')

    await user.keyboard('2{Enter}')

    expect(onSave).not.toHaveBeenCalled()
    expect(vehicle.value).toBe('V02')
    expect(vehicle.getAttribute('aria-expanded')).toBe('false')

    await user.keyboard('{Enter}')

    await waitFor(() => expect(onSave.mock.calls).toEqual([['v2']]))
  })

  test.each([
    { chosen: 'v1', name: 'V01' },
    { chosen: '', name: '' },
  ])(
    'GivenTextThatMatchesNothing_WhenEnteredThenLeft_ThenNothingIsSavedAndTheChoiceIsBack (chosen: "$name")',
    async ({ chosen, name }) => {
      const { user, vehicle, onSave } = await openVehicleChoice(chosen)

      await user.keyboard('zzz{Enter}')

      expect(vehicle.value).toBe('zzz')
      expect(vehicle.getAttribute('aria-expanded')).toBe('true')

      await user.tab()

      expect(vehicle.value).toBe(name)
      expect(onSave).not.toHaveBeenCalled()
    },
  )

  test.each([
    { text: 'an emptied box', keys: '{Delete}' },
    { text: 'a part of several names', keys: 'V0' },
  ])(
    'GivenAChosenVehicleThatStillMatches_WhenEntered_ThenItStaysTheChoice ($text)',
    async ({ keys }) => {
      const { user, vehicle, onSave } = await openVehicleChoice('v2')
      await user.keyboard(keys)
      expect(listedVehicles()).toEqual(['V02', 'V01', 'V03'])

      await user.keyboard('{Enter}')

      expect(vehicle.value).toBe('V02')
      expect(onSave).not.toHaveBeenCalled()

      await user.keyboard('{Enter}')

      await waitFor(() => expect(onSave.mock.calls).toEqual([['v2']]))
    },
  )

  test.each(['Main', 'Mai'])(
    'GivenTwoOfOneNameAndTheSecondChosen_WhenItIsTypedAgainAndEntered_ThenItStaysTheChoice (typed: "%s")',
    async (typed) => {
      const { user, onSave } = await openVehicleChoice('d2', [
        { value: 'd1', label: 'Main' },
        { value: 'd2', label: 'Main' },
      ])

      await user.keyboard(`${typed}{Enter}{Enter}`)

      await waitFor(() => expect(onSave.mock.calls).toEqual([['d2']]))
    },
  )

  test.each([
    { typed: '2', key: '{Enter}', listed: ['V02'] },
    { typed: '2', key: '{ArrowDown}', listed: ['V02'] },
    { typed: '{Delete}', key: '{Enter}', listed: ['V01', 'V02', 'V03'] },
  ])(
    'GivenTypedTextWhoseListEscapeClosed_WhenItOpensAgain_ThenItHoldsTheMatchesAndEnterTakesTheFirst ($typed, $key)',
    async ({ typed, key, listed }) => {
      const { user, vehicle, onSave } = await openVehicleChoice('v1')
      await user.keyboard(`${typed}{Escape}`)
      expect(vehicle.getAttribute('aria-expanded')).toBe('false')

      await user.keyboard(key)

      expect(vehicle.getAttribute('aria-expanded')).toBe('true')
      expect(listedVehicles()).toEqual(listed)
      expect(onSave).not.toHaveBeenCalled()

      await user.keyboard('{Enter}')

      expect(vehicle.value).toBe(listed[0])
      expect(onSave).not.toHaveBeenCalled()
    },
  )

  test('GivenANameThatALongerOneHolds_WhenTypedAndEntered_ThenItIsTakenAndNotTheLongerOne', async () => {
    const { user, vehicle } = await openVehicleChoice('v1', NAMES_THAT_BEGIN_ALIKE)

    await user.keyboard(' van 1 {Enter}')

    expect(vehicle.value).toBe('Van 1')
  })

  test.each([
    { way: 'a click on Save', leaveAndSave: (user: User) => press(user, 'Save') },
    { way: 'Tab, then Enter on Save', leaveAndSave: (user: User) => user.keyboard('{Tab}{Enter}') },
    {
      way: 'Escape, then a click on Save',
      leaveAndSave: async (user: User) => {
        await user.keyboard('{Escape}')
        await press(user, 'Save')
      },
    },
  ])(
    'GivenANameTypedInFull_WhenSavedWithoutEnter_ThenItIsTheOneSaved ($way)',
    async ({ leaveAndSave }) => {
      const { user, vehicle, onSave } = await openVehicleChoice('v2')
      await user.keyboard('v03')

      await leaveAndSave(user)

      await waitFor(() => expect(onSave.mock.calls).toEqual([['v3']]))
      expect(vehicle.value).toBe('V03')
    },
  )

  test.each([
    { typed: 'Van 10', shown: 'Van 10', saved: 'v10' },
    { typed: 'Van 1x', shown: 'V01', saved: 'v1' },
  ])(
    'GivenANameThatBeginsAnother_WhenTypedPastAndSaved_ThenItIsNotTheOneSaved (typed: "$typed")',
    async ({ typed, shown, saved }) => {
      const { user, vehicle, onSave } = await openVehicleChoice('v1', NAMES_THAT_BEGIN_ALIKE)

      await user.keyboard(typed)
      expect(vehicle.value).toBe(typed)
      await press(user, 'Save')

      await waitFor(() => expect(onSave.mock.calls).toEqual([[saved]]))
      expect(vehicle.value).toBe(shown)
    },
  )

  test('GivenAVehicleTypedAndTaken_WhenTheListIsOpenedAgain_ThenEveryVehicleIsListedInOrder', async () => {
    const { user, vehicle } = await openVehicleChoice('v1')
    await user.keyboard('V02')
    expect(listedVehicles()).toEqual(['V02'])

    await user.keyboard('{Enter}')
    await user.click(vehicle)

    expect(listedVehicles()).toEqual(['V01', 'V02', 'V03'])
  })

  test('GivenAChoiceLeftAsItWas_WhenEntered_ThenTheFormIsSaved', async () => {
    const { user, onSave } = await openVehicleChoice('v2')

    await user.keyboard('{Enter}')

    await waitFor(() => expect(onSave.mock.calls).toEqual([['v2']]))
  })

  test.each([
    { change: 'Retire the first', shown: 'V01', saved: 'v1' },
    { change: 'Rename the first', shown: 'New', saved: 'v1' },
    { change: 'Choose none', shown: '', saved: '' },
  ])(
    'GivenAChoiceThatChangedOutsideTheBox_WhenItsListIsOpenedThenClosedAndEnterPressed_ThenTheFormIsSavedWithIt ($change)',
    async ({ change, shown, saved }) => {
      const { user, vehicle, onSave } = await openVehicleChoice('v1')
      await press(user, change)
      expect(vehicle.value).toBe(shown)

      await user.click(vehicle)
      // Nothing is typed, so Enter takes no option: none may be highlighted, since the highlight's
      // colour is the only sign of what Enter would take.
      expect(document.querySelector('[data-combobox-selected]')).toBeNull()
      await user.keyboard('{Escape}{Enter}')

      await waitFor(() => expect(onSave.mock.calls).toEqual([[saved]]))
    },
  )

  test('GivenAnOpenList_WhenTypingAndTheArrowsMoveTheHighlight_ThenAScreenReaderIsToldOfTheOneEnterTakes', async () => {
    const { user, vehicle } = await openVehicleChoice('v1')
    expect(highlightedOption(vehicle)).toBeUndefined()

    await user.keyboard('V')
    expect(highlightedOption(vehicle)).toBe('V01')
    await user.keyboard('{ArrowDown}')
    expect(highlightedOption(vehicle)).toBe('V02')
    await user.keyboard('0')
    expect(highlightedOption(vehicle)).toBe('V01')
    // The same option as the last arrow's: Mantine sees no change in it, and writes nothing.
    await user.keyboard('{ArrowDown}')
    expect(highlightedOption(vehicle)).toBe('V02')
    await user.keyboard('{Enter}')

    expect(vehicle.value).toBe('V02')
    expect(highlightedOption(vehicle)).toBeUndefined()
  })

  test('GivenATypedListWithAHighlight_WhenItIsClosedOrMatchesNothing_ThenAScreenReaderIsToldOfNoOption', async () => {
    const { user, vehicle } = await openVehicleChoice('v1')
    const status = screen.getByRole('status')
    await user.keyboard('V0')
    expect(highlightedOption(vehicle)).toBe('V01')
    expect(status.textContent).toBe('')

    await user.keyboard('{Escape}')
    expect(vehicle.hasAttribute('aria-activedescendant')).toBe(false)
    await user.keyboard('z')

    expect(vehicle.hasAttribute('aria-activedescendant')).toBe(false)
    expect(status.textContent).toBe('Nothing matches')
  })

  test('GivenADateFieldInHebrew_WhenADayIsChosen_ThenTheMonthIsNamedInHebrewAndTheDayShownAsDayMonthYear', async () => {
    // Today falls in another month, so a calendar that opened on today's month would fail here.
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2027-03-15T12:00:00+02:00'))
    onTestFinished(() => {
      vi.useRealTimers()
    })
    const user = userEvent.setup()
    renderComponent(<TimesForm date="2026-11-26" />, { language: 'he' })
    const date = screen.getByRole('button', { name: 'Delivery date' })
    expect(date.textContent).toBe('26/11/2026')

    await user.click(date)
    // jsdom lays nothing out, so Mantine hides the calendar a moment after it opens: its month is
    // found by its text and its days by their labels, which a hidden calendar keeps.
    expect(await screen.findByText('נובמבר 2026')).toBeDefined()
    // Israel's week: 1 November 2026 is a Sunday, so the month opens on its first day, with no
    // day of October before it, and Friday and Saturday are the weekend.
    const days = document.querySelectorAll('[role="dialog"] button[aria-label]')
    expect(
      [...days]
        .find((day) => /\d{4}$/.test(day.getAttribute('aria-label') ?? ''))
        ?.getAttribute('aria-label'),
    ).toBe('1 נובמבר 2026')
    for (const [day, weekend] of [
      ['27', true],
      ['28', true],
      ['29', false],
    ] as const) {
      expect(screen.getByLabelText(`${day} נובמבר 2026`).hasAttribute('data-weekend'), day).toBe(
        weekend,
      )
    }
    await user.click(screen.getByLabelText('27 נובמבר 2026'))

    expect(date.textContent).toBe('27/11/2026')
  })
})
