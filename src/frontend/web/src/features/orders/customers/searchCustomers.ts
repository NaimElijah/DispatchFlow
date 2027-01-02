import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

/**
 * One customer of a list or a search: its ID, name, E.164 phone, address as typed, and whether
 * retired.
 */
export type CustomerSummary = components['schemas']['CustomerSummary']

/** What a search answers: the customers found, by name, and whether the list was cut. */
export type CustomerSearchResult = components['schemas']['CustomerSearchResult']

/**
 * The most customers one search lists: enough to find one by a few letters of its name, few enough
 * to read through. The contract takes up to 50.
 */
export const CUSTOMER_SEARCH_LIMIT = 20

/**
 * Finds the customers whose name, phone or address holds the text, retired ones included and
 * anonymized ones never, at most `CUSTOMER_SEARCH_LIMIT` of them, through `searchCustomers`
 * (FR-134). Nothing is asked for an empty text. Each text has only its own answer: an earlier one
 * never stands in for it, or a screen could say "no customer matches" of a name still being
 * searched for.
 *
 * The answer is personal data: it stays in TanStack Query's memory only while a screen searches for
 * this text (NFR-230), and is never logged.
 *
 * @param text what to search for, as `toSearchText` gives it
 */
export function useCustomerSearch(text: string) {
  return useQuery({
    queryKey: ['customers', 'search', text],
    queryFn: async ({ signal }) =>
      requireAnswer(
        await coreClient.POST('/customers/search', {
          body: { text, limit: CUSTOMER_SEARCH_LIMIT },
          signal,
        }),
      ),
    select: (answer): CustomerSearchResult => requireBody(answer),
    enabled: text !== '',
    gcTime: 0,
    throwOnError: isBug,
  })
}
