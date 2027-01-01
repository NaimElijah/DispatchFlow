import { routeColour } from '@dispatchflow/map-style'
import { focusManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test } from 'vitest'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import theme from '../../../styles/theme.css?raw'
import { drawnOnMaps, type MapBox } from '../../../test/drawnMaps.ts'
import {
  DEPOT_ID,
  depotNamed,
  holdTheAnswerOf,
  listedPlan,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  plansOnDate,
  problem,
  routeServing,
  startPlanningCore,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { fireOnMap } from '../../../test/useMapStub.ts'

/** The theme's own colours, which the map's layers read and no stylesheet gives in a test. */
const THEME = new Map(
  [...theme.matchAll(/^\s*(--app-color-[\w-]+):\s*(#\w+);/gm)].map(([, name, colour]) => [
    name,
    colour,
  ]),
)

/** Around the two stops of `core.routes` and the depot, and no dropped order. */
const PLAN_BOX = [34.77, 31.244, 34.812, 31.26]

/** The depot alone. */
const DEPOT_BOX = [34.812, 31.244, 34.812, 31.244]

/** Every box the map was moved to show, oldest first. */
function boxesShown(): MapBox[] {
  return drawnOnMaps.fits.map(({ box }) => box)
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
    for (const [name, colour] of THEME) {
      style.setProperty(name, colour)
    }
    onTestFinished(() => {
      for (const name of THEME.keys()) {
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
    await waitFor(() =>
      expect(drawnOnMaps.sources.some(({ id }) => id === 'dropped-orders')).toBe(true),
    )

    // The one with no location can't be drawn: the list beside the map still has it.
    expect(droppedPoints()).toEqual([[34.95, 29.55]])
    // By ID: the route lines' layers draw on the same map.
    const ring = drawnOnMaps.layers.findLast(({ id }) => id === 'dropped-orders-ring')
    const cross = drawnOnMaps.layers.findLast(({ id }) => id === 'dropped-orders-cross')
    expect(ring).toMatchObject({
      type: 'circle',
      paint: { 'circle-stroke-color': THEME.get('--app-color-field-line') },
    })
    expect(cross).toMatchObject({
      type: 'symbol',
      layout: { 'text-field': '×', 'text-allow-overlap': true },
      paint: { 'text-color': THEME.get('--app-color-refused') },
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
    // In the colour its card has.
    const label = within(legend).getByText('1')
    expect(label.style.getPropertyValue('--route-colour')).toBe(routeColour(1))
  })

  test('GivenNoDepotOrDropWithAPlace_WhenShown_ThenTheLegendHasTheRoutesAlone', async () => {
    core.depots = [depotNamed('Emek Sara', { location: undefined })]
    core.dropped = core.dropped.slice(1)
    renderApp({ path: PLAN_PATH })

    const legend = await screen.findByRole('list', { name: 'Map legend' })
    await within(legend).findByText('Truck 1')
    expect(within(legend).getAllByRole('listitem')).toHaveLength(1)
    // The routes draw, and nothing else: no dropped order's sign and no depot's marker.
    const sources = new Set(drawnOnMaps.sources.map(({ id }) => id))
    expect([...sources].sort()).toEqual(['route-lines', 'route-stops'])
    expect(drawnOnMaps.markers).toEqual([])
  })

  test('GivenASolvedPlan_WhenItLoads_ThenTheMapShowsItsStopsAndDepotsAndNoFarAwayDrop', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))
  })

  // It would jump to the depot alone, and then to the whole plan.
  test('GivenTheOrdersAreStillOnTheirWay_WhenTheDepotsAreKnown_ThenTheMapWaitsForTheStops', async () => {
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    renderApp({ path: PLAN_PATH })

    await screen.findByText('Emek Sara')
    expect(boxesShown()).toEqual([])
    answer()

    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))
  })

  test('GivenTheOrdersCouldNotBeRead_WhenTheyAreReadAgain_ThenTheMapMovesToTheStops', async () => {
    const user = userEvent.setup()
    // Each time they are read, since a map that mounts after the panel's read has failed reads them too.
    server.use(http.get(paths.orders, () => problem(500, 'INTERNAL')))
    renderApp({ path: PLAN_PATH })
    // What is known shows meanwhile.
    await waitFor(() => expect(boxesShown()).toEqual([DEPOT_BOX]))

    // While they are read again, the failure is gone and the orders are still not here.
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    await user.click(await screen.findByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    expect(boxesShown()).toEqual([DEPOT_BOX])
    answer()

    await waitFor(() => expect(boxesShown()).toEqual([DEPOT_BOX, PLAN_BOX]))
  })

  test('GivenTheRegisterCouldNotBeRead_WhenItIsReadAgain_ThenTheMapMovesToTheDepotsToo', async () => {
    const user = userEvent.setup()
    let failing = true
    server.use(http.get(paths.register, () => (failing ? problem(500, 'INTERNAL') : undefined)))
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([[34.77, 31.25, 34.79, 31.26]]))

    failing = false
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    await waitFor(() => expect(boxesShown().at(-1)).toEqual(PLAN_BOX))
    expect(boxesShown()).toHaveLength(2)
  })

  test('GivenTheDriversAreStillOnTheirWay_WhenTheStopsAndDepotsAreKnown_ThenTheMapShowsThePlan', async () => {
    const answer = holdTheAnswerOf(paths.drivers, () => ({ drivers: core.drivers }))
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(answer.wasAsked()).toBe(true))

    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))
    answer()
  })

  // A driver has no place on the map, so it has shown the whole plan without them.
  test('GivenTheDriversCannotBeRead_WhenAnOrderMovesLater_ThenTheMapStaysWhereItIs', async () => {
    server.use(http.get(paths.drivers, () => problem(500, 'INTERNAL')))
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))
    await screen.findByRole('button', { name: 'Try again' })

    // Another dispatcher corrects a customer's location, and this one comes back to the tab.
    core.orders = [
      orderOnDate('a', {
        reference: 'moved',
        location: { latitude: 31.4, longitude: 34.79 },
      }),
      ...core.orders.slice(1),
    ]
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: /^Route 1/ }))
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    onTestFinished(() => focusManager.setFocused(undefined))
    await screen.findByText('moved')

    expect(boxesShown()).toEqual([PLAN_BOX])
  })

  test('GivenAPlanOnOnePoint_WhenItLoads_ThenTheStreetsAroundItStillShow', async () => {
    core.routes = [routeServing(1, 'v1', ['a'])]
    core.depots = [depotNamed('Emek Sara', { location: undefined })]
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(boxesShown()).toEqual([[34.79, 31.26, 34.79, 31.26]]))
    expect(drawnOnMaps.fits[0].options).toMatchObject({ maxZoom: 15, padding: 56 })
  })

  // Publishing a plan saves a new version of it, for one, and moves none of its stops.
  test('GivenANewVersionWithTheSameStops_WhenItLoads_ThenTheMapStaysWhereItIs', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))
    const readsBefore = core.countRequests('GET', paths.orders)

    core.version += 1
    await user.click(screen.getByRole('button', { name: 'Plan routes again' }))
    await waitFor(() =>
      expect(core.countRequests('GET', paths.orders)).toBeGreaterThan(readsBefore),
    )
    await screen.findByText('Emek Sara')

    expect(boxesShown()).toEqual([PLAN_BOX])
  })

  // The map outlives a change of date, and each plan's versions are counted from 0.
  test('GivenAnotherDatesPlanAtTheSameVersion_WhenOpened_ThenTheMapMovesToItsStops', async () => {
    const nextDate = '2026-11-27' as DeliveryDate
    const nextPlanId = '0193a5b0-0000-7000-8000-000000000002'
    server.use(
      http.get(paths.plans, ({ request }) =>
        new URL(request.url).searchParams.get('date') === nextDate
          ? plansOnDate(nextDate, [listedPlan({ kind: 'READY' }, nextPlanId)])
          : undefined,
      ),
      http.get(`/api/v1/plans/${nextPlanId}`, () =>
        HttpResponse.json(
          {
            planId: nextPlanId,
            date: nextDate,
            status: { kind: 'READY' },
            routes: [routeServing(1, 'v1', ['next'])],
            dropped: [],
            excluded: [],
          },
          { headers: { ETag: `"${core.version}"` } },
        ),
      ),
      http.get(paths.orders, ({ request }) =>
        new URL(request.url).searchParams.get('date') === nextDate
          ? HttpResponse.json({
              date: nextDate,
              orders: [orderOnDate('next', { location: { latitude: 31.3, longitude: 34.9 } })],
            })
          : undefined,
      ),
    )
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))

    await act(() => router.navigate({ to: '/plans/$date', params: { date: nextDate } }))

    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX, [34.812, 31.244, 34.9, 31.3]]))
  })

  // Choosing a route opens the stop table under the map, which takes some of the map's height.
  test('GivenAMapTheUserHasNotMoved_WhenItsSizeChanges_ThenItShowsTheWholePlanAgain', async () => {
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))

    // MapLibre moves the map itself as its size changes, and says so first.
    act(() => fireOnMap('movestart'))
    act(() => fireOnMap('resize'))

    expect(boxesShown()).toEqual([PLAN_BOX, PLAN_BOX])
    expect(drawnOnMaps.fits[1].options).toMatchObject({ animate: false, maxZoom: 15 })
  })

  test('GivenAMapTheUserHasMoved_WhenItsSizeChanges_ThenItIsLeftWhereTheyPutIt', async () => {
    const { i18n } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toEqual([PLAN_BOX]))

    act(() => fireOnMap('movestart', { originalEvent: new WheelEvent('wheel') }))
    act(() => fireOnMap('resize'))
    expect(boxesShown()).toEqual([PLAN_BOX])

    // Nor on the map that takes its place in another language.
    await act(() => i18n.changeLanguage('he'))
    await screen.findByRole('region', { name: 'מפה' })
    await screen.findByText('Emek Sara')
    act(() => fireOnMap('resize'))
    expect(boxesShown()).toEqual([PLAN_BOX])
  })

  test('GivenAMapBeforeAnyPlan_WhenItsSizeChanges_ThenItIsLeftAsItIs', async () => {
    core.status = undefined
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('button', { name: 'Open a plan' })
    await screen.findByRole('button', { name: 'Zoom in' })

    act(() => fireOnMap('resize'))

    expect(boxesShown()).toEqual([])
  })

  test('GivenAMapFittedToAPlan_WhenTheLanguageChanges_ThenTheViewIsLeftAsTheUserHadIt', async () => {
    const { i18n } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toHaveLength(1))

    // A new map takes the last one's place (BaseMap).
    await act(() => i18n.changeLanguage('he'))
    await screen.findByRole('region', { name: 'מפה' })
    await screen.findByText('Emek Sara')

    expect(boxesShown()).toHaveLength(1)
  })

  test('GivenANewVersionOfThePlan_WhenItLoads_ThenTheMapMovesToItsNewStops', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(boxesShown()).toHaveLength(1))

    // Another dispatcher solved it since, with an order this screen hasn't read.
    core.orders = [
      ...core.orders,
      orderOnDate('new', { location: { latitude: 31.3, longitude: 34.7 } }),
    ]
    core.routes = [routeServing(1, 'v1', ['a', 'b', 'new'])]
    core.version += 1
    await user.click(screen.getByRole('button', { name: 'Plan routes again' }))

    await waitFor(() => expect(boxesShown()).toHaveLength(2))
    expect(boxesShown()[1]).toEqual([34.7, 31.244, 34.812, 31.3])
  })

  test('GivenAnotherDepotNoRouteUses_WhenShown_ThenItIsNotOnTheMap', async () => {
    core.depots = [...core.depots, depotNamed('Ashdod', { depotId: `other than ${DEPOT_ID}` })]
    renderApp({ path: PLAN_PATH })
    await screen.findByText('Emek Sara')

    expect(screen.queryByText('Ashdod')).toBeNull()
  })
})
