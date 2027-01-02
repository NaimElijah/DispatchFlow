import type { components } from '@dispatchflow/api-client'
import { useInfiniteQuery, type InfiniteData } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { nextOffset, removeDuplicateRows } from '../offsetPages.ts'
import type { CustomerSummary } from './searchCustomers.ts'

/** One page of the customers, by name, and whether more follow it. */
export type CustomerPage = components['schemas']['CustomerPage']

/** The most customers one page holds: the contract's cap, so a short list comes in one call. */
export const CUSTOMER_PAGE_SIZE = 50

/** The customers of the pages read so far, each once. */
function mergeCustomerPages({ pages }: InfiniteData<CustomerPage>): readonly CustomerSummary[] {
  return removeDuplicateRows(
    pages.flatMap(({ customers }) => customers),
    (customer) => customer.customerId,
  )
}

/**
 * Every customer but the anonymized ones, retired ones included, by name then ID, a page at a time
 * through `listCustomers` (FR-56): `fetchNextPage` reads the page after the ones already read,
 * while the last says more follow. The next page starts after every row the core has answered so
 * far, so it is asked for by that count, a customer answered twice counted twice; `data` holds each
 * customer once.
 *
 * The pages are personal data: they stay in TanStack Query's memory only while the customers page is
 * open, a search on it included (NFR-230), and are never logged.
 */
export function useCustomerPages() {
  return useInfiniteQuery({
    queryKey: ['customers', 'list'],
    queryFn: async ({ pageParam, signal }) =>
      requireBody(
        requireAnswer(
          await coreClient.GET('/customers', {
            params: { query: { offset: pageParam, limit: CUSTOMER_PAGE_SIZE } },
            signal,
          }),
        ),
      ),
    initialPageParam: 0,
    getNextPageParam: (last: CustomerPage, pages: CustomerPage[]) =>
      nextOffset(last, pages, (page) => page.customers),
    select: mergeCustomerPages,
    gcTime: 0,
    throwOnError: isBug,
  })
}
