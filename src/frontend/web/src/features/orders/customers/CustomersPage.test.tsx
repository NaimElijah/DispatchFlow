import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { CUSTOMER_PAGE_SIZE } from './listCustomers.ts'
import type { CustomerSummary } from './searchCustomers.ts'

const LIST_PATH = '/api/v1/customers'
const SEARCH_PATH = '/api/v1/customers/search'

/** Customer `n`, active unless said otherwise, with a phone and an address of its own. */
function customer(n: number, name: string, retired = false): CustomerSummary {
  return {
    customerId: `0190a5e2-0000-7000-8000-${String(n).padStart(12, '0')}`,
    name,
    phone: `+97252700${String(n).padStart(4, '0')}`,
    address: `Herzl ${n}, Be’er Sheva`,
    retired,
  }
}

const DANA = customer(1, 'Dana Levi')
const MOSHE = customer(2, 'משה כהן', true)

/** The list answers `all` a page at a time, as the core does, and records each page it is asked for. */
function listing(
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
    const asked = listing([DANA])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByRole('heading', { level: 1, name: 'All customers' })).toBeDefined()
    expect(await shownRows()).toEqual([
      ['Dana Levi', '052-700-0001', 'Herzl 1, Be’er Sheva', 'Active'],
    ])
    expect(asked).toEqual([{ offset: '0', limit: String(CUSTOMER_PAGE_SIZE) }])
    // The name and the address keep their own reading order inside a right-to-left page (NFR-136).
    expect(screen.getByText('Herzl 1, Be’er Sheva').tagName).toBe('BDI')
  })

  test('GivenARetiredCustomer_WhenListed_ThenItSaysRetiredInWords', async () => {
    listing([DANA, MOSHE])

    renderApp({ path: '/customers/all' })

    expect((await shownRows()).map(([name, , , status]) => [name, status])).toEqual([
      ['Dana Levi', 'Active'],
      ['משה כהן', 'Retired'],
    ])
  })

  test('GivenMoreThanOnePage_WhenShowMoreIsPressed_ThenTheNextPageIsAdded', async () => {
    const all = Array.from({ length: CUSTOMER_PAGE_SIZE + 1 }, (_, index) =>
      customer(index + 1, `Customer ${String(index + 1).padStart(2, '0')}`),
    )
    const asked = listing(all)
    renderApp({ path: '/customers/all' })
    expect(await shownRows()).toHaveLength(CUSTOMER_PAGE_SIZE)

    await userEvent.click(screen.getByRole('button', { name: 'Show more' }))

    await screen.findByText('Customer 51')
    expect(await shownRows()).toHaveLength(CUSTOMER_PAGE_SIZE + 1)
    // The second page starts after the 50 already read, and is the last.
    expect(asked.map(({ offset }) => offset)).toEqual(['0', String(CUSTOMER_PAGE_SIZE)])
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
  })

  test('GivenAText_WhenTyped_ThenTheSearchAnswersInPlaceOfTheList', async () => {
    listing([DANA, MOSHE])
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
    // The text goes in the body, never in the address (ADR-223).
    expect(searched).toEqual([{ text: 'משה', limit: 20 }])
    expect(screen.queryByRole('button', { name: 'Show more' })).toBeNull()
  })

  test('GivenNoCustomer_WhenThePageOpens_ThenItSaysNoneIsRegistered', async () => {
    listing([])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByText('No customer is registered yet.')).toBeDefined()
  })

  test('GivenTheListFails_WhenThePageOpens_ThenTheFailureShowsWithTryAgain', async () => {
    server.use(
      http.get(LIST_PATH, () =>
        HttpResponse.json(
          { type: 'about:blank', status: 503, code: 'SERVICE_UNAVAILABLE', params: {} },
          { status: 503, headers: { 'Retry-After': '1' } },
        ),
      ),
    )

    renderApp({ path: '/customers/all' })

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
  })

  test('GivenHebrew_WhenThePageRenders_ThenItIsRightToLeft', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    listing([DANA])

    renderApp({ path: '/customers/all' })

    expect(await screen.findByRole('heading', { level: 1, name: 'כל הלקוחות' })).toBeDefined()
    expect((await shownRows('לקוחות'))[0]).toEqual([
      'Dana Levi',
      '052-700-0001',
      'Herzl 1, Be’er Sheva',
      'פעיל',
    ])
    expect(document.documentElement.dir).toBe('rtl')
  })

  test('GivenTheCustomersMenuItem_WhenPressed_ThenAllCustomersOpens', async () => {
    listing([DANA])
    renderApp({ path: '/plans' })

    await userEvent.click(await screen.findByRole('link', { name: 'Customers' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'All customers' })).toBeDefined()
  })
})
