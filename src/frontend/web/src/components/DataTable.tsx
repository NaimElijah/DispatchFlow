import { Table } from '@mantine/core'
import { Fragment, type ReactElement, type ReactNode } from 'react'
import { useTable, type CellContext, type RowData } from '@tanstack/react-table'
import classes from './DataTable.module.css'
import {
  dataTableFeatures,
  type DataTableColumns,
  type DataTableFeatures,
} from './dataTableColumns.ts'

/**
 * How a column with no `cell` of its own shows its value: as text inside `<bdi>`, so an address or
 * a name with numbers keeps its reading order whatever the table's direction (NFR-136). A missing
 * value, such as an anonymized customer's name, shows nothing.
 *
 * Any other value has no one right text: a weight needs its unit, and a date its zone. It fails the
 * table, naming the column, until the column has a cell that writes it, through
 * `@dispatchflow/formatters` or as plain digits for a row number. A number fails whatever its
 * value, so a weight column fails on its first render, not on the first row that weighs 12.5 kg.
 *
 * @throws Error when the value is neither text nor missing
 */
function textCell<TRow extends RowData>({
  getValue,
  column,
}: CellContext<DataTableFeatures, TRow, unknown>) {
  const value = getValue()
  if (value === null || value === undefined) {
    return null
  }
  if (typeof value === 'string') {
    return <bdi>{value}</bdi>
  }
  throw new Error(
    `DataTable's column "${column.id}" holds a value that is not text: give the column a cell that writes it, through @dispatchflow/formatters`,
  )
}

/**
 * Why a row stands out: it is the one `selected`, which a screen reader hears as the current one,
 * or it was `refused`, which only tints it, so a cell of the row must say so in words (NFR-46).
 */
export type RowMark = 'selected' | 'refused'

/** What a table shows. */
export interface DataTableProps<TRow extends RowData> {
  /** The table's name, which screen readers read first, such as "Refused rows". */
  readonly caption: string
  /** The columns, from `createDataTableColumns`, at module scope or memoised. */
  readonly columns: DataTableColumns<TRow>
  /** The rows, in the order the table shows them. */
  readonly rows: readonly TRow[]
  /** A row's stable ID, such as its order's ID or its row number, so React keeps each row's place. */
  readonly getRowId: (row: TRow) => string
  /** What the table says when it has no row, such as "Every row was imported." */
  readonly emptyText: string
  /** Which rows stand out, and why; none when left out. */
  readonly markOf?: (row: TRow) => RowMark | undefined
  /**
   * What a click anywhere on a row does, such as selecting it. A row itself takes no keyboard, so give
   * one of its cells a `<button>` that names the row and has no handler of its own: its click, by
   * pointer or by key, reaches the row (NFR-46).
   */
  readonly onRowClick?: (row: TRow) => void
  /**
   * Draws something around a row, such as the form its cells are the fields of, and rows of its own
   * after it, such as why that form was refused; none when left out.
   *
   * @param tableRow the row as the table draws it
   * @param columnCount how many columns a row of its own spans
   */
  readonly aroundRow?: (row: TRow, tableRow: ReactElement, columnCount: number) => ReactNode
}

/**
 * The one table of row lists, such as an import's refused rows (FR-10), a route's stop list and the
 * flagged addresses: a real `<table>`, with a caption and column headers, laid out in the interface
 * language's direction. TanStack Table 9 builds its rows; the markup is ours, so right to left and
 * accessibility stay in our hands (TS §10).
 *
 * It scrolls sideways in a box of its own when it is wider than the room it has, so the page never
 * does (NFR-46, WCAG 1.4.10). A heading made to stick sticks to that box, so a parent that limits the
 * table's height leaves the scrolling to the box, as `StopTable` does, and adds none of its own.
 */
export function DataTable<TRow extends RowData>({
  caption,
  columns,
  rows,
  getRowId,
  emptyText,
  markOf,
  onRowClick,
  aroundRow,
}: DataTableProps<TRow>) {
  const table = useTable({
    features: dataTableFeatures,
    columns,
    data: rows,
    getRowId,
    defaultColumn: { cell: textCell },
  })
  const tableRows = table.getRowModel().rows

  return (
    <div className={classes.scrollBox}>
      <Table captionSide="top" classNames={classes}>
        <Table.Caption>{caption}</Table.Caption>
        <Table.Thead>
          {table.getHeaderGroups().map((group) => (
            <Table.Tr key={group.id}>
              {group.headers.map((header) => (
                <Table.Th key={header.id} scope="col" colSpan={header.colSpan}>
                  {header.isPlaceholder ? null : <table.FlexRender header={header} />}
                </Table.Th>
              ))}
            </Table.Tr>
          ))}
        </Table.Thead>
        <Table.Tbody>
          {tableRows.length === 0 ? (
            <Table.Tr>
              <Table.Td colSpan={table.getAllLeafColumns().length}>{emptyText}</Table.Td>
            </Table.Tr>
          ) : (
            tableRows.map((row) => {
              const mark = markOf?.(row.original)
              const cells = row.getAllCells()
              const tableRow = (
                <Table.Tr
                  data-mark={mark}
                  data-clickable={onRowClick !== undefined || undefined}
                  aria-current={mark === 'selected' ? true : undefined}
                  onClick={onRowClick && (() => onRowClick(row.original))}
                >
                  {cells.map((cell) => (
                    <Table.Td key={cell.id}>
                      <table.FlexRender cell={cell} />
                    </Table.Td>
                  ))}
                </Table.Tr>
              )
              return (
                <Fragment key={row.id}>
                  {aroundRow === undefined
                    ? tableRow
                    : aroundRow(row.original, tableRow, cells.length)}
                </Fragment>
              )
            })
          )}
        </Table.Tbody>
      </Table>
    </div>
  )
}
