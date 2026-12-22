import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, onTestFinished, test } from 'vitest'
import { drawnOnMaps } from '../../../test/drawnMaps.ts'
import {
  DEPOT_ID,
  depotNamed,
  holdTheAnswerOf,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  routeServing,
  startPlanningCore,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'

/** The colours of the theme that the map's layers read, which no stylesheet gives in a test. */
const THEME = {
  '--app-color-card': '#ffffff',
  '--app-color-field-line': '#7f8b95',
  '--app-color-refused': '#b3263a',
}

/** Where the dropped orders are drawn now, longitude first, as GeoJSON has it. */
function droppedPoints(): unknown {
  const data = drawnOnMaps.sources.findLast(({ id }) => id === 'dropped-orders')
  return (
    data as { data: { features: { geometry: { coordinates: unknown } }[] } }
  ).data.features.map(({ geometry }) => geometry.coordinates)
}

describe('the plan on the map', () => {
  let core: PlanningCore
  beforeEach(() => {
    const { style } = document.documentElement
    for (const [name, colour] of Object.entries(THEME)) {
      style.setProperty(name, colour)
    }
    onTestFinished(() => {
      for (const name of Object.keys(THEME)) {
        style.removeProperty(name)
      }
    })
    core = startPlanningCore({ kind: 'READY' })
    core.vehicles = [vehicleNamed('v1', 'Truck 1'), vehicleNamed('v2', 'Truck 2')]
    core.depots = [depotNamed('Emek Sara')]
    core.orders = [
      orderOnDate('a', { location: { latitude: 31.26, longitude: 34.79 } }),
      orderOnDate('b', { location: { latitude: 31.25, longitude: 34.77 } }),
      // In Eilat, which no vehicle reaches.
      orderOnDate('far', { location: { latitude: 29.55, longitude: 34.95 } }),
      orderOnDate('unplaced'),
    ]
    core.routes = [routeServing(1, 'v1', ['a', 'b']), routeServing(2, 'v2', [])]
    core.dropped = [
      { orderId: 'far', attempt: 1, reason: { kind: 'UNREACHABLE_LOCATION' } },
      { orderId: 'unplaced', attempt: 1, reason: { kind: 'MISSING_LOCATION' } },
    ]
  })

  test('GivenASolvedPlan_WhenShown_ThenItsDepotIsMarkedWithItsNameInItsOwnDirection', async () => {
    renderApp({ path: PLAN_PATH })

    const name = await screen.findByText('Emek Sara')
    expect(name.tagName).toBe('BDI')
    // Both vehicles use it, and it shows once.
    expect(screen.getAllByText('Emek Sara')).toHaveLength(1)
    expect(drawnOnMaps.markers.at(-1)).toMatchObject({ latitude: 31.244, longitude: 34.812 })
  })

  test('GivenDroppedOrders_WhenShown_ThenEachWithAPlaceHasASignUnlikeAStops', async () => {
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(drawnOnMaps.sources).not.toEqual([]))

    // The one with no location can't be drawn: the list beside the map still has it.
    expect(droppedPoints()).toEqual([[34.95, 29.55]])
    const [ring, cross] = drawnOnMaps.layers.slice(-2)
    expect(ring).toMatchObject({
      type: 'circle',
      paint: { 'circle-stroke-color': THEME['--app-color-field-line'] },
    })
    expect(cross).toMatchObject({
      type: 'symbol',
      layout: { 'text-field': '×', 'text-allow-overlap': true },
      paint: { 'text-color': THEME['--app-color-refused'] },
    })
  })

  test('GivenASolvedPlan_WhenShown_ThenTheLegendNamesEachSignOnTheMapAndNoOther', async () => {
    renderApp({ path: PLAN_PATH })

    const legend = await screen.findByRole('list', { name: 'Map legend' })
    await within(legend).findByText('Dropped order')
    const signs = () =>
      within(legend)
        .getAllByRole('listitem')
        .map((sign) => sign.textContent)
    // Route 2 has no stops, so nothing of it is on the map.
    await waitFor(() => expect(signs()).toEqual(['Route 1 Truck 1', 'Depot', '×Dropped order']))
  })

  test('GivenNoDepotOrDropWithAPlace_WhenShown_ThenTheLegendHasTheRoutesAlone', async () => {
    core.depots = [depotNamed('Emek Sara', { location: undefined })]
    core.dropped = core.dropped.slice(1)
    renderApp({ path: PLAN_PATH })

    const legend = await screen.findByRole('list', { name: 'Map legend' })
    await within(legend).findByText('Truck 1')
    expect(within(legend).getAllByRole('listitem')).toHaveLength(1)
    expect(drawnOnMaps.sources).toEqual([])
    expect(drawnOnMaps.markers).toEqual([])
  })

  test('GivenASolvedPlan_WhenItLoads_ThenTheMapShowsItsStopsAndDepotsAndNoFarAwayDrop', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(drawnOnMaps.boxesShown).toEqual([[34.77, 31.244, 34.812, 31.26]]))
  })

  // Fitted to the depot alone, it would stay there: it is fitted once for each version of the plan.
  test('GivenTheOrdersAreStillOnTheirWay_WhenTheDepotsAreKnown_ThenTheMapWaitsForTheStops', async () => {
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    renderApp({ path: PLAN_PATH })

    await screen.findByText('Emek Sara')
    expect(drawnOnMaps.boxesShown).toEqual([])
    answer()

    await waitFor(() => expect(drawnOnMaps.boxesShown).toEqual([[34.77, 31.244, 34.812, 31.26]]))
  })

  test('GivenAMapFittedToAPlan_WhenTheLanguageChanges_ThenTheViewIsLeftAsTheUserHadIt', async () => {
    const { i18n } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(drawnOnMaps.boxesShown).toHaveLength(1))

    // A new map takes the last one's place (BaseMap).
    await act(() => i18n.changeLanguage('he'))
    await screen.findByRole('region', { name: 'מפה' })
    await screen.findByText('Emek Sara')

    expect(drawnOnMaps.boxesShown).toHaveLength(1)
  })

  test('GivenANewVersionOfThePlan_WhenItLoads_ThenTheMapMovesToItsNewStops', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(drawnOnMaps.boxesShown).toHaveLength(1))

    // Another dispatcher solved it since, with an order this screen hasn't read.
    core.orders = [
      ...core.orders,
      orderOnDate('new', { location: { latitude: 31.3, longitude: 34.7 } }),
    ]
    core.routes = [routeServing(1, 'v1', ['a', 'b', 'new'])]
    core.version += 1
    await user.click(screen.getByRole('button', { name: 'Solve again' }))

    await waitFor(() => expect(drawnOnMaps.boxesShown).toHaveLength(2))
    expect(drawnOnMaps.boxesShown[1]).toEqual([34.7, 31.244, 34.812, 31.3])
  })

  test('GivenAnotherDepotNoRouteUses_WhenShown_ThenItIsNotOnTheMap', async () => {
    core.depots = [...core.depots, depotNamed('Ashdod', { depotId: `other than ${DEPOT_ID}` })]
    renderApp({ path: PLAN_PATH })
    await screen.findByText('Emek Sara')

    expect(screen.queryByText('Ashdod')).toBeNull()
  })
})
