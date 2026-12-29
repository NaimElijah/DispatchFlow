import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { ORDER_PAGE_SIZE, type ListedOrder } from './listOrders.ts'

const SEARCH_PATH = '/api/v1/orders/search'

/** What the page sent in one call's body. */
interface SentSearch {
  readonly text?: string
  readonly fromDate?: string
  readonly toDate?: string
  readonly onlyAddressToCheck: boolean
  readonly offset: number
  readonly limit: number
}

/** Order `n` on a date, for customer `n`, located and unflagged unless said otherwise. */
function order(n: number, date: string, change: Partial<ListedOrder> = {}): ListedOrder {
  return {
    orderId: `0190a5e2-0000-7000-9000-${String(n).padStart(12, '0')}`,
    date,
    customerId: `0190a5e2-0000-7000-8000-${String(n).padStart(12, '0')}`,
    customerName: `Customer ${String(n).padStart(3, '0')}`,
    address: `Herzl ${n}, Be’er Sheva`,
    window: { start: '09:00', end: '12:00' },
    weight: 12.5,
    volume: 40,
    priority: 3,
    cancelled: false,
    hasLocation: true,
    flags: [],
    ...change,
  }
}

const DANA = order(1, '2026-11-26', {
  customerName: 'Dana Levi',
  reference: 'PO-1001',
  window: { start: '08:00', end: '10:30' },
})
const MOSHE = order(2, '2026-11-20', { customerName: 'משה כהן', weight: 1250, priority: 1 })

/** `count` orders, in the order the core lists them. */
function orders(count: number): ListedOrder[] {
  return Array.from({ length: count }, (_, index) => order(index + 1, '2026-11-26'))
}

/**
 * The search answers `all` a page at a time, as the core does, whatever the filters, and records
 * each body it is sent.
 */
function listing(all: readonly ListedOrder[]): SentSearch[] {
  const sent: SentSearch[] = []
  server.use(
    http.post(SEARCH_PATH, async ({ request }) => {
      const body = (await request.json()) as SentSearch
      sent.push(body)
      return HttpResponse.json({
        orders: all.slice(body.offset, body.offset + body.limit),
        more: body.offset + body.limit < all.length,
      })
    }),
  )
  return sent
}

/** Answers a search that holds a text with `found`, and any other with `all`, recording each body. */
function findingWhenTyped(
  all: readonly ListedOrder[],
  found: readonly ListedOrder[],
): SentSearch[] {
  const sent: SentSearch[] = []
  server.use(
    http.post(SEARCH_PATH, async ({ request }) => {
      const body = (await request.json()) as SentSearch
      sent.push(body)
      return HttpResponse.json({ orders: body.text === undefined ? all : found, more: false })
    }),
  )
  return sent
}

/** A failure the app doesn't try again by itself. */
function unexpectedError(): Response {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: 'Internal Server Error',
      status: 500,
      code: 'UNEXPECTED_ERROR',
      params: {},
      traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    },
    { status: 500 },
  )
}

const searchBox = () => screen.getByRole('textbox', { name: /Find an order/ })

const showMore = () => screen.getByRole('button', { name: 'Show more' })

/** The table's body rows, each as its cells' text; the table is named by its caption. */
async function shownRows(caption = 'Orders'): Promise<string[][]> {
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

/** The names of the customers the table lists, in its order. */
async function shownNames(): Promise<string[]> {
  return (await shownRows()).map(([, , name]) => name ?? '')
}

/** The table's row of one customer. */
async function rowOf(name: string): Promise<HTMLElement> {
  const table = await screen.findByRole('table', { name: 'Orders' })
  const row = within(table).getByText(name).closest('tr')
  if (row === null) {
    throw new Error(`No row holds ${name}`)
  }
  return row
}

describe('all orders', () => {
  test('GivenTheMenu_WhenOrdersIsFollowed_ThenAllOrdersOpens', async () => {
    const user = userEvent.setup()
    listing([DANA])
    renderApp({ path: '/plans' })
    const menu = await screen.findByRole('navigation', { name: 'Main' })

    await user.click(within(menu).getByRole('link', { name: 'Orders' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'All orders' })).toBeDefined()
    expect(screen.getByText('Orders › All orders')).toBeDefined()
    const pages = screen.getByRole('navigation', { name: 'Pages of Orders' })
    expect(
      within(pages)
        .getAllByRole('link')
        .map(({ textContent }) => textContent),
    ).toEqual(['All orders', 'New order', 'Import'])
    expect(within(pages).getByRole('link', { current: 'page' }).textContent).toBe('All orders')
    expect(document.title).toBe('All orders · DispatchFlow')
  })

  test('GivenOrdersOnTwoDates_WhenThePageOpens_ThenBothDatesAreListed', async () => {
    const sent = listing([DANA, MOSHE])

    renderApp({ path: '/orders/all' })

    expect(await shownRows()).toEqual([
      [
        '26/11/2026',
        '08:00–10:30',
        'Dana Levi',
        'Herzl 1, Be’er Sheva',
        'PO-1001',
        '3',
        '12.5',
        '40',
      ],
      ['20/11/2026', '09:00–12:00', 'משה כהן', 'Herzl 2, Be’er Sheva', '', '1', '1,250', '40'],
    ])
    expect(screen.getAllByRole('columnheader').map((heading) => heading.textContent)).toEqual([
      'Delivery date',
      'Window',
      'Customer',
      'Address',
      'Order reference',
      'Priority',
      'Kg',
      'Litres',
    ])
    // Written out: the contract takes at most 50 orders a page, and no filter narrows the first.
    expect(sent).toEqual([{ onlyAddressToCheck: false, offset: 0, limit: 50 }])
    // Each keeps its own reading order inside a right-to-left page (NFR-136).
    for (const value of ['Dana Levi', 'Herzl 1, Be’er Sheva', 'PO-1001']) {
      expect(screen.getByText(value).tagName, value).toBe('BDI')
    }
    // The whole list is no search, so nothing says how many were found.
    expect(screen.queryByText(/Orders found/)).toBeNull()
    expect(screen.getByText('All orders are listed: 2')).toBeDefined()
  })

  test('GivenThreePages_WhenShowMoreIsPressedTwice_ThenEveryOrderIsListedOnce', async () => {
    const user = userEvent.setup()
    const all = orders(2 * ORDER_PAGE_SIZE + 1)
    listing(all)
    renderApp({ path: '/orders/all' })
    expect(await screen.findByText('Orders listed so far: 50')).toBeDefined()
    // A new order heads the list, so the last order of the first page opens the second one too.
    const sent = listing([order(900, '2026-11-27'), ...all])

    await user.click(showMore())
    // The repeated order is dropped, so the second page adds 49.
    expect(await screen.findByText('Orders listed so far: 99')).toBeDefined()
    await user.click(showMore())

    expect(await screen.findByText('All orders are listed: 101')).toBeDefined()
    expect(await shownNames()).toEqual(all.map(({ customerName }) => customerName))
    // Each page starts after every row answered, the repeated one included.
    expect(sent.map(({ offset }) => offset)).toEqual([50, 100])
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
  })

  test('GivenAText_WhenTyped_ThenOneSearchIsSentAndTheUrlDoesNotHoldIt', async () => {
    const user = userEvent.setup()
    const sent = findingWhenTyped([DANA, MOSHE], [MOSHE])
    const { router } = renderApp({ path: '/orders/all' })
    await shownRows()

    await user.type(searchBox(), '  משה ')

    expect(await screen.findByText('Orders found: 1')).toBeDefined()
    expect(await shownNames()).toEqual(['משה כהן'])
    // One search, after the last key, with the text stripped; never in the address (ADR-223).
    expect(sent.filter(({ text }) => text !== undefined)).toEqual([
      { text: 'משה', onlyAddressToCheck: false, offset: 0, limit: 50 },
    ])
    expect(router.state.location.href).toBe('/orders/all')
    expect(screen.getByText('All matching orders are listed: 1')).toBeDefined()
  })

  test('GivenTomorrowIsPressed_WhenTheListIsRead_ThenBothDatesAreTomorrowInIsrael', async () => {
    const user = userEvent.setup()
    const sent = listing([DANA])
    // Still the 25th by UTC, but already the 26th in Israel.
    renderApp({ path: '/orders/all', now: new Date('2026-11-25T22:30:00Z') })
    await shownRows()

    await user.click(screen.getByRole('button', { name: 'Tomorrow' }))

    await screen.findByText('Orders found: 1')
    expect(sent.at(-1)).toEqual({
      fromDate: '2026-11-27',
      toDate: '2026-11-27',
      onlyAddressToCheck: false,
      offset: 0,
      limit: 50,
    })
    expect(screen.getByRole('button', { name: 'Tomorrow' }).getAttribute('aria-pressed')).toBe(
      'true',
    )
    expect(screen.getByRole('button', { name: 'Today' }).getAttribute('aria-pressed')).toBe('false')
    expect(screen.getByRole('button', { name: 'From delivery date' }).textContent).toBe(
      '27/11/2026',
    )
    expect(screen.getByRole('button', { name: 'To delivery date' }).textContent).toBe('27/11/2026')
  })

  test('GivenAToDate_WhenALaterFromIsChosen_ThenToMovesToTheSameDay', async () => {
    const user = userEvent.setup()
    const sent = listing([DANA])
    renderApp({ path: '/orders/all' })
    await shownRows()
    await user.click(screen.getByRole('button', { name: 'Today' }))

    await user.click(screen.getByRole('button', { name: 'From delivery date' }))
    await user.click(await screen.findByLabelText('28 November 2026'))

    expect(screen.getByRole('button', { name: 'To delivery date' }).textContent).toBe('28/11/2026')
    await waitFor(() =>
      expect(sent.at(-1)).toMatchObject({ fromDate: '2026-11-28', toDate: '2026-11-28' }),
    )
    // Neither day button is pressed: the range is another day's.
    expect(screen.getByRole('button', { name: 'Today' }).getAttribute('aria-pressed')).toBe('false')
  })

  test('GivenAFromDate_WhenItsClearButtonIsPressed_ThenTheDateGoesAndItsButtonHasTheFocus', async () => {
    const user = userEvent.setup()
    const sent = listing([DANA])
    renderApp({ path: '/orders/all' })
    await shownRows()
    await user.click(screen.getByRole('button', { name: 'Today' }))

    await user.click(screen.getByRole('button', { name: 'Clear the from date' }))

    const from = screen.getByRole('button', { name: 'From delivery date' })
    expect(from.textContent).toBe('Any date')
    expect(document.activeElement).toBe(from)
    await waitFor(() =>
      expect(sent.at(-1)).toEqual({
        toDate: '2026-11-25',
        onlyAddressToCheck: false,
        offset: 0,
        limit: 50,
      }),
    )
  })

  test('GivenFilters_WhenCleared_ThenEveryOrderIsListedAndTheSearchBoxHasTheFocus', async () => {
    const user = userEvent.setup()
    const sent = findingWhenTyped([DANA, MOSHE], [])
    renderApp({ path: '/orders/all' })
    await shownRows()
    expect(screen.queryByRole('button', { name: 'Clear filters' })).toBeNull()
    await user.click(screen.getByRole('checkbox', { name: /address to check/ }))
    await user.click(screen.getByRole('button', { name: 'Today' }))
    await user.type(searchBox(), 'Zzz')
    expect(
      await screen.findByText(
        'No order matches. Check the spelling and the dates, or clear the filters.',
      ),
    ).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Clear filters' }))

    expect(await screen.findByText('All orders are listed: 2')).toBeDefined()
    expect(await shownNames()).toEqual(['Dana Levi', 'משה כהן'])
    expect(document.activeElement).toBe(searchBox())
    expect(searchBox()).toHaveProperty('value', '')
    expect(screen.getByRole('checkbox', { name: /address to check/ })).toHaveProperty(
      'checked',
      false,
    )
    expect(sent.at(-1)).toEqual({ onlyAddressToCheck: false, offset: 0, limit: 50 })
    expect(screen.queryByRole('button', { name: 'Clear filters' })).toBeNull()
  })

  test('GivenAFilterChanges_WhenTheAnswerIsAwaited_ThenTheOldRowsStay', async () => {
    const user = userEvent.setup()
    listing(orders(ORDER_PAGE_SIZE + 1))
    renderApp({ path: '/orders/all' })
    expect(await screen.findByText('Orders listed so far: 50')).toBeDefined()
    let release = () => {}
    const released = new Promise<void>((resolve) => (release = resolve))
    server.use(
      http.post(SEARCH_PATH, async () => {
        await released
        return HttpResponse.json({ orders: [MOSHE], more: false })
      }),
    )

    await user.click(screen.getByRole('checkbox', { name: /address to check/ }))

    expect(await screen.findByText('Updating the list…')).toBeDefined()
    expect(await shownRows()).toHaveLength(ORDER_PAGE_SIZE)
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
    release()
    expect(await screen.findByText('Orders found: 1')).toBeDefined()
    expect(await shownNames()).toEqual(['משה כהן'])
  })

  test('GivenMoreMatchesThanAPage_WhenFiltered_ThenItSaysMoreThanFiftyMatch', async () => {
    const user = userEvent.setup()
    listing(orders(ORDER_PAGE_SIZE + 1))
    renderApp({ path: '/orders/all' })
    await shownRows()

    await user.click(screen.getByRole('checkbox', { name: /address to check/ }))

    expect(await screen.findByText('More than 50 orders match.')).toBeDefined()
    expect(screen.getByText('Orders listed so far: 50')).toBeDefined()
  })

  test('GivenAFlaggedRow_WhenShown_ThenItSaysWhyAndLinksToPlaceLocation', async () => {
    const flagged = order(3, '2026-11-26', {
      customerName: 'Noa Peretz',
      hasLocation: false,
      flags: ['NO_MATCH', 'OUTSIDE_SERVICE_AREA'],
    })
    listing([flagged])

    renderApp({ path: '/orders/all' })

    const row = await rowOf('Noa Peretz')
    expect(within(row).getByText('No location yet')).toBeDefined()
    expect(
      within(row)
        .getAllByRole('listitem')
        .map(({ textContent }) => textContent),
    ).toEqual(['No match', 'Outside the service area'])
    expect(within(row).getByRole('link', { name: 'Place location' }).getAttribute('href')).toBe(
      `/customers/${flagged.customerId}/location`,
    )
  })

  test('GivenNoLocationAndNoFlag_WhenShown_ThenThereIsNoLink', async () => {
    const waiting = order(4, '2026-11-26', { customerName: 'Waiting customer', hasLocation: false })
    const anonymized = order(5, '2026-11-26', {
      customerName: undefined,
      address: undefined,
      hasLocation: false,
      flags: [],
    })
    listing([waiting, anonymized])

    renderApp({ path: '/orders/all' })

    const row = await rowOf('Waiting customer')
    expect(within(row).getByText('No location yet')).toBeDefined()
    expect(within(row).queryByRole('link')).toBeNull()
    const deleted = await rowOf('Customer details deleted')
    expect(within(deleted).queryByText('No location yet')).toBeNull()
    expect(within(deleted).queryByRole('link')).toBeNull()
  })

  test('GivenACancelledOrder_WhenShown_ThenItSaysCancelledInWords', async () => {
    listing([order(6, '2026-11-26', { customerName: 'Cancelled customer', cancelled: true })])

    renderApp({ path: '/orders/all' })

    expect(within(await rowOf('Cancelled customer')).getByText('Cancelled')).toBeDefined()
  })

  test('GivenALaterPageFails_WhenTryAgainIsPressed_ThenThatPageIsAdded', async () => {
    const user = userEvent.setup()
    const sent = listing(orders(2 * ORDER_PAGE_SIZE + 1))
    renderApp({ path: '/orders/all' })
    await shownRows()
    server.use(http.post(SEARCH_PATH, unexpectedError, { once: true }))

    await user.click(showMore())

    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    // It shows where the page was asked for, after the rows, which stay.
    const table = screen.getByRole('table', { name: 'Orders' })
    expect(table.compareDocumentPosition(tryAgain) & Node.DOCUMENT_POSITION_FOLLOWING).not.toBe(0)
    expect(screen.getAllByRole('alert')).toHaveLength(1)
    expect(await shownRows()).toHaveLength(ORDER_PAGE_SIZE)

    await user.click(tryAgain)

    expect(await screen.findByText('Orders listed so far: 100')).toBeDefined()
    expect(sent.map(({ offset }) => offset)).toEqual([0, 50])
    expect(screen.queryByRole('alert')).toBeNull()
    expect(document.activeElement).toBe(showMore())
  })

  test('GivenTheListFails_WhenThePageOpens_ThenTryAgainReadsItAndKeepsTheFocus', async () => {
    const user = userEvent.setup()
    const sent = listing([DANA])
    server.use(http.post(SEARCH_PATH, unexpectedError, { once: true }))

    renderApp({ path: '/orders/all' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(screen.queryByRole('table')).toBeNull()
    // The filters stay usable while the list can't be read.
    expect(searchBox()).toHaveProperty('disabled', false)

    await user.click(tryAgain)

    expect(await shownNames()).toEqual(['Dana Levi'])
    expect(sent.map(({ offset }) => offset)).toEqual([0])
    expect(screen.queryByRole('alert')).toBeNull()
    expect(document.activeElement).not.toBe(document.body)
  })

  test('GivenNoOrder_WhenThePageOpens_ThenItSaysThereAreNoneYet', async () => {
    listing([])

    renderApp({ path: '/orders/all' })

    expect(
      await screen.findByText(
        'There are no orders yet. Add one in New order, or upload a file in Import.',
      ),
    ).toBeDefined()
  })

  test('GivenAnOrderWasJustSaved_WhenAllOrdersOpens_ThenItIsInTheList', async () => {
    listing([MOSHE])
    const { queryClient, router } = renderApp({ path: '/orders/all' })
    expect(await shownNames()).toEqual(['משה כהן'])
    await act(() => router.navigate({ to: '/orders/new' }))
    await screen.findByRole('heading', { level: 1, name: 'New order' })
    // The list's pages are forgotten once it is left (NFR-230), so nothing stale shows on return.
    await waitFor(() =>
      expect(queryClient.getQueryCache().findAll({ queryKey: ['orders', 'list'] })).toEqual([]),
    )
    listing([DANA, MOSHE])

    await act(() => router.navigate({ to: '/orders/all' }))

    expect(await screen.findByText('All orders are listed: 2')).toBeDefined()
    expect(await shownNames()).toEqual(['Dana Levi', 'משה כהן'])
  })

  test('GivenHebrew_WhenThePageRenders_ThenItIsRightToLeft', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    listing([DANA])

    renderApp({ path: '/orders/all' })

    expect(await screen.findByRole('heading', { level: 1, name: 'כל ההזמנות' })).toBeDefined()
    expect((await shownRows('הזמנות'))[0]).toEqual([
      '26/11/2026',
      '08:00–10:30',
      'Dana Levi',
      'Herzl 1, Be’er Sheva',
      'PO-1001',
      '3',
      '12.5',
      '40',
    ])
    expect(screen.getByRole('button', { name: 'מחר' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
  })
})
