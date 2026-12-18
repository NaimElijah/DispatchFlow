import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import type { FlaggedCustomer } from './flaggedQueries.ts'

const FLAGGED_PATH = '/api/v1/customers/flagged'

/** A customer geocoding found nothing for, typed in by hand: the demo's one doubtful address. */
const DOUBTFUL: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  address: 'Herzl 5, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

/** A customer an import created and geocoding placed, flagged only for the import. */
const IMPORTED: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'Avi Cohen',
  address: 'Rager 12, Be’er Sheva',
  location: { latitude: 31.2433, longitude: 34.7965 },
  flags: ['CREATED_BY_IMPORT'],
  etag: '"3"',
}

/** A customer an import created that geocoding placed only roughly, outside the area too. */
const IMPORTED_AND_DOUBTFUL: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000003',
  name: 'Noa Mizrahi',
  address: 'Ha’Atzmaut 3, Ofakim',
  location: { latitude: 31.3133, longitude: 34.62 },
  flags: ['PARTIAL_MATCH', 'OUTSIDE_SERVICE_AREA', 'CREATED_BY_IMPORT'],
  etag: '"1"',
}

function answering(customers: readonly FlaggedCustomer[]): void {
  server.use(http.get(FLAGGED_PATH, () => HttpResponse.json({ customers })))
}

/** The table's body rows, each as its cells' text. */
async function shownRows(): Promise<string[][]> {
  const table = await screen.findByRole('table', { name: 'Customers whose address is flagged' })
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((row) =>
      within(row)
        .getAllByRole('cell')
        .map((cell) => cell.textContent ?? ''),
    )
}

/** The names of the customers the table shows. */
async function shownNames(): Promise<string[]> {
  return (await shownRows()).map(([name]) => name)
}

describe('the flagged addresses', () => {
  test('GivenFlaggedCustomers_WhenTheListLoads_ThenEachShowsItsFlagsAsText', async () => {
    answering([DOUBTFUL, IMPORTED_AND_DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Flagged addresses' }),
    ).toBeDefined()
    const [dana, noa] = await shownRows()
    expect(dana).toEqual(['Dana Levi', 'Herzl 5, Be’er Sheva', 'No match'])
    expect(noa[2]).toBe(
      'Placed only roughly: unsure of the house, or only the street or the town found' +
        'Outside the service area' +
        'Created by an import',
    )
    // The address keeps its own reading order inside a right-to-left page (NFR-136).
    expect(screen.getByText('Herzl 5, Be’er Sheva').tagName).toBe('BDI')
  })

  test('GivenImportedCustomersAndOneDoubtfulOne_WhenTheListOpens_ThenOnlyTheDoubtfulOneShows', async () => {
    answering([IMPORTED, DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(await shownNames()).toEqual(['Dana Levi'])
  })

  test('GivenTheListOpenedFiltered_WhenChoosingToShowEveryFlaggedCustomer_ThenTheImportedCustomersShowToo', async () => {
    answering([IMPORTED, DOUBTFUL])
    renderApp({ path: '/customers/flagged' })
    await shownNames()

    await userEvent.click(screen.getByRole('button', { name: 'Show every flagged customer' }))

    expect(await shownNames()).toEqual(['Avi Cohen', 'Dana Levi'])
    // Once every customer shows, there is nothing more to show.
    expect(screen.queryByRole('button', { name: 'Show every flagged customer' })).toBeNull()
  })

  test('GivenAFlagFilter_WhenChoosingNoMatch_ThenOnlyThoseRowsShow', async () => {
    answering([IMPORTED, DOUBTFUL, IMPORTED_AND_DOUBTFUL])
    renderApp({ path: '/customers/flagged' })
    await shownNames()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Show customers flagged' }),
      'No match',
    )

    expect(await shownNames()).toEqual(['Dana Levi'])
  })

  test('GivenOnlyImportedCustomers_WhenTheListOpens_ThenItSaysNoneMatchesTheFilter', async () => {
    answering([IMPORTED])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByText('No flagged customer matches this filter.')).toBeDefined()
  })

  test('GivenAnEmptyList_WhenItLoads_ThenTheEmptyStateShows', async () => {
    answering([])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByText('No customer has a flagged address.')).toBeDefined()
  })

  test('GivenTheReadFails_WhenItLoads_ThenAnErrorWithRetryShows', async () => {
    let calls = 0
    server.use(
      http.get(FLAGGED_PATH, () => {
        calls += 1
        return calls === 1
          ? HttpResponse.json(
              {
                type: 'about:blank',
                title: 'Failed',
                status: 500,
                code: 'UNEXPECTED_ERROR',
                params: {},
                traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
              },
              { status: 500, headers: { 'Content-Type': 'application/problem+json' } },
            )
          : HttpResponse.json({ customers: [DOUBTFUL] })
      }),
    )
    renderApp({ path: '/customers/flagged' })

    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await shownNames()).toEqual(['Dana Levi'])
    expect(calls).toBe(2)
  })

  test('GivenTheShell_WhenChoosingFlaggedAddressesInTheMenu_ThenTheListOpens', async () => {
    answering([DOUBTFUL])
    renderApp({ path: '/orders' })

    await userEvent.click(
      within(await screen.findByRole('navigation', { name: 'Main' })).getByRole('link', {
        name: 'Flagged addresses',
      }),
    )

    expect(await shownNames()).toEqual(['Dana Levi'])
  })

  test('GivenHebrew_WhenTheListLoads_ThenItsFlagsAndHeadingAreInHebrew', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    answering([DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByRole('heading', { level: 1, name: 'כתובות מסומנות' })).toBeDefined()
    const table = await screen.findByRole('table', { name: 'לקוחות שהכתובת שלהם מסומנת' })
    expect(within(table).getByText('לא נמצאה התאמה')).toBeDefined()
  })
})
