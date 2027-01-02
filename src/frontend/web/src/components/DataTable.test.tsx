import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { formatTimeRange } from '@dispatchflow/formatters'
import { describe, expect, test, vi } from 'vitest'
import { renderComponent } from '../test/renderComponent.tsx'
import classes from './DataTable.module.css'
import stylesheet from './DataTable.module.css?inline'
import { DataTable } from './DataTable.tsx'
import { createDataTableColumns } from './dataTableColumns.ts'

/** A refused import row, as the import screen's table shows one. */
interface Row {
  readonly row: number
  readonly customer: string | null
  readonly address: string
}

const helper = createDataTableColumns<Row>()
const columns = helper.columns([
  // A number has no one right text, so even a row number writes itself out in a cell of its own.
  helper.accessor('row', { header: 'Row', cell: ({ getValue }) => String(getValue()) }),
  helper.accessor('customer', { header: 'Customer' }),
  helper.accessor('address', { header: 'Address' }),
])

/**
 * NFR-136's sample strings: Hebrew with numbers, a phone with its plus sign, Latin inside Hebrew,
 * and an order reference that mixes letters and digits.
 */
const MIXED_DIRECTION_SAMPLES = [
  'הרצל 12, דירה 4, באר שבע',
  '+972 50-123-4567',
  'קניון BIG, כניסה B',
  'ORD-2026-0042',
] as const

const rows: Row[] = MIXED_DIRECTION_SAMPLES.map((address, index) => ({
  row: index + 2,
  customer: index === 0 ? null : `לקוח ${index}`,
  address,
}))

function renderTable(language: 'en' | 'he' = 'en', shown: readonly Row[] = rows) {
  return renderComponent(
    <DataTable
      caption="Refused rows"
      columns={columns}
      rows={shown}
      getRowId={(row) => String(row.row)}
      emptyText="Every row was imported."
    />,
    { language },
  )
}

describe('DataTable', () => {
  test('GivenARowWithMoreToSay_WhenShown_ThenItStandsUnderThatRowAcrossEveryColumn', () => {
    renderComponent(
      <DataTable
        caption="Refused rows"
        columns={columns}
        rows={rows}
        getRowId={(row) => String(row.row)}
        emptyText="Every row was imported."
        aroundRow={({ row }, tableRow, columnCount) => (
          <>
            {tableRow}
            {row === 3 && (
              <tr>
                <td colSpan={columnCount}>The phone number is wrong.</td>
              </tr>
            )}
          </>
        )}
      />,
    )

    const shown = screen.getAllByRole('row').map((row) => row.textContent)
    const note = shown.indexOf('The phone number is wrong.')
    expect(shown).toHaveLength(rows.length + 2)
    expect(shown[note - 1]).toContain('+972 50-123-4567')
    expect(
      screen.getByRole('cell', { name: 'The phone number is wrong.' }).getAttribute('colspan'),
    ).toBe('3')
  })

  test('GivenRows_WhenShown_ThenTheyAreARealTableWithItsCaptionAndColumnHeaders', () => {
    renderTable()

    const table = screen.getByRole('table', { name: 'Refused rows' })
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((header) => header.textContent),
    ).toEqual(['Row', 'Customer', 'Address'])
    // A header row, then one row per refused row.
    expect(within(table).getAllByRole('row')).toHaveLength(rows.length + 1)
    expect(within(table).getByRole('cell', { name: 'ORD-2026-0042' })).toBeDefined()
  })

  test('GivenATable_WhenShown_ThenItSitsInABoxThatScrollsSideways', () => {
    renderTable()

    const box = screen.getByRole('table').parentElement
    expect([...(box?.classList ?? [])]).toContain(classes.scrollBox)
    // jsdom lays nothing out, so the stylesheet itself says that the box scrolls, and that it holds
    // hidden text too. The class carries another hash in a stylesheet read as text.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    expect(rules).toMatch(/\.[\w-]*scrollBox[\w-]*\s*\{[^}]*\boverflow-x:\s*auto\b/)
    expect(rules).toMatch(/\.[\w-]*scrollBox[\w-]*\s*\{[^}]*\bposition:\s*relative\b/)
  })

  test('GivenAHebrewAddressWithNumbers_WhenShown_ThenItSitsInABdi', () => {
    renderTable('he')

    for (const sample of MIXED_DIRECTION_SAMPLES) {
      const shown = screen.getByText(sample)
      expect(shown.tagName, sample).toBe('BDI')
    }
  })

  test('GivenAColumnOfNumbersOrDatesWithNoCellOfItsOwn_WhenShown_ThenTheTableFailsNamingTheColumn', () => {
    interface Delivery {
      readonly id: string
      readonly weightKg: number
      readonly stops: number
      readonly due: Date
    }
    const deliveries = createDataTableColumns<Delivery>()
    // A whole number fails too, so a weight column fails on its first render, not on 12.5 kg.
    const delivery: Delivery = {
      id: 'd1',
      weightKg: 12.5,
      stops: 3,
      due: new Date('2026-11-27T08:00:00Z'),
    }

    for (const key of ['weightKg', 'stops', 'due'] as const) {
      expect(
        () =>
          renderComponent(
            <DataTable
              caption="Deliveries"
              columns={deliveries.columns([deliveries.accessor(key, { header: key })])}
              rows={[delivery]}
              getRowId={(row) => row.id}
              emptyText="No delivery."
            />,
          ),
        key,
      ).toThrow(`"${key}"`)
    }
  })

  test('GivenATimeWindowInAHebrewTable_WhenShown_ThenItSitsInABdiThatRunsLeftToRight', () => {
    const window = formatTimeRange('08:00', '12:00')
    renderTable('he', [{ row: 2, customer: null, address: window }])

    // A <bdi> with no strong character runs left to right (HTML, the dir attribute's auto state),
    // so 08:00 stays on the left, as on a clock; nothing must set a direction of its own on it.
    const shown = screen.getByText(window)
    expect(shown.tagName).toBe('BDI')
    expect(shown.hasAttribute('dir')).toBe(false)
  })

  test('GivenAMissingValue_WhenShown_ThenItsCellIsEmptyRatherThanNull', () => {
    renderTable()

    const firstRow = screen.getAllByRole('row')[1]
    expect(within(firstRow).getAllByRole('cell')[1].textContent).toBe('')
  })

  test('GivenNoRows_WhenShown_ThenTheTableSaysSoAcrossAllItsColumns', () => {
    renderTable('en', [])

    const cell = screen.getByRole('cell', { name: 'Every row was imported.' })
    expect(cell.getAttribute('colspan')).toBe(String(3))
  })

  test('GivenHebrew_WhenTheTableIsShown_ThenItIsLaidOutRightToLeft', () => {
    renderTable('he')

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('table').closest('[dir="ltr"]')).toBeNull()
  })

  test('GivenASelectedAndARefusedRow_WhenShown_ThenOnlyTheSelectedOneIsTheCurrentRow', () => {
    renderComponent(
      <DataTable
        caption="Rows"
        columns={columns}
        rows={rows}
        getRowId={(row) => String(row.row)}
        emptyText="No rows."
        markOf={({ row }) => (row === 2 ? 'selected' : row === 3 ? 'refused' : undefined)}
      />,
    )

    const [, ...shown] = screen.getAllByRole('row')
    expect(shown.map((row) => row.getAttribute('aria-current'))).toEqual(['true', null, null, null])
    expect(shown.map(({ dataset }) => dataset.mark)).toEqual([
      'selected',
      'refused',
      undefined,
      undefined,
    ])
  })

  test('GivenRowsThatCanBeClicked_WhenOneIsClickedOrItsButtonIsPressedByKey_ThenItIsThatRowOnce', async () => {
    const user = userEvent.setup()
    const onRowClick = vi.fn<(row: Row) => void>()
    const withButton = helper.columns([
      helper.accessor('row', {
        header: 'Row',
        cell: ({ getValue }) => <button type="button">{`Row ${getValue()}`}</button>,
      }),
      helper.accessor('address', { header: 'Address' }),
    ])
    renderComponent(
      <DataTable
        caption="Rows"
        columns={withButton}
        rows={rows}
        getRowId={(row) => String(row.row)}
        emptyText="None"
        onRowClick={onRowClick}
      />,
    )

    await user.click(screen.getByText('ORD-2026-0042'))
    expect(onRowClick.mock.calls).toEqual([[rows[3]]])

    screen.getByRole('button', { name: 'Row 3' }).focus()
    await user.keyboard('{Enter}')
    expect(onRowClick.mock.calls).toEqual([[rows[3]], [rows[1]]])
  })
})
