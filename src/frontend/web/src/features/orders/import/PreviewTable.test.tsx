import { screen, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { describe, expect, test } from 'vitest'
import { cleanRow, demoPreview } from '../../../test/importCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import type { OrderImportRow } from './orderImport.ts'
import { PreviewTable } from './PreviewTable.tsx'

const FIRST_ID = '0190a5e2-0000-7000-8000-000000000001'
const SECOND_ID = '0190a5e2-0000-7000-8000-000000000002'

/** Row 3, which two customers' address matches. */
const AMBIGUOUS: OrderImportRow = {
  ...cleanRow(3, { customerName: undefined, address: "Herzl 5, Be'er Sheva" }),
  errors: [
    {
      code: 'AMBIGUOUS_ADDRESS',
      params: { customers: [FIRST_ID, SECOND_ID] },
      matches: [
        { customerId: FIRST_ID, name: 'Dana Levi', address: "Herzl 5, Be'er Sheva" },
        { customerId: SECOND_ID, name: 'Yossi Cohen', address: "Herzl 5 Apt. 2, Be'er Sheva" },
      ],
    },
  ],
}

/** The table's body rows, without its heading. */
function bodyRows(): HTMLElement[] {
  const table = screen.getByRole('table', { name: "The file's rows" })
  return within(table).getAllByRole('row').slice(1)
}

/** A row of the table by its spreadsheet row number. */
function rowNumbered(row: number): HTMLElement {
  const found = bodyRows().find(
    (each) => within(each).queryAllByRole('cell')[0]?.textContent === String(row),
  )
  if (found === undefined) {
    throw new Error(`No row ${row} is listed`)
  }
  return found
}

describe('the preview table', () => {
  test('GivenARowMatchingTwoCustomers_WhenShown_ThenTheReasonListsBothCustomersByNameAndAddress', () => {
    renderComponent(<PreviewTable rows={[cleanRow(2), AMBIGUOUS]} />)

    const [reasons, matchList] = within(rowNumbered(3)).getAllByRole('list')
    expect(reasons.textContent).toContain('Several customers have this address:')
    const matches = within(matchList).getAllByRole('listitem')
    expect(matches.map(({ textContent }) => textContent)).toEqual([
      "Dana Levi, Herzl 5, Be'er Sheva",
      "Yossi Cohen, Herzl 5 Apt. 2, Be'er Sheva",
    ])
    // Each name and address keeps its own reading order (NFR-136).
    expect(matches[0].querySelectorAll('bdi')).toHaveLength(2)
  })

  test('GivenACleanPreview_WhenShown_ThenNoRowIsMarkedRejected', () => {
    renderComponent(<PreviewTable rows={[cleanRow(2), cleanRow(3), cleanRow(5)]} />)

    // With nothing rejected, the filter starts off, so every row is listed.
    expect(screen.getByRole('checkbox', { name: 'Show the rejected rows only' })).toHaveProperty(
      'checked',
      false,
    )
    const rows = bodyRows()
    expect(rows).toHaveLength(3)
    for (const row of rows) {
      expect(row.getAttribute('data-mark')).toBeNull()
      expect(within(row).getByText('Should import')).toBeDefined()
      expect(within(row).queryByText('Rejected')).toBeNull()
    }
  })

  test('GivenARejectedRow_WhenShown_ThenItIsSaidRejectedInWordsAndTheCellAtFaultIsMarked', () => {
    renderComponent(<PreviewTable rows={demoPreview().rows} />)

    const row = rowNumbered(17)
    expect(row.getAttribute('data-mark')).toBe('refused')
    expect(within(row).getByText('Rejected')).toBeDefined()
    expect(within(row).getByRole('list').textContent).toBe(
      'Window end: The window ends before it starts.',
    )
    const cells = within(row).getAllByRole('cell')
    // Row, customer, address, date, window, kg, litres, status, reasons.
    expect(cells.map(({ textContent }) => textContent).slice(0, 7)).toEqual([
      '17',
      'Liat Levi',
      "Ha-Shalom 81, Be'er Sheva",
      '26/11/2026',
      '08:00–10:00This cell has an error',
      '10 kg',
      '20 L',
    ])
    expect(within(cells[1]).queryByText('This cell has an error')).toBeNull()
  })

  test('GivenTheRejectedOnlyFilter_WhenTurnedOff_ThenEveryRowIsListed', async () => {
    const user = userEvent.setup()
    renderComponent(<PreviewTable rows={demoPreview().rows} />)
    const filter = screen.getByRole('checkbox', { name: 'Show the rejected rows only' })

    // A preview with a rejected row opens on the rejected rows alone.
    expect(filter).toHaveProperty('checked', true)
    expect(bodyRows()).toHaveLength(1)
    expect(screen.getByText('Showing 1 of 60 rows')).toBeDefined()

    await user.click(filter)

    expect(bodyRows()).toHaveLength(60)
    expect(screen.getByText('Showing 60 of 60 rows')).toBeDefined()
    expect(within(bodyRows()[0]).getAllByRole('cell')[0].textContent).toBe('2')
  })

  test('GivenARowTheReaderCouldNotReadWhole_WhenShown_ThenItsNumberAndEachReasonShow', () => {
    const unreadable: OrderImportRow = {
      row: 9,
      errors: [
        { code: 'FIELD_MISSING', params: { column: 'ADDRESS' }, matches: [] },
        { code: 'FIELD_UNREADABLE', params: { column: 'WEIGHT_KG' }, matches: [] },
      ],
    }
    renderComponent(<PreviewTable rows={[unreadable]} />)

    const row = rowNumbered(9)
    expect(
      within(within(row).getByRole('list'))
        .getAllByRole('listitem')
        .map(({ textContent }) => textContent),
    ).toEqual(['Address is empty.', 'Weight (kg) cannot be read as its kind of value.'])
    // Both cells it names are marked, though they hold nothing.
    expect(within(row).getAllByText('This cell has an error')).toHaveLength(2)
  })

  test('GivenHebrew_WhenTheTableRenders_ThenItsHeadingsAndReasonsAreHebrew', () => {
    renderComponent(<PreviewTable rows={demoPreview().rows} />, { language: 'he' })

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('table', { name: 'שורות הקובץ' })).toBeDefined()
    expect(screen.getByRole('columnheader', { name: 'סיבות' })).toBeDefined()
    expect(screen.getByText('סוף חלון הזמן: חלון הזמן נגמר לפני שהוא מתחיל.')).toBeDefined()
  })
})
