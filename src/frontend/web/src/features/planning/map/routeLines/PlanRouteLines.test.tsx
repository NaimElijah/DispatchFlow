import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import { drawnOnMaps } from '../../../../test/drawnMaps.ts'
import { dragMarkerTo } from '../../../../test/dragMarker.ts'
import {
  answering,
  answeringPlacings,
  ENTRANCE,
  giveThemeColours,
  locationPath,
  ROUGH,
  stored,
} from '../../../../test/flaggedCore.ts'
import {
  depotNamed,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  refusal,
  routeServing,
  shapePath,
  startPlanningCore,
  stopOf,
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
function lastData<P, C>(id: string): Feature<P, C>[] | undefined {
  const source = drawnOnMaps.sources.findLast((drawn) => drawn.id === id) as
    { data: { features: Feature<P, C>[] } } | undefined
  return source?.data.features
}

/** The route lines on the map now: each one's ID, index, label and points, longitude first. */
function linesDrawn() {
  return (
    lastData<{ routeId: string; index: number; label: string }, number[][]>('route-lines') ?? []
  ).map(({ properties, geometry }) => ({ ...properties, points: geometry.coordinates }))
}

/** The stops on the map now: each one's ID, route, number and place, longitude first. */
function stopsDrawn() {
  return (
    lastData<{ stopId: string; routeId: string; index: number; sequence: number }, number[]>(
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
function lonLat(line: readonly { latitude: number; longitude: number }[]): number[][] {
  return line.map(({ latitude, longitude }) => [longitude, latitude])
}

/** How many times the map asked for each route's shape. */
function shapeReads(core: PlanningCore) {
  return {
    'route 1': core.count('GET', shapePath('route 1')),
    'route 2': core.count('GET', shapePath('route 2')),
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
  return { message, tryAgain: () => within(message).getByRole('button', { name: 'Try again' }) }
}

/** The headline of the message the map shows for a shape it couldn't read. */
const ROUTES_NOT_DRAWN = 'Some routes are not drawn on the map.'

/** What the routes' test hook holds now, as #259's browser script reads it. */
function hookedRoutes(): readonly DrawnRoute[] | undefined {
  return (window as unknown as Record<string, readonly DrawnRoute[] | undefined>)[DRAWN_ROUTES_HOOK]
}

describe('the plan’s route lines', () => {
  let core: PlanningCore
  beforeEach(() => {
    giveThemeColours()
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
      { routeId: 'route 1', index: 1, label: '1', points: lonLat(LINE_1) },
      { routeId: 'route 2', index: 2, label: '2', points: lonLat(LINE_2) },
    ])
    expect(shapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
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
    // Beneath the dropped orders' signs, so they stay on top.
    expect(
      drawnOnMaps.layers
        .filter(({ id }) => Object.values(ROUTE_LAYERS).includes(id as never))
        .every(({ beforeId }) => beforeId === undefined || beforeId === DROPPED_ORDERS_RING),
    ).toBe(true)
  })

  test('GivenAPlanAndTheDatesOrders_WhenTheMapLoads_ThenEachStopCarriesItsLocationAndPlannedArrival', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    expect(stopsDrawn()).toEqual([
      { stopId: stopOf('a'), routeId: 'route 1', index: 1, sequence: 1, at: [34.79, 31.26] },
      { stopId: stopOf('b'), routeId: 'route 1', index: 1, sequence: 2, at: [34.77, 31.25] },
      { stopId: stopOf('c'), routeId: 'route 2', index: 2, sequence: 1, at: [34.8, 31.24] },
    ])
    clickStop(stopOf('b'))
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
    clickStop(stopOf('c'))
    const popup = await stopPopup('Stop 1')
    expect(within(popup).getByText('08:05').getAttribute('datetime')).toBe(
      '2026-11-26T06:05:00.000Z',
    )
  })

  test('GivenAStopClickedOnTheMap_WhenTheStoreIsRead_ThenItHoldsThatStop', async () => {
    renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))

    clickStop(stopOf('c'))

    expect(usePlanSelection.getState().stopId).toBe(stopOf('c'))
    // Closing the popup keeps its route chosen, so the stop table stays open.
    await userEvent.click(await screen.findByRole('button', { name: 'Close popup' }))
    expect(usePlanSelection.getState()).toMatchObject({ routeId: 'route 2', stopId: undefined })
  })

  test('GivenAStopWhoseOrderHasNoLocation_WhenTheMapLoads_ThenItIsLeftOffTheMap', async () => {
    core.orders = [core.orders[0], orderOnDate('b'), core.orders[2]]
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(stopsDrawn()).toHaveLength(2))
    expect(stopsDrawn().map(({ stopId, sequence }) => [stopId, sequence])).toEqual([
      [stopOf('a'), 1],
      [stopOf('c'), 1],
    ])
  })

  test('GivenTheOrdersReadFails_WhenTheMapLoads_ThenTheLinesStillDrawAndTheScreensOneMessageBringsTheStopsBack', async () => {
    let failing = true
    server.use(
      http.get(paths.orders, () => (failing ? refusal(500, 'UNEXPECTED_ERROR') : undefined)),
    )
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(stopsDrawn()).toEqual([])
    // The screen says so once, for every read beside the plan, and the map adds no second message.
    expect(await screen.findAllByRole('alert')).toHaveLength(1)
    expect(screen.queryByText(ROUTES_NOT_DRAWN)).toBeNull()

    failing = false
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
  })

  test('GivenAPlanWithNoStop_WhenTheMapLoads_ThenNoOrderIsRead', async () => {
    core.routes = [routeServing(1, 'v1', [])]
    // A route nobody drives answers an empty line.
    core.shapes = {}
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(core.count('GET', shapePath('route 1'))).toBe(1))
    expect(linesDrawn()).toEqual([])
    expect(core.count('GET', paths.orders)).toBe(0)
  })

  test('GivenOneShapeFails_WhenTheMapLoads_ThenTheOtherLineDrawsAndAMessageSaysWhy', async () => {
    core.shapes = { ...core.shapes, 'route 2': 'unavailable' }
    renderApp({ path: PLAN_PATH })

    const { message, tryAgain } = await messageHeaded(ROUTES_NOT_DRAWN)
    // The code's own words, with its next step (NFR-144).
    expect(within(message).getByText(/road network could not be reached/)).toBeDefined()
    expect(linesDrawn().map(({ routeId }) => routeId)).toEqual(['route 1'])
    // Its stops still show, from the plan and the orders.
    await waitFor(() => expect(stopsDrawn()).toHaveLength(3))
    // A stop no road reaches answers so every time, so nothing asks again by itself.
    expect(shapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })

    core.shapes = { ...core.shapes, 'route 2': LINE_2 }
    await userEvent.click(tryAgain())

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(screen.queryByText(ROUTES_NOT_DRAWN)).toBeNull()
    expect(shapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 2 })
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
    core.shapes = { 'route 1': LINE_2, 'route 2': LINE_1 }
    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = succeeded()
    await act(() => vi.advanceTimersByTimeAsync(SOLVE_READ_INTERVAL_MS))

    await waitFor(() =>
      expect(linesDrawn().map(({ points }) => points)).toEqual([lonLat(LINE_2), lonLat(LINE_1)]),
    )
    expect(shapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 })
  })

  test('GivenTheSamePlanVersion_WhenTheMapRemounts_ThenNoShapeIsFetchedAgain', async () => {
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await act(() => router.navigate({ to: '/fleet/depots' }))
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() => expect(linesDrawn()).toHaveLength(2))
    expect(shapeReads(core)).toEqual({ 'route 1': 1, 'route 2': 1 })
  })

  test('GivenALocationPlacedSince_WhenThePlanIsShownAgain_ThenTheShapesAreFetchedAgain', async () => {
    // A corrected location changes a line, though the plan's version stays the same (#228).
    answering([ROUGH], [])
    answeringPlacings(stored('"2"'))
    const { router } = renderApp({ path: PLAN_PATH })
    await waitFor(() => expect(linesDrawn()).toHaveLength(2))

    await act(() => router.navigate({ to: locationPath(ROUGH) }))
    await screen.findByRole('img', { name: 'Location of Dana Levi' })
    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    await screen.findByText('The location is saved.')
    await act(() => router.navigate({ to: '/plans/$date', params: { date: DATE } }))

    await waitFor(() => expect(shapeReads(core)).toEqual({ 'route 1': 2, 'route 2': 2 }))
  })

  test('GivenNoPlanForTheDate_WhenTheMapLoads_ThenNoShapeIsRequested', async () => {
    core.status = undefined
    renderApp({ path: PLAN_PATH })

    await screen.findByRole('button', { name: 'Open a plan' })
    await waitFor(() => expect(core.count('GET', paths.plans)).toBeGreaterThan(0))
    expect(shapeReads(core)).toEqual({ 'route 1': 0, 'route 2': 0 })
    expect(linesDrawn()).toEqual([])
    expect(stopsDrawn()).toEqual([])
  })

  test('GivenTheRoutesDrawn_WhenTheTestHookIsRead_ThenItHoldsOneLinePerRoute', async () => {
    renderApp({ path: PLAN_PATH })

    await waitFor(() => expect(hookedRoutes()).toHaveLength(2))
    expect(hookedRoutes()).toEqual([
      { routeId: 'route 1', index: 1, points: LINE_1.length },
      { routeId: 'route 2', index: 2, points: LINE_2.length },
    ])
  })
})
