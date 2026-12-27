import {
  formatLocalDate,
  formatLocalTime,
  isLocalDate,
  isLocalTime,
} from '@dispatchflow/formatters'
import { resources } from '@dispatchflow/i18n'
import type { TFunction } from 'i18next'
import type { OrderImportRowError } from './orderImport.ts'

type OrdersStrings = (typeof resources)['en']['orders']

/** A column of an orders file, by the key a refusal names it with, such as `WEIGHT_KG`. */
export type ImportColumn = keyof OrdersStrings['importColumns']

/** A row error's code with its own text in the `orders` namespace's `importErrors.codes`. */
type RowErrorCode = keyof OrdersStrings['importErrors']['codes']

/** A `FIELD_REFUSED`'s `refusal`, with its own text in `importErrors.refusals`. */
type FieldRefusal = keyof OrdersStrings['importErrors']['refusals']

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

/** A value as the error's text shows it: Israel's dates and times as every screen writes them. */
function shownValue(value: unknown): string | number | undefined {
  if (typeof value === 'number') {
    return value
  }
  if (typeof value !== 'string') {
    // A list of IDs, such as an `AMBIGUOUS_ADDRESS`'s customers, has no place in a sentence: its
    // matches are listed under it instead.
    return undefined
  }
  if (isLocalDate(value)) {
    return formatLocalDate(value)
  }
  if (isLocalTime(value)) {
    return formatLocalTime(value)
  }
  return value
}

/**
 * A row error's text and next step, in the interface language. A column shows by its label, never
 * by its key (NFR-19); a `FIELD_REFUSED` says its column, then its refusal. An error whose code,
 * column or refusal this release doesn't know gets a general text, and never shows the code
 * (ADR-043): the contract's lists may grow (ADR-155).
 *
 * @param t the `orders` namespace's translator
 * @param error the row's error, as the preview gives it
 */
export function rowErrorText(
  t: TFunction<'orders'>,
  { code, params }: Pick<OrderImportRowError, 'code' | 'params'>,
): RowErrorText {
  const unknown = {
    text: t('importErrors.unknown.text'),
    nextStep: t('importErrors.unknown.nextStep'),
  }
  if (!isRowErrorCode(code)) {
    return unknown
  }
  const replace: Record<string, string | number> = {}
  for (const [name, value] of Object.entries(params)) {
    const shown = shownValue(value)
    if (shown !== undefined) {
      replace[name] = shown
    }
  }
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
