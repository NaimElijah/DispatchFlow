import type { components } from '@dispatchflow/api-client'
import { expect, test } from 'vitest'
import { selectionIn, usePlanSelection } from './selectionStore.ts'

type Route = components['schemas']['Route']

function routeWithStops(routeId: string, ...stopIds: string[]): Route {
  return {
    routeId,
    index: 1,
    vehicleId: 'vehicle',
    driverId: 'driver',
    withdrawn: false,
    stops: stopIds.map((stopId) => ({ stopId, orderId: `order of ${stopId}`, attempt: 1 })),
  }
}

const FIRST = routeWithStops('route 1', 'stop a', 'stop b')
const SECOND = routeWithStops('route 2', 'stop c')
const NOTHING = { route: undefined, stopId: undefined }

const { selectRoute, selectStop, clear } = usePlanSelection.getState()

/** What the store's selection comes to in these routes. */
function currentSelection(routes: readonly Route[] = [FIRST, SECOND]) {
  return selectionIn(routes, usePlanSelection.getState())
}

test('GivenNothingSelected_WhenARouteIsSelectedAndThenCleared_ThenItIsAndThenNothingIs', () => {
  expect(currentSelection()).toEqual(NOTHING)

  selectRoute('route 2')
  expect(currentSelection()).toEqual({ route: SECOND, stopId: undefined })

  clear()
  expect(currentSelection()).toEqual(NOTHING)
})

test('GivenAStopSelected_WhenRead_ThenItsRouteIsSelectedWithIt', () => {
  selectRoute('route 1')
  selectStop('stop c')

  expect(currentSelection()).toEqual({ route: SECOND, stopId: 'stop c' })
})

test('GivenAStopSelected_WhenARouteIsSelected_ThenNoStopIs', () => {
  selectStop('stop c')
  selectRoute('route 1')

  expect(currentSelection()).toEqual({ route: FIRST, stopId: undefined })
})

// A stop keeps its ID while it moves between routes (DL §17), and a new solve may leave it out.
test('GivenAStopSelected_WhenAnotherPlanMovesItOrLeavesItOut_ThenTheSelectionFollowsThatPlan', () => {
  selectStop('stop b')

  const moved = [routeWithStops('route 1', 'stop a'), routeWithStops('route 2', 'stop c', 'stop b')]
  expect(currentSelection(moved)).toEqual({ route: moved[1], stopId: 'stop b' })
  expect(currentSelection([SECOND])).toEqual(NOTHING)
})

test('GivenARouteSelected_WhenAnotherDatesPlanIsRead_ThenNothingIsSelectedThere', () => {
  selectRoute('route 1')

  expect(currentSelection([routeWithStops('route of another date', 'stop z')])).toEqual(NOTHING)
})
