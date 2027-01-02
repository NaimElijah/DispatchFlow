import type { components } from '@dispatchflow/api-client'
import type { PlanWorkspace } from '../planQueries.ts'
import type { Depot, PlanDetails } from '../usePlanDetails.ts'
import type { DateOrder } from '../useOrdersOnDate.ts'

/** A point as the API gives it, latitude first. */
export type GeoPoint = components['schemas']['GeoPoint']

/** A corner of the map, longitude first, as MapLibre and GeoJSON write a point. */
export type LongitudeLatitude = readonly [longitude: number, latitude: number]

/** A depot the map can draw: one with a place. */
export type PlacedDepot = Depot & { readonly location: GeoPoint }

/**
 * The depots that a plan's routes start from and return to, each once, but for one with no place. A
 * route with no stops isn't driven, so its depots aren't the plan's.
 */
export function depotsOf(
  { routes }: Pick<PlanWorkspace, 'routes'>,
  { vehicles, depots }: Pick<PlanDetails, 'vehicles' | 'depots'>,
): PlacedDepot[] {
  const ids = new Set(
    routes.flatMap(({ stops, vehicleId }) => {
      const vehicle = stops.length > 0 ? vehicles.get(vehicleId) : undefined
      return vehicle === undefined ? [] : [vehicle.startDepotId, vehicle.endDepotId]
    }),
  )
  return [...ids].flatMap((id) => {
    const depot = depots.get(id)
    return depot?.location === undefined ? [] : [{ ...depot, location: depot.location }]
  })
}

/**
 * Where the customers of some orders are. An order with no place, or not in `orders`, gives none.
 */
export function placesOf(
  ordered: readonly { readonly orderId: string }[],
  orders: ReadonlyMap<string, DateOrder>,
): GeoPoint[] {
  return ordered.flatMap(({ orderId }) => orders.get(orderId)?.location ?? [])
}

/** The smallest box of the map that holds every point, or `undefined` for no point. */
export function boxAround(
  points: readonly GeoPoint[],
): [LongitudeLatitude, LongitudeLatitude] | undefined {
  if (points.length === 0) {
    return undefined
  }
  const longitudes = points.map(({ longitude }) => longitude)
  const latitudes = points.map(({ latitude }) => latitude)
  return [
    [Math.min(...longitudes), Math.min(...latitudes)],
    [Math.max(...longitudes), Math.max(...latitudes)],
  ]
}
