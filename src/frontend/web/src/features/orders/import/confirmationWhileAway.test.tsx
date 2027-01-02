import type { QueryClient } from '@tanstack/react-query'
import { act, configure, screen, waitFor, within } from '@testing-library/react'
import { userEvent, type UserEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { afterEach, beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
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
  SECOND_IMPORT_ID,
  startDecisionCore,
  startImportCore,
  answerImportReads,
} from '../../../test/importCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const MINUTE_MS = 60_000

const FILE_NAME = 'orders of Dana Levi.csv'

const MAY_BE_IN =
  'The orders may be in already. Press Try again to find out, and do not upload the file again until then.'

const OF_EARLIER_VISIT = 'This is about the import you confirmed before you left this page.'

/** Matches advice to upload an import's file again, which could add its orders twice. */
const ADVICE_TO_UPLOAD_AGAIN =
  /upload all of it again|After that, upload the file again|Upload its file again|(?<!do not )upload it again\b/

// Every timer is faked, so an hour can pass; they run on at the real pace, so the requests and
// Testing Library's waiting still work.
beforeEach(() => {
  vi.useFakeTimers({
    toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
    shouldAdvanceTime: true,
  })
  vi.setSystemTime(TEST_NOW)
})
afterEach(() => {
  vi.useRealTimers()
})

type App = Awaited<ReturnType<typeof uploadAFile>>

/** Opens the import screen and uploads a file, whose preview then shows. */
async function uploadAFile({ language = 'en' }: { readonly language?: 'en' | 'he' } = {}) {
  const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) })
  localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
  const app = renderApp({ path: '/orders/import' })
  const [title, send] =
    language === 'he' ? ['ייבוא הזמנות', 'העלאה ובדיקה'] : ['Import orders', 'Upload and check']
  await screen.findByRole('heading', { level: 1, name: title })
  await chooseFile(user, await csvFile('name,address\nDana Levi,Herzl 5\n', FILE_NAME))
  await user.click(screen.getByRole('button', { name: send }))
  await screen.findByRole('button', { name: /^(Confirm import|אישור הייבוא)$/ })
  return { user, ...app }
}

/** Opens another page, which the import screen is gone from. */
async function leaveImportScreen({ router }: App): Promise<void> {
  await act(() => router.navigate({ to: '/customers/new' }))
  await waitFor(() => expect(screen.queryByRole('list', { name: /Import steps|שלבי/ })).toBeNull())
}

/** Opens *Import orders* again. */
async function returnToImportScreen({ router }: App): Promise<void> {
  await act(() => router.navigate({ to: '/orders/import' }))
  await screen.findByRole('list', { name: /Import steps|שלבי הייבוא/ })
}

const pressConfirm = async (user: UserEvent) =>
  user.click(screen.getByRole('button', { name: /^(Confirm import|אישור הייבוא)$/ }))

const pressTryAgain = async (user: UserEvent) =>
  user.click(await screen.findByRole('button', { name: 'Try again' }))

/** The core holds the confirmation's answer until `releaseAnswer` is called, and counts what it received. */
function holdConfirmation(response: () => Response) {
  let releaseAnswer: () => void = () => undefined
  const released = new Promise<void>((resolve) => {
    releaseAnswer = resolve
  })
  let received = 0
  server.use(
    http.post('/api/v1/order-imports/:importId/confirm', async () => {
      received += 1
      await released
      return response()
    }),
  )
  return { releaseAnswer: () => releaseAnswer(), countRequests: () => received }
}

/** Leaves while a confirmation is on its way, which the core then answers as given. */
async function answerConfirmationWhileAway(
  response: () => Response,
  { minutesAway = 0 }: { readonly minutesAway?: number } = {},
): Promise<App> {
  const app = await uploadAFile()
  const core = holdConfirmation(response)
  await pressConfirm(app.user)
  await waitFor(() => expect(core.countRequests()).toBe(1))
  await leaveImportScreen(app)
  core.releaseAnswer()
  await waitFor(() => expect(app.queryClient.isMutating()).toBe(0))
  if (minutesAway > 0) {
    await act(() => vi.advanceTimersByTimeAsync(minutesAway * MINUTE_MS))
  }
  return app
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

const theDemosAnswer = () =>
  HttpResponse.json(outcomeOf({ orders: 59, newCustomers: 2, rejected: [leftOutForItsWindow(17)] }))

const lostAnswer = () => HttpResponse.error()

const coreBusy = () => problem(503, 'TRY_AGAIN_LATER')

const importedAlreadyAlert = () =>
  screen.findByRole('alert', { name: 'This preview was confirmed already: its orders are in.' })

/** The rows a card lists, by their number. */
const listedRows = (card: HTMLElement) =>
  [...card.querySelectorAll(':scope ul > li > strong')].map(({ textContent }) => textContent)

/** The screen as a first visit finds it: the upload is the step, and nothing tells of an import. */
function expectTheUploadStep(): void {
  expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
  expect(screen.getByRole('list', { name: 'Import steps' }).textContent).toContain(
    'Upload fileCurrent step',
  )
  expect(screen.queryByRole('alert')).toBeNull()
  expect(screen.queryByRole('status')).toBeNull()
  expect(screen.queryByRole('heading', { level: 2 })).toBeNull()
  expect(screen.queryByText(OF_EARLIER_VISIT)).toBeNull()
}

const adviceToUploadAgain = () =>
  ADVICE_TO_UPLOAD_AGAIN.exec(document.querySelector('main')?.textContent ?? '')?.[0]

/**
 * The texts in the query and mutation caches, errors included: each string reached through the
 * objects' own keys, so not a `Map`'s or a `Set`'s entries.
 */
function textsInMemory(queryClient: QueryClient): string[] {
  const texts: string[] = []
  const seen = new Set<unknown>()
  const collectTexts = (value: unknown) => {
    if (typeof value === 'string') {
      texts.push(value)
    } else if (typeof value === 'object' && value !== null && !seen.has(value)) {
      seen.add(value)
      // A file's name and an error's default name sit on the prototype, which `ownKeys` leaves out.
      for (const key of [...Reflect.ownKeys(value), 'name', 'message', 'cause']) {
        collectTexts(Reflect.get(value, key))
      }
    }
  }
  const queries = queryClient.getQueryCache().getAll()
  const mutations = queryClient.getMutationCache().getAll()
  collectTexts(queries.map(({ queryKey, state }) => [queryKey, state]))
  collectTexts(mutations.map(({ state, options }) => [state, options]))
  return texts
}

describe('coming back to a confirmation', () => {
  test('GivenAConfirmationOnItsWay_WhenTheDispatcherLeavesAndComesBackAfterItsAnswer_ThenItsResultShows', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(theDemosAnswer)
    const reads = answerAndCountReads(noSuchImport)

    await returnToImportScreen(app)

    const heading = screen.getByRole('heading', { level: 2, name: '59 orders are imported' })
    await waitFor(() => expect(document.activeElement).toBe(heading))
    expect(screen.getByText(/2 new customers are created\./)).toBeDefined()
    expect(screen.getByText(OF_EARLIER_VISIT)).toBeDefined()
    const leftOut = screen.getByRole('region', { name: 'One row is left out' })
    expect(within(leftOut).getAllByRole('listitem')[0].textContent).toBe(
      'Row 17Window start: The window must end after it starts. Correct the start or the end.',
    )
    // The rows left memory with the screen, so no table, name or figure of theirs is there.
    expect(screen.queryByRole('table')).toBeNull()
    expect(screen.queryByText(/Liat Levi/)).toBeNull()
    expect(screen.queryByLabelText("The file's figures")).toBeNull()
    expect(screen.queryByRole('button', { name: /Confirm import|Discard/ })).toBeNull()
    expect(screen.getByRole('button', { name: 'Upload another file' })).toBeDefined()
    expect(screen.getByRole('list', { name: 'Import steps' }).textContent).toContain('✓ConfirmDone')
    // Its own answer says it all.
    expect(reads()).toBe(0)
  })

  test('GivenAConfirmationOnItsWay_WhenTheDispatcherComesBackBeforeItsAnswer_ThenTheScreenWaitsForItAndNothingElseCanBeSent', async () => {
    startImportCore()
    const app = await uploadAFile()
    const core = holdConfirmation(theDemosAnswer)
    await pressConfirm(app.user)
    await waitFor(() => expect(core.countRequests()).toBe(1))
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    expect(screen.getByRole('status').textContent).toBe('Checking every row again and importing…')
    const waiting = screen.getByRole('region', { name: 'The import is still being confirmed' })
    expect(waiting.textContent).toContain('Do not reload this page or upload the file again.')
    expect(document.querySelector('input[type="file"]')).toBeNull()
    expect(screen.queryByRole('button', { name: /Upload|Confirm|Discard|Try again/ })).toBeNull()
    expect(screen.getByRole('list', { name: 'Import steps' }).textContent).toContain(
      'ConfirmCurrent step',
    )

    // Leaving again changes nothing: its end is unseen still.
    await leaveImportScreen(app)
    await returnToImportScreen(app)
    expect(screen.getByRole('status')).toBeDefined()
    core.releaseAnswer()
    const heading = await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    await waitFor(() => expect(document.activeElement).toBe(heading))
    expect(screen.queryByRole('status')).toBeNull()
    expect(core.countRequests()).toBe(1)
  })

  test('GivenAConfirmationRefusedWhileAway_WhenTheDispatcherComesBack_ThenTheRefusalShows', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(
      nothingToImport(leftOutForPastDate(2), leftOutForPastDate(3)),
    )
    const reads = answerAndCountReads(noSuchImport)

    await returnToImportScreen(app)

    const card = screen.getByRole('region', { name: 'Nothing was imported' })
    expect(listedRows(card)).toEqual(['Row 2', 'Row 3'])
    expect(card.textContent).toContain('The date 19/11/2026 has already passed.')
    await waitFor(() =>
      expect(document.activeElement).toBe(within(card).getByRole('heading', { level: 2 })),
    )
    expect(screen.queryByRole('table')).toBeNull()
    expect(reads()).toBe(0)
    // The core keeps the preview (FR-413), so the discard its text offers is there, and works.
    const core = startDecisionCore()
    await app.user.click(screen.getByRole('button', { name: 'Discard' }))
    await app.user.click(screen.getByRole('button', { name: 'Discard the preview' }))
    expect(await screen.findByRole('alert', { name: /The preview is discarded/ })).toBeDefined()
    expect(core.decisions).toEqual([
      { call: 'discard', importId: IMPORT_ID, ifMatch: IMPORT_ETAG, body: undefined },
    ])
  })

  test.each([
    ['IMPORT_ALREADY_CONFIRMED', /This preview was confirmed already/],
    ['IMPORT_DISCARDED', /This preview was discarded/],
    ['IMPORT_EXPIRED', /This preview has expired/],
  ])(
    'GivenAConfirmationRefusedWith%sWhileAway_WhenTheDispatcherComesBack_ThenItSaysHowThePreviewEnded',
    async (code, text) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(() => problem(422, code))

      await returnToImportScreen(app)

      const message = screen.getByRole('alert', { name: text })
      await waitFor(() => expect(document.activeElement).toBe(message))
      expect(screen.getByRole('button', { name: 'Upload and check' })).toBeDefined()
    },
  )

  test.each([
    ['ALostAnswer', lostAnswer],
    ['AnAnswerWithNoBody', () => new HttpResponse(null, { status: 200 })],
    ['AStaleVersion', () => problem(412, 'STALE_VERSION')],
  ])(
    'Given%sWhileAway_WhenTheDispatcherComesBack_ThenTheCoreIsAskedWhatBecameOfTheImport',
    async (_, answer) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(answer)
      let releaseAnswer: () => void = () => undefined
      const released = new Promise<void>((resolve) => {
        releaseAnswer = resolve
      })
      let reads = 0
      server.use(
        http.get('/api/v1/order-imports/:importId', async () => {
          reads += 1
          await released
          return HttpResponse.json({ ...confirmedImport(), rejected: [leftOutForItsWindow(17)] })
        }),
      )

      await returnToImportScreen(app)

      expect((await screen.findByRole('status')).textContent).toBe(
        'Checking whether the orders are in already…',
      )
      expect(document.querySelector('input[type="file"]')).toBeNull()
      releaseAnswer()
      const message = await importedAlreadyAlert()
      expect(message.textContent).toContain('Do not upload its file again')
      expect(message.textContent).toContain('One row is left out. It is listed below.')
      await waitFor(() => expect(document.activeElement).toBe(message))
      expect(listedRows(screen.getByRole('region', { name: 'One row is left out' }))).toEqual([
        'Row 17',
      ])
      expect(reads).toBe(1)
    },
  )

  test.each([
    ['NoRowLeftOut', [], 0],
    ['ARowLeftOut', [leftOutForItsWindow(17)], 1],
  ])(
    'GivenTheResultWith%s_WhenANewUploadIsRefused_ThenTheResultStaysAndOnlyRowsThatShowAreSpokenOf',
    async (_, rejected, mentions) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(() =>
        HttpResponse.json(outcomeOf({ orders: 59, rejected })),
      )
      await returnToImportScreen(app)
      startImportCore({ answer: () => problem(422, 'IMPORT_FILE_EMPTY') })

      await chooseFile(app.user, await csvFile('a,b\n', 'empty.csv'))
      await app.user.click(screen.getByRole('button', { name: 'Upload another file' }))

      const refusal = await screen.findByRole('alert', { name: 'This file holds no order rows.' })
      await waitFor(() => expect(document.activeElement).toBe(refusal))
      expect(
        screen.getByRole('heading', { level: 2, name: '59 orders are imported' }),
      ).toBeDefined()
      expect(screen.queryAllByText(/The rows shown are still those/)).toHaveLength(mentions)
    },
  )

  test.each([
    ['HasThePreview', undefined],
    ['CannotBeAsked', () => problem(500, 'UNEXPECTED_ERROR')],
    ['CallsItGone', noSuchImport],
  ])(
    'GivenALostAnswer_WhenTheDispatcherComesBackAndTheCore%s_ThenNoFileCanBeUploaded',
    async (_, read) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(lostAnswer)
      if (read !== undefined) {
        answerImportReads(read)
      }

      await returnToImportScreen(app)

      await screen.findByText(MAY_BE_IN)
      expect(screen.getByLabelText<HTMLButtonElement>('Orders file').disabled).toBe(true)
      expect(screen.getAllByRole('button', { name: 'Try again' })).toHaveLength(1)
    },
  )

  test('GivenManyRowsLeftOut_WhenTheDispatcherComesBack_ThenEveryOneIsListedSinceNoTableIsThere', async () => {
    startImportCore()
    const rows = Array.from({ length: 8 }, (_, index) => index + 2)
    const app = await answerConfirmationWhileAway(() =>
      HttpResponse.json(outcomeOf({ orders: 52, rejected: rows.map(leftOutForPastDate) })),
    )

    await returnToImportScreen(app)

    const card = screen.getByRole('region', { name: '8 rows are left out' })
    expect(listedRows(card)).toEqual(rows.map((row) => `Row ${row}`))
    expect(screen.queryByText(/in the table below/)).toBeNull()
  })

  test('GivenARowOfASharedAddress_WhenTheDispatcherComesBack_ThenItsWordsAreWholeWithNoCustomerListed', async () => {
    startImportCore()
    const params = { customers: [IMPORT_ID, SECOND_IMPORT_ID] }
    const app = await answerConfirmationWhileAway(() =>
      HttpResponse.json(
        outcomeOf({
          orders: 59,
          rejected: [{ row: 5, errors: [{ code: 'AMBIGUOUS_ADDRESS', params }] }],
        }),
      ),
    )

    await returnToImportScreen(app)

    expect(document.querySelector('main')?.textContent).toContain(
      'Several customers have this address. Add this order in New order',
    )
  })

  test('GivenAResultAfterComingBack_WhenAnotherFileIsUploaded_ThenItsPreviewSaysNothingOfTheEarlierImport', async () => {
    startImportCore({ previews: [demoPreview(), previewOf([cleanRow(2)], SECOND_IMPORT_ID)] })
    const app = await answerConfirmationWhileAway(theDemosAnswer)
    await returnToImportScreen(app)
    expect(screen.getByText(OF_EARLIER_VISIT)).toBeDefined()

    await chooseFile(app.user, await csvFile('a,b\n', 'another.csv'))
    await app.user.click(screen.getByRole('button', { name: 'Upload another file' }))

    await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(screen.queryByText(OF_EARLIER_VISIT)).toBeNull()
  })

  test('GivenHebrew_WhenTheDispatcherComesBackBeforeTheAnswer_ThenTheWaitAndTheResultAreInHebrew', async () => {
    startImportCore()
    const app = await uploadAFile({ language: 'he' })
    const core = holdConfirmation(theDemosAnswer)
    await pressConfirm(app.user)
    await waitFor(() => expect(core.countRequests()).toBe(1))
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    expect(screen.getByRole('region', { name: 'הייבוא עדיין בתהליך אישור' })).toBeDefined()
    core.releaseAnswer()
    expect(await screen.findByRole('region', { name: '59 הזמנות יובאו' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
  })
})

describe('how long an unseen end is kept', () => {
  test('GivenAResultAlreadySeen_WhenTheScreenOpensAgain_ThenItStartsAtTheUpload', async () => {
    startImportCore()
    startDecisionCore()
    const app = await uploadAFile()
    await pressConfirm(app.user)
    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    expectTheUploadStep()
  })

  test.each([
    [
      'ARefusalOfEveryRow',
      nothingToImport(leftOutForPastDate(2)),
      'heading',
      'Nothing was imported',
    ],
    ['AnEndedPreview', () => problem(422, 'IMPORT_EXPIRED'), 'alert', /has expired/],
    ['ABusyCore', coreBusy, 'alert', /The server is busy/],
    ['ARuleRefusal', () => problem(422, 'ENCODING_NOT_CONFIRMED'), 'alert', /not saved as UTF-8/],
  ] as const)(
    'Given%sAlreadySeen_WhenTheScreenOpensAgain_ThenItStartsAtTheUpload',
    async (_, confirm, role, name) => {
      startImportCore()
      startDecisionCore({ confirm })
      const app = await uploadAFile()
      await pressConfirm(app.user)
      await screen.findByRole(role, { name })
      await leaveImportScreen(app)

      await returnToImportScreen(app)

      expectTheUploadStep()
    },
  )

  test.each([
    ['TheResult', theDemosAnswer, 'heading', '59 orders are imported'],
    ['ABusyAnswer', coreBusy, 'alert', /The server is busy/],
    ['TheCoresAnswer', lostAnswer, 'alert', /This preview was confirmed already/],
  ] as const)(
    'Given%sSeenOnComingBack_WhenTheScreenOpensAThirdTime_ThenItStartsAtTheUpload',
    async (_, confirm, role, name) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(confirm)
      if (confirm === lostAnswer) {
        answerImportReads(() => HttpResponse.json(confirmedImport()))
      }
      await returnToImportScreen(app)
      await screen.findByRole(role, { name })
      await leaveImportScreen(app)

      await returnToImportScreen(app)

      expectTheUploadStep()
    },
  )

  test('GivenAResultUnseen_WhenTheDispatcherComesBackTwoHoursLater_ThenItStillShows', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(theDemosAnswer, { minutesAway: 120 })

    await returnToImportScreen(app)

    expect(screen.getByRole('heading', { level: 2, name: '59 orders are imported' })).toBeDefined()
  })

  test('GivenAnAnswerLostOnTheScreenAndACoreThatCannotBeAsked_WhenTheDispatcherLeavesTwice_ThenItIsAskedEachTime', async () => {
    startImportCore()
    startDecisionCore({ confirm: lostAnswer })
    answerImportReads(() => problem(500, 'UNEXPECTED_ERROR'))
    const app = await uploadAFile()
    await pressConfirm(app.user)
    await screen.findByRole('alert', { name: 'Something went wrong.' })
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    const failure = await screen.findByRole('alert', { name: 'Something went wrong.' })
    expect(failure.textContent).toContain(MAY_BE_IN)
    await waitFor(() => expect(document.activeElement).toBe(failure))
    expect(adviceToUploadAgain()).toBeUndefined()

    await leaveImportScreen(app)
    answerImportReads(() => HttpResponse.json(confirmedImport()))
    await returnToImportScreen(app)
    expect(await importedAlreadyAlert()).toBeDefined()
  })

  test('GivenAnUnseenResult_WhenTheAppClearsItsMemory_ThenItIsGone', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(theDemosAnswer)

    // As the end of a session will (NFR-269).
    act(() => app.queryClient.clear())
    await returnToImportScreen(app)

    expectTheUploadStep()
  })

  test('GivenAConfirmationOnItsWay_WhenTheAppClearsItsMemoryBeforeTheAnswer_ThenTheAnswerDoesNotComeBack', async () => {
    startImportCore()
    const app = await uploadAFile()
    const core = holdConfirmation(theDemosAnswer)
    await pressConfirm(app.user)
    await waitFor(() => expect(core.countRequests()).toBe(1))
    await leaveImportScreen(app)
    act(() => app.queryClient.clear())

    core.releaseAnswer()
    await act(() => vi.advanceTimersByTimeAsync(1_000))
    await returnToImportScreen(app)

    expectTheUploadStep()
    expect(app.queryClient.getMutationCache().getAll()).toEqual([])
  })

  test('GivenRowsReadAgainOnComingBack_WhenTheScreenIsLeftOnceMore_ThenNoneStaysInMemory', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer)
    await returnToImportScreen(app)
    await screen.findByRole('table', { name: "The file's rows" })
    expect(textsInMemory(app.queryClient)).toContain('Liat Levi')

    await leaveImportScreen(app)

    expect(textsInMemory(app.queryClient).join('\n')).not.toMatch(/Customer \d|Herzl|Liat/)
  })

  test.each([
    ['ConfirmationOnItsWay', undefined],
    ['Result', theDemosAnswer],
    ['Refusal', nothingToImport(leftOutForPastDate(2))],
    ['LostAnswer', lostAnswer],
  ])(
    'GivenA%s_WhenTheScreenIsLeft_ThenNoCellOfTheFileNorItsNameStaysInMemory',
    async (_, answer) => {
      startImportCore()
      const app = await uploadAFile()
      // The walk finds what is there while the preview shows.
      expect(textsInMemory(app.queryClient)).toEqual(
        expect.arrayContaining(['Customer 2', "Herzl 2, Be'er Sheva", 'Liat Levi']),
      )
      const core = holdConfirmation(answer ?? theDemosAnswer)
      onTestFinished(() => core.releaseAnswer())
      await pressConfirm(app.user)
      await waitFor(() => expect(core.countRequests()).toBe(1))
      await leaveImportScreen(app)
      if (answer !== undefined) {
        core.releaseAnswer()
        await waitFor(() => expect(app.queryClient.isMutating()).toBe(0))
      }

      const texts = textsInMemory(app.queryClient)

      expect(texts).toContain(IMPORT_ID)
      expect(texts.join('\n')).not.toMatch(
        /Customer \d|Herzl|Liat|Ha-Shalom|050-|Dana|\.csv|26\/11\/2026/,
      )
      // Nor does the browser's storage hold anything of it (NFR-230).
      expect(Object.keys(localStorage)).toEqual([LANGUAGE_STORAGE_KEY])
      expect(Object.keys(sessionStorage)).toEqual([])
    },
  )
})

describe('coming back to a preview the core holds still', () => {
  test('GivenALostAnswer_WhenTheCoreStillHasThePreview_ThenItsRowsAreBackAndTryAgainConfirmsThem', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer, { minutesAway: 10 })
    const core = startDecisionCore()

    await returnToImportScreen(app)

    const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(failure.textContent).toContain(MAY_BE_IN)
    await waitFor(() => expect(document.activeElement).toBe(failure))
    expect(screen.getByRole('table', { name: "The file's rows" })).toBeDefined()
    // The file's name left memory with the screen.
    expect(
      screen.getByRole('heading', { level: 2, name: 'The file uploaded earlier' }),
    ).toBeDefined()
    expect(document.querySelector('main')?.textContent).toContain(
      'Confirming imports 59 rows of the file uploaded earlier. It leaves out the rejected row.',
    )
    // The hour runs from the upload, on the browser's own clock.
    expect(screen.getByText('50 minutes left.')).toBeDefined()
    expect(adviceToUploadAgain()).toBeUndefined()

    await pressTryAgain(app.user)

    await screen.findByRole('heading', { level: 2, name: '59 orders are imported' })
    expect(core.decisions).toEqual([
      {
        call: 'confirm',
        importId: IMPORT_ID,
        ifMatch: IMPORT_ETAG,
        body: { encodingConfirmed: false },
      },
    ])
  })

  test('GivenALostAnswerReadOnTheScreen_WhenTheDispatcherLeavesAndComesBack_ThenTheOrdersMayStillBeIn', async () => {
    startImportCore()
    startDecisionCore({ confirm: lostAnswer })
    const app = await uploadAFile()
    await pressConfirm(app.user)
    // The core holds the preview still, so nobody knows yet how the confirmation ended.
    await screen.findByRole('button', { name: 'Try again' })
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
    expect(failure.textContent).toContain(MAY_BE_IN)
    expect(adviceToUploadAgain()).toBeUndefined()
  })

  test('GivenALostAnswerThenABusyCoreSeen_WhenTheDispatcherLeavesAndComesBack_ThenTheOrdersMayStillBeIn', async () => {
    startImportCore()
    startDecisionCore({ confirm: lostAnswer })
    const app = await uploadAFile()
    await pressConfirm(app.user)
    await screen.findByRole('button', { name: 'Try again' })
    startDecisionCore({ confirm: coreBusy })
    await pressTryAgain(app.user)
    await screen.findByRole('alert', { name: /The server is busy/ })
    await leaveImportScreen(app)

    await returnToImportScreen(app)

    expect((await screen.findByRole('alert')).textContent).toContain(MAY_BE_IN)
  })

  test('GivenACoreTooBusyWhileAway_WhenTheDispatcherComesBack_ThenItSaysSoBesideThePreviewAndNothingMayBeIn', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(coreBusy)

    await returnToImportScreen(app)

    const failure = await screen.findByRole('alert', { name: /The server is busy/ })
    await waitFor(() => expect(document.activeElement).toBe(failure))
    expect(screen.queryByText(/The orders may be in already/)).toBeNull()
    expect(screen.getByRole('button', { name: 'Confirm import' })).toHaveProperty('disabled', false)
  })

  test('GivenALostAnswerThenABusyCoreWhileAway_WhenTheDispatcherComesBack_ThenTheOrdersMayStillBeIn', async () => {
    startImportCore()
    startDecisionCore({ confirm: lostAnswer })
    const app = await uploadAFile()
    await pressConfirm(app.user)
    await screen.findByRole('button', { name: 'Try again' })
    const core = holdConfirmation(coreBusy)
    await pressTryAgain(app.user)
    await waitFor(() => expect(core.countRequests()).toBe(1))
    await leaveImportScreen(app)
    core.releaseAnswer()
    await waitFor(() => expect(app.queryClient.isMutating()).toBe(0))

    await returnToImportScreen(app)

    const failure = await screen.findByRole('alert', { name: /The server is busy/ })
    expect(failure.textContent).toContain(MAY_BE_IN)
    expect(adviceToUploadAgain()).toBeUndefined()
  })
})

describe('coming back after the hour', () => {
  test.each([
    [
      'NothingStored',
      () => problem(422, 'IMPORT_EXPIRED'),
      noSuchImport,
      /This preview has expired/,
      'Upload its file again',
    ],
    [
      'TheOrdersIn',
      () => problem(412, 'STALE_VERSION'),
      () => HttpResponse.json(confirmedImport()),
      /This preview was confirmed already/,
      undefined,
    ],
    [
      'ThePreviewSwept',
      () => problem(412, 'STALE_VERSION'),
      noSuchImport,
      /This preview no longer exists/,
      'Upload its file again',
    ],
  ])(
    'GivenALostAnswerAndAPreviewTheCoreCallsGone_WhenTryAgainFinds%s_ThenOnlyThenItSaysWhatToDo',
    async (_, confirm, read, text, advice) => {
      startImportCore()
      const app = await answerConfirmationWhileAway(lostAnswer, { minutesAway: 61 })
      // The confirmation may be running still, and until it is stored the core says this.
      answerImportReads(noSuchImport)

      await returnToImportScreen(app)

      const failure = await screen.findByRole('alert', { name: 'The server could not be reached.' })
      expect(failure.textContent).toContain(MAY_BE_IN)
      await waitFor(() => expect(document.activeElement).toBe(failure))
      expect(adviceToUploadAgain()).toBeUndefined()

      const core = startDecisionCore({ confirm })
      answerImportReads(read)
      await pressTryAgain(app.user)

      expect(await screen.findByRole('alert', { name: text })).toBeDefined()
      expect(core.decisions.map(({ call, ifMatch }) => [call, ifMatch])).toEqual([
        ['confirm', IMPORT_ETAG],
      ])
      expect(adviceToUploadAgain()).toBe(advice)
    },
  )

  test('GivenAVersionThatMoved_WhenTheDispatcherLeavesBeforeTheRead_ThenTheCoreIsAskedAgainOnComingBack', async () => {
    startImportCore()
    startDecisionCore({ confirm: lostAnswer })
    answerImportReads(noSuchImport)
    const app = await uploadAFile()
    await pressConfirm(app.user)
    await screen.findByRole('alert', { name: 'The server could not be reached.' })
    startDecisionCore({ confirm: () => problem(412, 'STALE_VERSION') })
    let releaseAnswer: () => void = () => undefined
    const released = new Promise<void>((resolve) => {
      releaseAnswer = resolve
    })
    let reads = 0
    server.use(
      http.get('/api/v1/order-imports/:importId', async () => {
        reads += 1
        await released
        return HttpResponse.json(confirmedImport())
      }),
    )
    await pressTryAgain(app.user)
    await waitFor(() => expect(reads).toBe(1))
    await act(() => vi.advanceTimersByTimeAsync(1_000))
    await leaveImportScreen(app)
    releaseAnswer()

    await returnToImportScreen(app)

    expect(await importedAlreadyAlert()).toBeDefined()
    expect(reads).toBe(2)
  })

  // With no rows there is no Discard either: without Try again only a reload, which loses the warning,
  // would lead on.
  test('GivenAnUnprovenEnd_WhenTheCoreRefusesTryAgainOutright_ThenItIsOfferedStillNowAndOnTheNextVisit', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer)
    answerImportReads(noSuchImport)
    await returnToImportScreen(app)
    startDecisionCore({ confirm: () => problem(401, 'ACCESS_TOKEN_REFUSED') })

    await pressTryAgain(app.user)

    const refused = await screen.findByRole('alert', { name: 'Something went wrong.' })
    expect(refused.textContent).toContain(MAY_BE_IN)
    expect(within(refused).getByRole('button', { name: 'Try again' })).toBeDefined()
    await waitFor(() => expect(document.activeElement).toBe(refused))
    await leaveImportScreen(app)
    await returnToImportScreen(app)
    startDecisionCore({ confirm: () => problem(422, 'IMPORT_EXPIRED') })
    await pressTryAgain(app.user)
    expect(await screen.findByRole('alert', { name: /This preview has expired/ })).toBeDefined()
  })

  test('GivenAReadTheCoreRefusesOutright_WhenTheDispatcherComesBack_ThenTryAgainAsksOnceMore', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer)
    answerImportReads(() => problem(403, 'FORBIDDEN'))

    await returnToImportScreen(app)

    const refused = await screen.findByRole('alert', { name: 'Something went wrong.' })
    expect(refused.textContent).toContain(MAY_BE_IN)
    await waitFor(() => expect(document.activeElement).toBe(refused))
    answerImportReads(() => HttpResponse.json(confirmedImport()))
    await pressTryAgain(app.user)
    expect(await importedAlreadyAlert()).toBeDefined()
  })

  test('GivenAReadWithNoBody_WhenTheDispatcherComesBack_ThenTheErrorPageShowsRatherThanACheckWithoutEnd', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer)
    answerImportReads(() => new HttpResponse(null, { status: 200 }))

    await act(() => app.router.navigate({ to: '/orders/import' }))

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
    expect(screen.queryByText('Checking whether the orders are in already…')).toBeNull()
  })

  test('GivenAnUnprovenEnd_WhenTheCoreIsTooBusyForTryAgain_ThenItSaysSoAndIsUnseenStill', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer, { minutesAway: 61 })
    answerImportReads(noSuchImport)
    await returnToImportScreen(app)
    const core = holdConfirmation(coreBusy)

    await pressTryAgain(app.user)

    await waitFor(() => expect(core.countRequests()).toBe(1))
    expect(screen.getByRole('status').textContent).toBe(
      'Checking whether the orders are in already…',
    )
    core.releaseAnswer()
    const failure = await screen.findByRole('alert', { name: /The server is busy/ })
    expect(failure.textContent).toContain(MAY_BE_IN)
    await waitFor(() => expect(document.activeElement).toBe(failure))
    await leaveImportScreen(app)
    await returnToImportScreen(app)
    expect((await screen.findByRole('alert')).textContent).toContain(MAY_BE_IN)
    expect(adviceToUploadAgain()).toBeUndefined()
  })

  test('GivenACoreTooBusyWhileAway_WhenThePreviewIsGoneByNow_ThenItSaysToUploadItAgain', async () => {
    startImportCore()
    // The core's own answer: it stored nothing.
    const app = await answerConfirmationWhileAway(coreBusy, { minutesAway: 61 })
    answerImportReads(noSuchImport)

    await returnToImportScreen(app)

    expect(
      await screen.findByRole('alert', { name: /This preview no longer exists/ }),
    ).toBeDefined()
    expect(adviceToUploadAgain()).toBe('Upload its file again')
  })
})

describe('leaving during another call', () => {
  test('GivenAnUploadOnItsWay_WhenTheScreenIsLeft_ThenTheNextVisitStartsAtTheUploadAndNothingIsKept', async () => {
    startImportCore()
    const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) })
    const app = { user, ...renderApp({ path: '/orders/import' }) }
    await screen.findByRole('heading', { level: 1, name: 'Import orders' })
    let releaseAnswer: () => void = () => undefined
    const released = new Promise<void>((resolve) => {
      releaseAnswer = resolve
    })
    server.use(
      http.post('/api/v1/order-imports', async () => {
        await released
        return HttpResponse.json(demoPreview(), { status: 201, headers: { ETag: IMPORT_ETAG } })
      }),
    )
    await chooseFile(user, await csvFile('a,b\n', FILE_NAME))
    await user.click(screen.getByRole('button', { name: 'Upload and check' }))
    await waitFor(() => expect(app.queryClient.isMutating()).toBe(1))
    await leaveImportScreen(app)
    releaseAnswer()
    await waitFor(() => expect(app.queryClient.getMutationCache().getAll()).toEqual([]))

    await returnToImportScreen(app)

    expectTheUploadStep()
    expect(textsInMemory(app.queryClient).join('\n')).not.toMatch(/Customer \d|Liat|\.csv/)
  })

  test('GivenADiscardOnItsWay_WhenTheScreenIsLeft_ThenTheNextVisitStartsAtTheUpload', async () => {
    startImportCore()
    startDecisionCore()
    const app = await uploadAFile()
    await app.user.click(screen.getByRole('button', { name: 'Discard' }))
    await app.user.click(screen.getByRole('button', { name: 'Discard the preview' }))
    await leaveImportScreen(app)
    await waitFor(() => expect(app.queryClient.isMutating()).toBe(0))

    await returnToImportScreen(app)

    expectTheUploadStep()
  })
})

describe("in React's development mode, which mounts twice", () => {
  beforeEach(() => {
    configure({ reactStrictMode: true })
    onTestFinished(() => configure({ reactStrictMode: false }))
  })

  test('GivenAResultUnseen_WhenTheScreenOpensTwice_ThenItShowsTheFirstTimeOnly', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(theDemosAnswer)

    await returnToImportScreen(app)

    expect(screen.getByRole('heading', { level: 2, name: '59 orders are imported' })).toBeDefined()
    await leaveImportScreen(app)
    await returnToImportScreen(app)
    expectTheUploadStep()
  })

  test('GivenALostAnswer_WhenTheDispatcherComesBack_ThenTheCoresAnswerShows', async () => {
    startImportCore()
    const app = await answerConfirmationWhileAway(lostAnswer)
    answerImportReads(() => HttpResponse.json(confirmedImport()))

    await returnToImportScreen(app)

    expect(await importedAlreadyAlert()).toBeDefined()
  })
})
