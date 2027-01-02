import { screen, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import type { Answer } from '../../../lib/coreCalls.ts'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  chooseFile,
  cleanRow,
  csvFile,
  demoPreview,
  IMPORT_ETAG,
  IMPORT_ID,
  previewOf,
  rejectedRow,
  SECOND_IMPORT_ID,
  startImportCore,
} from '../../../test/importCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { ORDER_IMPORTS_KEY, orderImportKey, type OrderImport } from './orderImport.ts'

/** A row rejected for a date that has passed, as last week's file rejects every row. */
const rowWithPastDate = (row: number) =>
  rejectedRow(row, { code: 'DATE_IN_PAST', params: { date: '2026-11-19' }, matches: [] })

/** Opens the import screen and uploads a file, as a dispatcher does, in English or Hebrew. */
async function uploadAFile({ language = 'en' }: { readonly language?: 'en' | 'he' } = {}) {
  const user = userEvent.setup()
  if (language === 'he') {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  }
  const app = renderApp({ path: '/orders/import' })
  const [title, send] =
    language === 'he' ? ['ייבוא הזמנות', 'העלאה ובדיקה'] : ['Import orders', 'Upload and check']
  // The router renders the page a moment later.
  await screen.findByRole('heading', { level: 1, name: title })
  await chooseFile(user, await csvFile('a,b\n', 'orders_29-12.csv'))
  await user.click(screen.getByRole('button', { name: send }))
  return { user, ...app }
}

/** The figures of the side column, as each name and value reads, with the value's tone. */
function figures(): string[] {
  const list = screen.getByLabelText("The file's figures")
  return [...list.querySelectorAll('div')].map((figure) => {
    const [name, value] = figure.children
    return `${name.textContent}: ${value.textContent} (${value.getAttribute('data-tone')})`
  })
}

/** The rows the summary card lists, by their number. */
function listedRows(summary: HTMLElement): string[] {
  return [...summary.querySelectorAll(':scope ul > li > strong')].map(
    ({ textContent }) => textContent,
  )
}

// The preview's hour is counted on the browser's clock, so it starts at the app's own now, and runs
// on at the real one's pace, so the requests and Testing Library's waiting still work.
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true })
  vi.setSystemTime(TEST_NOW)
})
afterEach(() => {
  vi.useRealTimers()
})

describe('the import screen', () => {
  test('GivenThePage_WhenOpened_ThenItHasItsHeadingPathAndTheUploadIsItsCurrentStep', async () => {
    renderApp({ path: '/orders/import' })

    expect(await screen.findByRole('heading', { level: 1, name: 'Import orders' })).toBeDefined()
    expect(screen.getByText('Orders › Import')).toBeDefined()
    expect(document.title).toBe('Import orders · DispatchFlow')
    const steps = within(screen.getByRole('list', { name: 'Import steps' })).getAllByRole(
      'listitem',
    )
    expect(steps.map(({ textContent }) => textContent)).toEqual([
      '1Upload fileCurrent step',
      '2Check every row',
      '3Confirm',
    ])
    expect(steps[0].getAttribute('aria-current')).toBe('step')
  })

  test('GivenAPreviewWithOneRejectedRow_WhenShown_ThenItsRowNumberAndReasonAreListedAndTheTotalsSayHowManyRowsShouldImport', async () => {
    startImportCore()

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: 'One row is rejected' })
    expect(within(summary).getByText(/59 rows should import\./)).toBeDefined()
    expect(
      within(summary).getByText('If you confirm now, a rejected row is left out.', {
        exact: false,
      }),
    ).toBeDefined()
    // A row's own words may ask for something other than a fix in the file, such as adding its
    // order in New order.
    expect(summary.textContent).toContain(
      'Each one says what to do. If you fix this file, upload all of it again instead of confirming.',
    )
    const rejected = within(summary).getAllByRole('listitem')[0]
    expect(rejected.textContent).toBe(
      'Row 17Window start: The window must end after it starts. Correct the start or the end.',
    )
    const fileName = screen.getByRole('heading', { level: 2, name: 'orders_29-12.csv' })
    // A file's name may mix scripts, so it keeps its own reading order (NFR-136).
    expect(fileName.querySelector('bdi')?.textContent).toBe('orders_29-12.csv')
    expect(figures()).toEqual([
      'Rows: 60 (plain)',
      'Should import: 59 (good)',
      'Rejected: 1 (refused)',
    ])
    // Checking every row is the step now.
    const steps = within(screen.getByRole('list', { name: 'Import steps' })).getAllByRole(
      'listitem',
    )
    expect(steps[1].getAttribute('aria-current')).toBe('step')
    expect(steps[0].textContent).toBe('✓Upload fileDone')
  })

  test('GivenAPreview_WhenShown_ThenItSaysUntilWhenItIsKeptInIsraelsTime', async () => {
    // 11:00 UTC is 13:00 in Israel in November; the tests run in New York's zone (ADR-088).
    startImportCore()

    await uploadAFile()

    expect(
      await screen.findByText(
        'This preview is kept until 25/11/2026 13:00. After that, upload the file again.',
      ),
    ).toBeDefined()
  })

  test('GivenAnUpload_WhenThePreviewArrives_ThenItIsKeptWithItsETagForConfirmingIt', async () => {
    startImportCore()

    const { queryClient } = await uploadAFile()

    await screen.findByRole('region', { name: 'One row is rejected' })
    const kept = queryClient.getQueryData<Answer<OrderImport>>(orderImportKey(IMPORT_ID))
    expect(kept?.etag).toBe(IMPORT_ETAG)
    expect(kept?.data?.kind).toBe('PREVIEWED')
    // The file and its rows are personal data, and that entry is their one copy (NFR-230).
    await vi.waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenACleanPreview_WhenShown_ThenEveryRowShouldImportAndNoneIsRejected', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(summary.textContent).toContain('3 rows should import.')
    // No rejected row is no bad news, so the zero is plain.
    expect(figures()).toEqual(['Rows: 3 (plain)', 'Should import: 3 (good)', 'Rejected: 0 (plain)'])
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).queryByText('Rejected')).toBeNull()
    expect(within(table).getAllByText('Should import')).toHaveLength(3)
  })

  test('GivenAPreview_WhenAnotherFileIsUploaded_ThenItsPreviewReplacesTheFirstAndTheFilterStartsAgain', async () => {
    // The core stores each upload as an import of its own.
    startImportCore({
      previews: [previewOf([cleanRow(2)]), demoPreview(SECOND_IMPORT_ID)],
    })
    const { user, queryClient } = await uploadAFile()
    await screen.findByRole('region', { name: 'Every row passed the check' })
    // Nothing is rejected, so the filter starts off.
    expect(screen.getByRole('checkbox', { name: 'Show the rejected rows only' })).toHaveProperty(
      'checked',
      false,
    )

    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))
    await user.click(screen.getByRole('button', { name: 'Upload another file' }))

    expect(await screen.findByRole('region', { name: 'One row is rejected' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'fixed.csv' })).toBeDefined()
    expect(figures()[0]).toBe('Rows: 60 (plain)')
    // A new preview's table starts again, on its rejected rows.
    expect(screen.getByRole('checkbox', { name: 'Show the rejected rows only' })).toHaveProperty(
      'checked',
      true,
    )
    expect(screen.getByText('Showing 1 of 60 rows')).toBeDefined()
    // The first file's rows are not kept beside the second's.
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
    expect(queryClient.getQueryData(orderImportKey(SECOND_IMPORT_ID))).toBeDefined()
  })

  test('GivenAPreview_WhenItArrives_ThenItsSummaryHeadingTakesTheFocus', async () => {
    startImportCore()

    await uploadAFile()

    const heading = await screen.findByRole('heading', { level: 2, name: 'One row is rejected' })
    await vi.waitFor(() => expect(document.activeElement).toBe(heading))
  })

  test('GivenThreeRejectedRows_WhenShown_ThenTheHeadingCountsThemAndTheCardListsEachOne', async () => {
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        rowWithPastDate(3),
        rowWithPastDate(4),
        cleanRow(5),
        rowWithPastDate(6),
      ]),
    })

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: '3 rows are rejected' })
    expect(listedRows(summary)).toEqual(['Row 3', 'Row 4', 'Row 6'])
    expect(within(summary).getByText(/2 rows should import\./)).toBeDefined()
  })

  test('GivenManyRejectedRows_WhenShown_ThenTheCardListsTheFirstFiveAndPointsAtTheTable', async () => {
    startImportCore({
      preview: previewOf(Array.from({ length: 8 }, (_, index) => rowWithPastDate(index + 2))),
    })

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: '8 rows are rejected' })
    expect(listedRows(summary)).toEqual(['Row 2', 'Row 3', 'Row 4', 'Row 5', 'Row 6'])
    expect(within(summary).getByText('And 3 more rejected rows, in the table below.')).toBeDefined()
    // With none left to import, there is nothing to confirm (FR-413).
    expect(
      within(summary).getByText(
        'No row can be imported. Each one says what to do. If you fix this file, upload it again.',
      ),
    ).toBeDefined()
    expect(within(summary).queryByText(/should import/)).toBeNull()
    // The table lists every one, with what to fix.
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(
      within(table).getAllByText(
        'The date 19/11/2026 has already passed. Change it to today or a later date.',
      ),
    ).toHaveLength(8)
  })

  test('GivenACleanFileThenASecond_WhenEachArrives_ThenEachHeadingTakesTheFocusInTheGoodTone', async () => {
    startImportCore({
      previews: [previewOf([cleanRow(2)]), previewOf([cleanRow(2), cleanRow(3)], SECOND_IMPORT_ID)],
    })
    const { user } = await uploadAFile()
    const first = await screen.findByRole('heading', {
      level: 2,
      name: 'Every row passed the check',
    })
    await vi.waitFor(() => expect(document.activeElement).toBe(first))
    expect(first.getAttribute('data-tone')).toBe('good')

    await chooseFile(user, await csvFile('a,b\n', 'second.csv'))
    await user.click(screen.getByRole('button', { name: 'Upload another file' }))

    await screen.findByText(/2 rows should import\./)
    const second = screen.getByRole('heading', { level: 2, name: 'Every row passed the check' })
    await vi.waitFor(() => expect(document.activeElement).toBe(second))
  })

  test('GivenEightRejectedRowsAmongCleanOnes_WhenShown_ThenTheMoreLineCountsOnlyTheRejected', async () => {
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        ...Array.from({ length: 4 }, (_, index) => rowWithPastDate(index + 3)),
        cleanRow(7),
        cleanRow(8),
        ...Array.from({ length: 4 }, (_, index) => rowWithPastDate(index + 9)),
      ]),
    })

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: '8 rows are rejected' })
    expect(listedRows(summary)).toEqual(['Row 3', 'Row 4', 'Row 5', 'Row 6', 'Row 9'])
    expect(within(summary).getByText('And 3 more rejected rows, in the table below.')).toBeDefined()
  })

  test('GivenExactlyFiveRejectedRows_WhenShown_ThenEachIsListedAndNoMoreLineShows', async () => {
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        ...Array.from({ length: 5 }, (_, index) => rowWithPastDate(index + 3)),
      ]),
    })

    await uploadAFile()

    const summary = await screen.findByRole('region', { name: '5 rows are rejected' })
    expect(listedRows(summary)).toHaveLength(5)
    expect(within(summary).queryByText(/more rejected/)).toBeNull()
  })

  test('GivenAPreview_WhenTheScreenIsLeft_ThenNoImportStaysInMemory', async () => {
    startImportCore()
    const { router, queryClient } = await uploadAFile()
    await screen.findByRole('region', { name: 'One row is rejected' })

    await router.navigate({ to: '/' })

    await vi.waitFor(() =>
      expect(queryClient.getQueriesData({ queryKey: ORDER_IMPORTS_KEY })).toEqual([]),
    )
  })

  test('GivenAnUploadThatFailed_WhenTheScreenIsLeft_ThenItsFileDoesNotStayInMemory', async () => {
    server.use(http.post('/api/v1/order-imports', () => HttpResponse.error()))
    const { router, queryClient } = await uploadAFile()
    await screen.findByRole('button', { name: 'Try again' })

    await router.navigate({ to: '/' })

    await vi.waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenAnUploadOnItsWay_WhenTheScreenIsLeft_ThenItsAnswerIsNotKept', async () => {
    let releaseAnswer: () => void = () => undefined
    const answered = new Promise<void>((resolve) => {
      releaseAnswer = resolve
    })
    let answeredUpload = false
    server.use(
      http.post('/api/v1/order-imports', async () => {
        await answered
        answeredUpload = true
        return HttpResponse.json(demoPreview(), { status: 201, headers: { ETag: IMPORT_ETAG } })
      }),
    )
    const { router, queryClient } = await uploadAFile()
    await screen.findByRole('status')

    await router.navigate({ to: '/' })
    releaseAnswer()

    await vi.waitFor(() => expect(answeredUpload).toBe(true))
    await vi.waitFor(() => expect(queryClient.isMutating()).toBe(0))
    expect(queryClient.getQueriesData({ queryKey: ORDER_IMPORTS_KEY })).toEqual([])
  })

  test('GivenAnAnswerThatCannotBeRead_WhenUploaded_ThenTheErrorPageShowsRatherThanNothing', async () => {
    server.use(
      http.post(
        '/api/v1/order-imports',
        () =>
          new HttpResponse('{"kind":', {
            status: 201,
            headers: { 'Content-Type': 'application/json' },
          }),
      ),
    )

    await uploadAFile()

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
  })

  test('GivenAnAnswerWithNoBody_WhenUploaded_ThenTheErrorPageShows', async () => {
    server.use(http.post('/api/v1/order-imports', () => new HttpResponse(null, { status: 201 })))

    await uploadAFile()

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
  })

  test('GivenHebrew_WhenThePreviewRenders_ThenTheTableIsRightToLeft', async () => {
    startImportCore()

    await uploadAFile({ language: 'he' })

    expect(await screen.findByRole('region', { name: 'שורה אחת נדחתה' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
    const table = screen.getByRole('table', { name: 'שורות הקובץ' })
    expect(table.closest('[dir="ltr"]')).toBeNull()
    expect(screen.getByText(/59 שורות אמורות להיות מיובאות\./)).toBeDefined()
    // The card and the table each give the reason, with what to fix.
    expect(
      screen.getAllByText(
        'תחילת חלון הזמן: חלון הזמן חייב להסתיים אחרי שהוא מתחיל. יש לתקן את שעת ההתחלה או את שעת הסיום.',
      ),
    ).toHaveLength(2)
    expect(document.title).toBe('ייבוא הזמנות · DispatchFlow')
  })
})
