import { formatNumber } from '@dispatchflow/formatters'
import type { Language } from '@dispatchflow/i18n'
import type { TFunction } from 'i18next'
import type { RequestFailure } from '../../../lib/problems.ts'
import { isImportColumn, type ImportColumn } from './rowErrorText.ts'

/**
 * The twelve columns every file needs, in the core's order (`ColumnAliases.MANDATORY`), which a
 * refused header lists so the user can type them.
 */
const REQUIRED_COLUMNS: readonly ImportColumn[] = [
  'CUSTOMER_NAME',
  'ADDRESS',
  'PHONE',
  'DATE',
  'WINDOW_START',
  'WINDOW_END',
  'WEIGHT_KG',
  'VOLUME_L',
  'SERVICE_MIN',
  'PRIORITY',
  'LEAVE_AT_DOOR',
  'REFERENCE',
]

/**
 * A code no text belongs to, which `ProblemMessage` words with the general text. A refusal that
 * names a column this release has no label for gets it, so the column's key never shows (ADR-043):
 * the contract's list of columns may grow (ADR-155).
 */
const UNWORDED_CODE = 'UNWORDED_IMPORT_FILE_REFUSAL'

/**
 * Returns a header the user can type for a column: the core's own name for it, its key in lower
 * case (`ImportColumn.columnName()`), which it accepts in either language's file. A label such as
 * "Window start" reads well, but is refused as a header.
 */
const headerOf = (column: ImportColumn) => column.toLowerCase()

/**
 * Left-to-right text set apart from the sentence around it, as `<bdi dir="ltr">` would set it: a
 * problem's text is plain, and a Hebrew sentence would otherwise reorder a list of headers.
 */
const isolateLeftToRight = (text: string) => `\u2066${text}\u2069`

/**
 * A refused file's failure, its params as the refusal's text shows them: a column by its label, with
 * the header to type beside it (`header`) and, for an unknown column, every header a file needs
 * (`columns`); and a limit with its thousands grouped, as the step's hint writes it. A refusal that
 * names a column with no label here gets {@link UNWORDED_CODE}. Any other failure is unchanged.
 *
 * @param failure how the upload failed
 * @param t the `orders` namespace's translator, for the column's label
 * @param language the interface language, for the limit's digits
 */
export function formatFileRefusal(
  failure: RequestFailure,
  t: TFunction<'orders'>,
  language: Language,
): RequestFailure {
  if (failure.kind !== 'refused') {
    return failure
  }
  const { problem } = failure
  const params: Record<string, unknown> = {
    ...problem.params,
    columns: isolateLeftToRight(REQUIRED_COLUMNS.map(headerOf).join(', ')),
  }
  if ('column' in problem.params) {
    const { column } = problem.params
    if (!isImportColumn(column)) {
      return { ...failure, problem: { ...problem, code: UNWORDED_CODE } }
    }
    params.column = t(`importColumns.${column}`)
    params.header = isolateLeftToRight(headerOf(column))
  }
  if (typeof problem.params.limit === 'number') {
    params.limit = formatNumber(problem.params.limit, language)
  }
  return { ...failure, problem: { ...problem, params } }
}
