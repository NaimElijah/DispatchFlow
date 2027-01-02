import type { Problem } from '@dispatchflow/api-client'
import { resources } from '@dispatchflow/i18n'
import { focusManager, onlineManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { isDeliveryDate } from '../../../lib/deliveryDate.ts'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import type { CustomerSummary } from '../customers/searchCustomers.ts'
import { OrderForm } from './OrderForm.tsx'

const ORDERS_PATH = '/api/v1/orders'

const SEARCH_PATH = '/api/v1/customers/search'

const ORDER_ID = '0190a5e2-0000-7000-8000-0000000000aa'

const DANA: CustomerSummary = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  phone: '+972500012345',
  address: 'Herzl 5, Be’er Sheva',
  retired: false,
}

/** Today in Israel, as `renderApp`'s clock has it: tomorrow, the form's first date, is the 26th. */
const TODAY = (() => {
  const date = '2026-11-25'
  if (!isDeliveryDate(date)) {
    throw new Error(`The test's own date ${date} is not one`)
  }
  return date
})()

const TOMORROW = '2026-11-26'

const REQUIRED = 'This is required. Fill it in.'

const SAVED = 'The order is saved. The customer and date stay for the next order.'

type User = ReturnType<typeof userEvent.setup>

/**
 * Matches an accessible description that holds this text: a field's hint and its refusal make one
 * description together.
 */
const containing = (text: string) => (description: string) => description.includes(text)

/** Lists Dana for every search. */
function answerSearchesWithDana() {
  server.use(http.post(SEARCH_PATH, () => HttpResponse.json({ customers: [DANA], more: false })))
}

/**
 * Records each order the core receives, and answers with these answers in turn, then with the last
 * one again. With none given, it stores each order.
 */
function answerOrders(...answers: (() => Response)[]): Request[] {
  answerSearchesWithDana()
  const requests: Request[] = []
  server.use(
    http.post(ORDERS_PATH, ({ request }) => {
      requests.push(request.clone())
      const answer = answers[Math.min(requests.length, answers.length) - 1] ?? orderPlaced
      return answer()
    }),
  )
  return requests
}

/** The core's answer to an order it stored. */
function orderPlaced(): Response {
  return HttpResponse.json(
    { orderId: ORDER_ID },
    { status: 201, headers: { Location: `/api/v1/orders/${ORDER_ID}`, ETag: '"0"' } },
  )
}

/** A problem the core answers with, as `application/problem+json`. */
function problem(status: number, code: string, params: Problem['params'] = {}): () => Response {
  const body: Problem = {
    type: 'about:blank',
    title: code,
    status,
    code,
    params,
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
  }
  return () =>
    HttpResponse.json(body, {
      status,
      headers: { 'Content-Type': 'application/problem+json' },
    })
}

const customerBox = () => screen.getByRole('combobox', { name: 'Customer' })
const weightBox = () => screen.getByRole('textbox', { name: /^Weight/ })
const volumeBox = () => screen.getByRole('textbox', { name: /^Volume/ })

/** Finds Dana by her name and chooses her. */
async function chooseDana(user: User) {
  await user.type(customerBox(), 'Dana')
  await user.click(await screen.findByText('Dana Levi'))
}

/** Fills in every field but the customer, the date, the weight and the volume. */
async function fillInWhatIsOptional(user: User) {
  await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')
  await user.type(screen.getByRole('spinbutton', { name: 'To, hours' }), '1230')
  await user.type(screen.getByRole('textbox', { name: /^Service time/ }), '15')
  const priority = screen.getByRole('textbox', { name: 'Priority' })
  await user.clear(priority)
  await user.type(priority, '1')
  await user.type(screen.getByRole('textbox', { name: 'Order reference' }), 'SO-1042')
  await user.type(screen.getByRole('textbox', { name: 'Note for the driver' }), 'Gate 2')
  await user.type(screen.getByRole('textbox', { name: "Recipient's name" }), 'Noa Cohen')
  await user.type(screen.getByRole('textbox', { name: "Recipient's phone" }), '0500012346')
  await user.type(screen.getByRole('textbox', { name: 'Floor' }), '3')
  await user.type(screen.getByRole('textbox', { name: 'Apartment' }), '12')
  await user.type(screen.getByRole('textbox', { name: 'Entrance code' }), '1234')
}

/** Chooses the customer and fills in the weight and volume, which is all the form requires. */
async function fillInWhatIsRequired(user: User, kilograms = '12.5', litres = '40') {
  await chooseDana(user)
  await user.type(weightBox(), kilograms)
  await user.type(volumeBox(), litres)
}

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save order' }))

describe('the order form', () => {
  test('GivenNoWindow_WhenSaved_ThenTheBodySendsNoWindow', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(requests[0].headers.get('X-App')).toBe('web')
    expect(requests[0].headers.get('If-Match')).toBeNull()
    expect(await requests[0].json()).toEqual({
      customerId: DANA.customerId,
      date: TOMORROW,
      weight: 12.5,
      volume: 40,
      priority: 3,
    })
  })

  test('GivenEveryField_WhenSaved_ThenTheBodyCarriesEach', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await fillInWhatIsOptional(user)

    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toEqual({
      customerId: DANA.customerId,
      date: TOMORROW,
      window: { start: '08:00', end: '12:30' },
      weight: 12.5,
      volume: 40,
      serviceTimeMinutes: 15,
      priority: 1,
      reference: 'SO-1042',
      note: 'Gate 2',
      recipientName: 'Noa Cohen',
      recipientPhone: '0500012346',
      floor: '3',
      apartment: '12',
      entranceCode: '1234',
    })
  })

  test('GivenOnlyAWindowStart_WhenSaved_ThenNothingIsSentAndTheWindowSaysBothOrNeither', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('The window has only one of its two times.'),
      }),
    ).toBeDefined()
    expect(requests).toHaveLength(0)
  })

  test('GivenAWeightWithThreeDecimals_WhenSaved_ThenTwoDecimalsAreKeptAndSent', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)

    await fillInWhatIsRequired(user, '1.234')

    // The box refuses the third decimal as it is typed, so what is sent has two (ADR-061).
    expect(weightBox()).toHaveProperty('value', '1.23')
    await pressSave(user)
    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toMatchObject({ weight: 1.23 })
  })

  test('GivenAWeightTypedWithAThousandsComma_WhenSaved_ThenTheWholeWeightIsSent', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)

    await fillInWhatIsRequired(user, '1,200')

    expect(weightBox()).toHaveProperty('value', '1,200')
    await pressSave(user)
    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toMatchObject({ weight: 1200 })
  })

  test('GivenAServiceTimeTypedAsOneAndAHalfMinutes_WhenSaved_ThenNothingIsSentAndTheFieldAsksForAWholeNumber', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    const serviceTime = screen.getByRole('textbox', { name: /^Service time/ })
    await user.type(serviceTime, '1.5')

    expect(serviceTime).toHaveProperty('value', '1.5')
    await pressSave(user)
    expect(
      await screen.findByRole('textbox', {
        name: /^Service time/,
        description: containing('This must be a whole number.'),
      }),
    ).toBeDefined()
    expect(requests).toHaveLength(0)
  })

  test('GivenTheServerRefusesTheWeight_WhenSaved_ThenTheWeightFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answerOrders(problem(422, 'QUANTITY_OUT_OF_RANGE', { measure: 'WEIGHT' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: /^Weight/,
        description: containing('This amount is too large, or has more than two decimals.'),
      }),
    ).toBeDefined()
    expect(volumeBox().getAttribute('aria-invalid')).not.toBe('true')
  })

  test('GivenTheServerRefusesTheVolume_WhenSaved_ThenTheVolumeFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answerOrders(problem(422, 'QUANTITY_OUT_OF_RANGE', { measure: 'VOLUME' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: /^Volume/,
        description: containing('This amount is too large'),
      }),
    ).toBeDefined()
  })

  test('GivenTheServerAnswersDateFull_WhenSaved_ThenTheSummaryNamesTheLimit', async () => {
    const user = userEvent.setup()
    answerOrders(problem(422, 'DATE_FULL', { date: TOMORROW, limit: 200 }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain(
      'The date 26/11/2026 already holds the most orders a day can take: 200.',
    )
    expect(summary.textContent).toContain('Choose another date.')
    expect(document.activeElement).toBe(summary)
  })

  test.each([
    {
      code: 'DATE_IN_PAST',
      params: { date: '2026-11-24' },
      text: 'The date 24/11/2026 has already passed.',
    },
    {
      code: 'DATE_TOO_FAR_AHEAD',
      params: { date: '2027-11-26', latest: '2027-11-25' },
      text: 'The latest date you can choose is 25/11/2027.',
    },
    {
      code: 'DATE_OUT_OF_RANGE',
      params: { date: '2027-11-26' },
      text: 'This date is too far in the past or the future.',
    },
  ])('GivenTheServerAnswers($code)_WhenSaved_ThenTheDateFieldShowsItsText', async (refused) => {
    const user = userEvent.setup()
    answerOrders(problem(422, refused.code, refused.params))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('button', {
        name: 'Delivery date',
        description: containing(refused.text),
      }),
    ).toBeDefined()
  })

  test.each([
    {
      code: 'DUPLICATE_ORDER_REFERENCE',
      params: { date: TOMORROW },
      label: 'Order reference',
      text: 'Another order on 26/11/2026 already has this reference.',
    },
    {
      code: 'NO_SERVICE_TIME',
      params: {},
      label: /^Service time/,
      text: 'This order has no service time, and its customer has no default one.',
    },
    {
      code: 'TEXT_HAS_FORBIDDEN_CHARACTERS',
      params: { field: 'entranceCode', kind: 'NAME' },
      label: 'Entrance code',
      text: 'This text has characters that cannot be stored.',
    },
    {
      code: 'INVALID_PHONE_NUMBER',
      params: { field: 'recipientPhone' },
      label: "Recipient's phone",
      text: 'This is not a valid phone number.',
    },
  ])(
    'GivenTheServerAnswers($code)_WhenSaved_ThenItsFieldShowsTheText',
    async ({ code, params, label, text }) => {
      const user = userEvent.setup()
      answerOrders(problem(422, code, params))
      renderComponent(<OrderForm today={TODAY} />)
      await fillInWhatIsRequired(user)

      await pressSave(user)

      expect(
        await screen.findByRole('textbox', { name: label, description: containing(text) }),
      ).toBeDefined()
    },
  )

  test.each([
    { code: 'CUSTOMER_RETIRED', text: 'This customer has been retired' },
    {
      code: 'CUSTOMER_ANONYMIZED',
      text: "This customer's personal details were removed at the end of their retention",
    },
  ])(
    'GivenTheServerAnswers($code)_WhenSaved_ThenTheCustomerFieldShowsTheText',
    async ({ code, text }) => {
      const user = userEvent.setup()
      answerOrders(problem(422, code, { customer: DANA.customerId }))
      renderComponent(<OrderForm today={TODAY} />)
      await fillInWhatIsRequired(user)

      await pressSave(user)

      expect(
        await screen.findByRole('combobox', { name: 'Customer', description: containing(text) }),
      ).toBeDefined()
    },
  )

  test('GivenTheServerAnswersInvalidTimeWindow_WhenSaved_ThenTheWindowShowsIt', async () => {
    const user = userEvent.setup()
    answerOrders(
      problem(422, 'INVALID_TIME_WINDOW', {
        start: '2026-11-26T08:00:00',
        end: '2026-11-26T08:00:00',
      }),
    )
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('The window ends before it starts.'),
      }),
    ).toBeDefined()
  })

  test('GivenTheCustomersDefaultWindowFallsInASkippedHour_WhenSaved_ThenTheWindowShowsIt', async () => {
    const user = userEvent.setup()
    answerOrders(problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    // The order took the customer's window: a window of its own is how the dispatcher puts it right.
    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('This time does not exist on that day'),
      }),
    ).toBeDefined()
  })

  test('GivenTheOrdersOwnWindowFallsInASkippedHour_WhenSaved_ThenTheWindowShowsIt', async () => {
    const user = userEvent.setup()
    answerOrders(problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0230')
    await user.type(screen.getByRole('spinbutton', { name: 'To, hours' }), '0400')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('This time does not exist on that day'),
      }),
    ).toBeDefined()
  })

  test('GivenAValidOrder_WhenSaved_ThenASuccessIsShownAndTheCustomerAndDateStay', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    const { queryClient } = renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('textbox', { name: 'Order reference' }), 'SO-1')

    await pressSave(user)

    expect(await screen.findByText(SAVED)).toBeDefined()
    await waitFor(() => expect(document.activeElement).toBe(weightBox()))
    expect(customerBox()).toHaveProperty('value', 'Dana Levi')
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
    expect(weightBox()).toHaveProperty('value', '')
    expect(volumeBox()).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Order reference' })).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Priority' })).toHaveProperty('value', '3')
    // The saved order is personal data: the mutation forgets it once the form has.
    await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))

    // The next order of the customer on the date needs only its load.
    await user.type(weightBox(), '3')
    await user.type(volumeBox(), '5')
    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(2))
    expect(await requests[1].json()).toEqual({
      customerId: DANA.customerId,
      date: TOMORROW,
      weight: 3,
      volume: 5,
      priority: 3,
    })
  })

  test('GivenTwoOrdersSaved_WhenTheThirdStarts_ThenFocusIsOnTheWeightAgain', async () => {
    const user = userEvent.setup()
    answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await pressSave(user)
    await waitFor(() => expect(document.activeElement).toBe(weightBox()))
    await user.type(weightBox(), '3')
    await user.type(volumeBox(), '5')
    // Focus leaves the weight before the second save, so only a second move brings it back.
    await user.click(screen.getByRole('textbox', { name: 'Order reference' }))

    await pressSave(user)

    await waitFor(() => expect(weightBox()).toHaveProperty('value', ''))
    await waitFor(() => expect(document.activeElement).toBe(weightBox()))
  })

  test('GivenTheRecipientsFields_WhenRendered_ThenOneHintDescribesBothAndNeitherHasItsOwn', () => {
    renderComponent(<OrderForm today={TODAY} />)

    expect(
      screen.getByRole('group', {
        name: 'Recipient',
        description: 'Only when someone other than the customer receives the order.',
      }),
    ).toBeDefined()
    // Neither box has a hint above it, so the two stand at the same height.
    for (const name of ["Recipient's name", "Recipient's phone"]) {
      expect(screen.getByRole('textbox', { name }).getAttribute('aria-describedby')).toBeNull()
    }
  })

  test('GivenAnOrderWithEveryFieldOnAnotherDate_WhenSaved_ThenTheNextSendsOnlyItsCustomerAndDate', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await user.click(screen.getByRole('button', { name: 'Delivery date' }))
    await user.click(await screen.findByLabelText('30 November 2026'))
    await fillInWhatIsRequired(user)
    await fillInWhatIsOptional(user)
    await pressSave(user)
    await screen.findByText(SAVED)
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('30/11/2026')

    await user.type(weightBox(), '3')
    await user.type(volumeBox(), '5')
    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(2))
    expect(await requests[0].json()).toMatchObject({ date: '2026-11-30', reference: 'SO-1042' })
    expect(await requests[1].json()).toEqual({
      customerId: DANA.customerId,
      date: '2026-11-30',
      weight: 3,
      volume: 5,
      priority: 3,
    })
  })

  test('GivenASavedOrder_WhenTheNextStarts_ThenTheKeptCustomerIsBroughtIntoView', async () => {
    const user = userEvent.setup()
    answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    const scrolled = vi.spyOn(Element.prototype, 'scrollIntoView')
    onTestFinished(() => scrolled.mockRestore())

    await pressSave(user)

    await waitFor(() => expect(document.activeElement).toBe(weightBox()))
    expect(scrolled.mock.contexts).toHaveLength(1)
    const [inView] = scrolled.mock.contexts as Element[]
    expect(inView.contains(customerBox())).toBe(true)
    expect(inView.contains(weightBox())).toBe(false)
  })

  test('GivenAmountsWithDecimals_WhenSaved_ThenEachKeepsThemAndSitsUnderItsUnit', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await chooseDana(user)

    await user.type(screen.getByRole('textbox', { name: 'Weight (kg)' }), '0.75')
    await user.type(screen.getByRole('textbox', { name: 'Volume (L)' }), '40.25')
    expect(screen.getByRole('textbox', { name: 'Service time (min)' })).toBeDefined()
    await pressSave(user)

    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toMatchObject({ weight: 0.75, volume: 40.25 })
  })

  test('GivenNoCustomerAndNoAmounts_WhenSaved_ThenEachSaysItIsRequiredAndTheCustomerHasFocus', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)

    await pressSave(user)

    const box = await screen.findByRole('combobox', {
      name: 'Customer',
      description: containing(REQUIRED),
    })
    expect(document.activeElement).toBe(box)
    for (const name of [/^Weight/, /^Volume/]) {
      expect(screen.getByRole('textbox', { name, description: containing(REQUIRED) })).toBeDefined()
    }
    expect(requests).toHaveLength(0)
  })

  test('GivenNoAnswerCame_WhenSaved_ThenTheFormSaysItMayBeStoredAndOffersNoTryAgain', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(() => HttpResponse.error())
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)

    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('this may already be saved')
    expect(summary.textContent).toContain('Saving again may store it twice.')
    expect(within(summary).queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(requests).toHaveLength(1)
    expect(weightBox()).toHaveProperty('value', '12.5')
  })

  test('GivenTheBrowserOffline_WhenSaved_ThenTheFormSaysNoAnswerCame', async () => {
    const user = userEvent.setup()
    answerOrders(() => HttpResponse.error())
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    onlineManager.setOnline(false)
    onTestFinished(() => onlineManager.setOnline(true))

    await pressSave(user)

    // Sent all the same, and not held back in silence until the connection returns.
    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('this may already be saved')
    expect(weightBox()).toHaveProperty('value', '12.5')
  })

  test('GivenTheServerIsBusy_WhenSaved_ThenTryAgainSendsTheOrderOnce', async () => {
    const user = userEvent.setup()
    const requests = answerOrders(problem(503, 'TRY_AGAIN_LATER'), orderPlaced)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await pressSave(user)
    const summary = await screen.findByRole('alert')
    await user.click(within(summary).getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText(SAVED)).toBeDefined()
    expect(requests).toHaveLength(2)
  })

  test('GivenTheCalendar_WhenOpened_ThenItOffersTodayToAYearAheadOnly', async () => {
    const user = userEvent.setup()
    answerSearchesWithDana()
    renderComponent(<OrderForm today={TODAY} />)

    await user.click(screen.getByRole('button', { name: 'Delivery date' }))

    // jsdom lays nothing out, so Mantine hides the calendar a moment after it opens: its days are
    // found by their labels, which a hidden day keeps.
    const yesterday = await screen.findByLabelText('24 November 2026')
    expect(yesterday.hasAttribute('data-disabled')).toBe(true)
    expect(screen.getByLabelText('25 November 2026').hasAttribute('data-disabled')).toBe(false)
    await user.click(screen.getByLabelText('30 November 2026'))
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('30/11/2026')
  })

  test('GivenTheLastDateAnOrderCanBeFor_WhenTheCalendarShowsIt_ThenTheDayAfterIsNotOffered', async () => {
    const user = userEvent.setup()
    renderComponent(<OrderForm today={TODAY} />)
    await user.click(screen.getByRole('button', { name: 'Delivery date' }))
    const nextMonth = await screen.findByLabelText('Next month')

    for (let month = 0; month < 12; month += 1) {
      await user.click(nextMonth)
    }

    const last = await screen.findByLabelText('25 November 2027')
    expect(last.hasAttribute('data-disabled')).toBe(false)
    expect(screen.getByLabelText('26 November 2027').hasAttribute('data-disabled')).toBe(true)
    await user.click(last)
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('25/11/2027')
  })

  test('GivenACodeThatMayStartWithASign_WhenTyped_ThenItsBoxTakesTheTextsOwnDirection', () => {
    renderComponent(<OrderForm today={TODAY} />, { language: 'he' })

    // jsdom lays out no text, so this checks the `dir` that tells the browser which way to lay out
    // each box's text (NFR-136).
    for (const name of ['מספר ההזמנה', 'קומה', 'דירה', 'קוד כניסה']) {
      expect(screen.getByRole('textbox', { name }).getAttribute('dir'), name).toBe('auto')
    }
  })

  test('GivenHebrew_WhenTheFormRenders_ThenItIsRightToLeftWithEveryLabelTranslated', () => {
    renderComponent(<OrderForm today={TODAY} />, { language: 'he' })

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('combobox', { name: 'לקוח' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'תאריך חלוקה' })).toBeDefined()
    expect(screen.getByRole('group', { name: 'חלון זמן' })).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'שם הנמען' })).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'טלפון הנמען' })).toBeDefined()
    expect(
      screen.getByRole('textbox', {
        name: 'עדיפות',
        description: '1 היא החשובה ביותר, 5 הפחות חשובה.',
      }),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'שמירת ההזמנה' })).toBeDefined()
  })

  test('GivenTheEmptyForm_WhenRendered_ThenThePriorityIsThreeAndSaysOneIsTheMostImportant', () => {
    renderComponent(<OrderForm today={TODAY} />)

    const priority = screen.getByRole('textbox', {
      name: 'Priority',
      description: '1 is the most important, 5 the least.',
    })
    expect(priority).toHaveProperty('value', '3')
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
    expect(
      screen.getByRole('group', {
        name: 'Delivery window',
        description: "Leave both times empty to use the customer's default window.",
      }),
    ).toBeDefined()
  })

  test('GivenEveryCodePlaceOrderRefusesWith_WhenLookedUp_ThenEachHasTextAndANextStepInBothLanguages', () => {
    const codes = codesInOperationTable('placeOrder', '422')

    expect(codes).toContain('DATE_FULL')
    for (const code of [...codes, 'NOT_FOUND']) {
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

describe('the new order page', () => {
  test('GivenTheMenu_WhenOrdersThenNewOrderIsFollowed_ThenTheOrderFormOpens', async () => {
    const user = userEvent.setup()
    renderApp({ path: '/plans' })
    const menu = await screen.findByRole('navigation', { name: 'Main' })
    // Orders opens the list of every order, whose row of pages leads to the form.
    await user.click(within(menu).getByRole('link', { name: 'Orders' }))
    await screen.findByRole('heading', { level: 1, name: 'All orders' })

    await user.click(
      within(screen.getByRole('navigation', { name: 'Pages of Orders' })).getByRole('link', {
        name: 'New order',
      }),
    )

    expect(await screen.findByRole('heading', { level: 1, name: 'New order' })).toBeDefined()
    expect(screen.getByText('Orders › New order')).toBeDefined()
    const pages = screen.getByRole('navigation', { name: 'Pages of Orders' })
    expect(within(pages).getByRole('link', { current: 'page' }).textContent).toBe('New order')
    expect(document.title).toBe('New order · DispatchFlow')
    // Tomorrow by the router's clock, which `renderApp` fixes at 25 November in Israel.
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
  })

  test('GivenASearchThatFindsNobody_WhenTheLinkUnderTheBoxIsFollowed_ThenTheCustomerFormOpensInANewTab', async () => {
    const user = userEvent.setup()
    server.use(http.post(SEARCH_PATH, () => HttpResponse.json({ customers: [], more: false })))
    const { unmount } = renderApp({ path: '/orders/new' })
    const name = 'Add a new customer (opens in a new tab)'
    const box = await screen.findByRole('combobox', { name: 'Customer' })
    expect(screen.queryByRole('link', { name })).toBeNull()

    await user.type(box, 'Noa')
    const link = await screen.findByRole('link', { name })
    // Outside the list, which closes as the box is left, so the keyboard reaches it next.
    await user.tab()
    expect(document.activeElement).toBe(link)
    await user.keyboard('{Enter}')

    // The order's tab stays as it was, with what its form holds.
    expect(screen.getByRole('combobox', { name: 'Customer' })).toHaveProperty('value', 'Noa')
    expect(link.getAttribute('target')).toBe('_blank')
    // jsdom has one tab, so the new one is the app opened afresh at the link's address.
    const path = link.getAttribute('href') ?? ''
    unmount()
    renderApp({ path })
    expect(await screen.findByRole('heading', { level: 1, name: 'New customer' })).toBeDefined()
  })

  test('GivenFocusElsewhereInTheForm_WhenTheSearchIsReadAgainAndFindsTheCustomer_ThenFocusStaysAndTheListIsClosed', async () => {
    const user = userEvent.setup()
    let customers: CustomerSummary[] = []
    server.use(http.post(SEARCH_PATH, () => HttpResponse.json({ customers, more: false })))
    renderApp({ path: '/orders/new' })
    const link = { name: 'Add a new customer (opens in a new tab)' }
    await user.type(await screen.findByRole('combobox', { name: 'Customer' }), 'Dana')
    await user.click(await screen.findByRole('link', link))
    await user.click(weightBox())

    // The dispatcher adds Dana in the other tab and comes back, so the search is read again.
    customers = [DANA]
    onTestFinished(() => focusManager.setFocused(undefined))
    act(() => {
      focusManager.setFocused(false)
      focusManager.setFocused(true)
    })
    await waitFor(() => expect(screen.queryByRole('link', link)).toBeNull())
    // Typing now shows where the focus is: had the link's going moved it, it would have by now.
    await user.keyboard('12')

    expect(document.activeElement).toBe(weightBox())
    expect(weightBox()).toHaveProperty('value', '12')
    expect(customerBox().getAttribute('aria-expanded')).toBe('false')
  })

  test.each([
    { language: 'en', title: 'New order', path: 'Orders › New order' },
    { language: 'he', title: 'הזמנה חדשה', path: 'הזמנות › הזמנה חדשה' },
  ] as const)(
    'GivenTheAppIn($language)_WhenTheFormOpens_ThenItsHeadingAndPathAreInThatLanguage',
    async ({ language, title, path }) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
      renderApp({ path: '/orders/new' })

      expect(await screen.findByRole('heading', { level: 1, name: title })).toBeDefined()
      expect(screen.getByText(path)).toBeDefined()
      expect(document.documentElement.dir).toBe(language === 'he' ? 'rtl' : 'ltr')
    },
  )
})
