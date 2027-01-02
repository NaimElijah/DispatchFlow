import type { components } from '@dispatchflow/api-client'
import { useMutation } from '@tanstack/react-query'
import { requireAnswer, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

type Schemas = components['schemas']

/** A new order, as `placeOrder` takes it. */
export type PlaceOrderBody = Schemas['PlaceOrderRequest']

/** What the core answers once an order is placed: its ID, with its `ETag`. */
export type PlacedOrder = Answer<Schemas['PlacedOrder']>

/**
 * Places an order (FR-09): `mutateAsync(body)` sends it to `placeOrder`. The order is new, so the
 * write carries no version. Nothing is sent twice on its own: after a failure the order may already
 * be stored, and a second send would place it again. A failed call, a refusal included, rejects
 * with a `RequestError`, which the form shows.
 *
 * The body holds personal data, the recipient's name and phone: it is never logged (NFR-19), and
 * the mutation keeps it only until the form resets it after a save, or the form goes away.
 */
export function usePlaceOrder() {
  return useMutation<PlacedOrder, Error, PlaceOrderBody>({
    mutationFn: async (body) => requireAnswer(await coreClient.POST('/orders', { body })),
    retry: false,
    networkMode: 'always',
    // The body is personal data: nothing is kept once the form lets it go.
    gcTime: 0,
  })
}
