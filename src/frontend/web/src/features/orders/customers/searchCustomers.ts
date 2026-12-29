import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug } from '../../../lib/coreCalls.ts'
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

/** How long a search box waits after the last key before it searches, so a word costs one call. */
export const CUSTOMER_SEARCH_DELAY_MS = 300

/** The longest text the search takes: the address's length (ADR-106), as the contract caps it. */
const SEARCH_TEXT_LENGTH = 200

/** The control characters the contract refuses in a search, such as a pasted tab. */
// eslint-disable-next-line no-control-regex -- these are exactly the characters the contract refuses
const CONTROL_CHARACTERS = /[\u0000-\u001f\u007f-\u009f]/g

/**
 * The text as the contract takes it: a control character, such as a pasted tab, reads as a space,
 * and what runs past the address's length is cut off, so a search never answers 400 for its text.
 * Empty when there is nothing to search for.
 */
export function searchTextOf(typed: string): string {
  return typed.replace(CONTROL_CHARACTERS, ' ').trim().slice(0, SEARCH_TEXT_LENGTH)
}

/**
 * Finds the customers whose name, phone or address holds the text, retired ones included, through
 * `searchCustomers` (FR-134). Nothing is asked for an empty text. Each text has only its own answer:
 * an earlier one never stands in for it, or it would say "no customer matches" of a name still being
 * searched for.
 *
 * The answer is personal data: it stays in TanStack Query's memory only while a screen searches for
 * this text (NFR-230), and is never logged.
 *
 * @param text what to search for, as {@link searchTextOf} gives it
 */
export function useCustomerSearch(text: string) {
  return useQuery({
    queryKey: ['customers', 'search', text],
    queryFn: async ({ signal }) =>
      answerOf(
        await coreClient.POST('/customers/search', {
          body: { text, limit: CUSTOMER_SEARCH_LIMIT },
          signal,
        }),
      ),
    select: (answer): CustomerSearchResult => bodyOf(answer),
    enabled: text !== '',
    gcTime: 0,
    throwOnError: isBug,
  })
}
