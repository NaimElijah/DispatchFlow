import type { components } from '@dispatchflow/api-client'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

/** One customer a search found: its ID, name, E.164 phone, address as typed, and whether retired. */
export type CustomerSummary = components['schemas']['CustomerSummary']

/** What a search answers: the customers found, by name, and whether the list was cut. */
export type CustomerSearchResult = components['schemas']['CustomerSearchResult']

/**
 * The most customers one search lists: enough to find one by a few letters of its name, few enough
 * to read through. The contract takes up to 50.
 */
export const CUSTOMER_SEARCH_LIMIT = 20

/** The longest text the search takes: the address's length (ADR-106), as the contract caps it. */
const SEARCH_TEXT_LENGTH = 200

/** The control characters the contract refuses in a search, such as a pasted tab. */
// eslint-disable-next-line no-control-regex -- these are exactly the characters the contract refuses
const CONTROL_CHARACTERS = /[\u0000-\u001f\u007f-\u009f]/g

/**
 * The text as the contract takes it: a control character, such as a pasted tab, reads as a space,
 * and what runs past the address's length is cut off, so a search never answers 400 for its text.
 */
function searchTextOf(typed: string): string {
  return typed.replace(CONTROL_CHARACTERS, ' ').trim().slice(0, SEARCH_TEXT_LENGTH)
}

/**
 * Finds the customers whose name, phone or address holds the text, retired ones included, through
 * `searchCustomers` (FR-134). Nothing is asked for a blank text. While a new text is asked for, the
 * last answer stays on screen, so the list doesn't flicker as the user types.
 *
 * The answer is personal data: it stays in TanStack Query's memory only while the picker shows it
 * (NFR-230), and is never logged.
 *
 * @param typed what the dispatcher typed, already debounced
 */
export function useCustomerSearch(typed: string) {
  const text = searchTextOf(typed)
  return useQuery({
    queryKey: ['customers', 'search', text],
    queryFn: async ({ signal }) =>
      answerOf(
        await coreClient.GET('/customers', {
          params: { query: { text, limit: CUSTOMER_SEARCH_LIMIT } },
          signal,
        }),
      ),
    select: (answer): CustomerSearchResult => bodyOf(answer),
    enabled: text !== '',
    placeholderData: keepPreviousData,
    gcTime: 0,
  })
}
