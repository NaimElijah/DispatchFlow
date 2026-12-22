import type { DateOrder } from '../map/useOrdersOnDate.ts'
import type { Stop } from '../planQueries.ts'

/** Weights carry at most two decimals (ADR-061), so in hundredths of a kilogram they add exactly. */
const HUNDREDTHS = 100

/** What a route carries, in kilograms. */
export interface RouteLoad {
  /** What the vehicle leaves its depot with. */
  readonly totalKg: number
  /** What is still on the vehicle after each stop, in the stops' order (ARD Table A.2). */
  readonly afterStopKg: readonly number[]
}

/**
 * Works out what a route carries, from its orders' weights: a delivery takes its own off the load.
 *
 * @param stops the route's stops, in planned order
 * @param orders the date's orders by their IDs
 * @returns the load, or `undefined` when an order of the route isn't among them: a sum without it
 *   would be too small and look right
 */
export function routeLoadOf(
  stops: readonly Stop[],
  orders: ReadonlyMap<string, DateOrder>,
): RouteLoad | undefined {
  const weights: number[] = []
  for (const { orderId } of stops) {
    const order = orders.get(orderId)
    if (order === undefined) {
      return undefined
    }
    weights.push(Math.round(order.weight * HUNDREDTHS))
  }
  const total = weights.reduce((sum, weight) => sum + weight, 0)
  const afterStopKg: number[] = []
  let left = total
  for (const weight of weights) {
    left -= weight
    afterStopKg.push(left / HUNDREDTHS)
  }
  return { totalKg: total / HUNDREDTHS, afterStopKg }
}
