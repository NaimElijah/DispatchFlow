import { resources } from '@dispatchflow/i18n'
import { screen } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test, vi } from 'vitest'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { problem } from '../../../test/fleetCore.ts'
import { csvFile, IMPORT_ID, refusedFile, startImportCore } from '../../../test/importCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { server } from '../../../test/server.ts'
import { UploadStep } from './UploadStep.tsx'

const FIVE_MEGABYTES = 5 * 1024 * 1024

/** Renders the step, chooses the file and presses the button, as a dispatcher does. */
async function upload(file?: File) {
  const user = userEvent.setup()
  const onUploaded = vi.fn()
  renderComponent(<UploadStep onUploaded={onUploaded} />)
  await user.upload(screen.getByLabelText('Orders file'), file ?? (await csvFile()))
  await user.click(screen.getByRole('button', { name: 'Upload and check' }))
  return { user, onUploaded }
}

/** A refused file's alert: its title, what happened, and its text, with the next step. */
async function refusalShown() {
  const alert = await screen.findByRole('alert')
  return alert.textContent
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
  })

  test('GivenTheFileInput_WhenRead_ThenItTakesCsvFilesOnlyAndSaysTheLimits', () => {
    renderComponent(<UploadStep onUploaded={vi.fn()} />)
    const input = screen.getByLabelText('Orders file')

    expect(input.getAttribute('accept')).toBe('.csv,text/csv')
    expect(screen.getByRole('button', { name: 'Upload and check' })).toHaveProperty(
      'disabled',
      true,
    )
    // The hint is read with the input.
    const hint = document.getElementById(input.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe(
      'A CSV file saved as UTF-8, of at most 5 MB and 1,000 order rows.',
    )
  })

  test('GivenAFileOver5Megabytes_WhenChosen_ThenItIsRefusedBeforeSending', async () => {
    const user = userEvent.setup()
    // No handler answers an upload here, so a request would fail the test.
    renderComponent(<UploadStep onUploaded={vi.fn()} />)
    const tooLarge = await csvFile()
    Object.defineProperty(tooLarge, 'size', { value: FIVE_MEGABYTES + 1 })

    await user.upload(screen.getByLabelText('Orders file'), tooLarge)

    expect(await refusalShown()).toBe(
      'This file is larger than 5 MB, so it was not imported.Split it into smaller files, and upload each one.',
    )
    expect(screen.getByRole('button', { name: 'Upload and check' })).toHaveProperty(
      'disabled',
      true,
    )
  })

  test('GivenAFileOfExactly5Megabytes_WhenChosen_ThenItMayBeSent', async () => {
    const user = userEvent.setup()
    renderComponent(<UploadStep onUploaded={vi.fn()} />)
    const largest = await csvFile()
    Object.defineProperty(largest, 'size', { value: FIVE_MEGABYTES })

    await user.upload(screen.getByLabelText('Orders file'), largest)

    expect(screen.getByRole('button', { name: 'Upload and check' })).toHaveProperty(
      'disabled',
      false,
    )
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheServerRefusesTheFileAsTooLarge_WhenUploaded_ThenTheStepsOwnTextShows', async () => {
    startImportCore({ answer: () => problem(413, 'BODY_TOO_LARGE') })

    await upload()

    expect(await refusalShown()).toBe(
      'This file is larger than 5 MB, so it was not imported.Split it into smaller files, and upload each one.',
    )
  })

  test('GivenTheServerRefusesTheFileAsNotUtf8_WhenUploaded_ThenItsReasonIsShownInWords', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_NOT_UTF8') })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('This file is not saved as UTF-8, so its Hebrew cannot be read.')
    expect(shown).toContain('Save it again as "CSV UTF-8", then upload it.')
    expect(shown).not.toContain('IMPORT_FILE_NOT_UTF8')
  })

  test('GivenTheServerRefusesTooManyRows_WhenUploaded_ThenTheLimitAndTheNextStepAreShown', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_TOO_MANY_ROWS', { limit: 1000 }) })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('This file holds more than 1000 order rows.')
    expect(shown).toContain('Split it into files of at most 1000 rows, and upload each one.')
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

  test('GivenTheServerRefusesAMissingColumn_WhenUploaded_ThenTheColumnShowsByItsLabelAndNeverItsKey', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_MISSING_COLUMN', { column: 'WEIGHT_KG' }) })

    await upload()

    const shown = await refusalShown()
    expect(shown).toContain('The header has no Weight (kg) column, which every file needs.')
    expect(shown).not.toContain('WEIGHT_KG')
  })

  test('GivenTheServerRefusesALineTooLong_WhenUploaded_ThenTheLineAndTheLimitAreNamed', async () => {
    startImportCore({ answer: refusedFile('IMPORT_FILE_LINE_TOO_LONG', { row: 4, limit: 16384 }) })

    await upload()

    expect(await refusalShown()).toContain('Line 4 of the file is longer than 16384 characters.')
  })

  test('GivenAnUploadOnItsWay_WhenWaitedFor_ThenItSaysSoAndTheButtonWaits', async () => {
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
    answer()
    await screen.findByRole('alert')
    expect(screen.queryByRole('status')).toBeNull()
  })

  test('GivenNoAnswer_WhenUploaded_ThenItSaysSoAndOffersToTryAgain', async () => {
    const user = userEvent.setup()
    server.use(http.post('/api/v1/order-imports', () => HttpResponse.error(), { once: true }))
    const core = startImportCore()
    server.use(http.post('/api/v1/order-imports', () => HttpResponse.error(), { once: true }))
    const onUploaded = vi.fn()
    renderComponent(<UploadStep onUploaded={onUploaded} />)
    await user.upload(screen.getByLabelText('Orders file'), await csvFile())
    await user.click(screen.getByRole('button', { name: 'Upload and check' }))

    expect(await refusalShown()).toContain('The server could not be reached.')
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await vi.waitFor(() => expect(onUploaded).toHaveBeenCalledOnce())
    expect(core.uploads).toHaveLength(1)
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
