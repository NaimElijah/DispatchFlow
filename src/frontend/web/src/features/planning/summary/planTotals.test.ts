import type { components } from '@dispatchflow/api-client'
import { expect, test } from 'vitest'
import { planTotalsOf } from './planTotals.ts'

type Route = components['schemas']['Route']

function routeWithStops(vehicleId: string, stops: number, travel: Partial<Route> = {}): Route {
  return {
    routeId: `route of ${vehicleId}`,
    index: 1,
    vehicleId,
    driverId: 'driver',
    withdrawn: false,
    stops: Array.from({ length: stops }, (_, i) => ({
      stopId: `stop ${i} of ${vehicleId}`,
      orderId: `order ${i} of ${vehicleId}`,
      attempt: 1,
    })),
    ...travel,
  }
}

const DROPPED = [{ orderId: 'dropped', attempt: 1, reason: { kind: 'DISPLACED' } }] as const

test('GivenASolvedPlan_WhenItIsSummed_ThenItsOrdersAreThoseItPlansAndThoseItDrops', () => {
  const routes = [
    routeWithStops('v1', 3, { distanceMetres: 49_300, drivingSeconds: 6_000 }),
    routeWithStops('v2', 2, { distanceMetres: 37_400, drivingSeconds: 4_800 }),
  ]

  expect(planTotalsOf({ routes, dropped: DROPPED })).toEqual({
    orders: 6,
    planned: 5,
    dropped: 1,
    vehicles: 2,
    distanceMetres: 86_700,
    drivingSeconds: 10_800,
  })
})

// The validator gives a vehicle that stays at its depot a route with no stops and no distance.
test('GivenAVehicleThatDrivesNowhere_WhenThePlanIsSummed_ThenItCountsForNothing', () => {
  const routes = [
    routeWithStops('v1', 3, { distanceMetres: 49_300, drivingSeconds: 6_000 }),
    routeWithStops('v2', 0),
  ]

  expect(planTotalsOf({ routes, dropped: [] })).toMatchObject({
    vehicles: 1,
    distanceMetres: 49_300,
    drivingSeconds: 6_000,
  })
})

test('GivenOneRouteWithNoDistance_WhenThePlanIsSummed_ThenThereIsNoTotalRatherThanTooSmallAOne', () => {
  const routes = [
    routeWithStops('v1', 3, { distanceMetres: 49_300, drivingSeconds: 6_000 }),
    routeWithStops('v2', 2),
  ]

  const totals = planTotalsOf({ routes, dropped: [] })

  expect(totals.distanceMetres).toBeUndefined()
  expect(totals.drivingSeconds).toBeUndefined()
  expect(totals.vehicles).toBe(2)
})

// A vehicle withdrawn mid-route can drive again on a route of its own (FR-267).
test('GivenAVehicleOnTwoRoutes_WhenThePlanIsSummed_ThenItIsOneVehicle', () => {
  const routes = [
    { ...routeWithStops('v1', 1), withdrawn: true },
    { ...routeWithStops('v1', 2), routeId: 'its next route', index: 2 },
  ]

  expect(planTotalsOf({ routes, dropped: [] }).vehicles).toBe(1)
})

test('GivenAPlanThatDropsEveryOrder_WhenItIsSummed_ThenNothingIsDriven', () => {
  expect(planTotalsOf({ routes: [], dropped: DROPPED })).toEqual({
    orders: 1,
    planned: 0,
    dropped: 1,
    vehicles: 0,
    distanceMetres: 0,
    drivingSeconds: 0,
  })
})
