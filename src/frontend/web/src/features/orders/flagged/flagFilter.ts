import type { AddressFlag, FlaggedCustomer } from './flaggedQueries.ts'

/** Every address flag, in the order the filter offers them. */
export const ADDRESS_FLAGS = [
  'NO_MATCH',
  'PARTIAL_MATCH',
  'AMBIGUOUS_MATCH',
  'OUTSIDE_SERVICE_AREA',
  'FAR_FROM_ROAD',
  'CREATED_BY_IMPORT',
] as const satisfies readonly AddressFlag[]

/**
 * Which flagged customers a list shows:
 *
 * - `withoutImport`, the lists' opening choice: those flagged for any reason but an import
 * - `any`: every flagged customer
 * - a flag: those who carry it
 */
export type FlagFilter = 'withoutImport' | 'any' | AddressFlag

/** The filter every list of flagged customers opens with: the doubtful addresses alone. */
export const OPENING_FILTER = 'withoutImport' satisfies FlagFilter

/**
 * The flag every customer an import creates carries (FR-311). It stays through geocoding, until a
 * dispatcher places the location by hand (FR-217) or the address changes (BR-104).
 */
const IMPORT_FLAG = 'CREATED_BY_IMPORT' satisfies AddressFlag

/** Whether a select's value is one of the filter's choices. */
export function isFlagFilter(value: string): value is FlagFilter {
  return (
    value === 'withoutImport' || value === 'any' || ADDRESS_FLAGS.some((flag) => flag === value)
  )
}

/** Whether the filter shows a customer. */
export function isShownBy(customer: FlaggedCustomer, filter: FlagFilter): boolean {
  if (filter === 'any') {
    return true
  }
  if (filter === 'withoutImport') {
    return customer.flags.some((flag) => flag !== IMPORT_FLAG)
  }
  return customer.flags.includes(filter)
}
