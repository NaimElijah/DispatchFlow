import { resources } from '@dispatchflow/i18n'
import type { TFunction } from 'i18next'
import { formatParams } from '../../../lib/problemText.ts'
import type { OrderImportRowError } from './orderImport.ts'

type OrdersStrings = (typeof resources)['en']['orders']

/** A column of an orders file, by the key a refusal names it with, such as `WEIGHT_KG`. */
export type ImportColumn = keyof OrdersStrings['importColumns']

/** A row error's code with its own text in the `orders` namespace's `importErrors.codes`. */
type RowErrorCode = keyof OrdersStrings['importErrors']['codes']

/** A `FIELD_REFUSED`'s `refusal`, with its own text in `importErrors.refusals`. */
type FieldRefusal = keyof OrdersStrings['importErrors']['refusals']

/** How a value is written, for a cell the reader could not read as its kind of value. */
type ValueFormat = keyof OrdersStrings['importErrors']['unreadable']

/**
 * The format each column's value takes, as the core's reader reads it (TS §6, *Imports*): a cell
 * that looks right to the person reading it, such as `2027-01-05` or `12 kg`, is still refused, so
 * the next step says the format. A text column is never unreadable.
 */
const FORMAT_OF: Partial<Record<ImportColumn, ValueFormat>> = {
  DATE: 'date',
  WINDOW_START: 'time',
  WINDOW_END: 'time',
  WEIGHT_KG: 'number',
  VOLUME_L: 'number',
  SERVICE_MIN: 'number',
  PRIORITY: 'priority',
  LEAVE_AT_DOOR: 'yesNo',
}

const COLUMNS: ReadonlySet<string> = new Set(Object.keys(resources.en.orders.importColumns))
const CODES: ReadonlySet<string> = new Set(Object.keys(resources.en.orders.importErrors.codes))
const REFUSALS: ReadonlySet<string> = new Set(
  Object.keys(resources.en.orders.importErrors.refusals),
)

/** Tells whether a value names a column the app has a label for. */
export function isImportColumn(value: unknown): value is ImportColumn {
  return typeof value === 'string' && COLUMNS.has(value)
}

const isRowErrorCode = (code: string): code is RowErrorCode => CODES.has(code)
const isFieldRefusal = (value: unknown): value is FieldRefusal =>
  typeof value === 'string' && REFUSALS.has(value)

/** What a row's error says: what is wrong, and what to fix in the file (NFR-144). */
export interface RowErrorText {
  readonly text: string
  readonly nextStep: string
}

/**
 * A row error's text and next step, in the interface language. A column shows by its label, never
 * by its key alone (ADR-043); a `FIELD_REFUSED` says its column, then its refusal, and a
 * `FIELD_UNREADABLE` the format its column's values take. An error whose code,
 * column or refusal this release doesn't know gets a general text, and never shows the code
 * (ADR-043): the contract's lists may grow (ADR-155). An `AMBIGUOUS_ADDRESS` ends in a colon, for the
 * customers listed after it, only when it has them: a confirmation names them by ID alone.
 *
 * @param t the `orders` namespace's translator
 * @param error the row's error, as the preview gives it, or with no `matches`
 */
export function rowErrorText(
  t: TFunction<'orders'>,
  {
    code,
    params,
    matches = [],
  }: Pick<OrderImportRowError, 'code' | 'params'> & Partial<Pick<OrderImportRowError, 'matches'>>,
): RowErrorText {
  const unknown = {
    text: t('importErrors.unknown.text'),
    nextStep: t('importErrors.unknown.nextStep'),
  }
  if (!isRowErrorCode(code)) {
    return unknown
  }
  const replace = formatParams(params)
  if ('column' in params) {
    if (!isImportColumn(params.column)) {
      return unknown
    }
    replace.column = t(`importColumns.${params.column}`)
  }
  if (code === 'FIELD_REFUSED') {
    if (!isFieldRefusal(params.refusal)) {
      return unknown
    }
    replace.refusal = t(`importErrors.refusals.${params.refusal}.text`)
    replace.nextStep = t(`importErrors.refusals.${params.refusal}.nextStep`)
  }
  const format = isImportColumn(params.column) ? FORMAT_OF[params.column] : undefined
  if (code === 'FIELD_UNREADABLE' && format !== undefined) {
    return {
      text: t('importErrors.codes.FIELD_UNREADABLE.text', { replace }),
      nextStep: t(`importErrors.unreadable.${format}`),
    }
  }
  if (code === 'AMBIGUOUS_ADDRESS' && matches.length === 0) {
    return {
      text: t('importErrors.sharedAddress'),
      nextStep: t('importErrors.codes.AMBIGUOUS_ADDRESS.nextStep'),
    }
  }
  // The values go under `replace`, never as the options themselves: a param named like one of
  // i18next's options, such as `lng`, would otherwise change the lookup.
  return {
    text: t(`importErrors.codes.${code}.text`, { replace }),
    nextStep: t(`importErrors.codes.${code}.nextStep`, { replace }),
  }
}

/**
 * The column a row's error names, when it names one the app knows: the cell the table marks.
 *
 * @param error the row's error
 */
export function columnOf({
  params,
}: Pick<OrderImportRowError, 'params'>): ImportColumn | undefined {
  return isImportColumn(params.column) ? params.column : undefined
}
