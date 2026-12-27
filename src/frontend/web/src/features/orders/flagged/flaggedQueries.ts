import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { RequestError } from '../../../lib/problems.ts'

/** One flagged customer as the core lists it, with its `etag` for placing its location. */
export type FlaggedCustomer = components['schemas']['FlaggedCustomer']

/** One reason a customer's address is flagged. */
export type AddressFlag = components['schemas']['AddressFlag']

/** How many geocoding lookups wait, and whether today's limit holds them back (NFR-135). */
export type GeocodingBacklog = components['schemas']['GeocodingBacklog']

/**
 * The wait between two reads of the backlog while a lookup waits: about half the 10 seconds between
 * the core's geocoding runs, so the count is never far behind.
 */
export const BACKLOG_READ_INTERVAL_MS = 5000

/** The geocoding backlog's cache key. */
const geocodingBacklogQueryKey = ['customers', 'geocoding-backlog'] as const

/**
 * The flagged customers' cache key. #220's screen reads a customer out of this list, and drops it
 * after placing a location, so the list reads again without the customer.
 */
export const flaggedCustomersQueryKey = ['customers', 'flagged'] as const

/**
 * Reads the active customers whose address is flagged, by name (FR-63). Names, addresses and points
 * are personal data, so they stay in TanStack Query's memory only (NFR-230) and are never logged.
 *
 * @param enabled whether to read yet; a page that shows the backlog too waits for its first answer,
 *   so the list is never older than the count beside it
 * @throws Error, as the query's error, when a success comes with no body
 */
export function useFlaggedCustomers({ enabled = true }: { readonly enabled?: boolean } = {}) {
  return useQuery({
    queryKey: flaggedCustomersQueryKey,
    enabled,
    queryFn: async () => answerOf(await coreClient.GET('/customers/flagged')),
    select: (answer): readonly FlaggedCustomer[] => bodyOf(answer).customers,
  })
}

/**
 * Reads how many geocoding lookups wait, again at every interval while one does (FR-64, NFR-135).
 * TanStack Query pauses the reads while the browser's tab is hidden. Each lookup that ends may flag
 * its customer, so when the count changes the flagged list is read again first: the count never
 * says that no lookup waits beside a list that lacks what the last one flagged.
 *
 * The count is dropped as soon as no page shows it, so a page that opens never starts from an old
 * one, which could say that none waits just after a customer was registered.
 */
export function useGeocodingBacklog() {
  return useQuery({
    queryKey: geocodingBacklogQueryKey,
    queryFn: async ({ client, signal }): Promise<GeocodingBacklog> => {
      const backlog = bodyOf(
        answerOf(await coreClient.GET('/customers/geocoding-backlog', { signal })),
      )
      const shown = client.getQueryData<GeocodingBacklog>(geocodingBacklogQueryKey)
      if (shown?.waiting !== backlog.waiting) {
        await client.invalidateQueries({ queryKey: flaggedCustomersQueryKey })
      }
      return backlog
    },
    gcTime: 0,
    // After a failure the next read may pass; a refusal would only come back the same.
    refetchInterval: ({ state }) =>
      state.data === undefined || state.data.waiting === 0 || isRefused(state.error)
        ? false
        : BACKLOG_READ_INTERVAL_MS,
    throwOnError: isBug,
  })
}

/** Whether the core itself refused a read, so asking it the same again changes nothing. */
function isRefused(error: Error | null): boolean {
  return error instanceof RequestError && error.failure.kind === 'refused'
}
