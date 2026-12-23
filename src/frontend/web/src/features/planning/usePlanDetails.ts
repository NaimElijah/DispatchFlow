import type { components } from '@dispatchflow/api-client'
import { useMemo } from 'react'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { useDrivers } from '../../lib/useDrivers.ts'
import type { PlanWorkspace } from './planQueries.ts'
import { useFleetRegister } from './useFleetRegister.ts'
import { useOrdersOnDate, type DateOrder } from './useOrdersOnDate.ts'

/** A vehicle as the fleet register has it. */
export type Vehicle = components['schemas']['VehicleView']

/** A depot as the fleet register has it. */
export type Depot = components['schemas']['DepotView']

/** A driver as the list of drivers has them; one whose personal data was removed has no name. */
export type Driver = components['schemas']['DriverView']

/** What a plan names by ID alone, as the orders, the fleet register and the drivers know it. */
export interface PlanDetails {
  /** The date's orders by their IDs, empty until they are read. */
  readonly orders: ReadonlyMap<string, DateOrder>
  /** The company's vehicles by their IDs, empty until the register is read. */
  readonly vehicles: ReadonlyMap<string, Vehicle>
  /** The company's depots by their IDs, empty until the register is read. */
  readonly depots: ReadonlyMap<string, Depot>
  /** The company's drivers by their account IDs, empty until they are read. */
  readonly drivers: ReadonlyMap<string, Driver>
  /** Whether the orders were read, or couldn't be, since the part that asks for them showed. */
  readonly ordersAreRead: boolean
  /** The same of the fleet register. */
  readonly registerIsRead: boolean
  /** The same of the drivers. */
  readonly driversAreRead: boolean
  /**
   * Whether the orders and the register are here, as last read: all that has a place on the map. The
   * drivers have none, so the map never waits for them. Not the same as no {@link error}, which is
   * also gone while a read that failed is tried again.
   */
  readonly placesAreComplete: boolean
  /** Why any of them couldn't be read, or `null`. */
  readonly error: Error | null
  /** Reads again what couldn't be read. */
  readonly retry: () => void
}

/**
 * Reads what a plan's screen says of its orders, vehicles, depots and drivers, which Planning gives
 * by ID alone. It reads only what the plan has a use for: orders and drivers are personal data
 * (NFR-19).
 *
 * @param plan the plan, or `undefined` for none, which reads nothing
 * @param date the plan's delivery date
 */
export function usePlanDetails(plan: PlanWorkspace | undefined, date: DeliveryDate): PlanDetails {
  const { routes = [], dropped = [], excluded = [] } = plan ?? {}
  const orders = useOrdersOnDate(date, {
    enabled: dropped.length > 0 || routes.some(({ stops }) => stops.length > 0),
  })
  const register = useFleetRegister({
    enabled:
      routes.length > 0 ||
      excluded.length > 0 ||
      dropped.some(
        ({ reason }) => reason.kind === 'PIN_NOT_HONOURED' && reason.pin.kind === 'TO_VEHICLE',
      ),
  })
  const drivers = useDrivers({ enabled: routes.length > 0 })
  const ordersById = useMemo(
    () => new Map(orders.data?.map((order) => [order.orderId, order])),
    [orders.data],
  )
  const vehiclesById = useMemo(
    () => new Map(register.data?.vehicles.map((vehicle) => [vehicle.vehicleId, vehicle])),
    [register.data],
  )
  const depotsById = useMemo(
    () => new Map(register.data?.depots.map((depot) => [depot.depotId, depot])),
    [register.data],
  )
  const driversById = useMemo(
    () => new Map(drivers.data?.drivers.map((driver) => [driver.accountId, driver])),
    [drivers.data],
  )

  return {
    orders: ordersById,
    vehicles: vehiclesById,
    depots: depotsById,
    drivers: driversById,
    ordersAreRead: orders.isFetchedAfterMount,
    registerIsRead: register.isFetchedAfterMount,
    driversAreRead: drivers.isFetchedAfterMount,
    placesAreComplete: orders.isSuccess && register.isSuccess,
    error: orders.error ?? register.error ?? drivers.error,
    retry: () => {
      for (const failed of [orders, register, drivers].filter(({ error }) => error !== null)) {
        void failed.refetch()
      }
    },
  }
}
