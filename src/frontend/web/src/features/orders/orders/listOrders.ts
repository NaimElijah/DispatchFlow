import type { components } from '@dispatchflow/api-client'
import { keepPreviousData, useInfiniteQuery, type InfiniteData } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { nextOffset, removeDuplicateRows } from '../offsetPages.ts'

/**
 * One order of the list: its date, customer, window, demand, priority, reference, whether it is
 * cancelled, and the state of its address.
 */
export type ListedOrder = components['schemas']['ListedOrder']

/** One page of the orders, the latest delivery date first, and whether more follow it. */
export type OrderPage = components['schemas']['OrderPage']

/** The most orders one page holds: the contract's cap, so a short list comes in one call. */
export const ORDER_PAGE_SIZE = 50

/** What narrows the list, as the page holds it. An empty text or date narrows nothing. */
export interface OrderFilters {
  /** What the dispatcher typed, as `toSearchText` gives it, once they paused. */
  readonly text: string
  /** The first delivery date listed, `YYYY-MM-DD`, or empty for none. */
  readonly fromDate: string
  /** The last delivery date listed, `YYYY-MM-DD`, or empty for none. */
  readonly toDate: string
  /** Whether to list only the orders whose customer's address needs checking. */
  readonly onlyAddressToCheck: boolean
}

/** Whether any filter narrows the list. */
export function isFiltered({ text, fromDate, toDate, onlyAddressToCheck }: OrderFilters): boolean {
  return text !== '' || fromDate !== '' || toDate !== '' || onlyAddressToCheck
}

/** The orders of the pages read so far, each once. */
function mergeOrderPages({ pages }: InfiniteData<OrderPage>): readonly ListedOrder[] {
  return removeDuplicateRows(
    pages.flatMap(({ orders }) => orders),
    (order) => order.orderId,
  )
}

/**
 * Every order, of every delivery date, a page at a time through `searchOrders` (FR-421, FR-259),
 * narrowed by the filters. The filters are part of the key, so a change reads the list again from
 * its start; until it is read, the last list stays, marked as placeholder data, rather than the page
 * going blank. The text and the dates go in the body, never in the URL (ADR-223).
 *
 * The pages are personal data: they stay in TanStack Query's memory only while the page shows them
 * (NFR-230), and are never logged.
 *
 * @param filters what narrows the list
 */
export function useOrderPages(filters: OrderFilters) {
  return useInfiniteQuery({
    queryKey: ['orders', 'list', filters],
    queryFn: async ({ pageParam, signal }) =>
      requireBody(
        requireAnswer(
          await coreClient.POST('/orders/search', {
            body: {
              ...(filters.text === '' ? {} : { text: filters.text }),
              ...(filters.fromDate === '' ? {} : { fromDate: filters.fromDate }),
              ...(filters.toDate === '' ? {} : { toDate: filters.toDate }),
              ...(filters.onlyAddressToCheck ? { onlyAddressToCheck: true } : {}),
              offset: pageParam,
              limit: ORDER_PAGE_SIZE,
            },
            signal,
          }),
        ),
      ),
    initialPageParam: 0,
    getNextPageParam: (last: OrderPage, pages: OrderPage[]) =>
      nextOffset(last, pages, (page) => page.orders),
    select: mergeOrderPages,
    placeholderData: keepPreviousData,
    gcTime: 0,
    throwOnError: isBug,
  })
}
