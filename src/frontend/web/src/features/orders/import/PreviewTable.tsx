import { formatLocalDate, formatNumber, formatTimeRange } from '@dispatchflow/formatters'
import type { Language } from '@dispatchflow/i18n'
import { Checkbox, Stack, VisuallyHidden } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { OrderImportFields, OrderImportRow } from './orderImport.ts'
import classes from './PreviewTable.module.css'
import { RowErrors } from './RowErrors.tsx'
import { columnOf, type ImportColumn } from './rowErrorText.ts'

const columnHelper = createDataTableColumns<OrderImportRow>()

/** The file's columns each of the table's cells shows, so an error that names one marks its cell. */
const CELL_COLUMNS = {
  name: ['CUSTOMER_NAME'],
  address: ['ADDRESS'],
  date: ['DATE'],
  window: ['WINDOW_START', 'WINDOW_END'],
  weight: ['WEIGHT_KG'],
  volume: ['VOLUME_L'],
} as const satisfies Record<string, readonly ImportColumn[]>

type CellId = keyof typeof CELL_COLUMNS

/** The cells whose short values stay on one line, as the picture's do; a name or an address wraps. */
const ONE_LINE: ReadonlySet<CellId> = new Set(['date', 'window', 'weight', 'volume'])

/**
 * Keeps a window's two ends on one line, as a formatted window keeps them: a line may break after a
 * dash, and a Hebrew line broken there would put the dash on the wrong side of the first end.
 */
const WORD_JOINER = '\u2060'

/**
 * What a row the reader couldn't read whole holds in a cell: its cells' text as the file has it,
 * unchecked and never formatted (FR-420, ADR-228). The window's two ends join as one, the missing
 * end left empty, so a lone time still says which end it is. A blank cell has no text.
 */
function cellText(row: OrderImportRow, cell: CellId): string | undefined {
  // The contract types every key as present; a blank cell has none.
  const texts: Readonly<Partial<Record<string, string>>> = row.cellTexts
  const [first, second]: readonly (string | undefined)[] = CELL_COLUMNS[cell].map(
    (column) => texts[column],
  )
  if (CELL_COLUMNS[cell].length === 1 || (first === undefined && second === undefined)) {
    return first
  }
  return `${first ?? ''}–${WORD_JOINER}${second ?? ''}`
}

/** Whether one of a row's errors names a column the cell shows. */
function hasErrorInCell(row: OrderImportRow, cell: CellId): boolean {
  const columns: readonly ImportColumn[] = CELL_COLUMNS[cell]
  return row.errors.some((error) => {
    const column = columnOf(error)
    return column !== undefined && columns.includes(column)
  })
}

/**
 * A cell's content, marked when an error names its column: tinted, and said in words to a screen
 * reader, never by colour alone (NFR-46). The row's reasons say which column too.
 */
function Cell({
  row,
  cell,
  children,
  t,
}: {
  readonly row: OrderImportRow
  readonly cell: CellId
  readonly children: ReactNode
  readonly t: TFunction<'orders'>
}) {
  if (!hasErrorInCell(row, cell)) {
    return children
  }
  return (
    <span className={classes.fault}>
      {children}
      <VisuallyHidden>{t('importScreen.table.atFault')}</VisuallyHidden>
    </span>
  )
}

function columnsFor(t: TFunction<'orders'>, language: Language, isConfirmed: boolean) {
  const buildTextColumn = (
    cell: CellId,
    value: (fields: OrderImportFields) => string | undefined,
  ) =>
    columnHelper.display({
      id: cell,
      header: t(`importScreen.table.columns.${cell}`),
      cell: ({ row: { original: row } }) => {
        const { fields } = row
        // A value the core read keeps to one line; a cell's own text may be long, so it wraps.
        const shown = fields === undefined ? cellText(row, cell) : value(fields)
        // A value the core read never breaks; a cell's own text stays whole while it is short, such
        // as a date the reader refused, and wraps only past the column's width.
        const shape = ONE_LINE.has(cell)
          ? fields === undefined
            ? classes.shortText
            : classes.oneLine
          : undefined
        return (
          <Cell row={row} cell={cell} t={t}>
            {shown !== undefined && <bdi className={shape}>{shown}</bdi>}
          </Cell>
        )
      },
    })
  return columnHelper.columns([
    columnHelper.accessor(({ row }) => String(row), {
      id: 'row',
      header: t('importScreen.table.columns.row'),
    }),
    buildTextColumn('name', (fields) => fields.customerName),
    buildTextColumn('address', (fields) => fields.address),
    buildTextColumn('date', (fields) => formatLocalDate(fields.date)),
    buildTextColumn('window', ({ window }) => window && formatTimeRange(window.start, window.end)),
    // The headings give the units, as the route's stop table does.
    buildTextColumn('weight', (fields) => formatNumber(fields.weight, language)),
    buildTextColumn('volume', (fields) => formatNumber(fields.volume, language)),
    columnHelper.display({
      id: 'status',
      header: t('importScreen.table.columns.status'),
      cell: ({ row: { original: row } }) => (
        <span className={classes.oneLine}>
          {row.errors.length > 0 ? (
            <StatusBadge tone="refused">
              {t(isConfirmed ? 'importScreen.table.leftOut' : 'importScreen.table.rejected')}
            </StatusBadge>
          ) : (
            <StatusBadge tone="good">
              {t(isConfirmed ? 'importScreen.table.imported' : 'importScreen.table.valid')}
            </StatusBadge>
          )}
        </span>
      ),
    }),
    columnHelper.display({
      id: 'reasons',
      header: t('importScreen.table.columns.reasons'),
      cell: ({ row: { original: row } }) =>
        row.errors.length > 0 && <RowErrors errors={row.errors} />,
    }),
  ])
}

/** What the table shows. */
export interface PreviewTableProps {
  /** Every row of the preview, in row order. */
  readonly rows: readonly OrderImportRow[]
  /**
   * Whether the rows' errors are a confirmation's, so a row with none was imported and the others
   * were left out, rather than should import or rejected by the preview's check.
   */
  readonly isConfirmed?: boolean
}

/**
 * A preview's rows (FR-203, FR-412): each by its spreadsheet row, the first order being row 2, with
 * its customer, address, date, window, weight and volume, whether it should import or is rejected,
 * in words, and why, with what to fix: the card above lists only the first rejected rows. A
 * rejected row is tinted and the cell an error names is marked; neither is said by colour alone
 * (NFR-46). A row the reader couldn't read whole has no fields: its cells show
 * their text as the file has it, unchecked, in `<bdi>` (FR-420, NFR-136), and a row whose cells
 * don't line up with the header has none, so only its number and its reasons show.
 *
 * A filter shows the rejected rows only, on to begin with when any row is rejected. Give the table
 * a `key` of the import's ID and its stage, so a new upload or a confirmation starts it again.
 */
export function PreviewTable({ rows, isConfirmed = false }: PreviewTableProps) {
  const { t } = useTranslation('orders')
  const language = useLanguage()
  const anyRejected = rows.some((row) => row.errors.length > 0)
  const [rejectedOnly, setRejectedOnly] = useState(anyRejected)
  const columns = useMemo(() => columnsFor(t, language, isConfirmed), [t, language, isConfirmed])
  const shown = useMemo(
    () => (rejectedOnly ? rows.filter((row) => row.errors.length > 0) : rows),
    [rows, rejectedOnly],
  )

  return (
    <Stack gap="sm" className={classes.table}>
      <Checkbox
        label={t(
          isConfirmed ? 'importScreen.table.leftOutOnly' : 'importScreen.table.rejectedOnly',
        )}
        checked={rejectedOnly}
        onChange={(event) => setRejectedOnly(event.currentTarget.checked)}
      />
      <DataTable
        caption={t('importScreen.table.caption')}
        columns={columns}
        rows={shown}
        getRowId={({ row }) => String(row)}
        emptyText={t('importScreen.table.noneRejected')}
        markOf={(row) => (row.errors.length > 0 ? 'refused' : undefined)}
      />
      <p className={classes.shown}>
        {t('importScreen.table.shown', { shown: shown.length, total: rows.length })}
      </p>
    </Stack>
  )
}
