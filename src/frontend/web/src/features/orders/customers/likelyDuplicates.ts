import type { components } from '@dispatchflow/api-client'
import { useMutation } from '@tanstack/react-query'
import { requireAnswer, requireBody } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

type Schemas = components['schemas']

/** The phone and the address of a customer about to be saved, as `findLikelyDuplicateCustomers` takes them. */
export type DuplicateCheckBody = Schemas['FindLikelyDuplicateCustomersRequest']

/** One customer the new one likely duplicates, and which of the two it shares. */
export type LikelyDuplicate = Schemas['LikelyDuplicate']

/**
 * Asks the core which active customers have the same phone or address as a customer about to be
 * saved (FR-212): `mutateAsync(body)` sends it to `findLikelyDuplicateCustomers`, which only reads.
 * It runs when the dispatcher presses Save, not as they type, so it is a mutation rather than a
 * query: one check for one press. A failure rejects with a `RequestError`, which the form shows.
 *
 * The phone, the address and the customers found are personal data: never logged (NFR-19), and
 * kept only while the form shows the warning.
 */
export function useLikelyDuplicateCheck() {
  return useMutation<readonly LikelyDuplicate[], Error, DuplicateCheckBody>({
    mutationFn: async (body) =>
      requireBody(requireAnswer(await coreClient.POST('/customers/likely-duplicates', { body })))
        .duplicates,
    retry: false,
    networkMode: 'always',
    // The answer is personal data: nothing is kept once the form lets it go.
    gcTime: 0,
  })
}
