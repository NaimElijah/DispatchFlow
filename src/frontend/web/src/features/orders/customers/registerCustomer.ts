import type { components } from '@dispatchflow/api-client'
import { useMutation } from '@tanstack/react-query'
import { requireAnswer, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { RequestError } from '../../../lib/problems.ts'

type Schemas = components['schemas']

/** A new customer, as `registerCustomer` takes it. */
export type RegisterCustomerBody = Schemas['RegisterCustomerRequest']

/** What the core answers once a customer is registered: its ID, with its `ETag`. */
export type RegisteredCustomer = Answer<Schemas['RegisteredCustomer']>

/**
 * Whether a registration that failed so may have stored the customer all the same: no answer came,
 * or an unexpected one, such as when the core failed (ADR-222).
 */
export function mayBeRegistered(error: Error): boolean {
  return (
    error instanceof RequestError &&
    (error.failure.kind === 'unexpected' || error.failure.kind === 'network')
  )
}

/**
 * Registers a customer (FR-08, FR-59): `mutateAsync(body)` sends it to `registerCustomer`. The
 * customer is new, so the write carries no version. Nothing is sent twice on its own: after a
 * failure such as a lost answer the customer may already be stored, and a second send would
 * register it again. A failed call rejects with a `RequestError`, which the form shows.
 *
 * The body is personal data: it is never logged (NFR-19), and the mutation keeps it only until the
 * form resets it, as it does once the customer is saved, or until the form goes away. A save still
 * on its way when the form goes away keeps the body until it ends.
 */
export function useRegisterCustomer() {
  return useMutation<RegisteredCustomer, Error, RegisterCustomerBody>({
    mutationFn: async (body) => requireAnswer(await coreClient.POST('/customers', { body })),
    retry: false,
    networkMode: 'always',
    // The body is personal data: nothing is kept once the form lets it go.
    gcTime: 0,
  })
}
