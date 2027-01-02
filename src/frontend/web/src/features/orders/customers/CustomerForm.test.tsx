import type { Problem } from '@dispatchflow/api-client'
import { resources } from '@dispatchflow/i18n'
import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { onlineManager } from '@tanstack/react-query'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import { CustomerForm } from './CustomerForm.tsx'
import type { LikelyDuplicate } from './likelyDuplicates.ts'
import stylesheet from './LikelyDuplicatesWarning.module.css?inline'

const CUSTOMERS_PATH = '/api/v1/customers'

const CUSTOMER_ID = '0190a5e2-0000-7000-8000-000000000001'

const REQUIRED = 'This is required. Fill it in.'

type User = ReturnType<typeof userEvent.setup>

/**
 * Matches an accessible description that holds this text: a field's hint and its refusal make one
 * description together.
 */
const containing = (text: string) => (description: string) => description.includes(text)

/**
 * Records each registration the core receives, and answers each with these answers in turn, then
 * with the last one again. With none given, each succeeds.
 */
function answerRegistrations(...answers: (() => Response)[]): Request[] {
  const requests: Request[] = []
  server.use(
    http.post(CUSTOMERS_PATH, ({ request }) => {
      requests.push(request.clone())
      const answer = answers[Math.min(requests.length, answers.length) - 1] ?? customerRegistered
      return answer()
    }),
  )
  return requests
}

/** The core's answer to a registration it stored. */
function customerRegistered(): Response {
  return HttpResponse.json(
    { customerId: CUSTOMER_ID },
    {
      status: 201,
      headers: { Location: `/api/v1/customers/${CUSTOMER_ID}`, ETag: '"0"' },
    },
  )
}

/** A problem the core answers with, as `application/problem+json`. */
function problem(
  status: number,
  code: string,
  params: Problem['params'] = {},
  errors?: Problem['errors'],
): () => Response {
  const body: Problem = {
    type: 'about:blank',
    title: code,
    status,
    code,
    params,
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    ...(errors === undefined ? {} : { errors }),
  }
  return () =>
    HttpResponse.json(body, {
      status,
      headers: { 'Content-Type': 'application/problem+json' },
    })
}

/** Fills in the name, phone and address, which are all the form requires. */
async function fillInWhatIsRequired(user: User) {
  await user.type(screen.getByRole('textbox', { name: 'Customer name' }), 'Dana Levi')
  await user.type(screen.getByRole('textbox', { name: 'Phone' }), '0500012345')
  await user.type(screen.getByRole('textbox', { name: 'Address' }), 'Herzl 5, Be’er Sheva')
}

/** Types a window's two ends into the default window's boxes. */
async function typeWindow(user: User, start: string, end: string) {
  await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), start)
  await user.type(screen.getByRole('spinbutton', { name: 'To, hours' }), end)
}

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save customer' }))

describe('the customer form', () => {
  test('GivenAnEmptyName_WhenSaved_ThenTheNameFieldSaysItIsRequired', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await user.type(screen.getByRole('textbox', { name: 'Phone' }), '0500012345')
    await user.type(screen.getByRole('textbox', { name: 'Address' }), 'Herzl 5')

    await pressSave(user)

    const name = await screen.findByRole('textbox', {
      name: 'Customer name',
      description: REQUIRED,
    })
    expect(document.activeElement).toBe(name)
    expect(requests).toHaveLength(0)
  })

  test('GivenAWindowThatClosesBeforeItOpens_WhenSaved_ThenNothingIsSent', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '1200', '0800')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Default delivery window',
        description: containing(
          'The delivery window ends before it starts. Choose an end time later than the start time.',
        ),
      }),
    ).toBeDefined()
    expect(requests).toHaveLength(0)
  })

  test('GivenAValidForm_WhenSaved_ThenTheApiReceivesTheBodyAndASuccessIsShown', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('textbox', { name: 'Notes for drivers' }), 'Ring twice')
    await typeWindow(user, '0800', '1230')
    await user.type(screen.getByRole('textbox', { name: 'Default service time (min)' }), '15')

    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(requests).toHaveLength(1)
    expect(requests[0].headers.get('X-App')).toBe('web')
    expect(requests[0].headers.get('X-App-Version')).not.toBeNull()
    expect(requests[0].headers.get('If-Match')).toBeNull()
    expect(await requests[0].json()).toEqual({
      name: 'Dana Levi',
      phone: '0500012345',
      address: 'Herzl 5, Be’er Sheva',
      note: 'Ring twice',
      defaults: { window: { start: '08:00', end: '12:30' }, serviceTimeMinutes: 15 },
    })
  })

  test('GivenACustomerSaved_WhenTheFormComesBack_ThenItIsEmptyWithFocusOnTheName', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    const name = screen.getByRole('textbox', { name: 'Customer name' })
    await waitFor(() => expect(document.activeElement).toBe(name))
    expect(name).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Phone' })).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Address' })).toHaveProperty('value', '')
    // Saving the emptied form sends nothing, so a second press can't register the customer twice.
    await pressSave(user)
    expect(
      await screen.findByRole('textbox', { name: 'Customer name', description: REQUIRED }),
    ).toBeDefined()
    expect(requests).toHaveLength(1)
  })

  test('GivenOnlyWhatIsRequired_WhenSaved_ThenTheBodyLeavesOutTheNoteAndTheDefaults', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(await requests[0].json()).toEqual({
      name: 'Dana Levi',
      phone: '0500012345',
      address: 'Herzl 5, Be’er Sheva',
    })
  })

  test('GivenTheServerAnswersInvalidPhoneNumber_WhenSaved_ThenThePhoneFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answerRegistrations(problem(422, 'INVALID_PHONE_NUMBER', { field: 'phone' }))
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: 'Phone',
        description:
          'This is not a valid phone number. Enter the full number with its area code, such as 050-001-2345.',
      }),
    ).toBeDefined()
    // What was typed stays, for the dispatcher to correct.
    expect(screen.getByRole('textbox', { name: 'Customer name' })).toHaveProperty(
      'value',
      'Dana Levi',
    )
    expect(screen.queryByText('The customer is saved.')).toBeNull()
  })

  test.each([
    {
      field: 'name',
      label: 'Customer name',
      code: 'BLANK_CONTACT_NAME',
      params: { field: 'name' },
      text: 'A name is needed. Enter the name, then save again.',
    },
    {
      field: 'address',
      label: 'Address',
      code: 'TEXT_HAS_FORBIDDEN_CHARACTERS',
      params: { field: 'address', kind: 'ADDRESS' },
      text: 'This text has characters that cannot be stored. Remove any unusual characters, then save again.',
    },
    {
      field: 'note',
      label: 'Notes for drivers',
      code: 'TEXT_TOO_LONG',
      params: { field: 'note', kind: 'NOTE', maxLength: 500 },
      text: 'This text is too long. Shorten it to 500 characters or fewer.',
    },
  ])(
    'GivenTheServerRefusesThe($field)_WhenSaved_ThenItsFieldShowsTheText',
    async ({ label, code, params, text }) => {
      const user = userEvent.setup()
      // Each as the core sends it: the field, and the kind and limit only where the code names them.
      answerRegistrations(problem(422, code, params))
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)

      await pressSave(user)

      expect(
        await screen.findByRole('textbox', {
          name: label,
          description: containing(text),
        }),
      ).toBeDefined()
    },
  )

  test('GivenTheServerRefusesTheWindow_WhenSaved_ThenTheWindowShowsItsText', async () => {
    const user = userEvent.setup()
    answerRegistrations(problem(422, 'INVALID_DAILY_WINDOW', { start: '08:00', end: '12:00' }))
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '0800', '1200')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Default delivery window',
        description: containing(
          'The delivery window ends before it starts. Choose an end time later than the start time.',
        ),
      }),
    ).toBeDefined()
  })

  test('GivenTheServerRefusesTheServiceTimeByPointer_WhenSaved_ThenItsFieldShowsTheText', async () => {
    const user = userEvent.setup()
    answerRegistrations(
      problem(400, 'INVALID_REQUEST', {}, [
        { code: 'TOO_LARGE', pointer: '/defaults/serviceTimeMinutes', params: { max: 1440 } },
      ]),
    )
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '0800', '1200')
    await user.type(screen.getByRole('textbox', { name: 'Default service time (min)' }), '30')

    await pressSave(user)

    const serviceTime = await screen.findByRole('textbox', {
      name: 'Default service time (min)',
      description: containing('This is more than the largest value allowed.'),
    })
    expect(serviceTime.getAttribute('aria-invalid')).toBe('true')
  })

  test('GivenTheServerIsBusy_WhenSaved_ThenTheSummarySaysSoAndTheValuesStay', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(problem(503, 'TRY_AGAIN_LATER'), customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(
      within(summary).getByText('The server is busy and could not finish this just now.', {
        exact: false,
      }),
    ).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'Address' })).toHaveProperty(
      'value',
      'Herzl 5, Be’er Sheva',
    )
    await user.click(within(summary).getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(requests).toHaveLength(2)
  })

  test('GivenAServiceTimeWithNoWindow_WhenSaved_ThenNothingIsSentAndTheFormAsksForTheWindow', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('textbox', { name: 'Default service time (min)' }), '10')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Default delivery window',
        description: containing(
          "A service time needs a delivery window. Fill in the window's two times, or leave the service time empty.",
        ),
      }),
    ).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('spinbutton', { name: 'From, hours' }))
    expect(requests).toHaveLength(0)
  })

  test('GivenOnlyTheHoursOfAWindow_WhenSaved_ThenNothingIsSentAndTheWindowIsRefused', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '08', '12')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Default delivery window',
        description: containing('This is not in the expected form.'),
      }),
    ).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('spinbutton', { name: 'From, hours' }))
    expect(requests).toHaveLength(0)
  })

  // Fast typing presses the next key before it lets go of the last one, whose release then lands
  // elsewhere.
  test.each([
    { next: 'Tab, then Save', keys: '{8>}{Tab}{/8}', pressesSave: true },
    { next: 'Enter', keys: '{8>}{Enter}{/8}', pressesSave: false },
    { next: 'Save', keys: '{8>}', pressesSave: true },
  ])(
    'GivenHoursStillHeldDownAt($next)_WhenSaved_ThenNothingIsSentAndTheWindowIsRefused',
    async ({ keys, pressesSave }) => {
      const user = userEvent.setup()
      const requests = answerRegistrations(customerRegistered)
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)
      await user.click(screen.getByRole('spinbutton', { name: 'From, hours' }))

      await user.keyboard(keys)
      if (pressesSave) {
        await pressSave(user)
      }

      expect(
        await screen.findByRole('group', {
          name: 'Default delivery window',
          description: containing('The window has only one of its two times.'),
        }),
      ).toBeDefined()
      expect(requests).toHaveLength(0)
    },
  )

  test('GivenAWindowRefusedForItsHoursAlone_WhenTheyAreDeleted_ThenTheRefusalGoesAtOnce', async () => {
    const user = userEvent.setup()
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    const hours = screen.getByRole('spinbutton', { name: 'From, hours' })
    await user.type(hours, '08')
    await pressSave(user)
    await screen.findByText(/only one of its two times/)

    await user.type(hours, '{Backspace}')

    // Focus is still in the box: the refusal does not wait for the dispatcher to leave it.
    await waitFor(() => expect(screen.queryByText(/only one of its two times/)).toBeNull())
    expect(document.activeElement).toBe(hours)
  })

  test('GivenAFilledWindowWhoseMinutesAreDeleted_WhenSaved_ThenNothingIsSentAndTheWindowIsRefused', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '0800', '1230')
    await user.type(screen.getByRole('spinbutton', { name: 'From, minutes' }), '{Backspace}')
    await user.type(screen.getByRole('spinbutton', { name: 'To, minutes' }), '{Backspace}')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Default delivery window',
        description: containing('This is not in the expected form.'),
      }),
    ).toBeDefined()
    expect(requests).toHaveLength(0)
  })

  test('GivenAPastedWindowEmptiedByHoldingBackspace_WhenSaved_ThenTheCustomerIsSavedWithoutAWindow', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    for (const [end, time] of [
      ['From', '08:30'],
      ['To', '12:30'],
    ]) {
      await user.click(screen.getByRole('spinbutton', { name: `${end}, hours` }))
      await user.paste(time)
      await user.click(screen.getByRole('spinbutton', { name: `${end}, minutes` }))
      // Empties the minutes, moves to the hours, and empties them, before the key is let go.
      await user.keyboard('{Backspace>3/}')
    }

    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).not.toHaveProperty('defaults')
  })

  test('GivenHoursTypedThenEmptied_WhenSaved_ThenTheCustomerIsSavedWithoutAWindow', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    const hours = screen.getByRole('spinbutton', { name: 'From, hours' })
    await user.type(hours, '08')
    await user.type(hours, '{Backspace}')

    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).not.toHaveProperty('defaults')
  })

  test('GivenNoAnswerCame_WhenSaved_ThenTheFormSaysItMayBeStoredAndOffersNoTryAgain', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(() => HttpResponse.error())
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('this may already be saved')
    expect(summary.textContent).toContain('Saving again may store it twice.')
    expect(within(summary).queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(requests).toHaveLength(1)
    expect(screen.getByRole('textbox', { name: 'Customer name' })).toHaveProperty(
      'value',
      'Dana Levi',
    )
  })

  test('GivenTheServerBroke_WhenSaved_ThenTheFormSaysItMayBeStoredAndNeverToReload', async () => {
    const user = userEvent.setup()
    answerRegistrations(problem(500, 'UNEXPECTED_ERROR'))
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('Saving again may store it twice.')
    expect(summary.textContent).not.toContain('Reload')
  })

  test('GivenTheBrowserOffline_WhenSaved_ThenTheFormSaysNoAnswerCame', async () => {
    const user = userEvent.setup()
    answerRegistrations(() => HttpResponse.error())
    onlineManager.setOnline(false)
    try {
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)
      await pressSave(user)

      const summary = await screen.findByRole('alert')
      expect(summary.textContent).toContain('No answer came from the server')
    } finally {
      onlineManager.setOnline(true)
    }
  })

  test('GivenAServiceTimeRefusedForItsWindow_WhenTheServiceTimeIsEmptied_ThenTheRefusalGoes', async () => {
    const user = userEvent.setup()
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    const serviceTime = screen.getByRole('textbox', { name: 'Default service time (min)' })
    await user.type(serviceTime, '10')
    await pressSave(user)
    await screen.findByText(/A service time needs a delivery window/)

    await user.clear(serviceTime)

    await waitFor(() =>
      expect(screen.queryByText(/A service time needs a delivery window/)).toBeNull(),
    )
  })

  test('GivenACustomerSavedWithEveryField_WhenTheNextIsSavedWithOnlyWhatIsRequired_ThenNothingOfTheFirstIsSent', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('textbox', { name: 'Notes for drivers' }), 'Ring twice')
    await typeWindow(user, '0800', '1230')
    await user.type(screen.getByRole('textbox', { name: 'Default service time (min)' }), '15')
    await pressSave(user)
    const name = screen.getByRole('textbox', { name: 'Customer name' })
    await waitFor(() => expect(name).toHaveProperty('value', ''))

    await fillInWhatIsRequired(user)
    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(2))
    await waitFor(() => expect(document.activeElement).toBe(name))
    expect(await requests[1].json()).toEqual({
      name: 'Dana Levi',
      phone: '0500012345',
      address: 'Herzl 5, Be’er Sheva',
    })
  })

  test('GivenACustomerSaved_WhenTheFormStartsAgain_ThenTheirDetailsAreNoLongerInMemory', async () => {
    const user = userEvent.setup()
    answerRegistrations(customerRegistered)
    const { queryClient } = renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenAWindowAlone_WhenSaved_ThenTheDefaultsCarryOnlyTheWindow', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await typeWindow(user, '0800', '1230')

    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toHaveProperty('defaults', {
      window: { start: '08:00', end: '12:30' },
    })
  })

  test('GivenTheEmptyForm_WhenRendered_ThenItsHintsDescribeTheirFieldsAndTheRequiredOnesAreMarked', () => {
    renderComponent(<CustomerForm />)

    expect(
      screen.getByRole('textbox', {
        name: 'Notes for drivers',
        description: 'Drivers see these at every stop for this customer.',
      }),
    ).toBeDefined()
    expect(
      screen.getByRole('group', {
        name: 'Default delivery window',
        description: "Leave both times empty to use the company's default window.",
      }),
    ).toBeDefined()
    expect(
      screen.getByRole('textbox', {
        name: 'Default service time (min)',
        description: "Only with a window. If it's empty, each order needs its own service time.",
      }),
    ).toBeDefined()
    for (const name of ['Customer name', 'Phone', 'Address']) {
      expect(screen.getByRole('textbox', { name })).toHaveProperty('required', true)
    }
  })

  test('GivenAnEmptyForm_WhenSaved_ThenTheNamePhoneAndAddressEachSayTheyAreRequired', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)

    await pressSave(user)

    for (const name of ['Customer name', 'Phone', 'Address']) {
      expect(await screen.findByRole('textbox', { name, description: REQUIRED })).toBeDefined()
    }
    expect(requests).toHaveLength(0)
  })

  test('GivenAPhoneTheServerRefused_WhenCorrectedAndSaved_ThenTheNewPhoneIsSentAndTheRefusalGoes', async () => {
    const user = userEvent.setup()
    const requests = answerRegistrations(
      problem(422, 'INVALID_PHONE_NUMBER', { field: 'phone' }),
      customerRegistered,
    )
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await screen.findByText(/not a valid phone number/)

    const phone = screen.getByRole('textbox', { name: 'Phone' })
    await user.clear(phone)
    await user.type(phone, '0500012346')
    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(await requests[1].json()).toMatchObject({ name: 'Dana Levi', phone: '0500012346' })
    expect(screen.queryByText(/not a valid phone number/)).toBeNull()
  })

  test('GivenHebrew_WhenTheFormRenders_ThenItIsRightToLeft', async () => {
    renderComponent(<CustomerForm />, { language: 'he' })

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('textbox', { name: 'שם הלקוח' })).toBeDefined()
    expect(screen.getByRole('group', { name: 'חלון זמן ברירת מחדל' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'שמירת הלקוח' })).toBeDefined()
    // The phone reads left to right in a right-to-left form, so its plus sign stays in front.
    expect(
      screen.getByRole('textbox', { name: 'טלפון' }).closest('[dir]')?.getAttribute('dir'),
    ).toBe('ltr')

    await userEvent.setup().click(screen.getByRole('button', { name: 'שמירת הלקוח' }))
    expect(
      await screen.findByRole('textbox', {
        name: 'שם הלקוח',
        description: 'זהו שדה חובה. יש למלא אותו.',
      }),
    ).toBeDefined()
  })

  test('GivenEveryCodeRegisterCustomerRefusesWith_WhenLookedUp_ThenEachHasTextAndANextStepInBothLanguages', () => {
    const codes = codesInOperationTable('registerCustomer', '422')

    expect(codes).toContain('INVALID_PHONE_NUMBER')
    for (const code of [...codes, 'SERVICE_TIME_NEEDS_WINDOW']) {
      expect(isProblemCode(code), code).toBe(true)
      if (isProblemCode(code)) {
        for (const language of ['en', 'he'] as const) {
          const { text, nextStep } = resources[language].problems.codes[code]
          expect(text, `${language} ${code}`).not.toBe('')
          expect(nextStep, `${language} ${code}`).not.toBe('')
        }
      }
    }
  })
})

const CHECK_PATH = '/api/v1/customers/likely-duplicates'

/** An active customer with the phone the form fills in, at another address. */
const SAME_PHONE: LikelyDuplicate = {
  customer: {
    customerId: '0190a5e2-0000-7000-8000-000000000002',
    name: 'משה כהן',
    phone: '+972500012345',
    address: 'Herzl 7, Be’er Sheva',
    retired: false,
  },
  samePhone: true,
  sameAddress: false,
}

/**
 * Records each duplicate check the core receives, and answers each with these answers in turn, then
 * with the last one again. With none given, each finds nobody.
 */
function answerChecks(...answers: (() => Response | Promise<Response>)[]): Request[] {
  const requests: Request[] = []
  server.use(
    http.post(CHECK_PATH, ({ request }) => {
      requests.push(request.clone())
      const answer = answers[Math.min(requests.length, answers.length) - 1] ?? none
      return answer()
    }),
  )
  return requests
}

/** The core's answer to a check, finding these customers. */
function duplicatesFound(...duplicates: LikelyDuplicate[]): () => Response {
  return () => HttpResponse.json({ duplicates })
}

const none = duplicatesFound()

/** An answer the core gives only once the test releases it. */
function heldAnswer(answer: () => Response) {
  let releaseAnswer = () => undefined as void
  const released = new Promise<void>((resolve) => {
    releaseAnswer = resolve
  })
  return {
    answer: async () => {
      await released
      return answer()
    },
    release: () => releaseAnswer(),
  }
}

const WARNING = 'This customer may already exist'

const pressSaveAnyway = async (user: User) =>
  user.click(await screen.findByRole('button', { name: 'Save anyway' }))

/** Types another phone in place of the one the form holds. */
async function correctThePhone(user: User) {
  const phone = screen.getByRole('textbox', { name: 'Phone' })
  await user.clear(phone)
  await user.type(phone, '0500012399')
}

/** The warning's rows, each as its cells' text. */
async function warningRows(caption = 'Customers it may duplicate'): Promise<string[][]> {
  const table = await screen.findByRole('table', { name: caption })
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((row) =>
      within(row)
        .getAllByRole('cell')
        .map((cell) => cell.textContent ?? ''),
    )
}

/** An active customer at the address the form fills in, with another phone. */
const SAME_ADDRESS: LikelyDuplicate = {
  customer: {
    customerId: '0190a5e2-0000-7000-8000-000000000003',
    name: 'רות לוי',
    phone: '+972500054321',
    address: 'Herzl 5, Be’er Sheva',
    retired: false,
  },
  samePhone: false,
  sameAddress: true,
}

/** Fills in the form and presses Save, which warns of these customers; later checks find none. */
async function showDuplicateWarning(user: User, ...duplicates: LikelyDuplicate[]) {
  const checks = answerChecks(duplicatesFound(...duplicates), none)
  const { queryClient } = renderComponent(<CustomerForm />)
  await fillInWhatIsRequired(user)
  await pressSave(user)
  await screen.findByRole('region', { name: WARNING })
  return { checks, queryClient }
}

describe('the likely-duplicate warning', () => {
  test('GivenNoLikelyDuplicate_WhenSaved_ThenTheCustomerIsRegisteredAtOnce', async () => {
    const user = userEvent.setup()
    const checks = answerChecks(none)
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(checks).toHaveLength(1)
    // The phone and the address travel in the body, never in the URL (ADR-223).
    expect(new URL(checks[0].url).search).toBe('')
    expect(await checks[0].json()).toEqual({ phone: '0500012345', address: 'Herzl 5, Be’er Sheva' })
    expect(registrations).toHaveLength(1)
  })

  test('GivenACustomerWithTheSamePhone_WhenSaved_ThenTheWarningListsItAndNothingIsRegistered', async () => {
    const user = userEvent.setup()
    answerChecks(duplicatesFound(SAME_PHONE))
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const warning = await screen.findByRole('region', { name: 'This customer may already exist' })
    expect(await warningRows()).toEqual([
      ['משה כהן', '050-001-2345', 'Herzl 7, Be’er Sheva', 'Same phone'],
    ])
    // A keyboard or screen-reader user meets the warning first, and hears what to do about it.
    await waitFor(() => expect(document.activeElement).toBe(warning))
    expect(
      screen.getByRole('region', {
        description:
          'Another customer has the same phone or address. If it is the same customer, do not save it again: use the existing one. If it is a new customer, press Save anyway.',
      }),
    ).toBe(warning)
    expect(screen.getByRole('button', { name: 'Save anyway' })).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Save customer' })).toBeNull()
    expect(registrations).toHaveLength(0)
    expect(screen.queryByText('The customer is saved.')).toBeNull()
  })

  test('GivenTheWarning_WhenSaveAnywayIsPressed_ThenTheCustomerIsRegistered', async () => {
    const user = userEvent.setup()
    const checks = answerChecks(duplicatesFound(SAME_PHONE))
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Save anyway' }))

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    // Save anyway saves as typed, without checking again.
    expect(checks).toHaveLength(1)
    expect(registrations).toHaveLength(1)
    expect(screen.queryByRole('region', { name: 'This customer may already exist' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Save customer' })).toBeDefined()
  })

  test('GivenTheWarning_WhenTheSecondClickOfADoubleClickLandsOnSaveAnyway_ThenOnlyASeparatePressSaves', async () => {
    const user = userEvent.setup()
    const checks = answerChecks(duplicatesFound(SAME_PHONE))
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    const button = await screen.findByRole('button', { name: 'Save anyway' })

    // The browser counts the clicks of a double click in `detail`.
    fireEvent.click(button, { detail: 2 })

    await waitFor(() => expect(button.getAttribute('aria-busy')).toBe('false'))
    expect(registrations).toHaveLength(0)
    expect(screen.getByRole('region', { name: WARNING })).toBeDefined()
    await pressSaveAnyway(user)
    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(checks).toHaveLength(1)
    expect(registrations).toHaveLength(1)
  })

  test('GivenTheWarning_WhenThePhoneChanges_ThenTheWarningGoesAndSaveChecksAgain', async () => {
    const user = userEvent.setup()
    const checks = answerChecks(duplicatesFound(SAME_PHONE), none)
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await screen.findByRole('region', { name: 'This customer may already exist' })

    const phone = screen.getByRole('textbox', { name: 'Phone' })
    await user.clear(phone)
    await user.type(phone, '0500012399')

    expect(screen.queryByRole('region', { name: 'This customer may already exist' })).toBeNull()
    await pressSave(user)
    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(checks).toHaveLength(2)
    expect(await checks[1].json()).toEqual({ phone: '0500012399', address: 'Herzl 5, Be’er Sheva' })
    expect(registrations).toHaveLength(1)
  })

  test.each([
    { field: 'Phone', value: '0500012399' },
    { field: 'Address', value: 'Herzl 9, Be’er Sheva' },
  ])(
    'GivenTheWarning_WhenThe($field)ChangesAndSaveAnywayIsPressedAtOnce_ThenItChecksAgain',
    async ({ field, value }) => {
      const user = userEvent.setup()
      const checks = answerChecks(duplicatesFound(SAME_PHONE))
      const registrations = answerRegistrations(customerRegistered)
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)
      await pressSave(user)
      const button = await screen.findByRole('button', { name: 'Save anyway' })

      // With nothing between the two, as when a busy browser catches up with the keys: the warning
      // has not left the screen yet.
      fireEvent.change(screen.getByRole('textbox', { name: field }), { target: { value } })
      fireEvent.click(button)

      await waitFor(() => expect(checks).toHaveLength(2))
      expect(await screen.findByRole('button', { name: 'Save anyway' })).toBeDefined()
      expect(registrations).toHaveLength(0)
    },
  )

  test('GivenTheCheckFails_WhenSaved_ThenNothingIsRegisteredAndTheFailureShows', async () => {
    const user = userEvent.setup()
    const checks = answerChecks(problem(500, 'UNEXPECTED_ERROR'), none)
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(registrations).toHaveLength(0)
    // The check stored nothing, so its failure says nothing of a customer that may be stored,
    // and offers to try again.
    expect(within(summary).queryByText(/may already be saved/)).toBeNull()
    await user.click(within(summary).getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(checks).toHaveLength(2)
    expect(registrations).toHaveLength(1)
  })

  test('GivenASaveThatFailed_WhenTheNextSaveFindsADuplicate_ThenOnlyTheWarningShows', async () => {
    const user = userEvent.setup()
    const held = heldAnswer(duplicatesFound(SAME_PHONE))
    const checks = answerChecks(none, held.answer)
    answerRegistrations(problem(500, 'UNEXPECTED_ERROR'))
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await screen.findByText(/may already be saved/)

    await pressSave(user)

    await waitFor(() => expect(checks).toHaveLength(2))
    expect(screen.queryByRole('alert')).toBeNull()
    held.release()
    expect(await screen.findByRole('region', { name: WARNING })).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenARefusedPhoneCorrectedAndACheckThatFailed_WhenTriedAgain_ThenTheOldRefusalStaysAway', async () => {
    const user = userEvent.setup()
    const held = heldAnswer(duplicatesFound(SAME_PHONE))
    const checks = answerChecks(none, problem(503, 'TRY_AGAIN_LATER'), held.answer)
    answerRegistrations(problem(422, 'INVALID_PHONE_NUMBER', { field: 'phone' }))
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await screen.findByText(/not a valid phone number/)
    await correctThePhone(user)
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    await waitFor(() => expect(checks).toHaveLength(3))
    expect(screen.queryByText(/not a valid phone number/)).toBeNull()
    expect(screen.queryByRole('alert')).toBeNull()
    held.release()
    expect(await screen.findByRole('region', { name: WARNING })).toBeDefined()
    expect(screen.queryByText(/not a valid phone number/)).toBeNull()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenNeitherTheSaveNorTheNextCheckAnswered_WhenThePhoneIsTyped_ThenTheFocusStaysInIt', async () => {
    const user = userEvent.setup()
    answerChecks(none, () => HttpResponse.error())
    answerRegistrations(() => HttpResponse.error())
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await screen.findByText(/may already be saved/)
    await pressSave(user)
    await screen.findByRole('button', { name: 'Try again' })

    await correctThePhone(user)

    const phone = screen.getByRole('textbox', { name: 'Phone' })
    expect(document.activeElement).toBe(phone)
    expect(phone).toHaveProperty('value', '0500012399')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test.each([
    { failure: 'the core failed', answer: problem(500, 'UNEXPECTED_ERROR') },
    { failure: 'no answer came', answer: () => HttpResponse.error() },
  ])(
    'GivenASaveAnywayThatMayHaveStoredTheCustomer($failure)_WhenSavedAgain_ThenItChecksAgain',
    async ({ answer }) => {
      const user = userEvent.setup()
      const checks = answerChecks(duplicatesFound(SAME_PHONE))
      const registrations = answerRegistrations(answer)
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)
      await pressSave(user)
      await pressSaveAnyway(user)
      await screen.findByText(/may already be saved/)

      await pressSave(user)

      expect(await screen.findByRole('region', { name: WARNING })).toBeDefined()
      expect(checks).toHaveLength(2)
      expect(registrations).toHaveLength(1)
    },
  )

  test.each([
    { refusal: 'refused', answer: problem(422, 'INVALID_PHONE_NUMBER', { field: 'phone' }) },
    { refusal: 'busy', answer: problem(503, 'TRY_AGAIN_LATER') },
  ])(
    'GivenASaveAnywayThatStoredNothing($refusal)_WhenSavedAnywayAgain_ThenItRegistersWithoutAnotherCheck',
    async ({ answer }) => {
      const user = userEvent.setup()
      const checks = answerChecks(duplicatesFound(SAME_PHONE))
      const registrations = answerRegistrations(answer, customerRegistered)
      renderComponent(<CustomerForm />)
      await fillInWhatIsRequired(user)
      await pressSave(user)
      await pressSaveAnyway(user)
      await screen.findByRole('alert')

      await pressSaveAnyway(user)

      expect(await screen.findByText('The customer is saved.')).toBeDefined()
      expect(checks).toHaveLength(1)
      expect(registrations).toHaveLength(2)
    },
  )

  test.each([
    { outcome: 'finds no one', answer: none },
    { outcome: 'finds a duplicate', answer: duplicatesFound(SAME_PHONE) },
    { outcome: 'fails', answer: problem(500, 'UNEXPECTED_ERROR') },
  ])(
    'GivenTheFormLeftDuringTheCheck_WhenTheCheck($outcome)_ThenNothingIsRegisteredAndANoticeSaysSo',
    async ({ answer }) => {
      const user = userEvent.setup()
      const held = heldAnswer(answer)
      const checks = answerChecks(held.answer)
      const registrations = answerRegistrations(problem(500, 'UNEXPECTED_ERROR'))
      const { queryClient } = renderApp({ path: '/customers/new' })
      await screen.findByRole('textbox', { name: 'Customer name' })
      await fillInWhatIsRequired(user)
      await pressSave(user)
      await waitFor(() => expect(checks).toHaveLength(1))
      await user.click(screen.getByRole('link', { name: 'All customers' }))
      await screen.findByRole('heading', { level: 1, name: 'All customers' })

      held.release()

      expect(
        await screen.findByText(
          'The new customer was not saved, because the page was left before the save finished. Enter the details again.',
        ),
      ).toBeDefined()
      // The phone and the address are personal data, which leave the memory with the form.
      await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
      expect(registrations).toHaveLength(0)
    },
  )

  test('GivenManyLikelyDuplicates_WhenLaidOut_ThenTheListScrollsAndTheButtonBelowHasItsRoom', () => {
    // jsdom lays nothing out, so the test reads the stylesheet: the browser scrolls to the warning
    // as it takes the focus, and only this room brings Save anyway, under it, into sight as well.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    const room =
      /warning[\w-]*\s*>\s*section\s*\{[^}]*scroll-margin-block-end\s*:\s*([\d.]+)rem/.exec(rules)
    const listHeight = /list[\w-]*\s*\{[^}]*max-block-size\s*:\s*([\d.]+)rem/.exec(rules)
    // The button and the gap above it take 3.25rem.
    expect(Number(room?.[1])).toBeGreaterThan(3.25)
    expect(Number(listHeight?.[1])).toBeLessThanOrEqual(16)
  })

  test('GivenTheWarning_WhenTheAddressChanges_ThenTheWarningGoesAndSaveChecksAgain', async () => {
    const user = userEvent.setup()
    const registrations = answerRegistrations(customerRegistered)
    const { checks } = await showDuplicateWarning(user, SAME_PHONE)

    await user.type(screen.getByRole('textbox', { name: 'Address' }), ' 2')

    expect(screen.queryByRole('region', { name: WARNING })).toBeNull()
    await pressSave(user)
    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(await checks[1].json()).toEqual({
      phone: '0500012345',
      address: 'Herzl 5, Be’er Sheva 2',
    })
    expect(registrations).toHaveLength(1)
  })

  test('GivenTwoLikelyDuplicates_WhenSaved_ThenTheWarningListsBothAndWhatEachShares', async () => {
    const user = userEvent.setup()
    await showDuplicateWarning(user, SAME_PHONE, SAME_ADDRESS)

    expect(await warningRows()).toEqual([
      ['משה כהן', '050-001-2345', 'Herzl 7, Be’er Sheva', 'Same phone'],
      ['רות לוי', '050-005-4321', 'Herzl 5, Be’er Sheva', 'Same address'],
    ])
    // Hebrew and Latin mix in these, so each is isolated (NFR-136).
    const table = within(screen.getByRole('table'))
    for (const text of ['משה כהן', '050-001-2345', 'Herzl 7, Be’er Sheva']) {
      expect(table.getByText(text).tagName, text).toBe('BDI')
    }
  })

  test('GivenSaveAnywayWasRefused_WhenTheNameIsCorrected_ThenTheWarningStaysAndNothingIsCheckedAgain', async () => {
    const user = userEvent.setup()
    const registrations = answerRegistrations(
      problem(422, 'BLANK_CONTACT_NAME', { field: 'name' }),
      customerRegistered,
    )
    const { checks } = await showDuplicateWarning(user, SAME_PHONE)
    await user.click(screen.getByRole('button', { name: 'Save anyway' }))
    const name = await screen.findByRole('textbox', {
      name: 'Customer name',
      description: containing('A name is needed.'),
    })
    expect(screen.getByRole('region', { name: WARNING })).toBeDefined()

    await user.type(name, 'x')
    await user.click(screen.getByRole('button', { name: 'Save anyway' }))

    expect(await screen.findByText('The customer is saved.')).toBeDefined()
    expect(checks).toHaveLength(1)
    expect(registrations).toHaveLength(2)
  })

  test('GivenTheWarning_WhenThePhoneChanges_ThenTheCustomersFoundAreNoLongerInMemory', async () => {
    const user = userEvent.setup()
    const { queryClient } = await showDuplicateWarning(user, SAME_PHONE)

    await user.type(screen.getByRole('textbox', { name: 'Phone' }), '9')

    await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenTheCheckRefusesThePhone_WhenSaved_ThenThePhoneFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answerChecks(problem(422, 'INVALID_PHONE_NUMBER', { field: 'phone' }))
    const registrations = answerRegistrations(customerRegistered)
    renderComponent(<CustomerForm />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: 'Phone',
        description:
          'This is not a valid phone number. Enter the full number with its area code, such as 050-001-2345.',
      }),
    ).toBeDefined()
    expect(registrations).toHaveLength(0)
  })

  test('GivenTheWarningInHebrew_WhenItShows_ThenItIsInHebrewAndRightToLeft', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    const user = userEvent.setup()
    answerChecks(duplicatesFound({ ...SAME_PHONE, sameAddress: true }))
    answerRegistrations(customerRegistered)
    renderApp({ path: '/customers/new' })
    await user.type(await screen.findByRole('textbox', { name: 'שם הלקוח' }), 'דנה לוי')
    await user.type(screen.getByRole('textbox', { name: 'טלפון' }), '0500012345')
    await user.type(screen.getByRole('textbox', { name: 'כתובת' }), 'הרצל 7, באר שבע')

    await user.click(screen.getByRole('button', { name: 'שמירת הלקוח' }))

    expect(await screen.findByRole('region', { name: 'ייתכן שהלקוח כבר קיים' })).toBeDefined()
    expect((await warningRows('לקוחות קיימים דומים'))[0][3]).toBe('אותו טלפון ואותה כתובת')
    expect(screen.getByRole('button', { name: 'שמירה בכל זאת' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
  })

  test('GivenEveryCodeTheCheckRefusesWith_WhenLookedUp_ThenEachHasTextAndANextStepInBothLanguages', () => {
    const codes = codesInOperationTable('findLikelyDuplicateCustomers', '422')

    expect(codes).toContain('INVALID_PHONE_NUMBER')
    for (const code of codes) {
      expect(isProblemCode(code), code).toBe(true)
      if (isProblemCode(code)) {
        for (const language of ['en', 'he'] as const) {
          const { text, nextStep } = resources[language].problems.codes[code]
          expect(text, `${language} ${code}`).not.toBe('')
          expect(nextStep, `${language} ${code}`).not.toBe('')
        }
      }
    }
  })
})

describe('the new customer page', () => {
  test('GivenTheMenu_WhenCustomersThenNewCustomerIsFollowed_ThenTheFormOpens', async () => {
    const user = userEvent.setup()
    renderApp({ path: '/plans' })
    const menu = await screen.findByRole('navigation', { name: 'Main' })

    await user.click(within(menu).getByRole('link', { name: 'Customers' }))
    const pages = await screen.findByRole('navigation', { name: 'Pages of Customers' })
    await user.click(within(pages).getByRole('link', { name: 'New customer' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'New customer' })).toBeDefined()
    expect(screen.getByText('Customers › New customer')).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'Customer name' })).toBeDefined()
    expect(document.title).toBe('New customer · DispatchFlow')
  })

  test.each([
    {
      language: 'en',
      title: 'New customer',
      path: 'Customers › New customer',
      pagesOf: 'Pages of Customers',
    },
    { language: 'he', title: 'לקוח חדש', path: 'לקוחות › לקוח חדש', pagesOf: 'הדפים של לקוחות' },
  ] as const)(
    'GivenTheAppIn($language)_WhenTheFormOpens_ThenItsHeadingPathAndMenuAreInThatLanguage',
    async ({ language, title, path, pagesOf }) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
      renderApp({ path: '/customers/new' })

      expect(await screen.findByRole('heading', { level: 1, name: title })).toBeDefined()
      expect(screen.getByText(path)).toBeDefined()
      expect(document.documentElement.dir).toBe(language === 'he' ? 'rtl' : 'ltr')
      const pages = screen.getByRole('navigation', { name: pagesOf })
      expect(within(pages).getByRole('link', { current: 'page' }).textContent).toBe(title)
    },
  )
})
