import { expect, test } from 'vitest'
import { orderOnDate } from '../../../test/planningCore.ts'
import { routeLoadOf } from './routeLoads.ts'

/** A route's stops, one per weight in kilograms, and the date's orders behind them. */
function stopsWeighing(...weights: number[]) {
  const stops = weights.map((_, i) => ({ stopId: `stop ${i}`, orderId: `order ${i}`, attempt: 1 }))
  const orders = new Map(
    weights.map((weight, i) => [`order ${i}`, orderOnDate(`order ${i}`, { weight })]),
  )
  return { stops, orders }
}

test('GivenARouteWithThreeStops_WhenItsLoadIsSummed_ThenLoadAfterFallsByEachStopsWeight', () => {
  const { stops, orders } = stopsWeighing(12, 25, 10)

  expect(routeLoadOf(stops, orders)).toEqual({ totalKg: 47, afterStopKg: [35, 10, 0] })
})

// 0.1 + 0.2 is 0.30000000000000004 in floating point, and 0.3 - 0.1 - 0.2 is below zero: "-0 kg".
test('GivenWeightsThatFloatingPointCannotAdd_WhenTheLoadIsSummed_ThenItIsExactAndEndsAtZero', () => {
  const { stops, orders } = stopsWeighing(0.1, 0.2, 1.15)

  const load = routeLoadOf(stops, orders)

  expect(load).toEqual({ totalKg: 1.45, afterStopKg: [1.35, 1.15, 0] })
  expect(Object.is(load?.afterStopKg.at(-1), 0)).toBe(true)
})

test('GivenAnOrderNobodyKnows_WhenTheLoadIsSummed_ThenThereIsNoLoadRatherThanTooSmallAOne', () => {
  const { stops, orders } = stopsWeighing(12, 25)
  orders.delete('order 1')

  expect(routeLoadOf(stops, orders)).toBeUndefined()
})

test('GivenARouteWithNoStops_WhenItsLoadIsSummed_ThenItCarriesNothing', () => {
  expect(routeLoadOf([], new Map())).toEqual({ totalKg: 0, afterStopKg: [] })
})
