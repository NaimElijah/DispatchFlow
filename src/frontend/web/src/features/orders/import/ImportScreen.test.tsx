import { screen, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { describe, expect, test } from 'vitest'
import type { Answer } from '../../../lib/coreCalls.ts'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  cleanRow,
  csvFile,
  IMPORT_ETAG,
  IMPORT_ID,
  previewOf,
  startImportCore,
} from '../../../test/importCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { orderImportKey, type OrderImport } from './orderImport.ts'

/** Opens the import screen and uploads a file, as a dispatcher does, in English or Hebrew. */
async function uploadOnTheScreen({ language = 'en' }: { readonly language?: 'en' | 'he' } = {}) {
  const user = userEvent.setup()
  if (language === 'he') {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  }
  const app = renderApp({ path: '/orders/import' })
  const [label, send] =
    language === 'he' ? ['קובץ ההזמנות', 'העלאה ובדיקה'] : ['Orders file', 'Upload and check']
  await user.upload(await screen.findByLabelText(label), await csvFile('a,b\n', 'orders_29-12.csv'))
  await user.click(screen.getByRole('button', { name: send }))
  return { user, ...app }
}

/** The figures of the side column, as each name and value reads. */
function figures(): string[] {
  const list = screen.getByLabelText("The file's figures")
  return [...list.querySelectorAll('div')].map((figure) =>
    [...figure.children].map(({ textContent }) => textContent).join(': '),
  )
}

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

    await uploadOnTheScreen()

    const summary = await screen.findByRole('region', { name: 'One row is rejected' })
    expect(within(summary).getByText(/59 rows should import\./)).toBeDefined()
    expect(
      within(summary).getByText('A rejected row is left out of the import.', { exact: false }),
    ).toBeDefined()
    const rejected = within(summary).getAllByRole('listitem')[0]
    expect(rejected.textContent).toBe(
      "Row 17Window end: The window ends before it starts. Make the window's end later than its start, then upload the file again.",
    )
    expect(screen.getByRole('heading', { level: 2, name: 'orders_29-12.csv' })).toBeDefined()
    expect(figures()).toEqual(['Rows: 60', 'Should import: 59', 'Rejected: 1'])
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

    await uploadOnTheScreen()

    expect(
      await screen.findByText(
        'This preview is kept until 25/11/2026 13:00. After that, upload the file again.',
      ),
    ).toBeDefined()
  })

  test('GivenAnUpload_WhenThePreviewArrives_ThenItIsKeptWithItsETagForConfirmingIt', async () => {
    startImportCore()

    const { queryClient } = await uploadOnTheScreen()

    await screen.findByRole('region', { name: 'One row is rejected' })
    const kept = queryClient.getQueryData<Answer<OrderImport>>(orderImportKey(IMPORT_ID))
    expect(kept?.etag).toBe(IMPORT_ETAG)
    expect(kept?.data?.kind).toBe('PREVIEWED')
  })

  test('GivenACleanPreview_WhenShown_ThenEveryRowShouldImportAndNoneIsRejected', async () => {
    startImportCore({ preview: previewOf([cleanRow(2), cleanRow(3), cleanRow(4)]) })

    await uploadOnTheScreen()

    const summary = await screen.findByRole('region', { name: 'Every row passed the check' })
    expect(summary.textContent).toContain('3 rows should import.')
    expect(figures()).toEqual(['Rows: 3', 'Should import: 3', 'Rejected: 0'])
    const table = screen.getByRole('table', { name: "The file's rows" })
    expect(within(table).queryByText('Rejected')).toBeNull()
    expect(within(table).getAllByText('Should import')).toHaveLength(3)
  })

  test('GivenAPreview_WhenAnotherFileIsUploaded_ThenItsPreviewReplacesTheFirst', async () => {
    startImportCore({ preview: previewOf([cleanRow(2)]) })
    const { user } = await uploadOnTheScreen()
    await screen.findByRole('region', { name: 'Every row passed the check' })
    startImportCore()

    await user.upload(screen.getByLabelText('Orders file'), await csvFile('a,b\n', 'fixed.csv'))
    await user.click(screen.getByRole('button', { name: 'Upload another file' }))

    expect(await screen.findByRole('region', { name: 'One row is rejected' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'fixed.csv' })).toBeDefined()
  })

  test('GivenHebrew_WhenThePreviewRenders_ThenTheTableIsRightToLeft', async () => {
    startImportCore()

    await uploadOnTheScreen({ language: 'he' })

    expect(await screen.findByRole('region', { name: 'שורה אחת נדחתה' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')
    const table = screen.getByRole('table', { name: 'שורות הקובץ' })
    expect(table.closest('[dir="ltr"]')).toBeNull()
    expect(screen.getByText(/59 שורות אמורות להיות מיובאות\./)).toBeDefined()
    expect(screen.getAllByText('סוף חלון הזמן: חלון הזמן נגמר לפני שהוא מתחיל.')).toHaveLength(1)
    expect(document.title).toBe('ייבוא הזמנות · DispatchFlow')
  })
})
