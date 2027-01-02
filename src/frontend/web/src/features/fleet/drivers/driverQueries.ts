import type { components } from '@dispatchflow/api-client'
import { useMutation, useQuery } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { useVersionedSave } from '../../../lib/versionedSave.ts'

type Schemas = components['schemas']

/** A driver as `listDrivers` has them. */
export type Driver = Schemas['DriverView']

/** A driver account with no driver record, which a new driver may be registered for. */
export type DriverAccount = Schemas['UnlinkedDriverAccount']

/** All of a driver's details: `changeDriverDetails`' body. */
export type DriverDetails = Schemas['ChangeDriverDetailsRequest']

/** What to change of a driver: all their details, since the core replaces them together. */
export interface DriverChange {
  readonly accountId: string
  readonly details: DriverDetails
}

/** The free accounts' place in the query cache, for a registration to have them read again. */
export const driverAccountsQueryKey = ['fleet', 'unlinked-driver-accounts'] as const

/**
 * Reads the driver accounts that have no driver record yet (FR-06). An account's address is
 * personal data, so it stays in TanStack Query's memory only (NFR-230) and is never logged (NFR-19).
 */
export function useDriverAccounts() {
  return useQuery({
    queryKey: driverAccountsQueryKey,
    queryFn: async ({ signal }): Promise<Answer<Schemas['UnlinkedDriverAccounts']>> =>
      requireAnswer(await coreClient.GET('/fleet/unlinked-driver-accounts', { signal })),
    select: requireBody,
    throwOnError: isBug,
  })
}

/**
 * Registers a driver for an account (FR-06, FR-132, FR-189). It is a new record, so it sends no
 * version; its account keys it, so the core refuses a second one. Like a versioned save, it is
 * never sent twice on its own, and a lost connection fails at once.
 *
 * The body is personal data: it is never logged (NFR-19), and the mutation keeps it only until the
 * form goes away.
 */
export function useRegisterDriver() {
  return useMutation<Answer<Schemas['RegisteredDriver']>, Error, Schemas['RegisterDriverRequest']>({
    mutationFn: async (body) => requireAnswer(await coreClient.POST('/fleet/drivers', { body })),
    retry: false,
    networkMode: 'always',
    // Nothing of the driver is kept once the form lets it go.
    gcTime: 0,
  })
}

/** Changes a driver's details at the driver's own version (FR-06, FR-56, BR-76). */
export function useChangeDriver() {
  return useVersionedSave<DriverChange, never, string>({
    send: ({ accountId, details }, header) =>
      coreClient.PUT('/fleet/drivers/{accountId}', {
        params: { path: { accountId }, header },
        body: details,
      }),
  })
}
