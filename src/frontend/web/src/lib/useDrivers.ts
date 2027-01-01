import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, type Answer, type ReadOptions } from './coreCalls.ts'
import { coreClient } from './coreClient.ts'

/** The company's driver records, retired and anonymized ones included. */
export type Drivers = components['schemas']['Drivers']

/** The drivers' place in the query cache, for a save to have them read again. */
export const driversQueryKey = ['fleet', 'drivers'] as const

/**
 * Reads the company's drivers, for the page that lists and changes them (FR-06), and for the names of
 * those that a plan or a roster gives by account ID alone (FR-56). It lists retired ones too, so an
 * earlier plan's drivers keep their names; an anonymized one has none (BR-98).
 *
 * Names and phones are personal data, so they stay in TanStack Query's memory only (NFR-230) and are
 * never logged (NFR-19). A screen that only names drivers reads them once it has one to name.
 *
 * The cache holds the whole answer, as every query does (`requireAnswer`). Its `etag` is `null`: each
 * driver carries their own, which a change of their details sends back (BR-76).
 *
 * @param options `enabled: false` waits, and sends nothing
 */
export function useDrivers({ enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: driversQueryKey,
    queryFn: async ({ signal }): Promise<Answer<Drivers>> =>
      requireAnswer(await coreClient.GET('/fleet/drivers', { signal })),
    select: requireBody,
    enabled,
    throwOnError: isBug,
  })
}
