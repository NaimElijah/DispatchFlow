import type { components } from '@dispatchflow/api-client'
import type { UseQueryResult } from '@tanstack/react-query'
import { useMemo } from 'react'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { useDrivers } from '../../lib/useDrivers.ts'
import { useFleetRegister } from '../../lib/useFleetRegister.ts'
import type { PlanWorkspace } from './planQueries.ts'
import { useOrdersOnDate, type DateOrder } from './useOrdersOnDate.ts'

/** A vehicle as the fleet register has it. */
export type Vehicle = components['schemas']['VehicleView']

/** A depot as the fleet register has it. */
export type Depot = components['schemas']['DepotView']

/** What a plan names by ID alone, as the orders, the fleet register and the drivers know it. */
export interface PlanDetails {
  /** The date's orders by their IDs, empty until they are read. */
  readonly orders: ReadonlyMap<string, DateOrder>
  /** The company's vehicles by their IDs, empty until the register is read. */
  readonly vehicles: ReadonlyMap<string, Vehicle>
  /** The company's depots by their IDs, empty until the register is read. */
  readonly depots: ReadonlyMap<string, Depot>
  /**
   * The names of the company's drivers by their account IDs, empty until they are read; `undefined`
   * for one whose personal data was removed. The names alone, since no part of the planning screen
   * shows a driver's phone.
   */
  readonly driverNames: ReadonlyMap<string, string | undefined>
  /**
   * Whether the orders were read, or couldn't be, since the part that asks for them showed. Not while
   * a read that failed with nothing kept is tried again: they may be on their way.
   */
  readonly ordersAreRead: boolean
  /** The same of the fleet register. */
  readonly registerIsRead: boolean
  /** The same of the drivers. */
  readonly driversAreRead: boolean
  /**
   * Whether the last reads of the orders and of the register both succeeded: all that has a place
   * on the map. The drivers have none, so the map never waits for them. Not the same as no
   * {@link error}, which is also gone while a read that failed with nothing kept is tried again.
   */
  readonly placesAreComplete: boolean
  /**
   * Whether the orders couldn't be read and none are kept from before, so no stop has a place. Not
   * while they are read again.
   */
  readonly ordersAreMissing: boolean
  /** Why any of them couldn't be read, or `null`. */
  readonly error: Error | null
  /** Reads again what couldn't be read. */
  readonly retryFailedReads: () => void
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
  const driverNames = useMemo(
    () => new Map(drivers.data?.drivers.map(({ accountId, name }) => [accountId, name])),
    [drivers.data],
  )
  // A read this plan has no use for still holds its last failure, which another plan left there.
  const failed = [orders, register, drivers].filter(
    ({ isEnabled, error }) => isEnabled && error !== null,
  )

  return {
    orders: ordersById,
    vehicles: vehiclesById,
    depots: depotsById,
    driverNames,
    ordersAreRead: isSettled(orders),
    registerIsRead: isSettled(register),
    driversAreRead: isSettled(drivers),
    placesAreComplete: orders.isSuccess && register.isSuccess,
    ordersAreMissing: orders.isEnabled && orders.isLoadingError,
    error: failed[0]?.error ?? null,
    retryFailedReads: () => {
      for (const read of failed) {
        void read.refetch()
      }
    },
  }
}

/**
 * Whether a read has its answer or has failed, so what is still missing isn't on its way. A failed
 * read with nothing kept stays fetched while it is tried again, but is pending until it answers.
 */
function isSettled({
  isFetchedAfterMount,
  isPending,
}: Pick<UseQueryResult, 'isFetchedAfterMount' | 'isPending'>): boolean {
  return isFetchedAfterMount && !isPending
}
