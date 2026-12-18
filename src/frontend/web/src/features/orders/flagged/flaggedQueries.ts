import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, type SendResult } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

/** One flagged customer as the core lists it, with its `etag` for placing its location. */
export type FlaggedCustomer = components['schemas']['FlaggedCustomer']

/** The list's body, as the contract defines it. */
type FlaggedCustomers = components['schemas']['FlaggedCustomers']

/** One reason a customer's address is flagged. */
export type AddressFlag = components['schemas']['AddressFlag']

/**
 * The flagged customers' cache key. #220's screen reads a customer out of this list, and drops it
 * after placing a location, so the list reads again without the customer.
 */
export const flaggedCustomersQueryKey = ['customers', 'flagged'] as const

/**
 * Reads the active customers whose address is flagged, by name (FR-63). Names, addresses and points
 * are personal data, so they stay in TanStack Query's memory only (NFR-230) and are never logged.
 *
 * @throws Error, as the query's error, when a success comes with no body
 */
export function useFlaggedCustomers() {
  return useQuery({
    queryKey: flaggedCustomersQueryKey,
    queryFn: async () => {
      const result = await coreClient.GET('/customers/flagged')
      // openapi-fetch's Readable type maps only mutable arrays as arrays, and the client's types
      // are generated immutable, so it types the list as an object whose methods are `{}`. The body
      // is the contract's FlaggedCustomers all the same, so it is read as one, until #407 types
      // list answers as arrays in the client.
      return answerOf(result as SendResult<FlaggedCustomers>)
    },
    select: ({ data }): readonly FlaggedCustomer[] => {
      // The contract's 200 always has a body; a missing one is a bug, so it fails the read.
      if (data === undefined) {
        throw new Error('The flagged customers came back with no body')
      }
      return data.customers
    },
  })
}
