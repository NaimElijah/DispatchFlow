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
export interface RosterRow {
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
  readonly rows: readonly RosterRow[]
  /** The active drivers who aren't on the date yet, in the order they were registered. */
  readonly unrostered: readonly UnrosteredDriver[]
}

/** Joins a date's roster with the drivers and the fleet register, which it names by ID alone. */
export function joinRoster(
  { entries }: DayRoster,
  { drivers }: Drivers,
  { depots, vehicles }: FleetRegister,
): JoinedRoster {
  const depotsById = new Map(depots.map((depot) => [depot.depotId, depot]))
  const vehiclesById = new Map(vehicles.map((vehicle) => [vehicle.vehicleId, vehicle]))
  const driversById = new Map(drivers.map((driver) => [driver.accountId, driver]))
  const rostered = new Set(entries.map(({ accountId }) => accountId))

  const assignedTo = ({ vehicle: choice }: RosterEntry): RosterVehicle | undefined => {
    const vehicle = choice.kind === 'ASSIGNED' ? vehiclesById.get(choice.vehicleId) : undefined
    return (
      vehicle && {
        vehicle,
        startDepot: depotsById.get(vehicle.startDepotId),
        endDepot: depotsById.get(vehicle.endDepotId),
      }
    )
  }

  return {
    rows: entries.map((entry) => ({
      entry,
      driver: driversById.get(entry.accountId),
      assigned: assignedTo(entry),
    })),
    unrostered: drivers
      .filter(({ active, accountId }) => active && !rostered.has(accountId))
      .map((driver) => ({ driver, vehicle: vehiclesById.get(driver.defaultVehicleId) })),
  }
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
 * Sums up the drivers a plan could use: those whose status is `ACTIVE` (ADR-062), and of their
 * vehicles the ones still in use.
 */
export function figuresOf(rows: readonly RosterRow[]): RosterFigures {
  const onShift = rows.filter(({ entry }) => entry.status === 'ACTIVE')
  const vehicles = onShift.flatMap(({ assigned }) =>
    assigned?.vehicle.active === true ? [assigned] : [],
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
