import { resources } from '@dispatchflow/i18n'
import { act, screen, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { HttpResponse } from 'msw/http'
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { problem } from '../../../test/fleetCore.ts'
import {
  chooseFile,
  cleanRow,
  csvFile,
  IMPORT_ETAG,
  IMPORT_ID,
  leftOutForPastDate,
  nothingToImport,
  outcomeOf,
  previewOf,
  rejectedRow,
  startDecisionCore,
  startImportCore,
} from '../../../test/importCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { orderImportKey } from './orderImport.ts'

const MINUTE_MS = 60_000

/** A row the preview rejected for a date that has passed. */
const pastRow = (row: number) =>
  rejectedRow(row, { code: 'DATE_IN_PAST', params: { date: '2026-11-19' }, matches: [] })

const PAST_DATE_REASON =
  'The date 19/11/2026 has already passed. Change it to today or a later date, then upload the file again.'

// The preview's hour is counted on the browser's clock, from the app's own now; it runs on at the
// real one's pace, so the requests and Testing Library's waiting still work.
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true })
  vi.setSystemTime(TEST_NOW)
})
afterEach(() => {
  vi.useRealTimers()
})

/** Opens the import screen and uploads a file, as a dispatcher does, in English or Hebrew. */
async function uploadOnTheScreen({ language = 'en' }: { readonly language?: 'en' | 'he' } = {}) {
  const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) })
  if (language === 'he') {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  }
  const app = renderApp({ path: '/orders/import' })
  const [title, send] =
    language === 'he' ? ['ייבוא הזמנות', 'העלאה ובדיקה'] : ['Import orders', 'Upload and check']
  await screen.findByRole('heading', { level: 1, name: title })
  await chooseFile(user, await csvFile('a,b\n', 'orders_29-12.csv'))
  await user.click(screen.getByRole('button', { name: send }))
  return { user, ...app }
}

/** The confirm button, once the preview shows. */
const confirmButton = () => screen.findByRole('button', { name: 'Confirm import' })

/** The figures of the side column, as each name and value reads. */
function figures(): string[] {
  const list = screen.getByLabelText("The file's figures")
  return [...list.querySelectorAll('div')].map((figure) => {
    const [name, value] = figure.children
    return `${name.textContent}: ${value.textContent}`
  })
}

/** The rows a card lists, by their number. */
function listedRows(card: HTMLElement): string[] {
  return [...card.querySelectorAll(':scope ul > li > strong')].map(({ textContent }) => textContent)
}

/** The steps, each as it reads. */
function steps(): string[] {
  return within(screen.getByRole('list', { name: 'Import steps' }))
    .getAllByRole('listitem')
    .map(({ textContent }) => textContent)
}

describe('confirming a preview', () => {
  test('GivenAPreviewWithOneRejectedRow_WhenShown_ThenConfirmIsEnabledAndSaysHowManyRowsWillImport', async () => {
    startImportCore()

    await uploadOnTheScreen()

    const confirm = await confirmButton()
    expect(confirm).toHaveProperty('disabled', false)
    expect(confirm.getAttribute('aria-describedby')).not.toBeNull()
    const hint = document.getElementById(confirm.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'Confirming imports the 59 rows that should import. It leaves out the rejected row.',
    )
  })

  test('GivenAPreviewWhoseEveryRowIsRejected_WhenShown_ThenConfirmIsDisabledWithItsReason', async () => {
    startImportCore({ preview: previewOf([pastRow(2), pastRow(3)]) })

    await uploadOnTheScreen()

    const confirm = await confirmButton()
    expect(confirm).toHaveProperty('disabled', true)
    const hint = document.getElementById(confirm.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'Every row is rejected, so there is nothing to confirm. Fix the file, then upload it again.',
    )
  })

  test('GivenACleanPreview_WhenConfirmed_ThenIfMatchIsSentAndTheCountsAreShown', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })
    const core = startDecisionCore({
      confirm: () => HttpResponse.json(outcomeOf({ orders: 3, newCustomers: 2 })),
    })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    const imported = await screen.findByRole('heading', { level: 2, name: '3 orders are imported' })
    expect(core.decisions).toEqual([
      {
        call: 'confirm',
        importId: IMPORT_ID,
        ifMatch: IMPORT_ETAG,
        body: { encodingConfirmed: false },
      },
    ])
    const card = screen.getByRole('region', { name: '3 orders are imported' })
    expect(card.textContent).toContain('2 new customers are created.')
    // A new customer's orders wait for its location (FR-311, BR-14).
    expect(card.textContent).toContain('until then its orders cannot be planned.')
    expect(screen.queryByRole('region', { name: /left out/ })).toBeNull()
    expect(figures()).toEqual(['Rows: 3', 'Imported: 3', 'Left out: 0', 'New customers: 2'])
    // Every step is done, and the import can be neither confirmed nor discarded again.
    expect(steps()).toEqual(['✓Upload fileDone', '✓Check every rowDone', '✓ConfirmDone'])
    expect(screen.queryByRole('button', { name: 'Confirm import' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Discard' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Upload another file' })).toBeDefined()
    expect(screen.queryByText(/minutes left/)).toBeNull()
    await vi.waitFor(() => expect(document.activeElement).toBe(imported))
  })

  test('GivenTheServerAnswersWithRejectedRows_WhenConfirmed_ThenEachRejectedRowIsListedWithItsReason', async () => {
    startImportCore()
    startDecisionCore()
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
    const leftOut = screen.getByRole('region', { name: 'One row is left out' })
    expect(listedRows(leftOut)).toEqual(['Row 17'])
    expect(within(leftOut).getByText(PAST_DATE_REASON, { exact: false })).toBeDefined()
    // The table gives the answer's reason, not the preview's, and says the row was left out.
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getByText(PAST_DATE_REASON)).toBeDefined()
    expect(within(table).getByText('Left out')).toBeDefined()
    expect(within(table).queryByText(/The window must end after it starts/)).toBeNull()
  })

  test('GivenTheAnswerLeavesOutARowThePreviewShowedAsFine_WhenConfirmed_ThenTheAnswersListAndCountsAreShown', async () => {
    // Row 3 passed the check, and its date filled before the confirmation (ADR-172 decision 2).
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })
    startDecisionCore({
      confirm: () =>
        HttpResponse.json(
          outcomeOf({
            orders: 2,
            rejected: [
              {
                row: 3,
                errors: [{ code: 'DATE_FULL', params: { date: '2026-11-26', limit: 200 } }],
              },
            ],
          }),
        ),
    })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('heading', { level: 2, name: '2 orders are imported' }),
    ).toBeDefined()
    const leftOut = screen.getByRole('region', { name: 'One row is left out' })
    expect(listedRows(leftOut)).toEqual(['Row 3'])
    expect(figures()).toEqual(['Rows: 3', 'Imported: 2', 'Left out: 1', 'New customers: 0'])
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(
      within(table).getByText(/already holds the most orders a day can take, 200/),
    ).toBeDefined()
    expect(screen.getByText('Showing 1 of 3 rows')).toBeDefined()
    await userEvent
      .setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) })
      .click(screen.getByRole('checkbox', { name: 'Show the rejected rows only' }))
    expect(within(table).getAllByText('Imported')).toHaveLength(2)
  })

  test('GivenARowThePreviewRejected_WhenTheConfirmationImportsIt_ThenItShowsAsImported', async () => {
    // Row 3's reference was taken when the file was checked, and freed before the confirmation.
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        rejectedRow(3, {
          code: 'DUPLICATE_ORDER_REFERENCE',
          params: { date: '2026-11-26' },
          matches: [],
        }),
      ]),
    })
    startDecisionCore({ confirm: () => HttpResponse.json(outcomeOf({ orders: 2 })) })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('heading', { level: 2, name: '2 orders are imported' }),
    ).toBeDefined()
    expect(screen.queryByRole('region', { name: /left out/ })).toBeNull()
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getAllByText('Imported')).toHaveLength(2)
    expect(within(table).queryByText('Left out')).toBeNull()
    expect(within(table).queryByText(/has this reference/)).toBeNull()
  })

  test('GivenTheServerAnswersNothingToImport_WhenConfirmed_ThenEachRowsReasonIsListed', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3)]) })
    startDecisionCore({
      confirm: nothingToImport(leftOutForPastDate(2), leftOutForPastDate(3)),
    })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    const card = await screen.findByRole('region', { name: 'Nothing was imported' })
    expect(listedRows(card)).toEqual(['Row 2', 'Row 3'])
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getAllByText(PAST_DATE_REASON)).toHaveLength(2)
    expect(within(table).getAllByText('Rejected')).toHaveLength(2)
  })

  test('GivenTheServerAnswersNothingToImport_WhenConfirmed_ThenThePreviewStaysWithDiscardAndANewUploadOffered', async () => {
    startImportCore({ preview: previewOf([cleanRow(2)]) })
    startDecisionCore({ confirm: nothingToImport(leftOutForPastDate(2)) })
    const { user, queryClient } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    await screen.findByRole('region', { name: 'Nothing was imported' })
    // The preview and its ETag stay (FR-413).
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeDefined()
    expect(screen.getByRole('button', { name: 'Confirm import' })).toHaveProperty('disabled', true)
    expect(
      screen.getByText(
        'No row is valid now, so there is nothing to confirm. Upload the fixed file, or discard this preview.',
      ),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Discard' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload another file' })).toBeDefined()
  })

  test('GivenTheServerAnswersImportExpired_WhenConfirmed_ThenANewUploadIsOffered', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })
    const { user, queryClient } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    const message = await screen.findByRole('alert', {
      name: 'This preview has expired: a preview is kept for one hour.',
    })
    expect(message.textContent).toContain('Upload the same file again to check it anew')
    await vi.waitFor(() => expect(document.activeElement).toBe(message))
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    expect(screen.queryByRole('table')).toBeNull()
    expect(steps()[0]).toBe('1Upload fileCurrent step')
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
  })

  test('GivenTheServerAnswersStaleVersion_WhenConfirmed_ThenTheScreenSaysThePreviewEndedAndOffersANewUpload', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())

    const message = await screen.findByRole('alert', {
      name: /This preview ended after this page read it/,
    })
    expect(message.textContent).toContain('If it was confirmed in another tab')
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })

  test.each([
    ['IMPORT_ALREADY_CONFIRMED', 'This file is imported already: its preview was confirmed.'],
    ['IMPORT_DISCARDED', 'This preview was discarded, so nothing was imported from it.'],
  ])(
    'GivenTheServerAnswers%s_WhenConfirmed_ThenItSaysWhatHappenedAndTheUploadStepReturns',
    async (code, text) => {
      startImportCore()
      startDecisionCore({ confirm: () => problem(422, code) })
      const { user } = await uploadOnTheScreen()

      await user.click(await confirmButton())

      expect(await screen.findByRole('alert', { name: text })).toBeDefined()
      expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    },
  )

  test('GivenALostConnection_WhenConfirmed_ThenThePreviewStaysAndTryAgainSendsItAgain', async () => {
    startImportCore()
    let calls = 0
    const core = startDecisionCore({
      confirm: () => {
        calls += 1
        return calls === 1 ? HttpResponse.error() : HttpResponse.json(outcomeOf({ orders: 59 }))
      },
    })
    const { user } = await uploadOnTheScreen()

    await user.click(await confirmButton())
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
    expect(core.decisions).toHaveLength(2)
  })
})

describe('discarding a preview', () => {
  test('GivenAPreview_WhenDiscardedAndConfirmedInTheDialog_ThenTheUploadStepReturns', async () => {
    startImportCore()
    const core = startDecisionCore()
    const { user, queryClient } = await uploadOnTheScreen()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    const question = screen.getByRole('alert', { name: 'Discard this preview?' })
    await vi.waitFor(() => expect(document.activeElement).toBe(question))
    expect(core.decisions).toEqual([])
    await user.click(within(question).getByRole('button', { name: 'Discard the preview' }))

    const done = await screen.findByRole('alert', {
      name: 'The preview is discarded, and its rows are deleted.',
    })
    await vi.waitFor(() => expect(document.activeElement).toBe(done))
    expect(core.decisions).toEqual([
      { call: 'discard', importId: IMPORT_ID, ifMatch: IMPORT_ETAG, body: undefined },
    ])
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    expect(screen.queryByRole('table')).toBeNull()
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
  })

  test('GivenTheQuestion_WhenTheDispatcherKeepsThePreview_ThenNothingIsSentAndTheFocusReturns', async () => {
    startImportCore()
    const core = startDecisionCore()
    const { user } = await uploadOnTheScreen()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    await user.click(screen.getByRole('button', { name: 'Keep it' }))

    const discard = screen.getByRole('button', { name: 'Discard' })
    await vi.waitFor(() => expect(document.activeElement).toBe(discard))
    expect(core.decisions).toEqual([])
    expect(screen.getByRole('table', { name: "The file's rows" })).toBeDefined()
  })

  test('GivenAPreviewTheSweepDeleted_WhenDiscarded_ThenTheScreenSaysItIsGone', async () => {
    startImportCore()
    startDecisionCore({ discard: () => problem(404, 'NOT_FOUND', { kind: 'ImportBatch' }) })
    const { user } = await uploadOnTheScreen()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    await user.click(screen.getByRole('button', { name: 'Discard the preview' }))

    expect(
      await screen.findByRole('alert', {
        name: 'This preview no longer exists: it was discarded, or its hour passed.',
      }),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })
})

describe("the preview's hour", () => {
  test('GivenAFreshPreview_WhenShown_ThenItSaysAnHourIsLeft', async () => {
    startImportCore()

    await uploadOnTheScreen()

    expect(await screen.findByText('60 minutes left to confirm it.')).toBeDefined()
  })

  test('GivenOneMinuteLeft_WhenAMinutePasses_ThenTheScreenSaysThePreviewExpired', async () => {
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    })
    // The fixture's preview expires at 11:00 UTC.
    vi.setSystemTime(new Date('2026-11-25T10:59:00Z'))
    startImportCore()
    await uploadOnTheScreen()
    expect(await screen.findByText('One minute left to confirm it.')).toBeDefined()

    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))

    expect(
      await screen.findByRole('alert', {
        name: 'This preview has expired: a preview is kept for one hour.',
      }),
    ).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Confirm import' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })
})

describe('the words', () => {
  test('GivenTheContract_WhenItListsTheConfirmAndDiscardRefusals_ThenEachHasTextAndANextStepInBothLanguages', () => {
    const codes = [
      ...codesInOperationTable('confirmOrderImport', '422'),
      ...codesInOperationTable('discardOrderImport', '422'),
      'ROW_REFUSED',
      'STALE_VERSION',
    ]

    expect(codes).toContain('NOTHING_TO_IMPORT')
    expect(codes).toContain('IMPORT_EXPIRED')
    for (const code of codes) {
      expect(isProblemCode(code), code).toBe(true)
      if (isProblemCode(code)) {
        for (const language of ['en', 'he'] as const) {
          const { text, nextStep } = resources[language].problems.codes[code]
          expect(text, `${language} ${code}`).toMatch(/\S/)
          expect(nextStep, `${language} ${code}`).toMatch(/\S/)
        }
      }
    }
  })

  test('GivenHebrew_WhenConfirmed_ThenTheResultIsInHebrewAndRightToLeft', async () => {
    startImportCore()
    startDecisionCore()
    const { user } = await uploadOnTheScreen({ language: 'he' })

    await user.click(await screen.findByRole('button', { name: 'אישור הייבוא' }))

    expect(await screen.findByRole('region', { name: '59 הזמנות יובאו' })).toBeDefined()
    expect(screen.getByRole('region', { name: 'שורה אחת לא נכללה' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
  })
})
