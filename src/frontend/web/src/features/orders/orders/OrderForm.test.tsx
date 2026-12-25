import type { Problem } from '@dispatchflow/api-client'
import { resources } from '@dispatchflow/i18n'
import { screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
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

const CUSTOMERS_PATH = '/api/v1/customers'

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

type User = ReturnType<typeof userEvent.setup>

/**
 * Matches an accessible description that holds this text: a field's hint and its refusal make one
 * description together.
 */
const containing = (text: string) => (description: string) => description.includes(text)

/** Lists Dana for every search. */
function answeringSearches() {
  server.use(http.get(CUSTOMERS_PATH, () => HttpResponse.json({ customers: [DANA], more: false })))
}

/** Records each order the core receives, and answers each with these answers in turn. */
function answeringOrders(...answers: (() => Response)[]): Request[] {
  answeringSearches()
  const requests: Request[] = []
  server.use(
    http.post(ORDERS_PATH, ({ request }) => {
      requests.push(request.clone())
      const answer = answers[Math.min(requests.length, answers.length) - 1] ?? placed
      return answer()
    }),
  )
  return requests
}

/** The core's answer to an order it stored. */
function placed(): Response {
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

const weight = () => screen.getByRole('textbox', { name: /^Weight/ })
const volume = () => screen.getByRole('textbox', { name: /^Volume/ })

/** Finds Dana by her name and chooses her. */
async function chooseDana(user: User) {
  await user.type(screen.getByRole('textbox', { name: 'Customer' }), 'Dana')
  await user.click(await screen.findByText('Dana Levi'))
}

/** Chooses the customer and fills in the weight and volume, which is all the form requires. */
async function fillInWhatIsRequired(user: User, kilograms = '12.5', litres = '40') {
  await chooseDana(user)
  await user.type(weight(), kilograms)
  await user.type(volume(), litres)
}

const save = (user: User) => user.click(screen.getByRole('button', { name: 'Save order' }))

describe('the order form', () => {
  test('GivenNoWindow_WhenSaved_ThenTheBodySendsNoWindow', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(placed)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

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
    const requests = answeringOrders(placed)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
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

    await save(user)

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
    const requests = answeringOrders(placed)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0800')

    await save(user)

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('The window has only one of its two times.'),
      }),
    ).toBeDefined()
    expect(requests).toHaveLength(0)
  })

  test('GivenAWeightWithThreeDecimals_WhenSaved_ThenTheWeightFieldRefusesIt', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(placed)
    renderComponent(<OrderForm today={TODAY} />)

    await fillInWhatIsRequired(user, '1.234')

    // The box refuses the third decimal as it is typed, so what is sent has two (ADR-061).
    expect(weight()).toHaveProperty('value', '1.23')
    await save(user)
    await waitFor(() => expect(requests).toHaveLength(1))
    expect(await requests[0].json()).toMatchObject({ weight: 1.23 })
  })

  test('GivenTheServerRefusesTheWeight_WhenSaved_ThenTheWeightFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answeringOrders(problem(422, 'QUANTITY_OUT_OF_RANGE', { measure: 'WEIGHT' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user, '9999999')

    await save(user)

    expect(
      await screen.findByRole('textbox', {
        name: /^Weight/,
        description: containing('This amount is too large, or has more than two decimals.'),
      }),
    ).toBeDefined()
    expect(volume().getAttribute('aria-invalid')).not.toBe('true')
  })

  test('GivenTheServerRefusesTheVolume_WhenSaved_ThenTheVolumeFieldShowsItsText', async () => {
    const user = userEvent.setup()
    answeringOrders(problem(422, 'QUANTITY_OUT_OF_RANGE', { measure: 'VOLUME' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

    expect(
      await screen.findByRole('textbox', {
        name: /^Volume/,
        description: containing('This amount is too large'),
      }),
    ).toBeDefined()
  })

  test('GivenTheServerAnswersDateFull_WhenSaved_ThenTheSummaryNamesTheLimit', async () => {
    const user = userEvent.setup()
    answeringOrders(problem(422, 'DATE_FULL', { date: TOMORROW, limit: 200 }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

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
  ])('GivenTheServerAnswers($code)_WhenSaved_ThenTheDateFieldShowsItsText', async (refused) => {
    const user = userEvent.setup()
    answeringOrders(problem(422, refused.code, refused.params))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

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
      code: 'CUSTOMER_RETIRED',
      params: { customer: DANA.customerId },
      label: 'Customer',
      text: 'This customer has been retired',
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
      answeringOrders(problem(422, code, params))
      renderComponent(<OrderForm today={TODAY} />)
      await fillInWhatIsRequired(user)

      await save(user)

      expect(
        await screen.findByRole('textbox', { name: label, description: containing(text) }),
      ).toBeDefined()
    },
  )

  test('GivenTheCustomersDefaultWindowFallsInASkippedHour_WhenSaved_ThenTheSummaryShowsIt', async () => {
    const user = userEvent.setup()
    answeringOrders(problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

    // No window is on screen to change: the order took the customer's.
    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('This time does not exist on that day')
    expect(
      screen.getByRole('group', { name: 'Delivery window' }).getAttribute('aria-describedby') ?? '',
    ).not.toContain('error')
  })

  test('GivenTheOrdersOwnWindowFallsInASkippedHour_WhenSaved_ThenTheWindowShowsIt', async () => {
    const user = userEvent.setup()
    answeringOrders(problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }))
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('spinbutton', { name: 'From, hours' }), '0230')
    await user.type(screen.getByRole('spinbutton', { name: 'To, hours' }), '0400')

    await save(user)

    expect(
      await screen.findByRole('group', {
        name: 'Delivery window',
        description: containing('This time does not exist on that day'),
      }),
    ).toBeDefined()
  })

  test('GivenAValidOrder_WhenSaved_ThenASuccessIsShownAndTheCustomerAndDateStay', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(placed)
    const { queryClient } = renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)
    await user.type(screen.getByRole('textbox', { name: 'Order reference' }), 'SO-1')

    await save(user)

    expect(
      await screen.findByText('The order is saved. The customer and date stay for the next order.'),
    ).toBeDefined()
    await waitFor(() => expect(document.activeElement).toBe(weight()))
    expect(screen.getByRole('textbox', { name: 'Customer' })).toHaveProperty('value', 'Dana Levi')
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
    expect(weight()).toHaveProperty('value', '')
    expect(volume()).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Order reference' })).toHaveProperty('value', '')
    expect(screen.getByRole('textbox', { name: 'Priority' })).toHaveProperty('value', '3')
    // The saved order is personal data: the mutation forgets it once the form has.
    await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))

    // The next order of the customer on the date needs only its load.
    await user.type(weight(), '3')
    await user.type(volume(), '5')
    await save(user)

    await waitFor(() => expect(requests).toHaveLength(2))
    expect(await requests[1].json()).toEqual({
      customerId: DANA.customerId,
      date: TOMORROW,
      weight: 3,
      volume: 5,
      priority: 3,
    })
  })

  test('GivenNoCustomerAndNoAmounts_WhenSaved_ThenEachSaysItIsRequiredAndTheCustomerHasFocus', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(placed)
    renderComponent(<OrderForm today={TODAY} />)

    await save(user)

    const customer = await screen.findByRole('textbox', {
      name: 'Customer',
      description: containing(REQUIRED),
    })
    expect(document.activeElement).toBe(customer)
    for (const name of [/^Weight/, /^Volume/]) {
      expect(screen.getByRole('textbox', { name, description: containing(REQUIRED) })).toBeDefined()
    }
    expect(requests).toHaveLength(0)
  })

  test('GivenNoAnswerCame_WhenSaved_ThenTheFormSaysItMayBeStoredAndOffersNoTryAgain', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(() => HttpResponse.error())
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)

    const summary = await screen.findByRole('alert')
    expect(summary.textContent).toContain('this may already be saved')
    expect(summary.textContent).toContain('Saving again may store it twice.')
    expect(within(summary).queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(requests).toHaveLength(1)
    expect(weight()).toHaveProperty('value', '12.5')
  })

  test('GivenTheServerIsBusy_WhenSaved_ThenTryAgainSendsTheOrderOnce', async () => {
    const user = userEvent.setup()
    const requests = answeringOrders(problem(503, 'TRY_AGAIN_LATER'), placed)
    renderComponent(<OrderForm today={TODAY} />)
    await fillInWhatIsRequired(user)

    await save(user)
    const summary = await screen.findByRole('alert')
    await user.click(within(summary).getByRole('button', { name: 'Try again' }))

    expect(
      await screen.findByText('The order is saved. The customer and date stay for the next order.'),
    ).toBeDefined()
    expect(requests).toHaveLength(2)
  })

  test('GivenTheCalendar_WhenOpened_ThenItOffersTodayToAYearAheadOnly', async () => {
    const user = userEvent.setup()
    answeringSearches()
    renderComponent(<OrderForm today={TODAY} />)

    await user.click(screen.getByRole('button', { name: 'Delivery date' }))

    // jsdom runs no CSS transition, so the calendar's days are found by their labels.
    const yesterday = await screen.findByLabelText('24 November 2026')
    expect(yesterday.hasAttribute('data-disabled')).toBe(true)
    expect(screen.getByLabelText('25 November 2026').hasAttribute('data-disabled')).toBe(false)
    await user.click(screen.getByLabelText('30 November 2026'))
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('30/11/2026')
  })

  test('GivenHebrew_WhenTheFormRenders_ThenItIsRightToLeftWithEveryLabelTranslated', () => {
    renderComponent(<OrderForm today={TODAY} />, { language: 'he' })

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('textbox', { name: 'לקוח' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'תאריך חלוקה' })).toBeDefined()
    expect(screen.getByRole('group', { name: 'חלון משלוח' })).toBeDefined()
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
  test('GivenTheMenu_WhenOrdersIsFollowed_ThenTheOrderFormOpens', async () => {
    const user = userEvent.setup()
    renderApp({ path: '/plans' })
    const menu = await screen.findByRole('navigation', { name: 'Main' })

    await user.click(within(menu).getByRole('link', { name: 'Orders' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'New order' })).toBeDefined()
    expect(screen.getByText('Orders › New order')).toBeDefined()
    const pages = screen.getByRole('navigation', { name: 'Pages of Orders' })
    expect(within(pages).getByRole('link', { current: 'page' }).textContent).toBe('New order')
    expect(document.title).toBe('New order · DispatchFlow')
    // Tomorrow by the router's clock, which `renderApp` fixes at 25 November in Israel.
    expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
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
