import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { isBug, type ReadOptions } from '../planQueries.ts'

/** One order of a date, with its customer's address, location and flags. */
export type DateOrder = components['schemas']['DateOrder']

/**
 * Reads a date's orders, cancelled ones included, for what the planning screen says of each: a plan
 * names its stops and its drops by order ID alone (FR-76). References, names, addresses and points
 * are personal data, so they stay in TanStack Query's memory only (NFR-230) and are never logged.
 *
 * @param date the delivery date
 * @param options `enabled: false` waits, and sends nothing
 */
export function useOrdersOnDate(date: DeliveryDate, { enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: ['orders', 'onDate', date],
    queryFn: async ({ signal }): Promise<readonly DateOrder[]> =>
      bodyOf(answerOf(await coreClient.GET('/orders', { params: { query: { date } }, signal })))
        .orders,
    enabled,
    throwOnError: isBug,
  })
}
