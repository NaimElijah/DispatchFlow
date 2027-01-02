import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { CUSTOMER_PAGE_SIZE } from './listCustomers.ts'
import { CUSTOMER_SEARCH_LIMIT, type CustomerSummary } from './searchCustomers.ts'

const LIST_PATH = '/api/v1/customers'
const SEARCH_PATH = '/api/v1/customers/search'

/** Customer `n`, active unless said otherwise, with a phone of NFR-207's range and an address of its own. */
function customer(n: number, name: string, retired = false): CustomerSummary {
  return {
    customerId: `0190a5e2-0000-7000-8000-${String(n).padStart(12, '0')}`,
    name,
    phone: `+97250${String(n).padStart(7, '0')}`,
    address: `Herzl ${n}, Be’er Sheva`,
    retired,
  }
}

const DANA = customer(1, 'Dana Levi')
const MOSHE = customer(2, 'משה כהן', true)

/** The list answers `all` a page at a time, as the core does, and records each page it is asked for. */
function answerListReads(
  all: readonly CustomerSummary[],
): { offset: string | null; limit: string | null }[] {
  const asked: { offset: string | null; limit: string | null }[] = []
  server.use(
    http.get(LIST_PATH, ({ request }) => {
      const query = new URL(request.url).searchParams
      asked.push({ offset: query.get('offset'), limit: query.get('limit') })
      const offset = Number(query.get('offset'))
      const limit = Number(query.get('limit'))
      return HttpResponse.json({
        customers: all.slice(offset, offset + limit),
        more: offset + limit < all.length,
      })
    }),
  )
  return asked
}

/** `count` customers, named in the order the core lists them. */
function customers(count: number): CustomerSummary[] {
  return Array.from({ length: count }, (_, index) =>
    customer(index + 1, `Customer ${String(index + 1).padStart(3, '0')}`),
  )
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

/** Answers the next read of the list with a failure. */
function failNextRead(): void {
  server.use(http.get(LIST_PATH, unexpectedError, { once: true }))
}

/** Answers each search with these customers, none of them cut. */
function answerSearches(...found: readonly CustomerSummary[]): void {
  server.use(http.post(SEARCH_PATH, () => HttpResponse.json({ customers: found, more: false })))
}

const searchBox = () => screen.getByRole('textbox', { name: /Find a customer/ })

const showMoreButton = () => screen.getByRole('button', { name: 'Show more' })

/** The table's body rows, each as its cells' text; the table is named by its caption. */
async function shownRows(caption = 'Customers'): Promise<string[][]> {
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

describe('all customers', () => {
  test('GivenCustomers_WhenThePageOpens_ThenEachIsListedWithItsPhoneAndAddress', async () => {
    const asked = answerListReads([DANA])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByRole('heading', { level: 1, name: 'All customers' })).toBeDefined()
    expect(await shownRows()).toEqual([
      ['Dana Levi', '050-000-0001', 'Herzl 1, Be’er Sheva', 'Active'],
    ])
    // Written out: the contract takes at most 50 customers a page.
    expect(asked).toEqual([{ offset: '0', limit: '50' }])
    expect(document.title).toBe('All customers · DispatchFlow')
    expect(screen.getByText('Customers › All customers')).toBeDefined()
    expect(screen.getAllByRole('columnheader').map((heading) => heading.textContent)).toEqual([
      'Customer',
      'Phone',
      'Address',
      'Status',
    ])
    // Each keeps its own reading order inside a right-to-left page (NFR-136).
    for (const value of ['Dana Levi', '050-000-0001', 'Herzl 1, Be’er Sheva']) {
      expect(screen.getByText(value).tagName, value).toBe('BDI')
    }
    expect(screen.getByText('050-000-0001').getAttribute('dir')).toBe('ltr')
  })

  test('GivenARetiredCustomer_WhenListed_ThenItSaysRetiredInWords', async () => {
    answerListReads([DANA, MOSHE])

    renderApp({ path: '/customers/all' })

    expect((await shownRows()).map(([name, , , status]) => [name, status])).toEqual([
      ['Dana Levi', 'Active'],
      ['משה כהן', 'Retired'],
    ])
  })

  test('GivenMoreThanOnePage_WhenShowMoreIsPressed_ThenTheNextPageIsAdded', async () => {
    const asked = answerListReads(customers(CUSTOMER_PAGE_SIZE + 1))
    renderApp({ path: '/customers/all' })
    expect(await shownRows()).toHaveLength(CUSTOMER_PAGE_SIZE)

    await userEvent.click(screen.getByRole('button', { name: 'Show more' }))

    await screen.findByText('Customer 051')
    expect(await shownRows()).toHaveLength(CUSTOMER_PAGE_SIZE + 1)
    // The second page starts after the 50 already read, and is the last.
    expect(asked.map(({ offset }) => offset)).toEqual(['0', String(CUSTOMER_PAGE_SIZE)])
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
  })

  test('GivenMoreThanTwoPages_WhenShownToTheEndByKeyboard_ThenTheFocusStaysAndEndsOnTheCount', async () => {
    const user = userEvent.setup()
    answerListReads(customers(2 * CUSTOMER_PAGE_SIZE + 1))
    renderApp({ path: '/customers/all' })
    expect(await screen.findByText('Customers listed so far: 50')).toBeDefined()

    await user.click(screen.getByRole('textbox', { name: /Find a customer/ }))
    await user.tab()
    await user.keyboard('{Enter}')

    expect(await screen.findByText('Customers listed so far: 100')).toBeDefined()
    expect(document.activeElement).toBe(showMoreButton())

    await user.keyboard('{Enter}')

    const count = await screen.findByText('All customers are listed: 101')
    await waitFor(() => expect(document.activeElement).toBe(count))
    expect(count.getAttribute('role')).toBe('status')
  })

  test('GivenAPageLoading_WhenShowMoreIsPressedAgain_ThenItIsAskedForOnceAndTheButtonStaysEnabled', async () => {
    const all = customers(CUSTOMER_PAGE_SIZE + 1)
    answerListReads(all)
    renderApp({ path: '/customers/all' })
    await shownRows()
    let releaseAnswer = () => {}
    const released = new Promise<void>((resolve) => (releaseAnswer = resolve))
    let asked = 0
    server.use(
      http.get(LIST_PATH, async () => {
        asked += 1
        await released
        return HttpResponse.json({ customers: all.slice(CUSTOMER_PAGE_SIZE), more: false })
      }),
    )

    await userEvent.click(showMoreButton())
    await waitFor(() => expect(showMoreButton().getAttribute('aria-busy')).toBe('true'))
    // A browser takes the focus from a disabled button; jsdom leaves it there.
    expect(showMoreButton()).toHaveProperty('disabled', false)
    await userEvent.click(showMoreButton())
    releaseAnswer()

    expect(await screen.findByText('All customers are listed: 51')).toBeDefined()
    expect(asked).toBe(1)
  })

  test('GivenALaterPageFails_WhenTriedAgain_ThenThatPageIsAskedForAndAdded', async () => {
    const asked = answerListReads(customers(2 * CUSTOMER_PAGE_SIZE + 1))
    renderApp({ path: '/customers/all' })
    await shownRows()
    failNextRead()

    await userEvent.click(showMoreButton())

    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    // It shows where the page was asked for: after the table, not above it.
    const table = screen.getByRole('table', { name: 'Customers' })
    expect(table.compareDocumentPosition(tryAgain) & Node.DOCUMENT_POSITION_FOLLOWING).not.toBe(0)
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    await userEvent.click(tryAgain)

    expect(await screen.findByText('Customers listed so far: 100')).toBeDefined()
    expect(asked.map(({ offset }) => offset)).toEqual(['0', String(CUSTOMER_PAGE_SIZE)])
    expect(screen.queryByRole('alert')).toBeNull()
    expect(document.activeElement).toBe(showMoreButton())
  })

  test('GivenACustomerAddedBetweenTwoPages_WhenShowMoreIsPressed_ThenNobodyIsListedTwice', async () => {
    const all = customers(CUSTOMER_PAGE_SIZE + 1)
    answerListReads(all)
    const { queryClient } = renderApp({ path: '/customers/all' })
    await shownRows()
    // First by name, so the last customer of the first page now opens the second one too.
    const withAnother = [customer(900, 'Another customer'), ...all]
    const asked = answerListReads(withAnother)
    const shownNames = async () => (await shownRows()).map(([name]) => name)

    await userEvent.click(showMoreButton())

    expect(await screen.findByText('All customers are listed: 51')).toBeDefined()
    expect(await shownNames()).toEqual(all.map(({ name }) => name))

    await act(() => queryClient.refetchQueries({ queryKey: ['customers', 'list'] }))

    expect(await screen.findByText('All customers are listed: 52')).toBeDefined()
    expect(await shownNames()).toEqual(withAnother.map(({ name }) => name))
    expect(asked.map(({ offset }) => offset)).toEqual(['50', '0', '50'])
  })

  test('GivenACustomerRepeatedByAPage_WhenTheNextIsAskedFor_ThenItStartsAfterEveryRowAnswered', async () => {
    const all = customers(2 * CUSTOMER_PAGE_SIZE)
    answerListReads(all)
    renderApp({ path: '/customers/all' })
    await shownRows()
    const asked = answerListReads([customer(900, 'Another customer'), ...all])

    await userEvent.click(showMoreButton())
    expect(await screen.findByText('Customers listed so far: 99')).toBeDefined()
    await userEvent.click(showMoreButton())

    expect(await screen.findByText('All customers are listed: 100')).toBeDefined()
    expect(asked.map(({ offset }) => offset)).toEqual(['50', '100'])
  })

  test('GivenAText_WhenTyped_ThenTheSearchAnswersInPlaceOfTheList', async () => {
    answerListReads([DANA, MOSHE])
    const searched: unknown[] = []
    server.use(
      http.post(SEARCH_PATH, async ({ request }) => {
        searched.push(await request.json())
        return HttpResponse.json({ customers: [MOSHE], more: false })
      }),
    )
    renderApp({ path: '/customers/all' })
    await shownRows()

    await userEvent.type(screen.getByRole('textbox', { name: /Find a customer/ }), 'משה')

    await screen.findByText('Customers found: 1')
    expect((await shownRows()).map(([name]) => name)).toEqual(['משה כהן'])
    // The text goes in the body, never in the URL (ADR-223).
    expect(searched).toEqual([{ text: 'משה', limit: 20 }])
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
  })

  test('GivenMoreMatchesThanTheLimit_WhenSearched_ThenTheStatusSaysTheListIsCut', async () => {
    answerListReads([DANA])
    let releaseAnswer = () => {}
    const released = new Promise<void>((resolve) => (releaseAnswer = resolve))
    server.use(
      http.post(SEARCH_PATH, async () => {
        await released
        return HttpResponse.json({ customers: customers(CUSTOMER_SEARCH_LIMIT), more: true })
      }),
    )
    renderApp({ path: '/customers/all' })
    await shownRows()

    await userEvent.type(screen.getByRole('textbox', { name: /Find a customer/ }), 'Customer')

    expect(screen.getByRole('status').textContent).toBe('Searching…')
    releaseAnswer()
    // The cut is said once, with no "Customers found: 20" beside it to read as all there are.
    const cut = await screen.findByText(
      'Only the first 20 matches are shown. Type more to narrow the list.',
    )
    expect(screen.getByRole('status')).toBe(cut)
    expect(screen.queryByText(/Customers found/)).toBeNull()
  })

  test('GivenAListWithMorePages_WhenATextIsSearchedAndCleared_ThenShowMoreGoesAndTheListComesBack', async () => {
    const user = userEvent.setup()
    answerListReads(customers(CUSTOMER_PAGE_SIZE + 1))
    answerSearches(DANA)
    renderApp({ path: '/customers/all' })
    expect(await screen.findByRole('button', { name: 'Show more' })).toBeDefined()

    await user.type(searchBox(), 'Dana')
    await screen.findByText('Customers found: 1')
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
    await user.clear(searchBox())

    expect(await shownRows()).toHaveLength(CUSTOMER_PAGE_SIZE)
    expect(showMoreButton()).toBeDefined()
    expect(screen.queryByText('Customers found: 1')).toBeNull()
  })

  test('GivenOnlySpaces_WhenTyped_ThenTheListStaysAndNothingIsSearched', async () => {
    const user = userEvent.setup()
    answerListReads([DANA])
    renderApp({ path: '/customers/all' })
    await shownRows()

    await user.type(searchBox(), '   ')

    expect((await shownRows()).map(([name]) => name)).toEqual(['Dana Levi'])
    expect(screen.queryByText('Searching…')).toBeNull()
  })

  test('GivenAnAnswer_WhenTheTextChanges_ThenTheOldAnswerGoesBeforeTheNewOneComes', async () => {
    const user = userEvent.setup()
    answerListReads([DANA, MOSHE])
    answerSearches(DANA)
    renderApp({ path: '/customers/all' })
    await shownRows()
    await user.type(searchBox(), 'Dan')
    await screen.findByText('Customers found: 1')

    fireEvent.change(searchBox(), { target: { value: 'Danz' } })

    // At once, before the pause is over: Dana is no answer to "Danz".
    expect(screen.queryByText('Dana Levi')).toBeNull()
    expect(screen.getByText('Searching…')).toBeDefined()
  })

  test('GivenNobodyMatches_WhenSearched_ThenItSaysSoAndNotThatNoneIsRegistered', async () => {
    const user = userEvent.setup()
    answerListReads([DANA])
    answerSearches()
    renderApp({ path: '/customers/all' })
    await shownRows()

    await user.type(searchBox(), 'Zzz')

    expect(await screen.findByText('No customer matches. Check the spelling.')).toBeDefined()
    expect(screen.queryByText('No customer is registered yet.')).toBeNull()
  })

  test('GivenAFailedSearch_WhenTryAgainIsPressed_ThenTheMatchesAreListed', async () => {
    const user = userEvent.setup()
    answerListReads([DANA])
    answerSearches(MOSHE)
    server.use(http.post(SEARCH_PATH, unexpectedError, { once: true }))
    renderApp({ path: '/customers/all' })
    await shownRows()
    await user.type(searchBox(), 'משה')
    const failure = await screen.findByRole('alert')
    // The list is no answer to the search that failed.
    expect(screen.queryByText('Dana Levi')).toBeNull()

    await user.click(within(failure).getByRole('button', { name: 'Try again' }))

    expect((await shownRows()).map(([name]) => name)).toEqual(['משה כהן'])
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheListAndASearch_WhenThePageIsLeft_ThenTheCacheForgetsTheCustomers', async () => {
    const user = userEvent.setup()
    answerListReads([DANA])
    answerSearches(MOSHE)
    const { queryClient, router } = renderApp({ path: '/customers/all' })
    await shownRows()
    await user.type(searchBox(), 'משה')
    await screen.findByText('Customers found: 1')

    await act(() => router.navigate({ to: '/customers/new' }))

    await screen.findByRole('heading', { level: 1, name: 'New customer' })
    await waitFor(() =>
      expect(queryClient.getQueryCache().findAll({ queryKey: ['customers'] })).toEqual([]),
    )
  })

  test('GivenNoCustomer_WhenThePageOpens_ThenItSaysNoneIsRegistered', async () => {
    answerListReads([])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByText('No customer is registered yet.')).toBeDefined()
  })

  test('GivenTheListFails_WhenThePageOpens_ThenTheFailureShowsAndTryAgainReadsIt', async () => {
    const asked = answerListReads([DANA])
    failNextRead()

    renderApp({ path: '/customers/all' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(screen.queryByRole('table')).toBeNull()

    await userEvent.click(tryAgain)

    expect((await shownRows()).map(([name]) => name)).toEqual(['Dana Levi'])
    expect(asked.map(({ offset }) => offset)).toEqual(['0'])
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenHebrew_WhenThePageRenders_ThenItIsRightToLeft', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    answerListReads([DANA])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByRole('heading', { level: 1, name: 'כל הלקוחות' })).toBeDefined()
    expect((await shownRows('לקוחות'))[0]).toEqual([
      'Dana Levi',
      '050-000-0001',
      'Herzl 1, Be’er Sheva',
      'פעיל',
    ])
    expect(document.documentElement.dir).toBe('rtl')
  })

  test('GivenTheCustomersMenuItem_WhenPressed_ThenAllCustomersOpens', async () => {
    answerListReads([DANA])
    renderApp({ path: '/plans' })

    await userEvent.click(await screen.findByRole('link', { name: 'Customers' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'All customers' })).toBeDefined()
  })
})
