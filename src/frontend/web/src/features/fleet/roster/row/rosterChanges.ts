import { NO_VEHICLE, type RosterRowFormValues } from '@dispatchflow/schemas'
import type { RosterEntry } from '../rosterQueries.ts'

/** What a dispatcher sets for one driver on a date. */
export type RowChoices = Pick<RosterEntry, 'shift' | 'vehicle'>

/** One change of a driver on a date's roster, which one request makes. */
export type RosterChange =
  | { readonly kind: 'SHIFT'; readonly shift: RosterEntry['shift'] }
  | { readonly kind: 'TAKE_VEHICLE_OFF' }
  | { readonly kind: 'GIVE_VEHICLE'; readonly vehicleId: string }

/** The vehicle a driver has, by ID, or `undefined` when they have none. */
export const vehicleIdOf = ({ vehicle }: RowChoices): string | undefined =>
  vehicle.kind === 'ASSIGNED' ? vehicle.vehicleId : undefined

/** What is stored for a driver, as their row's fields hold it. */
export function toFormValues(stored: RowChoices): RosterRowFormValues {
  const { shift, vehicle } = stored
  return {
    shift: { start: shift.start, end: shift.end },
    vehicleId: vehicleIdOf(stored) ?? (vehicle.kind === 'NO_VEHICLE' ? NO_VEHICLE : ''),
  }
}

/**
 * The requests that turn what is stored for a driver into what their row holds, in the order they are
 * sent; none when nothing changed. The core never replaces a vehicle, so the old one is taken off
 * first.
 */
export function findChanges(
  { shift, vehicleId }: RosterRowFormValues,
  stored: RowChoices,
): readonly RosterChange[] {
  const before = toFormValues(stored)
  const changes: RosterChange[] = []
  if (shift.start !== before.shift.start || shift.end !== before.shift.end) {
    changes.push({ kind: 'SHIFT', shift })
  }
  if (vehicleId !== before.vehicleId) {
    if (vehicleId === NO_VEHICLE || vehicleIdOf(stored) !== undefined) {
      changes.push({ kind: 'TAKE_VEHICLE_OFF' })
    }
    if (vehicleId !== NO_VEHICLE) {
      changes.push({ kind: 'GIVE_VEHICLE', vehicleId })
    }
  }
  return changes
}

/** What is stored for a driver once the core has made a change. */
export function applyChange(stored: RowChoices, change: RosterChange): RowChoices {
  switch (change.kind) {
    case 'SHIFT':
      return { ...stored, shift: change.shift }
    case 'TAKE_VEHICLE_OFF':
      return { ...stored, vehicle: { kind: 'NO_VEHICLE' } }
    case 'GIVE_VEHICLE':
      return { ...stored, vehicle: { kind: 'ASSIGNED', vehicleId: change.vehicleId } }
  }
}
