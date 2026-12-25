import { expect, test } from 'vitest'
import { depotNamed, orderOnDate, routeServing, vehicleNamed } from '../../../test/planningCore.ts'
import { boxAround, depotsOf, placesOf } from './mapPoints.ts'

const NORTH = { latitude: 31.27, longitude: 34.78 }
const SOUTH = { latitude: 31.22, longitude: 34.81 }

/** A route with a stop to drive to. */
function routeOf(vehicleId: string) {
  return routeServing(1, vehicleId, ['a'])
}

test('GivenTwoVehiclesOfOneDepot_WhenItsDepotsAreListed_ThenEachShowsOnceAndOneWithNoPlaceNever', () => {
  const vehicles = new Map(
    [
      { ...vehicleNamed('v1', 'V1'), startDepotId: 'north', endDepotId: 'north' },
      { ...vehicleNamed('v2', 'V2'), startDepotId: 'north', endDepotId: 'south' },
      { ...vehicleNamed('v3', 'V3'), startDepotId: 'unplaced', endDepotId: 'unplaced' },
      { ...vehicleNamed('idle', 'Idle'), startDepotId: 'unused', endDepotId: 'unused' },
    ].map((vehicle) => [vehicle.vehicleId, vehicle]),
  )
  const depots = new Map(
    [
      { depotId: 'south', name: 'South', active: true, location: SOUTH },
      { depotId: 'north', name: 'North', active: true, location: NORTH },
      { depotId: 'unplaced', name: 'No place yet', active: true },
      { depotId: 'unused', name: 'Another', active: true, location: SOUTH },
    ].map((depot) => [depot.depotId, depot]),
  )

  const shown = depotsOf({ routes: ['v1', 'v2', 'v3', 'gone'].map(routeOf) }, { vehicles, depots })

  expect(shown.map(({ name }) => name)).toEqual(['North', 'South'])
})

test('GivenAVehicleThatDrivesNowhere_WhenThePlansDepotsAreListed_ThenItsDepotIsNotOne', () => {
  const vehicle = { ...vehicleNamed('idle', 'Idle'), startDepotId: 'eilat', endDepotId: 'eilat' }
  const eilat = depotNamed('Eilat', { depotId: 'eilat' })

  const shown = depotsOf(
    { routes: [routeServing(1, 'idle', [])] },
    { vehicles: new Map([['idle', vehicle]]), depots: new Map([['eilat', eilat]]) },
  )

  expect(shown).toEqual([])
})

test('GivenOrdersWithAndWithoutAPlace_WhenPlaced_ThenOnlyThoseWithOneAre', () => {
  const orders = new Map(
    [orderOnDate('placed', { location: NORTH }), orderOnDate('unplaced')].map((order) => [
      order.orderId,
      order,
    ]),
  )
  const ordered = ['placed', 'unplaced', 'gone'].map((orderId) => ({ orderId }))

  expect(placesOf(ordered, orders)).toEqual([NORTH])
})

test('GivenPoints_WhenBoxed_ThenTheCornersAreSouthWestAndNorthEastLongitudeFirst', () => {
  expect(boxAround([NORTH, SOUTH])).toEqual([
    [34.78, 31.22],
    [34.81, 31.27],
  ])
  expect(boxAround([NORTH])).toEqual([
    [34.78, 31.27],
    [34.78, 31.27],
  ])
  expect(boxAround([])).toBeUndefined()
})
