import { focusManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import { drawnOnMaps } from '../../../../test/drawnMaps.ts'
import { dragMarkerTo } from '../../../../test/dragMarker.ts'
import {
  answerFlaggedListReads,
  answerPlacings,
  ENTRANCE,
  locationPath,
  ROUGH,
  locationStored,
} from '../../../../test/flaggedCore.ts'
import {
  depotNamed,
  listedPlan,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  plansOnDate,
  problem,
  routeServing,
  shapePath,
  startPlanningCore,
  stopIdOf,
  succeeded,
  vehicleNamed,
  type PlanningCore,
} from '../../../../test/planningCore.ts'
import { renderApp, TEST_NOW } from '../../../../test/renderApp.tsx'
import { server } from '../../../../test/server.ts'
import { fireOnLayer } from '../../../../test/useMapStub.ts'
import { SOLVE_READ_INTERVAL_MS } from '../../planQueries.ts'
import { usePlanSelection } from '../../selectionStore.ts'
import { DROPPED_ORDERS_RING } from '../DroppedOrderSigns.tsx'
import { ROUTE_LAYERS } from './routeLayers.ts'
import { DRAWN_ROUTES_HOOK, type DrawnRoute } from './drawnRoutes.ts'

/** The plan's date, as the router takes it. */
const DATE = PLAN_DATE as DeliveryDate

/** Route 1's line along the roads, as the core answers it. */
const LINE_1 = [
  { latitude: 31.244, longitude: 34.812 },
  { latitude: 31.26, longitude: 34.79 },
  { latitude: 31.25, longitude: 34.77 },
  { latitude: 31.244, longitude: 34.812 },
]

/** Route 2's. */
const LINE_2 = [
  { latitude: 31.244, longitude: 34.812 },
  { latitude: 31.24, longitude: 34.8 },
  { latitude: 31.244, longitude: 34.812 },
]

type Feature<P, C> = { properties: P; geometry: { coordinates: C } }

/** The data a source was last drawn with, if it was. */
function lastSourceData<P, C>(id: string): Feature<P, C>[] | undefined {
  const source = drawnOnMaps.sources.findLast((drawn) => drawn.id === id) as
    { data: { features: Feature<P, C>[] } } | undefined
  return source?.data.features
}

/** The route lines on the map now: each one's ID, index, label and points, longitude first. */
function linesDrawn() {
  return (
    lastSourceData<{ routeId: string; index: number; label: string }, number[][]>('route-lines') ??
    []
  ).map(({ properties, geometry }) => ({ ...properties, points: geometry.coordinates }))
}

/** The stops on the map now: each one's ID, route, number and place, longitude first. */
function stopsDrawn() {
  return (
    lastSourceData<{ stopId: string; routeId: string; index: number; sequence: number }, number[]>(
      'route-stops',
    ) ?? []
  ).map(({ properties: { stopId, routeId, index, sequence }, geometry }) => ({
    stopId,
    routeId,
    index,
    sequence,
    at: geometry.coordinates,
  }))
}

/** The longitude-first pairs of a line, as GeoJSON carries it. */
function toLongitudeLatitudePairs(
  line: readonly { latitude: number; longitude: number }[],
): number[][] {
  return line.map(({ latitude, longitude }) => [longitude, latitude])
}

/** How many times the map asked for each route's shape. */
function countShapeReads(core: PlanningCore) {
  return {
    'route 1': core.countRequests('GET', shapePath('route 1')),
    'route 2': core.countRequests('GET', shapePath('route 2')),
  }
}

/** Clicks a stop on the map, as MapLibre reports a click on its layer. */
function clickStop(stopId: string) {
  act(() => {
    fireOnLayer('click', ROUTE_LAYERS.stop, { features: [{ properties: { stopId } }] })
  })
}

/** The open stop popup on the map, by the stop's number its heading says. */
async function stopPopup(heading: string): Promise<HTMLElement> {
  const popup = (await screen.findByText(heading, { selector: 'strong' })).parentElement
  if (popup === null) {
    throw new Error(`No popup headed "${heading}"`)
  }
  return popup
}

/** The message whose headline this is, and its own Try again button. */
async function messageHeaded(headline: string) {
  const message = (await screen.findByText(headline)).closest('[role="alert"]')
  if (!(message instanceof HTMLElement)) {
    throw new Error(`No message headed "${headline}"`)
  }
  return {
    message,
    tryAgainButton: () => within(message).getByRole('button', { name: 'Try again' }),
  }
}

/** The headline of the message for route 2, when its shape alone couldn't be read. */
const ROUTE_2_NOT_DRAWN = 'Not drawn on the map: route 2.'

/** The panel beside the map, which holds the screen's messages. */
const panel = () => screen.getByRole('region', { name: 'Plan details' })

/** Goes to the location page of a flagged customer, moves the marker to the entrance and saves it. */
async function placeRoughAtEntrance(router: ReturnType<typeof renderApp>['router']) {
  await act(() => router.navigate({ to: locationPath(ROUGH) }))
  await screen.findByRole('img', { name: 'Location of Dana Levi' })
  dragMarkerTo(ENTRANCE)
  await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
}

/** What the routes' test hook holds now, as #259's browser script reads it. */
function routesInTestHook(): readonly DrawnRoute[] | undefined {
  return (window as unknown as Record<string, readonly DrawnRoute[] | undefined>)[DRAWN_ROUTES_HOOK]
}

describe('the plan’s route lines', () => {
  let core: PlanningCore
  beforeEach(() => {
    usePlanSelection.getState().clear()
    core = startPlanningCore({ kind: 'READY' })
    core.vehicles = [vehicleNamed('v1', 'Truck 1'), vehicleNamed('v2', 'Truck 2')]
    core.depots = [depotNamed('Emek Sara')]
    core.orders = [
      orderOnDate('a', { location: { latitude: 31.26, longitude: 34.79 } }),
      orderOnDate('b', { location: { latitude: 31.25, longitude: 34.77 } }),
      orderOnDate('c', { location: { latitude: 31.24, longitude: 34.8 } }),
    ]
    core.routes = [routeServing(1, 'v1', ['a', 'b']), routeServing(2, 'v2', ['c'])]
    core.shapes = { 'route 1': LINE_1, 'route 2': LINE_2 }
  })

  test('GivenAPlanWithTwoRoutes_WhenTheMapLoads_ThenBothShapesAreRequestedAndDrawn', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(linesDrawn()).toEqual([
      { routeId: 'route 1', index: 1, label: '1', points: toLongitudeLatitudePairs(LINE_1) },
      { routeId: 'route 2', index: 2, label: '2', points: toLongitudeLatitudePairs(LINE_2) },
    ])
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
  })

  test('GivenAShape_WhenMapped_ThenRouteLinesGetsItsIndexAndLabel', async () => {
    // The index the shape answers, not the order of the plan's list, names the route.
    core.routes = [core.routes[1], core.routes[0]]
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(linesDrawn().map(({ routeId, index, label }) => [routeId, index, label])).toEqual([
      ['route 2', 2, '2'],
      ['route 1', 1, '1'],
    ])
  })

  test('GivenADroppedOrderWithAPlace_WhenTheMapLoads_ThenEveryRouteLayerGoesBeneathItsSign', async () => {
    core.orders = [
      ...core.orders,
      orderOnDate('d', { location: { latitude: 31.27, longitude: 34.81 } }),
    ]
    core.dropped = [{ orderId: 'd', attempt: 1, reason: { kind: 'DISPLACED' } }]
    renderApp({ path: PLAN_PATH })

    const layers = Object.values(ROUTE_LAYERS)
    await waitFor(() =>
      expect(
        layers.map((layer) => drawnOnMaps.layers.findLast(({ id }) => id === layer)?.beforeId),
      ).toEqual(layers.map(() => DROPPED_ORDERS_RING)),
    )
  })

  test('GivenAPlanAndTheDatesOrders_WhenTheMapLoads_ThenEachStopCarriesItsLocationAndPlannedArrival', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    expect(stopsDrawn()).toEqual([
      { stopId: stopIdOf('a'), routeId: 'route 1', index: 1, sequence: 1, at: [34.79, 31.26] },
      { stopId: stopIdOf('b'), routeId: 'route 1', index: 1, sequence: 2, at: [34.77, 31.25] },
      { stopId: stopIdOf('c'), routeId: 'route 2', index: 2, sequence: 1, at: [34.8, 31.24] },
    ])
    clickStop(stopIdOf('b'))
    // routeServing times the second stop 20 minutes after 08:05 in Israel.
    const popup = await stopPopup('Stop 2')
    expect(within(popup).getByText('08:25').getAttribute('datetime')).toBe(
      '2026-11-26T06:25:00.000Z',
    )
  })

  test('GivenAReadyPlan_WhenTheScreenOpens_ThenTheMapGetsEachStopsLocationNumberAndPlannedArrival', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    expect(stopsDrawn().map(({ sequence }) => sequence)).toEqual([1, 2, 1])
    clickStop(stopIdOf('c'))
    const popup = await stopPopup('Stop 1')
    expect(within(popup).getByText('08:05').getAttribute('datetime')).toBe(
      '2026-11-26T06:05:00.000Z',
    )
  })

  test('GivenAStopClickedOnTheMap_WhenTheStoreIsRead_ThenItHoldsThatStop', async () => {
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))

    clickStop(stopIdOf('c'))

    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('c'))
    // Closing the popup keeps its route chosen, so the stop table stays open.
    await userEvent.click(await screen.findByRole('button', { name: 'Close popup' }))
    expect(usePlanSelection.getState()).toMatchObject({ routeId: 'route 2', stopId: undefined })
  })

  test('GivenARouteChosenInTheList_WhenTheMapDraws_ThenItsLineIsTheOneThatStandsOut', async () => {
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    act(() => usePlanSelection.getState().selectRoute('route 2'))

    const line = drawnOnMaps.layers.findLast(({ id }) => id === ROUTE_LAYERS.line)
    expect(line).toMatchObject({
      paint: {
        'line-width': [
          'case',
          ['==', ['get', 'routeId'], 'route 2'],
          expect.any(Number),
          expect.any(Number),
        ],
      },
    })
  })

  test('GivenAWithdrawnRoute_WhenTheMapLoads_ThenItsLineAndStopsDrawLikeAnyOther', async () => {
    core.routes = [core.routes[0], { ...core.routes[1], withdrawn: true }]
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    await waitFor(() =>
      expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1', 'route 2']),
    )
  })

  test('GivenAnotherDatesPlan_WhenTheDateChanges_ThenOnlyItsLinesAndStopsDraw', async () => {
    const nextDate = '2026-11-27' as DeliveryDate
    const nextPlanId = 'the next plan'
    const nextRoute = routeServing(3, 'v1', ['e'])
    server.use(
      http.get(paths.plans, ({ request }) =>
        request.url.endsWith(nextDate)
          ? plansOnDate(nextDate, [listedPlan({ kind: 'READY' }, nextPlanId)])
          : undefined,
      ),
      http.get(`/api/v1/plans/${encodeURIComponent(nextPlanId)}`, () =>
        HttpResponse.json(
          {
            planId: nextPlanId,
            date: nextDate,
            status: { kind: 'READY' },
            routes: [nextRoute],
            dropped: [],
            excluded: [],
          },
          { headers: { ETag: '"0"' } },
        ),
      ),
      http.get(paths.orders, ({ request }) =>
        request.url.endsWith(nextDate)
          ? HttpResponse.json({
              date: nextDate,
              orders: [orderOnDate('e', { location: { latitude: 31.28, longitude: 34.83 } })],
            })
          : undefined,
      ),
      http.get(shapePath('route 3'), () =>
        HttpResponse.json({ routeId: 'route 3', index: 3, line: LINE_1 }),
      ),
    )
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await act(() => router.navigate({ to: '/plans/$date', params: { date: nextDate } }))

    await waitFor(() => expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 3']))
    await waitFor(() => expect(stopsDrawn().map(({ stopId }) => stopId)).toEqual([stopIdOf('e')]))
  })

  test('GivenAStopWhoseOrderHasNoLocation_WhenTheMapLoads_ThenItIsLeftOffTheMap', async () => {
    core.orders = [orderOnDate('a'), core.orders[1], core.orders[2]]
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(2))
    // The next one keeps its number, as the stop table has it.
    expect(stopsDrawn().map(({ stopId, sequence }) => [stopId, sequence])).toEqual([
      [stopIdOf('b'), 2],
      [stopIdOf('c'), 1],
    ])
  })

  test('GivenTheOrdersReadFails_WhenTheMapLoads_ThenTheLinesStillDrawAndAMessageSaysTheStopsCouldNotBeShown', async () => {
    let failing = true
    server.use(
      http.get(paths.orders, () => (failing ? problem(500, 'UNEXPECTED_ERROR') : undefined)),
    )
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(stopsDrawn()).toEqual([])
    const { tryAgainButton } = await messageHeaded(
      "The day's orders could not be read, so the map shows no stops.",
    )
    // The one message for the reads beside the plan: the shapes were read, so they add none.
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    failing = false
    await userEvent.click(tryAgainButton())
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheRegisterReadFails_WhenTheMapLoads_ThenTheMessageSaysNothingOfTheStops', async () => {
    server.use(http.get(paths.register, () => problem(500, 'UNEXPECTED_ERROR')))
    renderApp({ path: PLAN_PATH })

    await messageHeaded('Something went wrong.')
    expect(screen.queryByText(/the map shows no stops/)).toBeNull()
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
  })

  test('GivenAPlanWithNoStop_WhenTheMapLoads_ThenNoOrderIsRead', async () => {
    core.routes = [routeServing(1, 'v1', [])]
    // A route nobody drives answers an empty line.
    core.shapes = {}
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(core.countRequests('GET', shapePath('route 1'))).toBe(1))
    expect(linesDrawn()).toEqual([])
    expect(core.countRequests('GET', paths.orders)).toBe(0)
    // An empty line is no failure.
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenOneShapeFails_WhenTheMapLoads_ThenTheOtherLineDrawsAndAMessageSaysWhy', async () => {
    core.shapes = { ...core.shapes, 'route 2': 'unavailable' }
    renderApp({ path: PLAN_PATH })

    const { message, tryAgainButton } = await messageHeaded(ROUTE_2_NOT_DRAWN)
    // The code's own words, with its next step (NFR-144).
    expect(within(message).getByText(/road service could not be reached/)).toBeDefined()
    expect(within(message).getByText(/Try again in a minute/)).toBeDefined()
    // Beside the map, never over it: there it would hide the legend, stops and the zoom buttons.
    expect(panel().contains(message)).toBe(true)
    expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1'])
    // Its stops still show, from the plan and the orders.
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    // A stop no road reaches answers so every time, so nothing asks again by itself.
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })

    core.shapes = { ...core.shapes, 'route 2': LINE_2 }
    await userEvent.click(tryAgainButton())

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(screen.queryByText(ROUTE_2_NOT_DRAWN)).toBeNull()
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 2 })
  })

  test('GivenSomeShapesFail_WhenTheMapLoads_ThenTheMessageNamesEachOfTheirRoutes', async () => {
    core.routes = [...core.routes, routeServing(7, 'v1', ['a'])]
    core.shapes = { ...core.shapes, 'route 2': 'unavailable', 'route 7': 'unavailable' }
    renderApp({ path: PLAN_PATH })

    await messageHeaded('Not drawn on the map: routes 2, 7.')
    expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1'])
  })

  test('GivenEveryDrivenRoutesShapeFails_WhenTheMapLoads_ThenTheMessageSaysNoRouteIsDrawn', async () => {
    // Nobody drives route 7, so its empty line draws nothing and is no failure.
    core.routes = [...core.routes, routeServing(7, 'v1', [])]
    core.shapes = { 'route 1': 'unavailable', 'route 2': 'unavailable' }
    renderApp({ path: PLAN_PATH })

    await messageHeaded('No route is drawn on the map.')
    expect(linesDrawn()).toEqual([])
  })

  test('GivenTwoShapesThatFailed_WhenTriedAgain_ThenEachIsReadAgainUnderOneMessageUntilBothDraw', async () => {
    core.shapes = { 'route 1': 'unavailable', 'route 2': 'unavailable' }
    renderApp({ path: PLAN_PATH })
    const first = await messageHeaded('No route is drawn on the map.')

    await userEvent.click(first.tryAgainButton())
    await waitFor(() => expect(countShapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 }))
    const second = await messageHeaded('No route is drawn on the map.')
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    core.shapes = { 'route 1': LINE_1, 'route 2': LINE_2 }
    await userEvent.click(second.tryAgainButton())
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(countShapeReads(core)).toEqual({ 'route 1': 3, 'route 2': 3 })
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test.each<[string, () => Response, string]>([
    ['no answer', () => HttpResponse.error(), 'The server could not be reached.'],
    [
      'a page from something in front of the core',
      () => HttpResponse.html('<p>Sign in to the network</p>'),
      'Something went wrong.',
    ],
  ])(
    'Given %s_WhenAShapeIsRead_ThenTheOtherLineDrawsAndTryAgainDrawsIt',
    async (_failure, answer, why) => {
      let failing = true
      server.use(http.get(shapePath('route 2'), () => (failing ? answer() : undefined)))
      renderApp({ path: PLAN_PATH })

      const { message, tryAgainButton } = await messageHeaded(ROUTE_2_NOT_DRAWN)
      expect(within(message).getByText(why)).toBeDefined()
      expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1'])

      failing = false
      await userEvent.click(tryAgainButton())
      await waitFor(() => expect(linesDrawn()).toHaveLength(2))
      expect(screen.queryByRole('alert')).toBeNull()
    },
  )

  test('GivenAShapeThatFailed_WhenTryAgainFailsToo_ThenTheFocusStaysInThePanel', async () => {
    core.shapes = { ...core.shapes, 'route 2': 'unavailable' }
    renderApp({ path: PLAN_PATH })
    const { tryAgainButton } = await messageHeaded(ROUTE_2_NOT_DRAWN)
    let failAgain = () => {}
    const released = new Promise<void>((resolve) => {
      failAgain = resolve
    })
    server.use(
      http.get(shapePath('route 2'), async () => {
        await released
        return problem(503, 'ROAD_NETWORK_UNAVAILABLE')
      }),
    )

    await userEvent.click(tryAgainButton())

    // The message goes while the shape is read, and its button with it.
    await waitFor(() => expect(screen.queryByText(ROUTE_2_NOT_DRAWN)).toBeNull())
    await waitFor(() => expect(document.activeElement).toBe(panel()))
    failAgain()
    await messageHeaded(ROUTE_2_NOT_DRAWN)
    expect(document.activeElement).toBe(panel())
  })

  test('GivenThePlanShown_WhenAnotherLanguageDrawsANewMap_ThenThePlanIsNotReadAgain', async () => {
    const { queryClient } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    // A map's contents mount once MapLibre has loaded, often after the panel has read the plan.
    await userEvent.click(screen.getByText('עב'))
    await screen.findByRole('region', { name: 'מפה' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    expect(core.countRequests('GET', paths.plans)).toBe(1)
    expect(core.countRequests('GET', paths.plan)).toBe(1)
  })

  test('GivenAShapeNoRoadReaches_WhenTheUserReturnsToTheTabOrChangesTheLanguage_ThenItIsNotReadAgain', async () => {
    core.shapes = { ...core.shapes, 'route 2': 'unavailable' }
    const { queryClient } = renderApp({ path: PLAN_PATH })
    await messageHeaded(ROUTE_2_NOT_DRAWN)
    // The map reads the orders too, once or twice in all: that depends on when it mounts.
    await waitFor(() => expect(linesDrawn()).toHaveLength(1))
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    const orderReads = core.countRequests('GET', paths.orders)

    onTestFinished(() => focusManager.setFocused(undefined))
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    // The orders are read again on a return, so a read of the shape would have been sent by then too.
    await waitFor(() => expect(core.countRequests('GET', paths.orders)).toBeGreaterThan(orderReads))
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })

    // Another language draws a new map.
    await userEvent.click(screen.getByText('עב'))
    await screen.findByRole('region', { name: 'מפה' })
    await waitFor(() => expect(linesDrawn()).toHaveLength(1))
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
  })

  test('GivenANewSolve_WhenThePlanVersionChanges_ThenTheShapesAreFetchedAgain', async () => {
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    })
    vi.setSystemTime(TEST_NOW)
    onTestFinished(() => void vi.useRealTimers())
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await userEvent.click(screen.getByRole('button', { name: 'Plan routes again' }))
    await waitFor(() => expect(core.status?.kind).toBe('SOLVING'))
    // The last solve's routes are on their way out.
    await waitFor(() => expect(routesInTestHook()).toBeUndefined())
    core.shapes = { 'route 1': LINE_2, 'route 2': LINE_1 }
    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = succeeded()
    await act(() => vi.advanceTimersByTimeAsync(SOLVE_READ_INTERVAL_MS))

    await waitFor(() =>
      expect(linesDrawn().map(({ points }) => points)).toEqual([
        toLongitudeLatitudePairs(LINE_2),
        toLongitudeLatitudePairs(LINE_1),
      ]),
    )
    expect(countShapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 })
  })

  test('GivenTheSamePlanVersion_WhenTheMapRemounts_ThenNoShapeIsFetchedAgain', async () => {
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await act(() => router.navigate({ to: '/fleet/depots' }))
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
  })

  test('GivenALocationPlacedSince_WhenThePlanIsShownAgain_ThenTheShapesAreFetchedAgain', async () => {
    // A corrected location changes a line, though the plan's version stays the same (#228).
    answerFlaggedListReads([ROUGH], [])
    answerPlacings(locationStored('"2"'))
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await placeRoughAtEntrance(router)
    await screen.findByText('The location is saved.')
    const moved = [...LINE_2, { latitude: 31.27, longitude: 34.82 }]
    core.shapes = { ...core.shapes, 'route 2': moved }
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() =>
      expect(linesDrawn().map(({ points }) => points)).toEqual([
        toLongitudeLatitudePairs(LINE_1),
        toLongitudeLatitudePairs(moved),
      ]),
    )
    expect(countShapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 })
  })

  test('GivenAPlacingWhoseAnswerWasLost_WhenThePlanIsShownAgain_ThenTheShapesAreFetchedAgain', async () => {
    // The core may have stored it all the same.
    answerFlaggedListReads([ROUGH], [ROUGH])
    answerPlacings(() => HttpResponse.error())
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await placeRoughAtEntrance(router)
    await screen.findByRole('alert')
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() => expect(countShapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 }))
  })

  test('GivenALineDrawn_WhenItsReadAfterAPlacedLocationFails_ThenTheOldLineGoesAndTheMessageNamesIt', async () => {
    answerFlaggedListReads([ROUGH], [])
    answerPlacings(locationStored('"2"'))
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    await placeRoughAtEntrance(router)
    await screen.findByText('The location is saved.')

    core.shapes = { ...core.shapes, 'route 2': 'unavailable' }
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await messageHeaded(ROUTE_2_NOT_DRAWN)
    // It ran through a place that has changed since.
    await waitFor(() => expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1']))
  })

  test('GivenADepotSavedSince_WhenThePlanIsShownAgain_ThenTheShapesAreFetchedAgain', async () => {
    // Each line starts and ends at the vehicle's depots as they are now.
    server.use(
      http.get(paths.register, () =>
        HttpResponse.json(
          { depots: core.depots, vehicles: core.vehicles },
          { headers: { ETag: '"5"' } },
        ),
      ),
      http.put('/api/v1/fleet/depots/:depotId', () => new HttpResponse(null, { status: 204 })),
    )
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await act(() => router.navigate({ to: '/fleet/depots' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Change Emek Sara' }))
    const latitude = screen.getByRole('textbox', { name: 'Latitude' })
    await userEvent.clear(latitude)
    await userEvent.type(latitude, '31.3')
    await userEvent.click(screen.getByRole('button', { name: 'Save depot' }))
    await screen.findByText('The depot is saved.')
    expect(countShapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() => expect(countShapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 }))
  })

  test('GivenNoPlanForTheDate_WhenTheMapLoads_ThenNoShapeIsRequested', async () => {
    core.status = undefined
    renderApp({ path: PLAN_PATH })

    await screen.findByRole('button', { name: 'Open a plan' })
    await waitFor(() => expect(core.countRequests('GET', paths.plans)).toBeGreaterThan(0))
    expect(countShapeReads(core)).toEqual({ 'route 1': 0, 'route 2': 0 })
    expect(linesDrawn()).toEqual([])
    expect(stopsDrawn()).toEqual([])
  })

  test('GivenTheRoutesDrawn_WhenTheTestHookIsRead_ThenItHoldsOneLinePerRoute', async () => {
    // Nobody drives route 7, so it has no line to list.
    core.routes = [...core.routes, routeServing(7, 'v1', [])]
    const { router, queryClient } = renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(core.countRequests('GET', shapePath('route 7'))).toBe(1))
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    await waitFor(() =>
      expect(routesInTestHook()).toEqual([
        { routeId: 'route 1', index: 1, points: LINE_1.length },
        { routeId: 'route 2', index: 2, points: LINE_2.length },
      ]),
    )

    await act(() => router.navigate({ to: '/fleet/depots' }))
    await waitFor(() => expect(routesInTestHook()).toBeUndefined())
  })
})
