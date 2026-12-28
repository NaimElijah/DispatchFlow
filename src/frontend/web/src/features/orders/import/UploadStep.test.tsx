import { resources } from '@dispatchflow/i18n'
import { onlineManager } from '@tanstack/react-query'
import { act, screen } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { problem } from '../../../test/fleetCore.ts'
import {
  chooseFile,
  csvFile,
  IMPORT_ID,
  refusedFile,
  startImportCore,
} from '../../../test/importCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import { UploadStep } from './UploadStep.tsx'
import { useFileUpload } from './useFileUpload.ts'

const FIVE_MEGABYTES = 5 * 1024 * 1024

/** The general text of a code the app doesn't know, and its next step. */
const GENERAL_TEXT =
  'Something went wrong.Try again. If it keeps happening, tell your administrator.'

/** Left-to-right text set apart in a sentence, as the refusals set a header. */
const ltr = (text: string) => `\u2066${text}\u2069`

/** The step with its upload, which the screen keeps for it. */
function StepWithUpload({
  onUploaded,
  replacing,
}: {
  readonly onUploaded: (importId: string, fileName: string) => void
  readonly replacing?: boolean
}) {
  const upload = useFileUpload(onUploaded)
  return <UploadStep upload={upload} replacing={replacing} />
}

/** Renders the step, as the screen does before a preview or beside one. */
function renderStep({ replacing = false }: { readonly replacing?: boolean } = {}) {
  const user = userEvent.setup()
  const onUploaded = vi.fn()
  renderComponent(<StepWithUpload onUploaded={onUploaded} replacing={replacing} />)
  return { user, onUploaded }
}

/** The step's button, by its name before a preview. */
const sendButton = () => screen.getByRole('button', { name: 'Upload and check' })

/** Renders the step, chooses the file and presses the button, as a dispatcher does. */
async function upload(file?: File) {
  const step = renderStep()
  await chooseFile(step.user, file ?? (await csvFile()))
  await step.user.click(sendButton())
  return step
}

/** A refused file's alert: its title, what happened, and its text, with the next step. */
async function refusalShown() {
  const alert = await screen.findByRole('alert')
  return alert.textContent
}

/** A file the browser refuses to read, as it refuses one that changed on disk after it was chosen. */
async function changedOnDisk(): Promise<File> {
  const file = await csvFile()
  Object.defineProperty(file, 'slice', {
    value: () => ({
      arrayBuffer: () => Promise.reject(new DOMException('changed', 'NotReadableError')),
    }),
  })
  return file
}

describe('the upload step', () => {
  test('GivenACsvFile_WhenUploaded_ThenItIsSentAsTheFilePartOfAFormAndThePreviewIsHandedOn', async () => {
    const core = startImportCore()

    const { onUploaded } = await upload(
      await csvFile('address,date\nHerzl 1,2026-11-26\n', 'day.csv'),
    )

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalledWith(IMPORT_ID, 'day.csv'))
    expect(core.uploads).toEqual([
      { parts: ['file'], fileName: 'day.csv', text: 'address,date\nHerzl 1,2026-11-26\n' },
    ])
    // The box is emptied, so the same file, once fixed, can be chosen again.
    expect(screen.getByText('Choose a CSV file')).toBeDefined()
    expect(sendButton()).toHaveProperty('disabled', true)
  })

  test('GivenTheFileBox_WhenRead_ThenItTakesCsvFilesOnlyAndSaysTheLimitsInTheAppsLanguage', () => {
    renderStep()
    const box = screen.getByLabelText('Orders file')

    expect(document.querySelector('input[type="file"]')?.getAttribute('accept')).toBe(
      '.csv,text/csv',
    )
    expect(box.textContent).toBe('Choose a CSV file')
    expect(sendButton()).toHaveProperty('disabled', true)
    // The hint is read with the box.
    const hint = document.getElementById(box.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'A CSV file saved as UTF-8, of at most 5 MB and 1,000 order rows.',
    )
  })

  test('GivenHebrew_WhenTheFileBoxRenders_ThenItSpeaksHebrewAndNotTheBrowsersLanguage', () => {
    renderComponent(<StepWithUpload onUploaded={vi.fn()} />, { language: 'he' })

    expect(screen.getByLabelText('קובץ ההזמנות').textContent).toBe('בחירת קובץ CSV')
    expect(
      screen.getByText('קובץ CSV שנשמר בקידוד UTF-8, עד 5 מגה-בייט ועד 1,000 שורות של הזמנות.'),
    ).toBeDefined()
  })

  test('GivenAFileOver5Megabytes_WhenChosen_ThenItIsRefusedBeforeSending', async () => {
    // No handler answers an upload here, so a request would fail the test.
    const { user } = renderStep()
    const tooLarge = await csvFile()
    Object.defineProperty(tooLarge, 'size', { value: FIVE_MEGABYTES + 1 })

    await chooseFile(user, tooLarge)

    expect(await refusalShown()).toBe(
      'This file is larger than 5 MB, so it was not imported.Split it into smaller files, each with the header row, and upload each one.',
    )
    expect(sendButton()).toHaveProperty('disabled', true)
  })

  test('GivenAFileOfExactly5Megabytes_WhenChosen_ThenItMayBeSent', async () => {
    const { user } = renderStep()
    const largest = await csvFile()
    Object.defineProperty(largest, 'size', { value: FIVE_MEGABYTES })

    await chooseFile(user, largest)

    expect(sendButton()).toHaveProperty('disabled', false)
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheServerRefusesTheFileAsTooLarge_WhenUploaded_ThenTheStepsOwnTextShowsAndTakesTheFocus', async () => {
    startImportCore({ answer: () => problem(413, 'BODY_TOO_LARGE') })

    await upload()

    expect(await refusalShown()).toBe(
      'This file is larger than 5 MB, so it was not imported.Split it into smaller files, each with the header row, and upload each one.',
    )
    await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('alert')))
  })

  test('GivenTheServerRefusesTheFileAsNotUtf8_WhenUploaded_ThenItsReasonIsShownInWordsAndTakesTheFocus', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_NOT_UTF8') })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('This file is not saved as UTF-8, so its Hebrew cannot be read.')
    expect(shown).toContain('Save it again as "CSV UTF-8", then upload it.')
    expect(shown).not.toContain('IMPORT_FILE_NOT_UTF8')
    // A screen reader hears the answer, which a button left disabled would not let it (NFR-46).
    await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('alert')))
  })

  test('GivenTheServerRefusesTooManyRows_WhenUploaded_ThenTheLimitAndTheNextStepAreShown', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_TOO_MANY_ROWS', { limit: 1000 }) })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('This file holds more than 1,000 order rows.')
    expect(shown).toContain(
      'Split it into files of at most 1,000 rows, each with the header row, and upload each one.',
    )
  })

  test('GivenTheServerRefusesABrokenQuote_WhenUploaded_ThenItsRowAndTheNextStepAreShown', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_MALFORMED', { row: 17 }) })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain(
      'Row 17 has a quote mark left open or not doubled, or a line break inside a cell.',
    )
    expect(shown).toContain(
      "Check that row's quote marks and line breaks, fix them, then upload the file again.",
    )
  })

  test('GivenTheServerRefusesAMissingColumn_WhenUploaded_ThenItShowsByItsLabelWithTheHeaderToType', async () => {
    startImportCore({
      answer: refusedFile('IMPORT_FILE_MISSING_COLUMN', { column: 'WINDOW_START' }),
    })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('The header has no Window start column, which every file needs.')
    // The label reads well, but the core refuses it as a header; its own name is the one to type.
    expect(shown).toContain(
      `Add a column headed ${ltr('window_start')}, with its values, then upload the file again.`,
    )
    expect(shown).not.toContain('WINDOW_START')
  })

  test('GivenTheServerRefusesAnUnknownColumn_WhenUploaded_ThenItsPositionAndEveryHeaderAFileNeedsAreShown', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_UNKNOWN_COLUMN', { position: 4 }) })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('Column 4 of the header has a name the import does not know.')
    expect(shown).toContain(
      `Every file needs: ${ltr('customer_name, address, phone, date, window_start, window_end, weight_kg, volume_l, service_min, priority, leave_at_door, reference')}.`,
    )
  })

  test('GivenARefusalNamingAColumnTheAppDoesNotKnow_WhenUploaded_ThenAGeneralTextShowsAndNeverTheKey', async () => {
    startImportCore({
      answer: refusedFile('IMPORT_FILE_MISSING_COLUMN', { column: 'BUILDING_CODE' }),
    })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain(GENERAL_TEXT)
    expect(shown).not.toContain('BUILDING_CODE')
  })

  test('GivenTheServerRefusesALineTooLong_WhenUploaded_ThenTheLineAndTheLimitAreNamed', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_LINE_TOO_LONG', { row: 4, limit: 16384 }) })

    await upload()

    expect(await refusalShown()).toContain('Line 4 of the file is longer than 16,384 characters.')
  })

  test('GivenARefusedFile_WhenFixedChosenAgainAndSent_ThenItsPreviewArrives', async () => {
    const core = startImportCore({ answer: refusedFile('IMPORT_FILE_NOT_UTF8') })
    const file = await csvFile('a,b\n', 'orders.csv')
    const { user, onUploaded } = await upload(file)
    await refusalShown()
    // The box is emptied, so choosing the same path again is a change the browser reports.
    expect(screen.getByText('Choose a CSV file')).toBeDefined()
    expect(sendButton()).toHaveProperty('disabled', true)
    server.resetHandlers()
    startImportCore()

    await chooseFile(user, file)
    await user.click(sendButton())

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalledWith(IMPORT_ID, 'orders.csv'))
    expect(screen.queryByRole('alert')).toBeNull()
    expect(core.uploads).toHaveLength(1)
  })

  test('GivenARefusal_WhenAnotherFileIsChosen_ThenTheRefusalIsGone', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_NOT_UTF8') })
    const { user } = await upload()
    await refusalShown()

    await chooseFile(user, await csvFile('a,b\n', 'other.csv'))

    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenAFileThatChangedAfterItWasChosen_WhenSent_ThenItIsNotSentAndItAsksForTheFileAgain', async () => {
    // No handler answers an upload here, so a request would fail the test.
    const { onUploaded } = await upload(await changedOnDisk())

    expect(await refusalShown()).toBe(
      'This file changed after it was chosen.Choose it again, then upload it.',
    )
    await vi.waitFor(() => expect(document.activeElement).toBe(screen.getByRole('alert')))
    expect(screen.getByText('Choose a CSV file')).toBeDefined()
    expect(onUploaded).not.toHaveBeenCalled()
  })

  test('GivenAFileTooLarge_WhenChosen_ThenTheBoxIsEmptySoTheSameNameCanBeChosenAgain', async () => {
    const { user } = renderStep()

    await chooseFile(user, await csvFile('x'.repeat(5 * 1024 * 1024 + 1)))

    expect(screen.getByRole('alert')).toBeDefined()
    expect(document.querySelector<HTMLInputElement>('input[type="file"]')?.value).toBe('')
  })

  test('GivenAPreviewOnScreen_WhenTheNextFileIsRefused_ThenItSaysTheRowsShownAreTheEarlierFiles', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_NOT_UTF8') })
    const { user } = renderStep({ replacing: true })

    await chooseFile(user, await csvFile())
    await user.click(screen.getByRole('button', { name: 'Upload another file' }))

    await refusalShown()
    expect(
      screen.getByText('The rows shown are still those of the file uploaded before.'),
    ).toBeDefined()
  })

  test('GivenAChangedFileBesideAPreview_WhenAnotherFileIsChosen_ThenNeitherLineStays', async () => {
    // No handler answers an upload here, so a request would fail the test.
    const { user } = renderStep({ replacing: true })
    await chooseFile(user, await changedOnDisk())
    await user.click(screen.getByRole('button', { name: 'Upload another file' }))
    await screen.findByText('This file changed after it was chosen.')
    expect(
      screen.getByText('The rows shown are still those of the file uploaded before.'),
    ).toBeDefined()

    await chooseFile(user, await csvFile('a,b\n', 'fixed.csv'))

    expect(screen.queryByText('This file changed after it was chosen.')).toBeNull()
    expect(
      screen.queryByText('The rows shown are still those of the file uploaded before.'),
    ).toBeNull()
  })

  test('GivenADoublePress_WhenUploading_ThenOneFileIsSent', async () => {
    const core = startImportCore()
    const { user, onUploaded } = renderStep()
    await chooseFile(user, await csvFile())
    const button = sendButton()

    act(() => {
      button.click()
      button.click()
    })

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalled())
    expect(core.uploads).toHaveLength(1)
  })

  test('GivenAnUploadedFile_WhenTheStepIsReplaced_ThenNoCopyOfTheFileStaysInTheCache', async () => {
    // The file and its rows are personal data: the preview the screen keeps is the one copy.
    startImportCore()
    const user = userEvent.setup()
    const onUploaded = vi.fn()
    const { queryClient, unmount } = renderComponent(<StepWithUpload onUploaded={onUploaded} />)
    await chooseFile(user, await csvFile())
    await user.click(sendButton())
    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalled())

    // The screen replaces the step once a preview arrives.
    unmount()

    await vi.waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenAnUploadOnItsWay_WhenWaitedFor_ThenItSaysSoAndTheButtonAndTheBoxWait', async () => {
    let answer: () => void = () => undefined
    const answered = new Promise<void>((resolve) => {
      answer = resolve
    })
    server.use(
      http.post('/api/v1/order-imports', async () => {
        await answered
        return HttpResponse.json(null, { status: 503 })
      }),
    )

    await upload()

    expect(await screen.findByRole('status')).toHaveProperty(
      'textContent',
      'Uploading the file and checking every row…',
    )
    expect(screen.getByRole('button', { name: /Upload and check/ })).toHaveProperty(
      'disabled',
      true,
    )
    // A new choice now would drop the upload on its way.
    expect(screen.getByLabelText('Orders file')).toHaveProperty('disabled', true)
    answer()
    await screen.findByRole('alert')
    expect(screen.queryByRole('status')).toBeNull()
  })

  test('GivenNoAnswer_WhenUploaded_ThenItSaysSoAndOffersToTryAgain', async () => {
    const core = startImportCore()
    server.use(http.post('/api/v1/order-imports', () => HttpResponse.error(), { once: true }))

    const { user, onUploaded } = await upload()

    expect(await refusalShown()).toContain('The server could not be reached.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalledOnce())
    expect(core.uploads).toHaveLength(1)
  })

  test('GivenTheServerFails_WhenUploaded_ThenItOffersToTryAgainSinceAPreviewImportsNothing', async () => {
    const core = startImportCore()
    server.use(
      http.post('/api/v1/order-imports', () => problem(500, 'INTERNAL_ERROR'), { once: true }),
    )

    const { user, onUploaded } = await upload()

    expect(await refusalShown()).toContain(GENERAL_TEXT)
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalledOnce())
    expect(core.uploads).toHaveLength(1)
  })

  test('GivenTheBrowserOffline_WhenUploaded_ThenItSaysSoAtOnceRatherThanWait', async () => {
    onTestFinished(() => onlineManager.setOnline(true))
    act(() => onlineManager.setOnline(false))
    server.use(http.post('/api/v1/order-imports', () => HttpResponse.error()))

    await upload()

    expect(await refusalShown()).toContain('The server could not be reached.')
    expect(screen.queryByRole('status')).toBeNull()
  })

  test('GivenEveryCodeTheUploadRefusesAFileWith_WhenLookedUp_ThenEachHasTextAndANextStepInBothLanguages', () => {
    const codes = codesInOperationTable('previewOrderImport', '422')

    expect(codes).toContain('IMPORT_FILE_NOT_UTF8')
    expect(codes).toContain('IMPORT_FILE_LINE_TOO_LONG')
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
})
