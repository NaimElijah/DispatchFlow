import type { components } from '@dispatchflow/api-client'
import { coreClient } from '../../../lib/coreClient.ts'
import { useVersionedSave } from '../../../lib/versionedSave.ts'

type Schemas = components['schemas']

/** A vehicle as the fleet register has it. */
export type Vehicle = Schemas['VehicleView']

/** All of a vehicle's details: `changeVehicle`'s body. `addVehicle` takes the same ones. */
export type VehicleDetails = Schemas['ChangeVehicleRequest']

/** What to change of a vehicle: all its details, since the core replaces them together. */
export interface VehicleChange {
  readonly vehicleId: string
  readonly details: VehicleDetails
}

/**
 * Adds a vehicle (FR-05, FR-131), at the fleet register's version: `mutateAsync({ body, etag })`,
 * with a `null` `etag` while the register has none (BR-76, ADR-157).
 */
export function useAddVehicle() {
  return useVersionedSave<Schemas['AddVehicleRequest'], Schemas['AddedVehicle']>({
    send: (body, header) => coreClient.POST('/fleet/vehicles', { params: { header }, body }),
  })
}

/** Changes a vehicle's details at the fleet register's version (FR-05, FR-56, BR-76). */
export function useChangeVehicle() {
  return useVersionedSave<VehicleChange, never, string>({
    send: ({ vehicleId, details }, header) =>
      coreClient.PUT('/fleet/vehicles/{vehicleId}', {
        params: { path: { vehicleId }, header },
        body: details,
      }),
  })
}
