import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug, type Answer, type ReadOptions } from './coreCalls.ts'
import { coreClient } from './coreClient.ts'

/** The company's driver records, retired and anonymized ones included. */
export type Drivers = components['schemas']['Drivers']

/**
 * Reads the company's drivers, for the names of those that a plan or a roster gives by account ID
 * alone (FR-56). It lists retired ones too, so an earlier plan's drivers keep their names; an
 * anonymized one has none (BR-98).
 *
 * Names and phones are personal data, so they stay in TanStack Query's memory only (NFR-230) and are
 * never logged (NFR-19). A screen reads them only once it has a driver to name.
 *
 * The cache holds the whole answer, as every query does (`answerOf`). Its `etag` is `null`: each
 * driver carries their own, which a change of their details sends back (BR-76).
 *
 * @param options `enabled: false` waits, and sends nothing
 */
export function useDrivers({ enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: ['fleet', 'drivers'],
    queryFn: async ({ signal }): Promise<Answer<Drivers>> =>
      answerOf(await coreClient.GET('/fleet/drivers', { signal })),
    select: bodyOf,
    enabled,
    throwOnError: isBug,
  })
}
