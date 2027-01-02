import type { Drivers } from '../../../lib/useDrivers.ts'
import type { FleetRegister } from '../../../lib/useFleetRegister.ts'
import type { DayRoster, RosterEntry } from './rosterQueries.ts'

type Driver = Drivers['drivers'][number]
type Depot = FleetRegister['depots'][number]

/** A vehicle of the fleet register with its two depots, each `undefined` if the register lacks it. */
export interface RosterVehicle {
  readonly vehicle: FleetRegister['vehicles'][number]
  readonly startDepot: Depot | undefined
  readonly endDepot: Depot | undefined
}

/** A driver on the date's roster, with the records the roster names by ID alone. */
export interface RosteredDriver {
  readonly entry: RosterEntry
  /** `undefined` when the drivers read don't have them. */
  readonly driver: Driver | undefined
  /** `undefined` when they have no vehicle, or the register read doesn't have it. */
  readonly assigned: RosterVehicle | undefined
}

/** A driver who isn't on the date's roster yet. */
export interface UnrosteredDriver {
  readonly driver: Driver
  /** Their default vehicle, `undefined` when the register read doesn't have it. */
  readonly vehicle: RosterVehicle['vehicle'] | undefined
}

/** A date's roster joined with the drivers and the vehicles it names. */
export interface JoinedRoster {
  /** Every rostered driver, whatever their status, in the order they were rostered. */
  readonly rows: readonly RosteredDriver[]
  /** The drivers whose record is active and who aren't on the date yet, in registration order. */
  readonly unrostered: readonly UnrosteredDriver[]
}

/** The register's vehicles with their depots, by the vehicle's ID, retired ones included. */
export function joinVehiclesWithDepots({
  depots,
  vehicles,
}: FleetRegister): ReadonlyMap<string, RosterVehicle> {
  const depotsById = new Map(depots.map((depot) => [depot.depotId, depot]))
  return new Map(
    vehicles.map((vehicle) => [
      vehicle.vehicleId,
      {
        vehicle,
        startDepot: depotsById.get(vehicle.startDepotId),
        endDepot: depotsById.get(vehicle.endDepotId),
      },
    ]),
  )
}

/**
 * Joins a date's roster with the drivers and the fleet register, which the roster names by ID
 * alone.
 */
export function joinRoster(
  { entries }: DayRoster,
  { drivers }: Drivers,
  register: FleetRegister,
): JoinedRoster {
  const vehiclesById = joinVehiclesWithDepots(register)
  const driversById = new Map(drivers.map((driver) => [driver.accountId, driver]))
  const rostered = new Set(entries.map(({ accountId }) => accountId))

  const findAssignedVehicle = ({ vehicle }: RosterEntry): RosterVehicle | undefined =>
    vehicle.kind === 'ASSIGNED' ? vehiclesById.get(vehicle.vehicleId) : undefined

  return {
    rows: entries.map((entry) => ({
      entry,
      driver: driversById.get(entry.accountId),
      assigned: findAssignedVehicle(entry),
    })),
    unrostered: drivers
      .filter(({ active, accountId }) => active && !rostered.has(accountId))
      .map((driver) => ({ driver, vehicle: vehiclesById.get(driver.defaultVehicleId)?.vehicle })),
  }
}

/**
 * Whether the reads a roster was joined from lack a rostered driver, a rostered driver's vehicle,
 * or the default vehicle of a driver who isn't on the roster.
 */
export function hasUnknownDriverOrVehicle({ rows, unrostered }: JoinedRoster): boolean {
  return (
    rows.some(
      ({ entry, driver, assigned }) =>
        driver === undefined || (entry.vehicle.kind === 'ASSIGNED' && assigned === undefined),
    ) || unrostered.some(({ vehicle }) => vehicle === undefined)
  )
}

/** The figures that sum a date's roster up. */
export interface RosterFigures {
  readonly driversOnShift: number
  readonly vehicles: number
  readonly capacityKg: number
  /** The earliest shift start, `HH:mm`, or `undefined` when nobody is on shift. */
  readonly earliestStart: string | undefined
  /** The depots the vehicles leave from and return to, each once. */
  readonly depots: readonly Depot[]
}

/**
 * Whether the figures count a vehicle: it is in use, and both its depots have a location, without
 * which a solve can't use it (FR-197).
 */
function isUsable({ vehicle, startDepot, endDepot }: RosterVehicle): boolean {
  return vehicle.active && startDepot?.location !== undefined && endDepot?.location !== undefined
}

/**
 * Sums up the drivers on shift, those whose status is `ACTIVE` (ADR-062), with a vehicle or without
 * one, and of their vehicles the ones a solve could use.
 */
export function calculateRosterFigures(rows: readonly RosteredDriver[]): RosterFigures {
  const onShift = rows.filter(({ entry }) => entry.status === 'ACTIVE')
  const vehicles = onShift.flatMap(({ assigned }) =>
    assigned !== undefined && isUsable(assigned) ? [assigned] : [],
  )
  const depots = vehicles
    .flatMap(({ startDepot, endDepot }) => [startDepot, endDepot])
    .filter((depot) => depot !== undefined)
  return {
    driversOnShift: onShift.length,
    vehicles: vehicles.length,
    capacityKg: vehicles.reduce((sum, { vehicle }) => sum + vehicle.capacityKg, 0),
    // `HH:mm` texts sort as the times they are.
    earliestStart: onShift
      .map(({ entry }) => entry.shift.start)
      .sort()
      .at(0),
    depots: [...new Map(depots.map((depot) => [depot.depotId, depot])).values()],
  }
}
