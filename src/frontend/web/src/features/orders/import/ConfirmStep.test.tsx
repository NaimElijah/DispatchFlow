import { resources } from '@dispatchflow/i18n'
import { act, screen, within } from '@testing-library/react'
import { onlineManager } from '@tanstack/react-query'
import { userEvent, type UserEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { afterEach, beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { problem } from '../../../test/fleetCore.ts'
import {
  chooseFile,
  cleanRow,
  confirmedImport,
  csvFile,
  demoPreview,
  IMPORT_ETAG,
  IMPORT_ID,
  leftOutForItsWindow,
  leftOutForPastDate,
  noSuchImport,
  nothingToImport,
  outcomeOf,
  previewOf,
  rejectedRow,
  SECOND_IMPORT_ID,
  startDecisionCore,
  startImportCore,
  answerImportReads,
} from '../../../test/importCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import screenStyles from './ImportScreen.module.css?inline'
import { orderImportKey } from './orderImport.ts'
import tableStyles from './PreviewTable.module.css?inline'
import reasonStyles from './RowErrors.module.css?inline'

const MINUTE_MS = 60_000

/** A row the preview rejected for a date that has passed. */
const rowWithPastDate = (row: number) =>
  rejectedRow(row, { code: 'DATE_IN_PAST', params: { date: '2026-11-19' }, matches: [] })

/** The two customers {@link sharedAddressRow}'s address matches, by ID. */
const DANA_ID = '0190a5e2-0000-7000-8000-0000000000c1'
const YOSSI_ID = '0190a5e2-0000-7000-8000-0000000000c2'

/** A row the preview rejected because two customers share its address, which no file can fix. */
const sharedAddressRow = (row: number) =>
  rejectedRow(row, {
    code: 'AMBIGUOUS_ADDRESS',
    params: { customers: [DANA_ID, YOSSI_ID] },
    matches: [
      { customerId: DANA_ID, name: 'Dana Levi', address: "Herzl 5, Be'er Sheva" },
      { customerId: YOSSI_ID, name: 'Yossi Cohen', address: "Herzl 5, Be'er Sheva" },
    ],
  })

const WINDOW_REASON =
  'Window start: The window must end after it starts. Correct the start or the end.'

const PAST_DATE_REASON =
  'The date 19/11/2026 has already passed. Change it to today or a later date.'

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
async function uploadAFile({ language = 'en' }: { readonly language?: 'en' | 'he' } = {}) {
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

/** The words under *Confirm import*, which its `aria-describedby` names. */
const confirmHint = (confirm: HTMLElement) =>
  document.getElementById(confirm.getAttribute('aria-describedby') ?? '')?.textContent

/** Whether a button of this name can't be pressed now. */
const isDisabled = (name: string) =>
  screen.getByRole<HTMLButtonElement>('button', { name }).disabled

/** Asks to discard the preview, and says yes. */
async function discardPreview(user: UserEvent): Promise<void> {
  await user.click(await screen.findByRole('button', { name: 'Discard' }))
  await user.click(screen.getByRole('button', { name: 'Discard the preview' }))
}

/** Uploads a second file, from the button the screen shows now. */
async function uploadNextFile(user: UserEvent, button: string): Promise<void> {
  await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))
  await user.click(screen.getByRole('button', { name: button }))
}

/** An answer the core holds until `releaseAnswer` is called, to look at the screen first. */
function holdImportAnswer(call: 'upload' | 'confirm' | 'discard', response: () => Response) {
  let releaseAnswer: () => void = () => undefined
  const released = new Promise<void>((resolve) => {
    releaseAnswer = resolve
  })
  let received = 0
  const path = call === 'upload' ? '' : `/:importId/${call}`
  server.use(
    http.post(`/api/v1/order-imports${path}`, async () => {
      received += 1
      await released
      return response()
    }),
  )
  return { releaseAnswer: () => releaseAnswer(), countRequests: () => received }
}

/** Fakes the timers too, so the hour can pass, and a failed read's retries need no real waiting. */
const fakeTheClock = () =>
  vi.useFakeTimers({
    toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
    shouldAdvanceTime: true,
  })

/** Ends the preview's hour: the countdown is redrawn once in each act, so the clock moves first. */
async function endTheHour(): Promise<void> {
  vi.setSystemTime(TEST_NOW.getTime() + 60 * MINUTE_MS)
  await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
}

/** An answer that isn't the core's, such as a proxy's, which a read is sent again after. */
const badGateway = () => new HttpResponse('<html></html>', { status: 502 })

/** A 503 of something in front of the core: the core's own has a problem. */
const proxyBusy = () => new HttpResponse('<html></html>', { status: 503 })

/** What a failure says beside its Try again while the orders may be in already (ADR-172). */
const MAY_BE_IN =
  'The orders may be in already. Press Try again to find out, and do not upload the file again until then.'

/** The two sentences of a preview that advise uploading its file again. */
const adviceToUploadAgain = () => [
  ...screen.queryAllByText(/upload all of it again/),
  ...screen.queryAllByText(/After that, upload the file again/),
]

/** `getOrderImport` holds its answer until `releaseAnswer` is called, to look at the screen first. */
function holdImportRead(response: () => Response) {
  let releaseAnswer: () => void = () => undefined
  const released = new Promise<void>((resolve) => {
    releaseAnswer = resolve
  })
  server.use(
    http.get('/api/v1/order-imports/:importId', async () => {
      await released
      return response()
    }),
  )
  return { releaseAnswer: () => releaseAnswer() }
}

/** `getOrderImport` answers with `response`, and counts how many times it was asked. */
function answerAndCountReads(response: () => Response): () => number {
  let reads = 0
  answerImportReads(() => {
    reads += 1
    return response()
  })
  return () => reads
}

/** The core still has the demo's preview, as `getOrderImport` answers it. */
const stillAPreview = () => HttpResponse.json(demoPreview(), { headers: { ETag: IMPORT_ETAG } })

/** The core has the import as confirmed, as `getOrderImport` answers it: with no `ETag`. */
const answerImportReadsAsConfirmed = () =>
  answerImportReads(() => HttpResponse.json(confirmedImport()))

/** What the screen says once it knows that the import was stored. */
const importedAlreadyAlert = () =>
  screen.findByRole('alert', { name: 'This preview was confirmed already: its orders are in.' })

/** The demo's file, then one of a single good row. */
const startCoreWithTwoPreviews = () =>
  startImportCore({ previews: [demoPreview(), previewOf([cleanRow(2)], SECOND_IMPORT_ID)] })

describe('confirming a preview', () => {
  test('GivenAPreviewWithOneRejectedRow_WhenShown_ThenConfirmIsEnabledAndSaysHowManyRowsWillImport', async () => {
    startImportCore()

    await uploadAFile()

    const confirm = await confirmButton()
    expect(confirm).toHaveProperty('disabled', false)
    expect(confirm.getAttribute('aria-describedby')).not.toBeNull()
    const hint = document.getElementById(confirm.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'Confirming imports 59 rows of orders_29-12.csv. It leaves out the rejected row.',
    )
    // The file's name may mix scripts, so it keeps its own reading order (NFR-136).
    expect(hint?.querySelector('bdi')?.textContent).toBe('orders_29-12.csv')
  })

  test('GivenAPreviewOfManyRows_WhenShown_ThenConfirmComesBeforeTheRowsInThePage', async () => {
    // Below the wide layout the page is one column, in this order: Confirm import must not sit
    // under a thousand rows.
    startImportCore()

    await uploadAFile()

    const confirm = await confirmButton()
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(confirm.compareDocumentPosition(table) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
    // The summary still comes first.
    const summary = screen.getByRole('region', { name: 'One row is rejected' })
    expect(summary.compareDocumentPosition(confirm) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  test('GivenAPreviewWhoseEveryRowIsRejected_WhenShown_ThenConfirmIsDisabledWithItsReason', async () => {
    startImportCore({ preview: previewOf([rowWithPastDate(2), rowWithPastDate(3)]) })

    await uploadAFile()

    const confirm = await confirmButton()
    expect(confirm).toHaveProperty('disabled', true)
    const hint = document.getElementById(confirm.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'Every row is rejected, so there is nothing to confirm. If you fix this file, upload it again.',
    )
  })

  test('GivenACleanPreview_WhenConfirmed_ThenIfMatchIsSentAndTheCountsAreShown', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })
    const core = startDecisionCore({
      confirm: () => HttpResponse.json(outcomeOf({ orders: 3, newCustomers: 2 })),
    })
    const { user } = await uploadAFile()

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
    // The flagged list opens without the customers flagged only for an import, so the text says how
    // to see them.
    expect(card.textContent).toContain(
      'To see them, open Flagged addresses and choose "Created by an import".',
    )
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
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
    const leftOut = screen.getByRole('region', { name: 'One row is left out' })
    expect(listedRows(leftOut)).toEqual(['Row 17'])
    expect(within(leftOut).getByText(WINDOW_REASON, { exact: false })).toBeDefined()
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getByText(WINDOW_REASON)).toBeDefined()
    expect(within(table).getByText('Left out')).toBeDefined()
  })

  test('GivenARowTheCoreCouldRead_WhenTheConfirmationLeavesItOutForAnotherReason_ThenTheAnswersReasonShows', async () => {
    // Row 3's reference was taken at the check; by the confirmation, its date had filled too.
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
    startDecisionCore({
      confirm: () =>
        HttpResponse.json(
          outcomeOf({
            orders: 1,
            rejected: [
              {
                row: 3,
                errors: [{ code: 'DATE_FULL', params: { date: '2026-11-26', limit: 200 } }],
              },
            ],
          }),
        ),
    })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const leftOut = await screen.findByRole('region', { name: 'One row is left out' })
    expect(within(leftOut).getByText(/already holds the most orders a day can take/)).toBeDefined()
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getByText(/already holds the most orders a day can take/)).toBeDefined()
    expect(within(table).queryByText(/has this reference/)).toBeNull()
    expect(within(leftOut).queryByText(/has this reference/)).toBeNull()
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
    const { user } = await uploadAFile()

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
      .click(screen.getByRole('checkbox', { name: 'Show only the rows left out' }))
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
    const { user } = await uploadAFile()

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
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const card = await screen.findByRole('region', { name: 'Nothing was imported' })
    expect(card.textContent).toContain(
      'The preview is kept. Each row says what to do. If you fix this file, upload it again; if not, discard the preview.',
    )
    expect(listedRows(card)).toEqual(['Row 2', 'Row 3'])
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getAllByText(PAST_DATE_REASON)).toHaveLength(2)
    expect(within(table).getAllByText('Rejected')).toHaveLength(2)
  })

  test('GivenTheServerAnswersNothingToImport_WhenConfirmed_ThenThePreviewStaysWithDiscardAndANewUploadOffered', async () => {
    startImportCore({ preview: previewOf([cleanRow(2)]) })
    // A second customer registered at the row's address since the preview: no file can fix that.
    startDecisionCore({
      confirm: nothingToImport({
        row: 2,
        errors: [{ code: 'AMBIGUOUS_ADDRESS', params: { customers: [DANA_ID, YOSSI_ID] } }],
      }),
    })
    const { user, queryClient } = await uploadAFile()

    await user.click(await confirmButton())

    await screen.findByRole('region', { name: 'Nothing was imported' })
    // The preview and its ETag stay (FR-413).
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeDefined()
    expect(screen.getByRole('button', { name: 'Confirm import' })).toHaveProperty('disabled', true)
    expect(
      screen.getByText(
        'No row is valid now, so there is nothing to confirm. If you fix this file, upload it again; if not, discard this preview.',
      ),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Discard' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload another file' })).toBeDefined()
  })

  test('GivenTheServerAnswersImportExpired_WhenConfirmed_ThenANewUploadIsOffered', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })
    const { user, queryClient } = await uploadAFile()

    await user.click(await confirmButton())

    const message = await screen.findByRole('alert', {
      name: 'This preview has expired: a preview is kept for one hour.',
    })
    expect(message.textContent).toContain('Upload its file again to check it anew')
    await vi.waitFor(() => expect(document.activeElement).toBe(message))
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    expect(screen.queryByRole('table')).toBeNull()
    expect(steps()[0]).toBe('1Upload fileCurrent step')
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
  })

  test('GivenTheServerAnswersStaleVersion_WhenConfirmed_ThenTheScreenSaysThePreviewEndedAndOffersANewUpload', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    answerImportReads(noSuchImport)
    const { user, queryClient } = await uploadAFile()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('alert', {
        name: 'This preview no longer exists: it was discarded, or its hour passed.',
      }),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
  })

  test.each([
    ['LostAnswer', () => HttpResponse.error()],
    ['BadGateway', badGateway],
    ['StaleVersion', () => problem(412, 'STALE_VERSION')],
  ])(
    'GivenA%sOfAStoredConfirmation_WhenItArrives_ThenItSaysTheFileIsImportedAndNotToUploadIt',
    async (_, confirm) => {
      startImportCore()
      const core = startDecisionCore({ confirm })
      answerImportReadsAsConfirmed()
      const { user } = await uploadAFile()

      await user.click(await confirmButton())

      expect((await importedAlreadyAlert()).textContent).toContain('Do not upload its file again')
      expect(core.decisions).toHaveLength(1)
    },
  )

  test('GivenALostAnswerOfAConfirmationThatLeftARowOut_WhenTheCoreIsAsked_ThenTheRowIsListedWithItsReason', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(() =>
      HttpResponse.json({ ...confirmedImport(), rejected: [leftOutForItsWindow(17)] }),
    )
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await importedAlreadyAlert()
    // The table's rows are gone with the preview, so the rows the answer would have shown are here,
    // in a card of their own under the upload step, which many of them would push down the page.
    const card = screen.getByRole('region', { name: 'One row is left out' })
    expect(card.textContent).toContain(
      'Keep this page open until you are done, and open New order, if you need it, in another tab: the list goes once you leave this page or upload another file. Each row says what to do. Upload the rows you fix in a file of their own, never the whole file: uploading an imported row again can add its order twice.',
    )
    expect(within(card).getAllByRole('listitem')[0].textContent).toMatch(/^Row 17/)
    expect(card.textContent).toContain(WINDOW_REASON)
    const upload = screen.getByRole('button', { name: 'Upload and check' })
    expect(upload.compareDocumentPosition(card) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  test('GivenManyRowsLeftOut_WhenTheCoreIsAsked_ThenEveryOneIsListedSinceNoTableIsLeft', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const rows = Array.from({ length: 8 }, (_, index) => index + 3)
    answerImportReads(() =>
      HttpResponse.json({ ...confirmedImport(), rejected: rows.map(leftOutForItsWindow) }),
    )
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const message = await importedAlreadyAlert()
    const card = screen.getByRole('region', { name: '8 rows are left out' })
    expect(listedRows(card)).toEqual(rows.map((row) => `Row ${row}`))
    expect(within(card).queryByText(/more rejected/)).toBeNull()
    // The card may start below the window's edge, so the message says that rows are missing. It lists
    // none of them: sixty would push the upload step under it off the screen.
    expect(within(message).getByText('8 rows are left out. They are listed below.')).toBeDefined()
    expect(message.textContent).toMatch(/listed below\.Do not upload its file again\./)
    expect(within(message).queryAllByRole('listitem')).toEqual([])
  })

  test('GivenAConfirmedImportThatLeftNothingOut_WhenTheCoreIsAsked_ThenNoRowIsListed', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReadsAsConfirmed()
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const message = await importedAlreadyAlert()
    expect(message.textContent).toBe(
      'This preview was confirmed already: its orders are in.Do not upload its file again. If some of its rows were rejected, upload only the rows you fix, in a file of their own.',
    )
    expect(screen.queryByRole('region', { name: /left out/ })).toBeNull()
    expect(screen.queryByText(/left out/)).toBeNull()
  })

  test('GivenALostAnswerAndAReadThatFailsToo_WhenTheWindowIsShownAgain_ThenOnlyTryAgainAsksTheCore', async () => {
    fakeTheClock()
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(badGateway)
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    // One failure, told once, though the confirmation and the read both failed.
    expect(screen.getAllByRole('alert')).toHaveLength(1)
    expect(document.activeElement).toBe(screen.getByRole('alert'))
    // Only the core knows whether the orders are in, so the file must wait for its answer.
    expect(screen.getByRole('alert').textContent).toContain(MAY_BE_IN)
    answerImportReadsAsConfirmed()

    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
      await vi.advanceTimersByTimeAsync(1_000)
    })

    // An answer nobody asked for would take the preview away, with nothing said.
    expect(screen.getByRole('table', { name: "The file's rows" })).toBeDefined()
    await user.click(tryAgain)
    expect(await importedAlreadyAlert()).toBeDefined()
  })

  test('GivenAnAnswerThatIsNotTheCores_WhenConfirmed_ThenTryAgainIsOfferedAndTheFailureTakesTheFocus', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => new HttpResponse('<html></html>', { status: 502 }) })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
    await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('alert')))
  })

  test('GivenADoublePress_WhenDiscarding_ThenOneDiscardIsSent', async () => {
    startImportCore()
    const core = startDecisionCore()
    const { user } = await uploadAFile()
    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    const button = screen.getByRole('button', { name: 'Discard the preview' })

    act(() => {
      button.click()
      button.click()
    })

    expect(await screen.findByRole('alert', { name: /The preview is discarded/ })).toBeDefined()
    expect(core.decisions).toHaveLength(1)
  })

  test('GivenADoublePress_WhenConfirming_ThenOneConfirmationIsSentAndItsResultShows', async () => {
    startImportCore()
    const core = startDecisionCore()
    await uploadAFile()
    const button = await confirmButton()

    act(() => {
      button.click()
      button.click()
    })

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
    expect(core.decisions).toHaveLength(1)
  })

  test('GivenEveryRowRefusedAtConfirmation_WhenShown_ThenTheFiguresCountThemAsRejected', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3)]) })
    startDecisionCore({ confirm: nothingToImport(leftOutForPastDate(2), leftOutForPastDate(3)) })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await screen.findByRole('heading', { level: 2, name: 'Nothing was imported' })
    expect(figures()).toEqual(['Rows: 2', 'Should import: 0', 'Rejected: 2'])
  })

  test.each([
    ['IMPORT_ALREADY_CONFIRMED', 'This preview was confirmed already: its orders are in.'],
    ['IMPORT_DISCARDED', 'This preview was discarded, so nothing was imported from it.'],
  ])(
    'GivenTheServerAnswers%s_WhenConfirmed_ThenItSaysWhatHappenedAndTheUploadStepReturns',
    async (code, text) => {
      startImportCore()
      startDecisionCore({ confirm: () => problem(422, code) })
      const { user } = await uploadAFile()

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
    const { user } = await uploadAFile()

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
    const { user, queryClient } = await uploadAFile()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    const question = screen.getByRole('alert', { name: 'Discard this preview?' })
    await vi.waitFor(() => expect(document.activeElement).toBe(question))
    expect(core.decisions).toEqual([])
    await user.click(within(question).getByRole('button', { name: 'Discard the preview' }))

    const done = await screen.findByRole('alert', {
      name: 'The preview is discarded, and nothing was imported from it.',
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
    const { user } = await uploadAFile()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    await user.click(screen.getByRole('button', { name: 'Keep it' }))

    const discard = screen.getByRole('button', { name: 'Discard' })
    await vi.waitFor(() => expect(document.activeElement).toBe(discard))
    expect(core.decisions).toEqual([])
    expect(screen.getByRole('table', { name: "The file's rows" })).toBeDefined()
  })

  test('GivenAPreviewTheSweepExpired_WhenDiscarded_ThenTheCoreIsAskedAndTheScreenSaysItIsGone', async () => {
    // The sweep keeps the import and moves its version, so the discard meets 412; the read says why.
    startImportCore()
    startDecisionCore({ discard: () => problem(412, 'STALE_VERSION') })
    let reads = 0
    answerImportReads(() => {
      reads += 1
      return noSuchImport()
    })
    const { user } = await uploadAFile()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    await user.click(screen.getByRole('button', { name: 'Discard the preview' }))

    expect(
      await screen.findByRole('alert', {
        name: 'This preview no longer exists: it was discarded, or its hour passed.',
      }),
    ).toBeDefined()
    expect(reads).toBe(1)
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })
})

describe('while a decision is on its way', () => {
  test('GivenAConfirmationOnItsWay_WhenWaitedFor_ThenNeitherItNorADiscardCanBeSent', async () => {
    startImportCore()
    const core = holdImportAnswer('confirm', () => HttpResponse.json(outcomeOf({ orders: 59 })))
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    expect(isDisabled('Confirm import')).toBe(true)
    expect(isDisabled('Discard')).toBe(true)
    expect(steps()[2]).toBe('3ConfirmCurrent step')
    // While it runs, a screen reader hears what is happening (NFR-46).
    expect(screen.getByRole('status').textContent).toBe('Checking every row again and importing…')
    core.releaseAnswer()
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    expect(core.countRequests()).toBe(1)
    expect(screen.queryByRole('status')).toBeNull()
  })

  test('GivenTheDiscardQuestionOpen_WhenAConfirmationIsOnItsWay_ThenTheDiscardCannotBeSent', async () => {
    startImportCore()
    const core = holdImportAnswer('confirm', () => HttpResponse.json(outcomeOf({ orders: 59 })))
    const { user } = await uploadAFile()

    await user.click(await screen.findByRole('button', { name: 'Discard' }))
    await user.click(await confirmButton())

    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    expect(isDisabled('Discard the preview')).toBe(true)
    core.releaseAnswer()
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
  })

  test('GivenADiscardOnItsWay_WhenWaitedFor_ThenNothingElseCanBeSentOrKept', async () => {
    startImportCore()
    const core = holdImportAnswer('discard', () => new HttpResponse(null, { status: 204 }))
    const { user } = await uploadAFile()

    await discardPreview(user)

    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    expect(isDisabled('Confirm import')).toBe(true)
    expect(isDisabled('Discard the preview')).toBe(true)
    expect(isDisabled('Keep it')).toBe(true)
    core.releaseAnswer()
    await screen.findByRole('alert', { name: /The preview is discarded/ })
  })
})

describe('a decision that fails', () => {
  test('GivenALostConnection_WhenDiscarded_ThenItSaysSoAndTryAgainSendsItAgain', async () => {
    startImportCore()
    let calls = 0
    const core = startDecisionCore({
      discard: () => {
        calls += 1
        return calls === 1 ? HttpResponse.error() : new HttpResponse(null, { status: 204 })
      },
    })
    const { user } = await uploadAFile()

    await discardPreview(user)
    expect(
      await screen.findByRole('alert', { name: 'The server could not be reached.' }),
    ).toBeDefined()
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('alert', { name: /The preview is discarded/ })).toBeDefined()
    expect(core.decisions.map(({ ifMatch }) => ifMatch)).toEqual([IMPORT_ETAG, IMPORT_ETAG])
  })

  test('GivenAFailedDiscard_WhenThePreviewIsKeptAndDiscardIsAskedAgain_ThenTheOldFailureIsGone', async () => {
    startImportCore()
    startDecisionCore({ discard: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await discardPreview(user)
    await screen.findByRole('alert', { name: 'The server could not be reached.' })

    await user.click(screen.getByRole('button', { name: 'Keep it' }))
    await user.click(screen.getByRole('button', { name: 'Discard' }))

    expect(screen.getByRole('alert', { name: 'Discard this preview?' })).toBeDefined()
    expect(screen.queryByRole('alert', { name: 'The server could not be reached.' })).toBeNull()
  })

  test.each(['confirm', 'discard'])(
    'GivenTheBrowserOffline_WhenAPreviewIsSentTo%s_ThenItSaysSoAtOnceRatherThanWait',
    async (call) => {
      startImportCore()
      startDecisionCore({
        confirm: () => HttpResponse.error(),
        discard: () => HttpResponse.error(),
      })
      const { user } = await uploadAFile()
      await confirmButton()
      onTestFinished(() => onlineManager.setOnline(true))
      act(() => onlineManager.setOnline(false))

      await (call === 'confirm' ? user.click(await confirmButton()) : discardPreview(user))

      expect(
        await screen.findByRole('alert', { name: 'The server could not be reached.' }),
      ).toBeDefined()
    },
  )

  test.each([
    [412, 'STALE_VERSION', /This preview no longer exists/],
    [422, 'IMPORT_ALREADY_CONFIRMED', /This preview was confirmed already/],
    [422, 'IMPORT_DISCARDED', /This preview was discarded/],
    [422, 'IMPORT_EXPIRED', /This preview has expired/],
  ])(
    'GivenTheServerAnswers%i%s_WhenDiscarded_ThenItSaysWhatHappenedAndThePreviewLeavesTheCache',
    async (status, code, text) => {
      startImportCore()
      startDecisionCore({ discard: () => problem(status, code) })
      answerImportReads(noSuchImport)
      const { user, queryClient } = await uploadAFile()

      await discardPreview(user)

      expect(await screen.findByRole('alert', { name: text })).toBeDefined()
      expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
      expect(queryClient.getQueryData(orderImportKey(IMPORT_ID))).toBeUndefined()
    },
  )

  test('GivenAPreviewTheSweepDeleted_WhenConfirmed_ThenTheScreenSaysItIsGone', async () => {
    startImportCore()
    startDecisionCore({
      confirm: () => problem(404, 'NOT_FOUND', { kind: 'ImportBatch', id: IMPORT_ID }),
    })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    expect(
      await screen.findByRole('alert', { name: /This preview no longer exists/ }),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })

  test('GivenAPreviewTheSweepDeleted_WhenReadAgain_ThenTheScreenSaysItIsGone', async () => {
    startImportCore()
    answerImportReads(noSuchImport)
    const { queryClient } = await uploadAFile()
    await confirmButton()

    act(() => void queryClient.invalidateQueries({ queryKey: orderImportKey(IMPORT_ID) }))

    expect(
      await screen.findByRole('alert', { name: /This preview no longer exists/ }),
    ).toBeDefined()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Confirm import' })).toBeNull()
  })
})

describe('a new upload', () => {
  test.each([
    ['Discarded', () => new HttpResponse(null, { status: 204 })],
    ['Ended', () => problem(412, 'STALE_VERSION')],
  ])('GivenAPreview%s_WhenTheNextFileIsUploaded_ThenItsPreviewShows', async (_, discard) => {
    startCoreWithTwoPreviews()
    answerImportReads(noSuchImport)
    const core = startDecisionCore({
      discard,
      confirm: () => HttpResponse.json(outcomeOf({ orders: 1 })),
    })
    const { user } = await uploadAFile()
    await discardPreview(user)
    await screen.findByRole('button', { name: 'Upload and check' })

    await uploadNextFile(user, 'Upload and check')

    expect(await screen.findByRole('region', { name: 'Every row passed the check' })).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
    await user.click(await confirmButton())
    await screen.findByRole('heading', { level: 2, name: 'One order is imported' })
    expect(core.decisions.at(-1)?.importId).toBe(SECOND_IMPORT_ID)
  })

  test('GivenAConfirmedImport_WhenTheFixedFileIsUploaded_ThenItsPreviewShowsAndCanBeConfirmed', async () => {
    startCoreWithTwoPreviews()
    const core = startDecisionCore()
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })

    await uploadNextFile(user, 'Upload another file')

    expect(await screen.findByRole('region', { name: 'Every row passed the check' })).toBeDefined()
    expect(screen.queryByText('59 orders are imported')).toBeNull()
    await user.click(await confirmButton())
    await vi.waitFor(() =>
      expect(core.decisions.map(({ importId }) => importId)).toEqual([IMPORT_ID, SECOND_IMPORT_ID]),
    )
  })
})

describe("the answer's reasons", () => {
  test('GivenARowRefusedForTwoReasons_WhenNothingIsImported_ThenBothAreListedUnderItsOneRow', async () => {
    startImportCore({ preview: previewOf([cleanRow(2)]) })
    startDecisionCore({
      confirm: nothingToImport({
        row: 2,
        errors: [
          { code: 'DATE_IN_PAST', params: { date: '2026-11-19' } },
          { code: 'DUPLICATE_ORDER_REFERENCE', params: { date: '2026-11-19' } },
        ],
      }),
    })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const card = await screen.findByRole('region', { name: 'Nothing was imported' })
    expect(within(card).getAllByText(/^Row \d+$/)).toHaveLength(1)
    expect(within(card).getByText(/The date 19\/11\/2026 has already passed/)).toBeDefined()
    expect(within(card).getByText(/has this reference/)).toBeDefined()
  })

  test('GivenARowMatchingTwoCustomers_WhenTheConfirmationLeavesItOut_ThenBothAreStillNamed', async () => {
    const first = '0190a5e2-0000-7000-8000-0000000000c1'
    const second = '0190a5e2-0000-7000-8000-0000000000c2'
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        rejectedRow(3, {
          code: 'AMBIGUOUS_ADDRESS',
          params: { customers: [first, second] },
          matches: [
            { customerId: first, name: 'Dana Levi', address: "Herzl 5, Be'er Sheva" },
            { customerId: second, name: 'Yossi Cohen', address: "Herzl 5, Be'er Sheva" },
          ],
        }),
      ]),
    })
    // The confirmation names the customers by ID alone, as the contract's ImportRowReason has it.
    startDecisionCore({
      confirm: () =>
        HttpResponse.json(
          outcomeOf({
            orders: 1,
            rejected: [
              {
                row: 3,
                errors: [{ code: 'AMBIGUOUS_ADDRESS', params: { customers: [first, second] } }],
              },
            ],
          }),
        ),
    })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const leftOut = await screen.findByRole('region', { name: 'One row is left out' })
    expect(within(leftOut).getByText('Dana Levi')).toBeDefined()
    expect(within(leftOut).getByText('Yossi Cohen')).toBeDefined()
  })

  test('GivenTheDemosUnreadableRow_WhenTheConfirmationLeavesItOut_ThenItsCellsStillShowAsTheFileHasThem', async () => {
    startImportCore()
    // The core never reads the row again: it answers the very error the preview showed.
    startDecisionCore({
      confirm: () =>
        HttpResponse.json(
          outcomeOf({
            orders: 59,
            rejected: [
              {
                row: 17,
                errors: [
                  {
                    code: 'FIELD_REFUSED',
                    params: { column: 'WINDOW_START', refusal: 'INVALID_TIME_WINDOW' },
                  },
                ],
              },
            ],
          }),
        ),
    })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).getByText('Liat Levi')).toBeDefined()
    expect(within(table).getByText('Left out')).toBeDefined()
    expect(within(table).getByText(/The window must end after it starts/)).toBeDefined()
  })

  test('GivenNothingToImport_WhenConfirmed_ThenItsHeadingTakesTheFocusAndItIsSaidOnce', async () => {
    startImportCore({ preview: previewOf([cleanRow(2)]) })
    startDecisionCore({ confirm: nothingToImport(leftOutForPastDate(2)) })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const heading = await screen.findByRole('heading', { level: 2, name: 'Nothing was imported' })
    await vi.waitFor(() => expect(document.activeElement).toBe(heading))
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenACleanPreview_WhenShown_ThenConfirmSaysNothingOfRowsLeftOut', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })

    await uploadAFile()

    expect(confirmHint(await confirmButton())).toBe(
      'Confirming imports 3 rows of orders_29-12.csv.',
    )
  })
})

describe('a second file', () => {
  test('GivenAFailedConfirmation_WhenAnotherFileIsUploaded_ThenTheOldFailureIsGone', async () => {
    startCoreWithTwoPreviews()
    // The core's own answer: nothing was stored, so another file may go.
    startDecisionCore({ confirm: () => problem(503, 'TRY_AGAIN_LATER') })
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('button', { name: 'Try again' })

    await uploadNextFile(user, 'Upload another file')

    await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheDiscardQuestion_WhenAnotherFileIsUploaded_ThenItIsNotAskedOfTheNewFile', async () => {
    startCoreWithTwoPreviews()
    const { user } = await uploadAFile()
    await user.click(await screen.findByRole('button', { name: 'Discard' }))

    await uploadNextFile(user, 'Upload another file')

    await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(screen.queryByRole('alert', { name: 'Discard this preview?' })).toBeNull()
  })

  test('GivenAConfirmationOnItsWay_WhenAnotherFileIsChosen_ThenTheUploadWaitsForItsAnswer', async () => {
    startCoreWithTwoPreviews()
    const core = holdImportAnswer('confirm', () => HttpResponse.json(outcomeOf({ orders: 59 })))
    const { user } = await uploadAFile()
    await confirmButton()
    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))

    await user.click(await confirmButton())

    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    expect(isDisabled('Upload another file')).toBe(true)
    core.releaseAnswer()
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
  })

  test('GivenAnotherFileOnItsWay_WhenThePreviewIsShown_ThenItCanBeNeitherConfirmedNorDiscarded', async () => {
    startImportCore()
    const { user } = await uploadAFile()
    await confirmButton()
    const core = holdImportAnswer('upload', () => problem(422, 'IMPORT_FILE_NOT_UTF8'))

    await uploadNextFile(user, 'Upload another file')

    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    expect(isDisabled('Confirm import')).toBe(true)
    expect(isDisabled('Discard')).toBe(true)
    core.releaseAnswer()
    await screen.findByRole('alert')
    expect(isDisabled('Confirm import')).toBe(false)
  })
})

describe('a file sent before the import is in', () => {
  test.each([
    [
      'TheConfirmationImportsIt',
      () => HttpResponse.json(outcomeOf({ orders: 59 })),
      () => screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
      0,
    ],
    [
      'ItTurnsOutToBeConfirmed',
      () => problem(412, 'STALE_VERSION'),
      () => importedAlreadyAlert(),
      1,
    ],
  ])(
    'GivenAFixedFileWhoseUploadWasLost_When%s_ThenNothingOffersToSendThatFileAgain',
    async (_, confirm, imported, alerts) => {
      startImportCore()
      startDecisionCore({ confirm })
      answerImportReadsAsConfirmed()
      const { user } = await uploadAFile()
      await confirmButton()
      server.use(http.post('/api/v1/order-imports', () => HttpResponse.error()))
      await uploadNextFile(user, 'Upload another file')
      await screen.findByRole('button', { name: 'Try again' })

      await user.click(await confirmButton())

      // It holds the orders that are in now, and those with no reference would be added twice.
      await imported()
      expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
      expect(screen.queryAllByRole('alert')).toHaveLength(alerts)
      expect(screen.getByLabelText('Orders file').textContent).toBe('Choose a CSV file')
    },
  )
})

describe('a file while the orders may be in already', () => {
  /** What the box holds, and whether it and the button beside it can be pressed. */
  const uploadBoxState = () => {
    const box = screen.getByLabelText<HTMLButtonElement>('Orders file')
    return { file: box.textContent, box: !box.disabled, send: !isDisabled('Upload another file') }
  }

  test('GivenALostAnswer_WhenAFileWasChosenBefore_ThenItIsHeldUntilTheCoreRefusesAConfirmation', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await confirmButton()
    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))
    expect(uploadBoxState()).toEqual({ file: 'fixed.csv', box: true, send: true })

    await user.click(await confirmButton())

    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(uploadBoxState()).toEqual({ file: 'fixed.csv', box: false, send: false })
    // Discarding stays: the core refuses it once the orders are in.
    expect(isDisabled('Discard')).toBe(false)

    startDecisionCore({ confirm: () => problem(422, 'ENCODING_NOT_CONFIRMED') })
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await screen.findByRole('alert', { name: /not saved as UTF-8/ })
    expect(uploadBoxState()).toEqual({ file: 'fixed.csv', box: true, send: true })
  })

  test('GivenALostAnswerAndAVersionThatMoved_WhenTheImportIsAPreviewStill_ThenNothingIsHeldWithNoReason', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await confirmButton()
    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))
    await user.click(await confirmButton())
    await screen.findByText(MAY_BE_IN)
    // The version that moved settles the lost confirmation, and the preview shows it stored nothing.
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await vi.waitFor(() =>
      expect(uploadBoxState()).toEqual({ file: 'fixed.csv', box: true, send: true }),
    )
    expect(screen.queryByRole('alert')).toBeNull()
    expect(isDisabled('Confirm import')).toBe(false)
  })

  // The failed upload's alert has the confirmation's title. When it kept its own Try again beside
  // the confirmation's, a day came in twice.
  test.each([
    ['ThePreviewStill', stillAPreview, 'The server could not be reached.'],
    ['AReadThatFails', () => problem(500, 'UNEXPECTED_ERROR'), 'Something went wrong.'],
    ['ThePreviewGone', noSuchImport, 'The server could not be reached.'],
  ])(
    'GivenAnUploadThatFailedThenALostAnswerAnd%s_WhenShown_ThenOnlyTheConfirmationOffersTryAgain',
    async (_, read, name) => {
      startImportCore()
      startDecisionCore({ confirm: () => HttpResponse.error() })
      const { user } = await uploadAFile()
      await confirmButton()
      const { uploads } = startImportCore({ answer: () => HttpResponse.error() })
      await uploadNextFile(user, 'Upload another file')
      await screen.findByRole('button', { name: 'Try again' })
      answerImportReads(read)

      await user.click(await confirmButton())

      const warning = await screen.findByText(MAY_BE_IN)
      const alert = warning.closest<HTMLElement>('[role="alert"]')
      expect(alert).toBe(screen.getAllByRole('alert', { name })[0])
      const tryAgain = screen.getByRole('button', { name: 'Try again' })
      expect(alert?.contains(tryAgain)).toBe(true)
      expect(uploadBoxState()).toEqual({ file: 'fixed.csv', box: false, send: false })
      expect(uploads).toHaveLength(1)
    },
  )

  test('GivenAHeldUpload_WhenTheImportTurnsOutNotToBeIn_ThenItsTryAgainReturns', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await confirmButton()
    startImportCore({ answer: () => HttpResponse.error() })
    await uploadNextFile(user, 'Upload another file')
    await screen.findByRole('button', { name: 'Try again' })
    answerImportReads(noSuchImport)
    await user.click(await confirmButton())
    await screen.findByText(MAY_BE_IN)
    startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    await screen.findByRole('alert', { name: /This preview has expired/ })
    const next = startImportCore({ preview: previewOf([cleanRow(2)], SECOND_IMPORT_ID) })

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('region', { name: 'Every row passed the check' })).toBeDefined()
    expect(next.uploads.map(({ fileName }) => fileName)).toEqual(['fixed.csv'])
  })

  test('GivenAnUploadTheCoreRefusedThenALostAnswer_WhenNothingWasStored_ThenTheRefusalIsStillSaid', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await confirmButton()
    startImportCore({ answer: () => problem(422, 'IMPORT_FILE_EMPTY') })
    await uploadNextFile(user, 'Upload another file')
    await screen.findByRole('alert', { name: 'This file holds no order rows.' })
    answerImportReads(noSuchImport)
    await user.click(await confirmButton())
    await screen.findByText(MAY_BE_IN)
    startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    const expired = await screen.findByRole('alert', { name: /This preview has expired/ })
    await vi.waitFor(() => expect(document.activeElement).toBe(expired))
    expect(screen.getByRole('alert', { name: 'This file holds no order rows.' })).toBeDefined()
  })

  test.each([
    [
      'TheVersionMoved',
      noSuchImport,
      () => problem(412, 'STALE_VERSION'),
      () => importedAlreadyAlert(),
    ],
    [
      'ItIsConfirmedNow',
      stillAPreview,
      () => HttpResponse.json(outcomeOf({ orders: 59 })),
      () => screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ],
  ])(
    'GivenAHeldUpload_WhenTryAgainSays%s_ThenItIsForgottenAndOnlyAFileChosenAfterStays',
    async (_, read, confirm, imported) => {
      startImportCore()
      startDecisionCore({ confirm: () => HttpResponse.error() })
      const { user } = await uploadAFile()
      await confirmButton()
      startImportCore({ answer: () => HttpResponse.error() })
      await uploadNextFile(user, 'Upload another file')
      await screen.findByRole('button', { name: 'Try again' })
      answerImportReads(read)
      await user.click(await confirmButton())
      await screen.findByText(MAY_BE_IN)
      startDecisionCore({ confirm })
      answerImportReadsAsConfirmed()

      await user.click(screen.getByRole('button', { name: 'Try again' }))

      await imported()
      expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
      expect(screen.getByLabelText('Orders file').textContent).toBe('Choose a CSV file')
      await chooseFile(user, await csvFile('a,b\n', 'rows I fixed.csv'))
      expect(screen.getByLabelText('Orders file').textContent).toBe('rows I fixed.csv')
    },
  )
})

describe('a preview called gone after a lost answer', () => {
  /** Uploads and confirms; the answer is lost, and the core calls the preview gone. */
  const confirmWithLostAnswer = async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(noSuchImport)
    const app = await uploadAFile()
    await app.user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    return app
  }

  test('GivenAVersionThatMoved_WhenTheImportIsReadAgain_ThenNothingSaysToUploadTheFileMeanwhile', async () => {
    const { user } = await confirmWithLostAnswer()
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    const read = holdImportRead(() => HttpResponse.json(confirmedImport()))

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    // The old "gone" is no news of the version that moved.
    const status = await screen.findByText('Checking whether the orders are in already…')
    expect(status.closest('[role="status"]')).not.toBeNull()
    await act(() => vi.advanceTimersByTimeAsync(1_000))
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
    read.releaseAnswer()
    expect(await importedAlreadyAlert()).toBeDefined()
  })

  test('GivenAnotherLostAnswer_WhenTheImportIsReadAgain_ThenNoButtonIsThereThatWouldDoNothing', async () => {
    const { user } = await confirmWithLostAnswer()
    const read = holdImportRead(noSuchImport)

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await screen.findByRole('status')
    await act(() => vi.advanceTimersByTimeAsync(1_000))
    expect(screen.getByRole('status').textContent).toBe(
      'Checking whether the orders are in already…',
    )
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    read.releaseAnswer()
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
  })

  test('GivenTryAgain_WhenTheCoreImportsAfterAll_ThenItsAnswerWinsOverTheOldRead', async () => {
    const { user } = await confirmWithLostAnswer()
    startDecisionCore()

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
  })
})

describe('while the core is asked what became of a preview', () => {
  test('GivenAStaleVersionBeingRead_WhenAnotherFileIsChosen_ThenItCannotBeUploadedYet', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    let releaseAnswer: () => void = () => undefined
    const released = new Promise<void>((resolve) => {
      releaseAnswer = resolve
    })
    let isReading = false
    server.use(
      http.get('/api/v1/order-imports/:importId', async () => {
        isReading = true
        await released
        return HttpResponse.json(confirmedImport())
      }),
    )
    const { user } = await uploadAFile()
    await confirmButton()
    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))

    await user.click(await confirmButton())
    await vi.waitFor(() => expect(isReading).toBe(true))

    // The read's answer says whether this file's orders may be in already.
    expect(isDisabled('Upload another file')).toBe(true)
    releaseAnswer()
    expect(await importedAlreadyAlert()).toBeDefined()
    // They are, so the file chosen before is forgotten: it may hold the same orders (ADR-172).
    expect(screen.getByLabelText('Orders file').textContent).toBe('Choose a CSV file')
    expect(isDisabled('Upload and check')).toBe(true)
  })
})

describe('a confirmation the core never answered', () => {
  test.each([
    ['LostAnswer', () => HttpResponse.error()],
    ['BadGateway', badGateway],
    ['503WithNoProblem', proxyBusy],
  ])(
    'GivenA%s_WhenTheCoreStillHasThePreview_ThenTheFailureWarnsThatTheOrdersMayBeIn',
    async (_, confirm) => {
      startImportCore()
      startDecisionCore({ confirm })
      const { user } = await uploadAFile()

      await user.click(await confirmButton())

      // The confirmation may still be running, and commit a moment after the core was asked.
      await screen.findByRole('button', { name: 'Try again' })
      const message = screen.getByRole('alert')
      expect(message.textContent).toContain(MAY_BE_IN)
      await vi.waitFor(() => expect(document.activeElement).toBe(message))
    },
  )

  test('GivenA503WithNoProblem_WhenItArrives_ThenTheCoreIsAskedAtOnceWhatBecameOfTheImport', async () => {
    startImportCore()
    const core = startDecisionCore({ confirm: proxyBusy })
    answerImportReadsAsConfirmed()
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    expect(await importedAlreadyAlert()).toBeDefined()
    expect(core.decisions).toHaveLength(1)
  })

  test('GivenTheCoresOwnBusyAnswer_WhenItArrives_ThenNothingWarnsThatTheOrdersMayBeIn', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => problem(503, 'TRY_AGAIN_LATER') })
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await screen.findByRole('button', { name: 'Try again' })
    expect(screen.queryByText(/The orders may be in already/)).toBeNull()
    expect(adviceToUploadAgain()).toHaveLength(2)
  })

  test('GivenALostAnswer_WhenALaterConfirmationIsRefusedByARule_ThenTheAdviceToUploadAgainReturns', async () => {
    fakeTheClock()
    startImportCore()
    const answers = [
      () => HttpResponse.error(),
      // The first confirmation may hold the lock this one waited for, so it says nothing of it.
      () => problem(503, 'TRY_AGAIN_LATER'),
      () => problem(422, 'ENCODING_NOT_CONFIRMED'),
    ]
    let calls = 0
    startDecisionCore({
      confirm: () => {
        calls += 1
        return answers[calls - 1]()
      },
    })
    const { user } = await uploadAFile()
    await confirmButton()
    expect(adviceToUploadAgain()).toHaveLength(2)
    vi.setSystemTime(TEST_NOW.getTime() + 9 * MINUTE_MS)
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    await screen.findByText('50 minutes left.')

    await user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(adviceToUploadAgain()).toHaveLength(0)

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    const busy = await screen.findByRole('alert', { name: /The server is busy/ })
    expect(busy.textContent).toContain(MAY_BE_IN)
    expect(adviceToUploadAgain()).toHaveLength(0)

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    // The core compares the version before any rule, so the preview is still one.
    await vi.waitFor(() => expect(adviceToUploadAgain()).toHaveLength(2))
    expect(screen.queryByText(/The orders may be in already/)).toBeNull()
    // The hour still runs from the upload.
    expect(screen.getByText('50 minutes left.')).toBeDefined()
  })

  test('GivenALostAnswerAndAReadThatFailsToo_WhenTryAgainFindsThePreview_ThenConfirmIsOfferedAgain', async () => {
    startImportCore()
    let calls = 0
    startDecisionCore({
      confirm: () => {
        calls += 1
        return calls === 1 ? HttpResponse.error() : HttpResponse.json(outcomeOf({ orders: 59 }))
      },
    })
    answerImportReads(badGateway)
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'Something went wrong.' })

    // The read's own Try again is the one way on.
    expect(isDisabled('Confirm import')).toBe(true)
    expect(adviceToUploadAgain()).toHaveLength(0)
    answerImportReads(stillAPreview)
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(screen.getAllByRole('alert')).toHaveLength(1)
    expect(failure.textContent).toContain(MAY_BE_IN)
    expect(isDisabled('Confirm import')).toBe(false)
    await user.click(await confirmButton())
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheCoreBeingAsked_WhenWaitedFor_ThenAStatusLineSaysSoTheFirstTimeAndOnTryAgain', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    // The core's own failure, which a read is not sent again after.
    const first = holdImportRead(() => problem(500, 'UNEXPECTED_ERROR'))
    const { user } = await uploadAFile()
    const asking = 'Checking whether the orders are in already…'

    await user.click(await confirmButton())

    expect((await screen.findByText(asking)).closest('[role="status"]')).not.toBeNull()
    first.releaseAnswer()
    await screen.findByRole('alert', { name: 'Something went wrong.' })
    expect(screen.queryByRole('status')).toBeNull()

    const second = holdImportRead(() => HttpResponse.json(confirmedImport()))
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect((await screen.findByText(asking)).closest('[role="status"]')).not.toBeNull()
    second.releaseAnswer()
    await importedAlreadyAlert()
    expect(screen.queryByRole('status')).toBeNull()
  })

  test('GivenALostAnswerAndAReadTheCoreRefuses_WhenShown_ThenTheWarningNamesNoButtonThatIsNotThere', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(() => problem(400, 'INVALID_REQUEST'))
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    const message = await screen.findByRole('alert')
    expect(message.textContent).toContain(
      'The orders may be in already, so do not upload the file again.',
    )
    expect(message.textContent).not.toContain('Press Try again')
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenHebrew_WhenAnAnswerIsLost_ThenTheWarningNamesTheButtonAsItIsWritten', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile({ language: 'he' })

    await user.click(await screen.findByRole('button', { name: 'אישור הייבוא' }))

    const tryAgain = await screen.findByRole('button', { name: 'לנסות שוב' })
    expect(screen.getByRole('alert').textContent).toContain(
      `ייתכן שההזמנות כבר במערכת. יש ללחוץ על "${tryAgain.textContent}" כדי לברר`,
    )
  })

  test('GivenARowMatchingTwoCustomers_WhenTheImportIsFoundConfirmed_ThenBothAreNamedAndNoOtherRowIsListed', async () => {
    const first = '0190a5e2-0000-7000-8000-0000000000c1'
    const second = '0190a5e2-0000-7000-8000-0000000000c2'
    const params = { customers: [first, second] }
    startImportCore({
      preview: previewOf([
        cleanRow(2),
        rejectedRow(3, {
          code: 'AMBIGUOUS_ADDRESS',
          params,
          matches: [
            { customerId: first, name: 'Dana Levi', address: "Herzl 5, Be'er Sheva" },
            { customerId: second, name: 'Yossi Cohen', address: "Herzl 5, Be'er Sheva" },
          ],
        }),
        cleanRow(4),
        // The preview rejected it, and by the confirmation it was valid.
        rowWithPastDate(5),
      ]),
    })
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(() =>
      HttpResponse.json({
        ...confirmedImport(),
        rejected: [
          { row: 3, errors: [{ code: 'AMBIGUOUS_ADDRESS', params }] },
          leftOutForPastDate(4),
        ],
      }),
    )
    const { user } = await uploadAFile()

    await user.click(await confirmButton())

    await importedAlreadyAlert()
    const card = screen.getByRole('region', { name: '2 rows are left out' })
    expect(listedRows(card)).toEqual(['Row 3', 'Row 4'])
    expect(within(card).getByText('Dana Levi')).toBeDefined()
    expect(within(card).getByText('Yossi Cohen')).toBeDefined()
  })
})

describe("the preview's hour", () => {
  test('GivenAFreshPreview_WhenShown_ThenItSaysAnHourIsLeft', async () => {
    startImportCore()

    await uploadAFile()

    expect(await screen.findByText('60 minutes left.')).toBeDefined()
  })

  test('GivenOneMinuteLeft_WhenAMinutePasses_ThenTheScreenSaysThePreviewExpired', async () => {
    fakeTheClock()
    startImportCore()
    answerImportReads(noSuchImport)
    await uploadAFile()
    await confirmButton()
    vi.setSystemTime(TEST_NOW.getTime() + 58 * MINUTE_MS)
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    expect(await screen.findByText('One minute left.')).toBeDefined()

    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))

    expect(
      await screen.findByRole('alert', {
        name: 'This preview has expired: a preview is kept for one hour.',
      }),
    ).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Confirm import' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  })

  test('GivenAConfirmationOnItsWay_WhenTheHourEnds_ThenItsAnswerStillShows', async () => {
    fakeTheClock()
    startImportCore()
    const core = holdImportAnswer('confirm', () => HttpResponse.json(outcomeOf({ orders: 59 })))
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))

    answerImportReads(noSuchImport)

    await endTheHour()
    // The hour is over, and the confirmation is still on its way.
    expect(screen.getByText('0 minutes left.')).toBeDefined()
    core.releaseAnswer()

    expect(
      await screen.findByRole('heading', { level: 2, name: '59 orders are imported' }),
    ).toBeDefined()
  })

  test('GivenAnotherFileOnItsWayAsTheHourEnds_WhenTheCoreRefusesIt_ThenTheOldPreviewIsSaidToHaveExpired', async () => {
    fakeTheClock()
    startImportCore()
    const { user } = await uploadAFile()
    await confirmButton()
    const core = holdImportAnswer('upload', () => problem(422, 'IMPORT_FILE_EMPTY'))
    const reads = answerAndCountReads(noSuchImport)
    await uploadNextFile(user, 'Upload another file')
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    await endTheHour()
    expect(screen.getByText('0 minutes left.')).toBeDefined()
    expect(reads()).toBe(0)

    core.releaseAnswer()

    const expired = await screen.findByRole('alert', { name: /This preview has expired/ })
    expect(reads()).toBe(1)
    expect(screen.queryByText('0 minutes left.')).toBeNull()
    // Why the new file was refused is still said, and the ending keeps the focus.
    expect(screen.getByRole('alert', { name: 'This file holds no order rows.' })).toBeDefined()
    expect(screen.queryByText(/The rows shown are still those/)).toBeNull()
    await act(() => vi.advanceTimersByTimeAsync(1_000))
    expect(document.activeElement).toBe(expired)
  })

  test('GivenAnotherFileOnItsWayAsTheHourEnds_WhenItsConnectionIsLost_ThenTryAgainStillSendsIt', async () => {
    fakeTheClock()
    startCoreWithTwoPreviews()
    const { user } = await uploadAFile()
    await confirmButton()
    const core = holdImportAnswer('upload', () => HttpResponse.error())
    answerImportReads(noSuchImport)
    await uploadNextFile(user, 'Upload another file')
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    await endTheHour()
    core.releaseAnswer()
    await screen.findByRole('alert', { name: /This preview has expired/ })
    const again = startImportCore({ preview: previewOf([cleanRow(2)], SECOND_IMPORT_ID) })

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('region', { name: 'Every row passed the check' })).toBeDefined()
    expect(again.uploads.map(({ fileName }) => fileName)).toEqual(['fixed.csv'])
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test.each([
    // Its clock is behind the browser's, so to the core the hour isn't over.
    ['StillHasThePreview', stillAPreview, /The server is busy/],
    ['FailsToo', () => problem(500, 'UNEXPECTED_ERROR'), 'Something went wrong.'],
  ])(
    'GivenAConfirmationTheCoreWasTooBusyFor_WhenTheHourEndedMeanwhileAndTheCore%s_ThenItIsAskedOnce',
    async (_, read, alert) => {
      fakeTheClock()
      startImportCore()
      const core = holdImportAnswer('confirm', () => problem(503, 'TRY_AGAIN_LATER'))
      const reads = answerAndCountReads(read)
      const { user } = await uploadAFile()
      await user.click(await confirmButton())
      await vi.waitFor(() => expect(core.countRequests()).toBe(1))
      await endTheHour()

      core.releaseAnswer()

      await vi.waitFor(() => expect(reads()).toBe(1))
      expect(await screen.findByRole('alert', { name: alert })).toBeDefined()
      await act(() => vi.advanceTimersByTimeAsync(5 * MINUTE_MS))
      expect(reads()).toBe(1)
      expect(screen.getByRole('button', { name: 'Try again' })).toBeDefined()
    },
  )

  test('GivenALostAnswerThenABusyCore_WhenTheHourEndedMeanwhile_ThenOnlyTryAgainFindsOutAndNothingSaysToUpload', async () => {
    fakeTheClock()
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    const core = holdImportAnswer('confirm', () => problem(503, 'TRY_AGAIN_LATER'))
    const reads = answerAndCountReads(noSuchImport)
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    await endTheHour()

    core.releaseAnswer()

    // The first confirmation may be what keeps the core busy. Until it is stored, a read would say
    // the preview is gone, and the screen would ask for a file whose orders are about to be in.
    const busy = await screen.findByRole('alert', { name: /The server is busy/ })
    expect(busy.textContent).toContain(MAY_BE_IN)
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    expect(reads()).toBe(0)
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    answerImportReadsAsConfirmed()
    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await importedAlreadyAlert()).toBeDefined()
  })

  test('GivenAConfirmationOnItsWayAsTheHourEnds_WhenItsAnswerIsLostAndTheReadFails_ThenTheCoreIsAskedOnce', async () => {
    fakeTheClock()
    startImportCore()
    const core = holdImportAnswer('confirm', () => HttpResponse.error())
    const reads = answerAndCountReads(() => problem(500, 'UNEXPECTED_ERROR'))
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    await endTheHour()

    core.releaseAnswer()

    expect((await screen.findByRole('alert')).textContent).toContain(MAY_BE_IN)
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    expect(reads()).toBe(1)
  })

  test('GivenALostAnswerNobodyAskedAbout_WhenTheHourEnds_ThenOnlyTryAgainAsksAndItSaysTheFileIsImported', async () => {
    fakeTheClock()
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(badGateway)
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    const reads = answerAndCountReads(() => HttpResponse.json(confirmedImport()))

    await endTheHour()

    // Until a confirmation still running is stored, the core would call the preview gone.
    expect(reads()).toBe(0)
    await user.click(tryAgain)
    expect((await importedAlreadyAlert()).textContent).toContain('Do not upload its file again')
  })

  // The core measures the hour as it is read, so it calls a preview gone while a confirmation that was
  // in time is still being stored. Only another confirmation waits for that one.
  test.each([
    ['ReadRightAfterIt', 'at once'],
    ['ReadWithTryAgain', 'try again'],
  ])(
    'GivenALostAnswer_WhenAPreview%sIsGone_ThenOnlyAnotherConfirmationsAnswerSaysToUploadTheFile',
    async (_, asked) => {
      fakeTheClock()
      startImportCore()
      startDecisionCore({ confirm: () => HttpResponse.error() })
      answerImportReads(asked === 'at once' ? noSuchImport : () => problem(500, 'UNEXPECTED_ERROR'))
      const { user } = await uploadAFile()
      await user.click(await confirmButton())
      if (asked !== 'at once') {
        await screen.findByRole('alert', { name: 'Something went wrong.' })
        answerImportReads(noSuchImport)
        await user.click(screen.getByRole('button', { name: 'Try again' }))
      }

      const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
      expect(failure.textContent).toContain(MAY_BE_IN)
      await vi.waitFor(() => expect(document.activeElement).toBe(failure))
      expect(screen.getAllByRole('alert')).toHaveLength(1)
      expect(adviceToUploadAgain()).toHaveLength(0)
      expect(screen.queryByText(/Upload its file again/)).toBeNull()

      const core = startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })
      await user.click(screen.getByRole('button', { name: 'Try again' }))

      // It took the confirmations' lock after the lost one, so nothing was stored, nor can be.
      const expired = await screen.findByRole('alert', { name: /This preview has expired/ })
      expect(expired.textContent).toContain('Upload its file again')
      expect(core.decisions).toHaveLength(1)
    },
  )

  test('GivenALostAnswerAndAReadThatFails_WhenTheHourEndsAndThePreviewIsGone_ThenNothingSaysToUploadTheFile', async () => {
    fakeTheClock()
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(() => problem(500, 'UNEXPECTED_ERROR'))
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'Something went wrong.' })
    answerImportReads(noSuchImport)

    await endTheHour()
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))

    expect(screen.getByRole('alert').textContent).toContain(MAY_BE_IN)
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
  })

  test('GivenAConfirmationOnItsWayAsTheHourEnds_WhenItsAnswerIsLostAndThePreviewIsGone_ThenAfterThatOnlyTryAgainAsksAndNothingSaysToUpload', async () => {
    fakeTheClock()
    startImportCore()
    const core = holdImportAnswer('confirm', () => HttpResponse.error())
    const reads = answerAndCountReads(noSuchImport)
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await vi.waitFor(() => expect(core.countRequests()).toBe(1))
    await endTheHour()

    core.releaseAnswer()

    const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(failure.textContent).toContain(MAY_BE_IN)
    await act(() => vi.advanceTimersByTimeAsync(5 * MINUTE_MS))
    // It was asked once, as the answer was lost, and "gone" says nothing of a confirmation that may
    // still be running.
    expect(reads()).toBe(1)
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
  })

  test('GivenALostAnswerAndAPreviewCalledGone_WhenTryAgainFindsTheVersionMoved_ThenItSaysTheFileIsImported', async () => {
    startImportCore()
    startDecisionCore({ confirm: () => HttpResponse.error() })
    answerImportReads(noSuchImport)
    const { user } = await uploadAFile()
    await user.click(await confirmButton())
    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    answerImportReadsAsConfirmed()

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect((await importedAlreadyAlert()).textContent).toContain('Do not upload its file again')
  })

  test('GivenTheHourOver_WhenTheCoreCannotBeAsked_ThenItOffersToAskAgainAndNotToUploadTheFile', async () => {
    fakeTheClock()
    startImportCore()
    answerImportReads(badGateway)
    const { user } = await uploadAFile()
    await confirmButton()

    await endTheHour()
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))

    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(screen.queryByText(/Upload its file again/)).toBeNull()
    answerImportReads(noSuchImport)
    await user.click(tryAgain)
    expect(
      await screen.findByRole('alert', { name: /This preview no longer exists/ }),
    ).toBeDefined()
  })

  test('GivenTheHourOverAndAReadThatFails_WhenTryAgainFindsThePreview_ThenConfirmAndTheAdviceReturn', async () => {
    fakeTheClock()
    startImportCore()
    answerImportReads(badGateway)
    const { user } = await uploadAFile()
    await confirmButton()
    await endTheHour()
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(adviceToUploadAgain()).toHaveLength(0)
    expect(isDisabled('Confirm import')).toBe(true)
    answerImportReads(stillAPreview)

    await user.click(tryAgain)

    // No confirmation was sent, so none can be stored: the core's clock is only behind this one.
    await vi.waitFor(() => expect(adviceToUploadAgain()).toHaveLength(2))
    expect(isDisabled('Confirm import')).toBe(false)
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenAMinuteAndAHalfLeft_WhenHalfAMinutePasses_ThenOneMinuteIsLeftAndThenItExpires', async () => {
    fakeTheClock()
    startImportCore()
    answerImportReads(noSuchImport)
    await uploadAFile()
    await confirmButton()
    // The first redraw comes a minute from now, with a minute and a half and a moment left.
    vi.setSystemTime(TEST_NOW.getTime() + 57.5 * MINUTE_MS)
    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    expect(screen.getByText('2 minutes left.')).toBeDefined()

    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS / 2 + 1_000))
    expect(await screen.findByText('One minute left.')).toBeDefined()

    await act(() => vi.advanceTimersByTimeAsync(MINUTE_MS))
    expect(await screen.findByRole('alert', { name: /This preview has expired/ })).toBeDefined()
  })

  test('GivenAPreviewHalfAnHourOld_WhenAnotherFileIsUploaded_ThenItsOwnHourIsCounted', async () => {
    startImportCore({
      previews: [
        demoPreview(),
        { ...previewOf([cleanRow(2)], SECOND_IMPORT_ID), expiresAt: '2026-11-25T11:30:00Z' },
      ],
    })
    const { user } = await uploadAFile()
    await screen.findByText('60 minutes left.')
    vi.setSystemTime(new Date('2026-11-25T10:30:00Z'))

    await uploadNextFile(user, 'Upload another file')

    await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(screen.getByText('60 minutes left.')).toBeDefined()
  })

  test('GivenAComputerClockAnHourAhead_WhenAPreviewArrives_ThenItHasItsHour', async () => {
    vi.setSystemTime(new Date('2026-11-25T11:01:00Z'))
    startImportCore()

    await uploadAFile()

    expect(await screen.findByText('60 minutes left.')).toBeDefined()
    expect(await confirmButton()).toBeDefined()
  })
})

describe('the layout', () => {
  test.each([
    ['ACustomersNameInARowsReasons', 'reasons', reasonStyles],
    ['TheFilesNameInItsHeading', 'fileName', screenStyles],
    ['TheFilesNameUnderConfirm', 'hint', screenStyles],
  ])('Given%sWithNoSpace_WhenShown_ThenItBreaksRatherThanWidenThePage', (_, name, stylesheet) => {
    // jsdom lays nothing out, so the stylesheet itself says it.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    expect(rules).toMatch(new RegExp(`\\._${name}_[^{}]*\\{[^}]*overflow-wrap:\\s*anywhere\\b`))
  })

  test('GivenALongNameInTheTable_WhenShown_ThenItBreaksAndTheReasonsKeepAWidthToReadThemIn', () => {
    const rules = tableStyles.replaceAll(/\/\*.*?\*\//gs, '')
    expect(rules).toMatch(
      /td:is\(:nth-child\(2\), :nth-child\(3\)\) \{[^}]*overflow-wrap:\s*anywhere\b/,
    )
    expect(rules).toMatch(/:nth-child\(9\) \{[^}]*min-inline-size:/)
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

  test('GivenHebrewAndARowOnlyNewOrderCanAdd_WhenShown_ThenNothingSaysThatTheFileMustBeFixed', async () => {
    startImportCore({ preview: previewOf([sharedAddressRow(2)]) })

    await uploadAFile({ language: 'he' })

    const summary = await screen.findByRole('region', { name: 'שורה אחת נדחתה' })
    expect(
      within(summary).getByText(
        'אי אפשר לייבא אף שורה. ליד כל שורה כתוב מה לעשות. אם מתקנים את הקובץ הזה, יש להעלות אותו שוב.',
      ),
    ).toBeDefined()
    expect(summary.textContent).toContain(
      'יש להוסיף את ההזמנה במסך "הזמנה חדשה", שבו בוחרים את הלקוח. השורה הזו לא תיובא.',
    )
    expect(confirmHint(screen.getByRole('button', { name: 'אישור הייבוא' }))).toBe(
      'כל השורות נדחו, ולכן אין מה לאשר. אם מתקנים את הקובץ הזה, יש להעלות אותו שוב.',
    )
  })

  test('GivenHebrew_WhenConfirmed_ThenTheResultIsInHebrewAndRightToLeft', async () => {
    startImportCore()
    startDecisionCore()
    const { user } = await uploadAFile({ language: 'he' })

    await user.click(await screen.findByRole('button', { name: 'אישור הייבוא' }))

    expect(await screen.findByRole('region', { name: '59 הזמנות יובאו' })).toBeDefined()
    expect(screen.getByRole('region', { name: 'שורה אחת לא נכללה' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
  })
})
