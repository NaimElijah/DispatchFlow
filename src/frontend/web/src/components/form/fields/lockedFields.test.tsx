import {
  choice,
  localDate,
  optionalText,
  optionalTimeWindow,
  phoneNumber,
  requiredText,
  timeOfDay,
  weightKg,
} from '@dispatchflow/schemas'
import { fireEvent, screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test } from 'vitest'
import { z } from 'zod'
import { useVersionedSave } from '../../../lib/versionedSave.ts'
import { EXAMPLE_DEPOTS, EXAMPLE_PATH } from '../../../test/exampleFormData.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { sendJson } from '../../../test/sendJson.ts'
import { server } from '../../../test/server.ts'
import { useNotifySaved } from '../../useNotifySaved.ts'
import { SaveButton } from '../SaveButton.tsx'
import { SchemaForm } from '../SchemaForm.tsx'
import { useSchemaForm } from '../useSchemaForm.ts'
import { DateField } from './DateField.tsx'
import { NumberField } from './NumberField.tsx'
import { PhoneField } from './PhoneField.tsx'
import { SelectField } from './SelectField.tsx'
import { TextAreaField } from './TextAreaField.tsx'
import { TextField } from './TextField.tsx'
import { TimeField } from './TimeField.tsx'
import { TimeWindowField } from './TimeWindowField.tsx'

type User = ReturnType<typeof userEvent.setup>

const everyFieldSchema = z.object({
  name: requiredText(100),
  note: optionalText(500),
  phone: phoneNumber,
  depot: choice,
  weightKg,
  opensAt: timeOfDay,
  window: optionalTimeWindow,
  date: localDate,
})

const SAVED = 'The record is saved.'

/** A form of one field of each kind, filled in with values the schema takes, so Save sends it. */
function EveryFieldForm() {
  const form = useSchemaForm(everyFieldSchema, {
    defaultValues: {
      name: 'Ada',
      note: 'Gate 2',
      phone: '0501234567',
      depot: EXAMPLE_DEPOTS[0].value,
      weightKg: 3,
      opensAt: '08:30',
      window: { start: '10:00', end: '12:00' },
      date: '2026-11-26',
    },
  })
  const notifySaved = useNotifySaved()
  const save = useVersionedSave({
    send: (body, headers) => sendJson('PUT', EXAMPLE_PATH, body, headers),
    onSaved: () => notifySaved({ text: SAVED }),
  })
  const { control } = form

  return (
    <SchemaForm
      form={form}
      schema={everyFieldSchema}
      save={save}
      onSubmit={(body) => save.mutateAsync({ body, etag: '"3"' })}
    >
      <TextField control={control} name="name" label="Name" />
      <TextAreaField control={control} name="note" label="Note" />
      <PhoneField control={control} name="phone" label="Phone" />
      <SelectField control={control} name="depot" label="Depot" options={EXAMPLE_DEPOTS} />
      <NumberField control={control} name="weightKg" label="Weight" />
      <TimeField control={control} name="opensAt" label="Opens at" />
      <TimeWindowField control={control} name="window" legend="Window" />
      <DateField control={control} name="date" label="Date" />
      <SaveButton />
    </SchemaForm>
  )
}

/** A kind of field, by the control in it that takes the focus and the keys. */
interface FieldKind {
  readonly kind: string
  readonly control: () => HTMLElement
  /** Changes the open field as a user would. */
  readonly change: (user: User) => Promise<void>
  /** What the control shows after that change. */
  readonly changedTo: string
}

const FIELD_KINDS: readonly FieldKind[] = [
  {
    kind: 'text',
    control: () => screen.getByRole('textbox', { name: 'Name' }),
    change: (user) => user.keyboard(' L'),
    changedTo: 'Ada L',
  },
  {
    kind: 'multi-line text',
    control: () => screen.getByRole('textbox', { name: 'Note' }),
    change: (user) => user.keyboard('2'),
    changedTo: 'Gate 22',
  },
  {
    kind: 'phone',
    control: () => screen.getByRole('textbox', { name: 'Phone' }),
    change: (user) => user.keyboard('{Backspace}8'),
    changedTo: '0501234568',
  },
  {
    kind: 'choice',
    control: () => screen.getByRole('combobox', { name: 'Depot' }),
    // By keyboard, since user-event can click an option of a list that is hidden from the user.
    change: (user) => user.keyboard('{ArrowDown}{Enter}'),
    changedTo: EXAMPLE_DEPOTS[1].label,
  },
  {
    kind: 'number',
    control: () => screen.getByRole('textbox', { name: 'Weight' }),
    change: (user) => user.keyboard('5'),
    changedTo: '35',
  },
  {
    kind: "time's hours",
    control: () => screen.getByRole('spinbutton', { name: 'Opens at, hours' }),
    change: (user) => user.keyboard('{ArrowUp}'),
    changedTo: '09',
  },
  {
    kind: "time's minutes",
    control: () => screen.getByRole('spinbutton', { name: 'Opens at, minutes' }),
    change: (user) => user.keyboard('{ArrowDown}'),
    changedTo: '29',
  },
  {
    kind: "window's time",
    control: () => screen.getByRole('spinbutton', { name: 'From, hours' }),
    change: (user) => user.keyboard('{ArrowUp}'),
    changedTo: '11',
  },
  {
    kind: 'date',
    control: () => screen.getByRole('button', { name: 'Date' }),
    change: async (user) => user.click(await screen.findByLabelText('27 November 2026')),
    changedTo: '27/11/2026',
  },
]

/** What a control shows: a box's text, or the words on a button. */
function shownBy(control: HTMLElement): string | null {
  return isTextBox(control) ? control.value : control.textContent
}

function isTextBox(control: HTMLElement): control is HTMLInputElement | HTMLTextAreaElement {
  return control instanceof HTMLInputElement || control instanceof HTMLTextAreaElement
}

/** Whether a screen reader says that the control can be reached but not changed. */
function saysItIsLocked(control: HTMLElement): boolean {
  return (
    (isTextBox(control) && control.readOnly) ||
    control.getAttribute('aria-readonly') === 'true' ||
    control.getAttribute('aria-disabled') === 'true'
  )
}

const recordStored = () => new HttpResponse(null, { status: 204, headers: { ETag: '"4"' } })

const BUSY_TEXT = /The server is busy/

const coreBusy = () =>
  HttpResponse.json(
    {
      type: 'about:blank',
      title: 'Busy',
      status: 503,
      code: 'TRY_AGAIN_LATER',
      params: {},
      traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    },
    { status: 503, headers: { 'Retry-After': '2' } },
  )

/**
 * Holds the answer to the form's first save until the test gives it, and stores any later save.
 *
 * @returns what gives the held answer, and the body of each save as the core receives it
 */
function holdTheFirstSave() {
  let answerWith: (answer: Response) => void = () => undefined
  const held = new Promise<Response>((resolve) => {
    answerWith = resolve
  })
  // Lets the held answer go however the test ends, so a failure reads as itself.
  onTestFinished(() => answerWith(recordStored()))
  const bodies: unknown[] = []
  server.use(
    http.put(EXAMPLE_PATH, async ({ request }) => {
      bodies.push(await request.json())
      return bodies.length === 1 ? held : recordStored()
    }),
  )
  return { answerWith, bodies }
}

/** Waits until the save has ended, so its notice and its answer fall in no other test. */
async function waitUntilSaveEnds() {
  await screen.findByText(SAVED)
  await waitFor(() =>
    expect(screen.getByRole('button', { name: 'Save' }).getAttribute('aria-busy')).toBe('false'),
  )
}

/** Sends the form without moving the focus, and waits until its save is on its way. */
async function submitForm() {
  const button = screen.getByRole('button', { name: 'Save' })
  const form = button.closest('form')
  if (form === null) {
    throw new Error('The save button sits in no form')
  }
  fireEvent.submit(form)
  await waitFor(() => expect(button.getAttribute('aria-busy')).toBe('true'))
}

describe("a form's fields during a save", () => {
  // A date takes no typing: its own test, below, presses it.
  test.each(FIELD_KINDS.filter(({ kind }) => kind !== 'date'))(
    'GivenASaveOnItsWay_WhenAFieldIsTypedIn_ThenItsValueStays ($kind)',
    async ({ control }) => {
      const user = userEvent.setup()
      const { answerWith, bodies } = holdTheFirstSave()
      renderComponent(<EveryFieldForm />)
      await submitForm()

      await user.click(control())
      const sent = shownBy(control())
      for (const key of ['9', '{ArrowUp}', '{ArrowDown}', '{Backspace}', '{Delete}', ' ']) {
        await user.keyboard(key)
        expect(shownBy(control()), key).toBe(sent)
      }
      // A time, and a number Mantine rewrites and enters by itself, without its two dots.
      for (const pasted of ['10:45', '1.234.567']) {
        await user.paste(pasted)
        expect(shownBy(control()), pasted).toBe(sent)
      }

      // A field could show one value and hold another, so what the form holds is sent again.
      answerWith(coreBusy())
      await screen.findByText(BUSY_TEXT)
      await user.click(screen.getByRole('button', { name: 'Save' }))
      await waitUntilSaveEnds()
      expect(bodies).toHaveLength(2)
      expect(bodies[1]).toEqual(bodies[0])
    },
  )

  test('GivenASaveOnItsWay_WhenAChoiceIsPressed_ThenItsListStaysClosed', async () => {
    const user = userEvent.setup()
    const { answerWith } = holdTheFirstSave()
    renderComponent(<EveryFieldForm />)
    await submitForm()
    const depot = screen.getByRole('combobox', { name: 'Depot' })

    await user.click(depot)
    await user.keyboard('{ArrowDown}')

    expect(depot.getAttribute('aria-expanded')).toBe('false')
    answerWith(recordStored())
    await waitUntilSaveEnds()
  })

  test.each(FIELD_KINDS)(
    'GivenASaveOnItsWay_WhenAFieldHasFocus_ThenItKeepsIt ($kind)',
    async ({ control }) => {
      const { answerWith } = holdTheFirstSave()
      renderComponent(<EveryFieldForm />)
      control().focus()

      await submitForm()

      // A disabled control would drop a keyboard user's focus to the page.
      expect(control().matches(':disabled')).toBe(false)
      expect(document.activeElement).toBe(control())
      answerWith(recordStored())
      await waitUntilSaveEnds()
      expect(document.activeElement).toBe(control())
    },
  )

  test.each(FIELD_KINDS)(
    'GivenASaveOnItsWay_WhenAFieldIsReadOut_ThenItSaysItCannotBeChangedUntilTheSaveEnds ($kind)',
    async ({ control }) => {
      const { answerWith } = holdTheFirstSave()
      renderComponent(<EveryFieldForm />)
      expect(saysItIsLocked(control())).toBe(false)

      await submitForm()

      expect(saysItIsLocked(control())).toBe(true)
      answerWith(recordStored())
      await waitUntilSaveEnds()
      expect(saysItIsLocked(control())).toBe(false)
    },
  )

  test.each(FIELD_KINDS)(
    'GivenASaveThatFailed_WhenAFieldIsTypedIn_ThenItsValueChanges ($kind)',
    async ({ control, change, changedTo }) => {
      const user = userEvent.setup()
      const { answerWith } = holdTheFirstSave()
      renderComponent(<EveryFieldForm />)
      await submitForm()
      answerWith(coreBusy())
      await screen.findByText(BUSY_TEXT)

      await user.click(control())
      await change(user)

      expect(shownBy(control())).toBe(changedTo)
    },
  )

  test('GivenASaveOnItsWay_WhenADateIsPressed_ThenItsCalendarStaysClosedThenAndOnceTheSaveEnds', async () => {
    const user = userEvent.setup()
    const { answerWith } = holdTheFirstSave()
    renderComponent(<EveryFieldForm />)
    await submitForm()
    const date = screen.getByRole('button', { name: 'Date' })
    // jsdom keeps an opening calendar out of the accessibility tree: a day is found by its label.
    const dayInTheCalendar = () => screen.queryByLabelText('27 November 2026')

    await user.click(date)

    expect(date.getAttribute('aria-expanded')).toBe('false')
    expect(dayInTheCalendar()).toBeNull()
    answerWith(recordStored())
    await waitUntilSaveEnds()
    // Mantine remembers a press on a read-only date, and would open its calendar by itself here.
    expect(date.getAttribute('aria-expanded')).toBe('false')
    expect(dayInTheCalendar()).toBeNull()
  })
})
