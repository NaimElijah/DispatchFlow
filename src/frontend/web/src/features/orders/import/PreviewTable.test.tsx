import { screen, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { describe, expect, test } from 'vitest'
import { cleanRow, demoPreview, rejectedRow } from '../../../test/importCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import type { OrderImportRow } from './orderImport.ts'
import classes from './PreviewTable.module.css'
import { PreviewTable } from './PreviewTable.tsx'

const FIRST_ID = '0190a5e2-0000-7000-8000-000000000001'
const SECOND_ID = '0190a5e2-0000-7000-8000-000000000002'

/**
 * Row 3, whose address two customers have. The core matches on the address alone, so both are
 * listed at the same one, and only their names tell them apart.
 */
const AMBIGUOUS: OrderImportRow = {
  ...cleanRow(3, { customerName: undefined, address: "Herzl 5, Be'er Sheva" }),
  errors: [
    {
      code: 'AMBIGUOUS_ADDRESS',
      params: { customers: [FIRST_ID, SECOND_ID] },
      matches: [
        { customerId: FIRST_ID, name: 'Dana Levi', address: "Herzl 5, Be'er Sheva" },
        { customerId: SECOND_ID, name: 'Yossi Cohen', address: "Herzl 5, Be'er Sheva" },
      ],
    },
  ],
}

/** The table's body rows, without its heading, by the table's caption in the language on screen. */
function bodyRows(caption = "The file's rows"): HTMLElement[] {
  const table = screen.getByRole('table', { name: caption })
  return within(table).getAllByRole('row').slice(1)
}

/** A row of the table by its spreadsheet row number. */
function rowNumbered(row: number, caption?: string): HTMLElement {
  const found = bodyRows(caption).find(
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
      "Yossi Cohen, Herzl 5, Be'er Sheva",
    ])
    // Each name and address keeps its own reading order (NFR-136).
    expect(matches[0].querySelectorAll('bdi')).toHaveLength(2)
    // No edit to the address can choose between them, so the advice is the form, where one is chosen.
    expect(reasons.textContent).toContain(
      'Add this order in New order, where you choose the customer. The import leaves this row out.',
    )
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

  test('GivenTheDemosRejectedRow_WhenShown_ThenItIsSaidRejectedInWordsWithItsReasonAndTheWindowIsMarked', () => {
    renderComponent(<PreviewTable rows={demoPreview().rows} />)

    const row = rowNumbered(17)
    expect(row.getAttribute('data-mark')).toBe('refused')
    expect(within(row).getByText('Rejected')).toBeDefined()
    expect(within(row).getByRole('list').textContent).toBe(
      'Window start: The window must end after it starts. Correct the start or the end.',
    )
    // The core sends the row's cells as the file has them, so whose order it is shows (FR-420).
    const cells = within(row).getAllByRole('cell')
    expect(cells.map(({ textContent }) => textContent).slice(0, 7)).toEqual([
      '17',
      'Liat Levi',
      "Ha-Shalom 81, Be'er Sheva",
      '26/11/2026',
      // The two ends stay on one line.
      '10:00–\u206009:00This cell has an error',
      '25',
      '40',
    ])
    // Each text is unchecked, so it keeps its own reading order (NFR-136).
    for (const cell of cells.slice(1, 7)) {
      expect(cell.querySelector('bdi')).not.toBeNull()
    }
  })

  test('GivenARowsCellTexts_WhenShown_ThenEachIsShownAsTheFileHasItAndNeverFormatted', () => {
    const row: OrderImportRow = {
      row: 5,
      cellTexts: {
        DATE: '2027-01-05',
        WINDOW_START: '08:00:00',
        WEIGHT_KG: '12 kg',
        VOLUME_L: '1,200',
      },
      errors: [{ code: 'FIELD_UNREADABLE', params: { column: 'DATE' }, matches: [] }],
    }
    renderComponent(<PreviewTable rows={[row]} />)

    const cells = within(rowNumbered(5)).getAllByRole('cell')
    // A blank cell has no text; a window with one end says which end it is.
    expect(cells.map(({ textContent }) => textContent).slice(0, 7)).toEqual([
      '5',
      '',
      '',
      '2027-01-05This cell has an error',
      '08:00:00–\u2060',
      '12 kg',
      '1,200',
    ])
  })

  test('GivenARowWithOnlyItsWindowEnd_WhenShown_ThenItsDashSaysWhichEndItIs', () => {
    const row: OrderImportRow = {
      row: 5,
      cellTexts: { WINDOW_END: '09:00' },
      errors: [{ code: 'FIELD_MISSING', params: { column: 'WINDOW_START' }, matches: [] }],
    }
    renderComponent(<PreviewTable rows={[row]} />)

    const window = within(rowNumbered(5)).getAllByRole('cell')[4]
    expect(window.textContent).toBe('–\u206009:00This cell has an error')
  })

  test('GivenARowTheReaderCouldNotReadWhole_WhenShown_ThenItsShortCellsKeepTheirTextWhole', () => {
    // 2027-01-05 would break at a dash; a name or an address may wrap as it needs.
    const row: OrderImportRow = {
      row: 5,
      cellTexts: { CUSTOMER_NAME: 'Dana Levi', DATE: '2027-01-05', WEIGHT_KG: '12 kg' },
      errors: [{ code: 'FIELD_UNREADABLE', params: { column: 'DATE' }, matches: [] }],
    }
    renderComponent(<PreviewTable rows={[row]} />)

    const cells = within(rowNumbered(5)).getAllByRole('cell')
    expect(cells[3].querySelector('bdi')?.className).toBe(classes.shortText)
    expect(cells[5].querySelector('bdi')?.className).toBe(classes.shortText)
    expect(cells[1].querySelector('bdi')?.className).toBe('')
  })

  test('GivenAConfirmedImport_WhenShown_ThenItsRowsAreImportedOrLeftOutAndTheFilterSaysSo', () => {
    renderComponent(
      <PreviewTable
        rows={[cleanRow(2), rejectedRow(3, { code: 'DATE_FULL', params: {}, matches: [] })]}
        isConfirmed
      />,
    )

    expect(screen.getByRole('checkbox', { name: 'Show only the rows left out' })).toBeDefined()
    expect(within(rowNumbered(3)).getByText('Left out')).toBeDefined()
    expect(screen.queryByText('Rejected')).toBeNull()
  })

  test('GivenARowWhoseCellsDontLineUpWithTheHeader_WhenShown_ThenOnlyItsNumberAndReasonShow', () => {
    // Its cells may stand under other columns, so the core sends none of their text.
    const row: OrderImportRow = {
      row: 6,
      cellTexts: {},
      errors: [{ code: 'ROW_WIDTH_MISMATCH', params: { cells: 11, expected: 12 }, matches: [] }],
    }
    renderComponent(<PreviewTable rows={[row]} />)

    const cells = within(rowNumbered(6)).getAllByRole('cell')
    expect(cells.map(({ textContent }) => textContent).slice(0, 7)).toEqual([
      '6',
      '',
      '',
      '',
      '',
      '',
      '',
    ])
  })

  test('GivenARowRejectedOnceItsFieldsWereRead_WhenShown_ThenItsValuesShowAndOnlyTheCellAtFaultIsMarked', () => {
    const full = rejectedRow(9, {
      code: 'DATE_FULL',
      params: { column: 'DATE', date: '2026-11-26', limit: 200 },
      matches: [],
    })
    renderComponent(<PreviewTable rows={[cleanRow(2), full]} />)

    const cells = within(rowNumbered(9)).getAllByRole('cell')
    // Row, customer, address, date, window, kg, litres: the headings give the units.
    expect(cells.map(({ textContent }) => textContent).slice(0, 7)).toEqual([
      '9',
      'Customer 9',
      "Herzl 9, Be'er Sheva",
      '26/11/2026This cell has an error',
      '08:00–10:00',
      '10',
      '20',
    ])
  })

  test.each([
    ['CUSTOMER_NAME', 1],
    ['ADDRESS', 2],
    ['DATE', 3],
    ['WINDOW_START', 4],
    ['WINDOW_END', 4],
    ['WEIGHT_KG', 5],
    ['VOLUME_L', 6],
  ])('GivenAnErrorNaming%s_WhenShown_ThenTheCellOfThatColumnAloneIsMarked', (column, marked) => {
    renderComponent(
      <PreviewTable
        rows={[rejectedRow(4, { code: 'FIELD_MISSING', params: { column }, matches: [] })]}
      />,
    )

    const cells = within(rowNumbered(4)).getAllByRole('cell').slice(0, 7)
    expect(
      cells.flatMap((cell, index) =>
        within(cell).queryByText('This cell has an error') === null ? [] : [index],
      ),
    ).toEqual([marked])
  })

  test('GivenTheTable_WhenRead_ThenItsHeadingsNameEachColumnAndItsUnit', () => {
    renderComponent(<PreviewTable rows={[cleanRow(2)]} />)

    expect(screen.getAllByRole('columnheader').map(({ textContent }) => textContent)).toEqual([
      'Row',
      'Customer',
      'Address',
      'Date',
      'Window',
      'kg',
      'Litres',
      'Status',
      'Reasons',
    ])
  })

  test('GivenACleanRowWithNoWindow_WhenShown_ThenItsWindowCellIsEmpty', () => {
    // A row with no window takes its customer's default when confirmed (FR-205).
    renderComponent(<PreviewTable rows={[cleanRow(2, { window: undefined })]} />)

    expect(within(rowNumbered(2)).getAllByRole('cell')[4].textContent).toBe('')
  })

  test('GivenACleanPreview_WhenTheRejectedOnlyFilterIsTurnedOn_ThenTheEmptyTableSaysSo', async () => {
    const user = userEvent.setup()
    renderComponent(<PreviewTable rows={[cleanRow(2), cleanRow(3)]} />)

    await user.click(screen.getByRole('checkbox', { name: 'Show the rejected rows only' }))

    expect(screen.getByText('No row is rejected.')).toBeDefined()
    expect(screen.getByText('Showing 0 of 2 rows')).toBeDefined()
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

  test('GivenARowTheReaderCouldNotReadWhole_WhenShown_ThenItsNumberAndEachReasonWithWhatToFixShow', () => {
    const unreadable: OrderImportRow = {
      row: 9,
      cellTexts: { WEIGHT_KG: '12 kg' },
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
    ).toEqual([
      'Address is empty. Fill in the cell.',
      'Weight (kg) cannot be read as its kind of value. Write a number only, with no unit and no comma, such as 12.5.',
    ])
    // Both cells it names are marked: the blank address, and the weight with its text as written.
    expect(within(row).getAllByText('This cell has an error')).toHaveLength(2)
    expect(within(row).getAllByRole('cell')[5].textContent).toBe('12 kgThis cell has an error')
  })

  test('GivenHebrew_WhenTheTableRenders_ThenItsHeadingsAndReasonsAreHebrewAndEachValueKeepsItsOrder', () => {
    const full = rejectedRow(9, {
      code: 'DATE_FULL',
      params: { column: 'DATE', date: '2026-11-26', limit: 200 },
      matches: [],
    })
    const rows = demoPreview().rows.map((row) => (row.row === 9 ? full : row))
    renderComponent(<PreviewTable rows={rows} />, { language: 'he' })

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('table', { name: 'שורות הקובץ' })).toBeDefined()
    expect(screen.getAllByRole('columnheader').map(({ textContent }) => textContent)).toEqual([
      'שורה',
      'לקוח',
      'כתובת',
      'תאריך',
      'חלון זמן',
      'ק"ג',
      'ליטרים',
      'מצב',
      'סיבות',
    ])
    expect(
      screen.getByText(
        'תחילת חלון הזמן: חלון הזמן חייב להסתיים אחרי שהוא מתחיל. יש לתקן את שעת ההתחלה או את שעת הסיום.',
      ),
    ).toBeDefined()
    // A Latin name, a date, a window and a number sit in Hebrew text in their own order (NFR-136).
    const cells = within(rowNumbered(9, 'שורות הקובץ')).getAllByRole('cell')
    for (const index of [1, 2, 3, 4, 5, 6]) {
      expect(cells[index].querySelector('bdi'), `cell ${index}`).not.toBeNull()
    }
  })
})
