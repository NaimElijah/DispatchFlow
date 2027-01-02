import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, isRefused } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

/** One flagged customer as the core lists it, with its `etag` for placing its location. */
export type FlaggedCustomer = components['schemas']['FlaggedCustomer']

/** One reason a customer's address is flagged. */
export type AddressFlag = components['schemas']['AddressFlag']

/** How many geocoding lookups wait, and whether today's limit holds them back (NFR-135). */
export type GeocodingBacklog = components['schemas']['GeocodingBacklog']

/**
 * The wait between two reads of the backlog while a lookup may end: about half the 10 seconds
 * between the core's geocoding runs, so the count is never far behind. A later read that fails is
 * tried again after the same wait, unless the core refused it.
 */
export const BACKLOG_READ_INTERVAL_MS = 5000

/**
 * The wait between two reads while none waits, or today's limit is reached and no more lookups
 * start before tomorrow. A customer may still be registered, or the next day begin, and a minute is
 * soon enough to hear of either.
 */
export const IDLE_BACKLOG_READ_INTERVAL_MS = 60_000

/** The geocoding backlog's cache key. */
const geocodingBacklogQueryKey = ['customers', 'geocoding-backlog'] as const

/**
 * The flagged customers' cache key. The page that places a customer's location reads the customer
 * from this list. Once the location is saved, it has the list read again, without that customer.
 */
export const flaggedCustomersQueryKey = ['customers', 'flagged'] as const

/**
 * Reads the active customers whose address is flagged, by name (FR-63). Names, addresses and points
 * are personal data, so they stay in TanStack Query's memory only (NFR-230) and are never logged.
 *
 * @throws RequestError, as the query's error, when the call fails
 * @throws Error, as the query's error, when a success comes with no body
 */
export function useFlaggedCustomers() {
  return useQuery({
    queryKey: flaggedCustomersQueryKey,
    queryFn: async () => requireAnswer(await coreClient.GET('/customers/flagged')),
    select: (answer): readonly FlaggedCustomer[] => requireBody(answer).customers,
  })
}

/**
 * Reads how many geocoding lookups wait, again and again (FR-64, NFR-135, ADR-229). No interval
 * runs after the core refuses a read, nor for a count never read. TanStack Query pauses the
 * interval while the browser's tab is hidden, and reads at once when it shows again.
 *
 * Each lookup that ends may flag its customer, so the flagged list is read again before a changed
 * count shows, and before any count of none: the page never says that no lookup waits beside a list
 * that lacks what the last one flagged. When one lookup ends as another starts, the count stays the
 * same and the list waits for the next change.
 *
 * The count is dropped as soon as no page shows it, so a page that opens never starts from an old
 * one, which could say that none waits just after a customer was registered.
 *
 * @throws Error, to the error page, when a success comes with no body
 */
export function useGeocodingBacklog() {
  return useQuery({
    queryKey: geocodingBacklogQueryKey,
    queryFn: async ({ client, signal }): Promise<GeocodingBacklog> => {
      const backlog = requireBody(
        requireAnswer(await coreClient.GET('/customers/geocoding-backlog', { signal })),
      )
      const shown = client.getQueryData<GeocodingBacklog>(geocodingBacklogQueryKey)
      const list = client.getQueryState(flaggedCustomersQueryKey)
      const isListFailed = list?.status === 'error'
      const mayListLackAFlag =
        backlog.waiting === 0 || backlog.waiting !== shown?.waiting || isListFailed
      // A list whose first read failed isn't read again from here: each new try would take its
      // message away and bring it back. *Try again* reads it, and so does coming back to the tab,
      // or a connection that comes back.
      const isListNeverRead = isListFailed && list.data === undefined
      if (mayListLackAFlag && !isListNeverRead) {
        // A read already on its way may have looked before the last lookup ended. Without data yet,
        // `invalidateQueries` would wait for that read rather than start one.
        await client.cancelQueries({ queryKey: flaggedCustomersQueryKey })
        await client.invalidateQueries({ queryKey: flaggedCustomersQueryKey })
      }
      return backlog
    },
    gcTime: 0,
    refetchInterval: ({ state }) => {
      // A count never read isn't asked for on a timer, and a refusal would only come back the same.
      // *Try again* reads it, and so does coming back to the tab, or a connection that comes back.
      if (state.data === undefined || isRefused(state.error)) {
        return false
      }
      const isIdle = state.data.waiting === 0 || state.data.capReached
      // After a failure the count is unknown, and the page says that it tries again.
      return isIdle && state.error === null
        ? IDLE_BACKLOG_READ_INTERVAL_MS
        : BACKLOG_READ_INTERVAL_MS
    },
    throwOnError: isBug,
  })
}
