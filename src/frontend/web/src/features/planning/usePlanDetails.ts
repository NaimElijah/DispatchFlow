import type { components } from '@dispatchflow/api-client'
import { useMemo } from 'react'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import type { PlanWorkspace } from './planQueries.ts'
import { useFleetRegister } from './useFleetRegister.ts'
import { useOrdersOnDate, type DateOrder } from './useOrdersOnDate.ts'

/** A vehicle as the fleet register has it. */
export type Vehicle = components['schemas']['VehicleView']

/** A depot as the fleet register has it. */
export type Depot = components['schemas']['DepotView']

/** What a plan names by ID alone, as the orders and the fleet register know it. */
export interface PlanDetails {
  /** The date's orders by their IDs, empty until they are read. */
  readonly orders: ReadonlyMap<string, DateOrder>
  /** The company's vehicles by their IDs, empty until the register is read. */
  readonly vehicles: ReadonlyMap<string, Vehicle>
  /** The company's depots by their IDs, empty until the register is read. */
  readonly depots: ReadonlyMap<string, Depot>
  /** Whether the orders were read, or couldn't be, since the part that asks for them showed. */
  readonly ordersAreRead: boolean
  /** The same of the fleet register. */
  readonly registerIsRead: boolean
  /**
   * Whether both are here, as last read. Not the same as no {@link error}, which is also gone while a
   * read that failed is tried again.
   */
  readonly isComplete: boolean
  /** Why either couldn't be read, or `null`. */
  readonly error: Error | null
  /** Reads again what couldn't be read. */
  readonly retry: () => void
}

/**
 * Reads what a plan's screen says of its orders, vehicles and depots, which Planning gives by ID
 * alone. It reads only what the plan has a use for: orders are personal data (NFR-19).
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

  return {
    orders: ordersById,
    vehicles: vehiclesById,
    depots: depotsById,
    ordersAreRead: orders.isFetchedAfterMount,
    registerIsRead: register.isFetchedAfterMount,
    isComplete: orders.isSuccess && register.isSuccess,
    error: orders.error ?? register.error,
    retry: () => {
      for (const failed of [orders, register].filter(({ error }) => error !== null)) {
        void failed.refetch()
      }
    },
  }
}
