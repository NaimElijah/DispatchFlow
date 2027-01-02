import type { components } from '@dispatchflow/api-client'
import { requireAnswer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { useVersionedSave } from '../../../lib/versionedSave.ts'

type Schemas = components['schemas']

/** A depot as the fleet register has it. */
export type Depot = Schemas['DepotView']

/** A depot's name and location: `changeDepot`'s body, where no location clears it. */
export type DepotDetails = Schemas['ChangeDepotRequest']

/** A depot's opening hours: `changeDepotHours`' body, where no hours clears them. */
export type DepotHoursChange = Schemas['ChangeDepotHoursRequest']

/** What to change of a depot: its name and location, its opening hours, or both. */
export type DepotChange = { readonly depotId: string } & (
  | { readonly details: DepotDetails; readonly hours?: DepotHoursChange }
  | { readonly details?: undefined; readonly hours: DepotHoursChange }
)

/**
 * Adds a depot (FR-04, FR-129), at the fleet register's version: `mutateAsync({ body, etag })`,
 * with a `null` `etag` before the first depot, whose addition creates the register (BR-76,
 * ADR-157).
 */
export function useAddDepot() {
  return useVersionedSave<Schemas['AddDepotRequest'], Schemas['AddedDepot']>({
    send: (body, header) => coreClient.POST('/fleet/depots', { params: { header }, body }),
  })
}

/**
 * Changes a depot at the fleet register's version (FR-04, FR-129, BR-76). The core takes the name
 * and location in one operation and the hours in another, each of which moves the register's version.
 * A change of both sends the hours second, with the version the first answered. The two are not one
 * write: when the second fails the first stays stored.
 *
 * @param onDetailsStored called once the name and location are stored and the hours are still to be
 *   sent, with the register's new `ETag`, which the caller needs to send the hours again if they
 *   fail
 */
export function useChangeDepot(onDetailsStored: (details: DepotDetails, etag: string) => void) {
  return useVersionedSave<DepotChange, never, string>({
    send: async ({ depotId, details, hours }, header) => {
      const path = { depotId }
      if (details === undefined) {
        return coreClient.PUT('/fleet/depots/{depotId}/hours', {
          params: { path, header },
          body: hours,
        })
      }
      const stored = await coreClient.PUT('/fleet/depots/{depotId}', {
        params: { path, header },
        body: details,
      })
      if (hours === undefined || !stored.response.ok) {
        return stored
      }
      const { etag } = requireAnswer(stored)
      if (etag === null) {
        throw new Error(
          'The core changed a depot and answered with no ETag, which the contract has',
        )
      }
      onDetailsStored(details, etag)
      return coreClient.PUT('/fleet/depots/{depotId}/hours', {
        params: { path, header: { 'If-Match': etag } },
        body: hours,
      })
    },
  })
}
