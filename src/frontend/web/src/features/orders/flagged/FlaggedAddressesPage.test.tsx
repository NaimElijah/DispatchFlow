import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import type { AddressFlag, FlaggedCustomer } from './flaggedQueries.ts'

const FLAGGED_PATH = '/api/v1/customers/flagged'

/** A customer geocoding found nothing for, typed in by hand. */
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

/** One customer per flag, each carrying that flag alone, named for it. */
const ONE_PER_FLAG: readonly FlaggedCustomer[] = (
  [
    'NO_MATCH',
    'PARTIAL_MATCH',
    'AMBIGUOUS_MATCH',
    'OUTSIDE_SERVICE_AREA',
    'FAR_FROM_ROAD',
    'CREATED_BY_IMPORT',
  ] as const satisfies readonly AddressFlag[]
).map((flag, index) => ({
  customerId: `0190a5e2-0000-7000-8000-00000000001${index}`,
  name: flag,
  address: `Herzl ${index}, Be’er Sheva`,
  flags: [flag],
  etag: '"0"',
}))

function answerFlaggedListReads(customers: readonly FlaggedCustomer[]): void {
  server.use(http.get(FLAGGED_PATH, () => HttpResponse.json({ customers })))
}

/** The table's body rows, each as its cells' text; the table is named by its caption. */
async function shownRows(caption = 'Customers whose address is flagged'): Promise<string[][]> {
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

/** The names of the customers the table shows. */
async function shownNames(): Promise<string[]> {
  return (await shownRows()).map(([name]) => name)
}

describe('the flagged addresses', () => {
  test('GivenFlaggedCustomers_WhenTheListLoads_ThenEachShowsItsFlagsAsText', async () => {
    answerFlaggedListReads([DOUBTFUL, IMPORTED_AND_DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Flagged addresses' }),
    ).toBeDefined()
    const [dana, noa] = await shownRows()
    expect(dana).toEqual(['Dana Levi', 'Herzl 5, Be’er Sheva', 'No match', 'Place location'])
    expect(noa[2]).toBe(
      'Placed only roughly: unsure of the house, or only the street or the town found' +
        'Outside the service area' +
        'Created by an import',
    )
    // The address keeps its own reading order inside a right-to-left page (NFR-136).
    expect(screen.getByText('Herzl 5, Be’er Sheva').tagName).toBe('BDI')
  })

  test('GivenImportedCustomersAndOneDoubtfulOne_WhenTheListOpens_ThenOnlyTheDoubtfulOneShows', async () => {
    answerFlaggedListReads([IMPORTED, DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(await shownNames()).toEqual(['Dana Levi'])
  })

  test('GivenTheListOpenedFiltered_WhenChoosingToShowEveryFlaggedCustomer_ThenTheImportedCustomersShowToo', async () => {
    answerFlaggedListReads([IMPORTED, DOUBTFUL])
    renderApp({ path: '/customers/flagged' })
    await shownNames()

    await userEvent.click(screen.getByRole('button', { name: 'Show every flagged customer' }))

    expect(await shownNames()).toEqual(['Avi Cohen', 'Dana Levi'])
    // Once every customer shows, there is nothing more to show.
    expect(screen.queryByRole('button', { name: 'Show every flagged customer' })).toBeNull()
  })

  test('GivenAFlagFilter_WhenChoosingNoMatch_ThenOnlyThoseRowsShow', async () => {
    answerFlaggedListReads([IMPORTED, DOUBTFUL, IMPORTED_AND_DOUBTFUL])
    renderApp({ path: '/customers/flagged' })
    await shownNames()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Show customers flagged' }),
      'No match',
    )

    expect(await shownNames()).toEqual(['Dana Levi'])
  })

  test('GivenOnlyImportedCustomers_WhenTheListOpens_ThenItSaysNoneMatchesTheFilter', async () => {
    answerFlaggedListReads([IMPORTED])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByText('No flagged customer matches this filter.')).toBeDefined()
  })

  test('GivenAnEmptyList_WhenItLoads_ThenTheEmptyStateShows', async () => {
    answerFlaggedListReads([])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByText('No customer has a flagged address.')).toBeDefined()
  })

  test('GivenTheReadFails_WhenItLoads_ThenAnErrorWithRetryShows', async () => {
    let calls = 0
    server.use(
      // A count that answered while the list's first read was on its way would have the list read
      // again, and so hide the failure. Here it never answers.
      http.get('/api/v1/customers/geocoding-backlog', () => new Promise<never>(() => undefined)),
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

  test('GivenACustomerWithThreeFlags_WhenChoosingCreatedByAnImport_ThenItShowsBesideTheImportOnlyCustomer', async () => {
    answerFlaggedListReads([IMPORTED, DOUBTFUL, IMPORTED_AND_DOUBTFUL])
    renderApp({ path: '/customers/flagged' })
    await shownNames()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Show customers flagged' }),
      'Created by an import',
    )

    // Noa's import flag is her third, so a filter that read only the first flag would miss her.
    expect(await shownNames()).toEqual(['Avi Cohen', 'Noa Mizrahi'])
  })

  test('GivenTheList_WhenItOpens_ThenTheTabIsNamedFlaggedAddresses', async () => {
    answerFlaggedListReads([DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    await shownNames()
    expect(document.title).toBe('Flagged addresses · DispatchFlow')
  })

  test('GivenASuccessWithNoBody_WhenTheListLoads_ThenNoEmptyStateShowsAndTheErrorPageDoes', async () => {
    // The thrown read reaches the router's error page, which React reports on the console.
    const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined)
    onTestFinished(() => errors.mockRestore())
    server.use(
      http.get(
        FLAGGED_PATH,
        () => new HttpResponse(null, { status: 200, headers: { 'Content-Length': '0' } }),
      ),
    )

    renderApp({ path: '/customers/flagged' })

    // An empty list here would be a false all-clear before a solve.
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
    expect(screen.queryByText('No customer has a flagged address.')).toBeNull()
  })

  test.each([
    {
      language: 'en',
      caption: 'Customers whose address is flagged',
      any: 'For any reason',
      labels: [
        'No match',
        'Placed only roughly: unsure of the house, or only the street or the town found',
        'Several candidates',
        'Outside the service area',
        'Far from a road',
        'Created by an import',
      ],
    },
    {
      language: 'he',
      caption: 'לקוחות שהכתובת שלהם מסומנת',
      any: 'מכל סיבה',
      labels: [
        'לא נמצאה התאמה',
        'מוקם רק בקירוב: הבית לא ודאי, או שנמצאו רק הרחוב או העיר',
        'כמה מיקומים אפשריים',
        'מחוץ לאזור השירות',
        'רחוק מכביש',
        'נוצר בייבוא',
      ],
    },
  ])(
    'GivenOneCustomerPerFlag_WhenTheListLoadsInEachLanguage_ThenEachFlagShowsItsOwnLabel ($language)',
    async ({ language, caption, any, labels }) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
      answerFlaggedListReads(ONE_PER_FLAG)
      renderApp({ path: '/customers/flagged' })
      await shownRows(caption)
      const filter = screen.getByRole('combobox')

      await userEvent.selectOptions(filter, any)

      // Each row is named for its flag, so a swapped label shows beside the wrong name.
      expect((await shownRows(caption)).map(([name, , flags]) => [name, flags])).toEqual(
        ONE_PER_FLAG.map((customer, index) => [customer.name, labels[index]]),
      )
      // The filter offers its two broad choices, then one option per flag.
      expect(
        within(filter)
          .getAllByRole('option')
          .slice(2)
          .map((option) => option.textContent),
      ).toEqual(labels)
    },
  )

  test('GivenTheReadIsSlow_WhenTheListOpens_ThenTheLoadingLineShowsUntilItAnswers', async () => {
    let releaseAnswer: () => void = () => undefined
    const answered = new Promise<void>((resolve) => {
      releaseAnswer = resolve
    })
    server.use(
      http.get(FLAGGED_PATH, async () => {
        await answered
        return HttpResponse.json({ customers: [DOUBTFUL] })
      }),
    )

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByText('Loading the flagged addresses…')).toBeDefined()
    releaseAnswer()
    expect(await shownNames()).toEqual(['Dana Levi'])
    expect(screen.queryByText('Loading the flagged addresses…')).toBeNull()
  })

  test('GivenTheFlaggedList_WhenARowsPlaceLocationIsFollowed_ThenItsLocationPageOpens', async () => {
    answerFlaggedListReads([DOUBTFUL])
    const { router } = renderApp({ path: '/customers/flagged' })
    const [row] = await screen.findAllByRole('row', { name: /Dana Levi/ })

    await userEvent.click(within(row).getByRole('link', { name: 'Place location' }))

    expect(await screen.findByRole('img', { name: 'Location of Dana Levi' })).toBeDefined()
    expect(router.state.location.pathname).toBe(`/customers/${DOUBTFUL.customerId}/location`)
  })

  test('GivenTheShell_WhenChoosingFlaggedAddressesUnderCustomers_ThenTheListOpens', async () => {
    answerFlaggedListReads([DOUBTFUL])
    renderApp({ path: '/orders/import' })

    await userEvent.click(
      within(await screen.findByRole('navigation', { name: 'Main' })).getByRole('link', {
        name: 'Customers',
      }),
    )
    // Customers opens the list of every customer; the flagged list is another of the area's pages.
    await userEvent.click(
      within(await screen.findByRole('navigation', { name: 'Pages of Customers' })).getByRole(
        'link',
        { name: 'Flagged addresses' },
      ),
    )

    expect(await shownNames()).toEqual(['Dana Levi'])
    expect(screen.getByText('Customers › Flagged addresses')).toBeDefined()
  })

  test('GivenHebrew_WhenTheListLoads_ThenItsFlagsHeadingAndMenuItemAreInHebrew', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    answerFlaggedListReads([DOUBTFUL])

    renderApp({ path: '/customers/flagged' })

    expect(await screen.findByRole('heading', { level: 1, name: 'כתובות מסומנות' })).toBeDefined()
    const table = await screen.findByRole('table', { name: 'לקוחות שהכתובת שלהם מסומנת' })
    expect(within(table).getByText('לא נמצאה התאמה')).toBeDefined()
    expect(
      within(screen.getByRole('navigation', { name: 'ראשי' })).getByRole('link', {
        name: 'לקוחות',
      }),
    ).toBeDefined()
  })
})
