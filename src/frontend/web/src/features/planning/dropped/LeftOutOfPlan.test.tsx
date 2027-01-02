import type { components } from '@dispatchflow/api-client'
import { focusManager } from '@tanstack/react-query'
import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  holdTheAnswerOf,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  planStatus,
  problem,
  startPlanningCore,
  succeeded,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { SOLVE_READ_INTERVAL_MS } from '../planQueries.ts'

type DropReason = components['schemas']['DropReason']

const ORDER_ID = '0193a5b0-0000-7000-8000-000000001047'
const OTHER_ORDER_ID = '0193a5b0-0000-7000-8000-000000001048'
const VEHICLE_ID = '0193a5b0-0000-7000-8000-0000000000f2'

const TOO_HEAVY: DropReason = {
  kind: 'CAPACITY',
  weight: 450,
  volume: 900,
  largestWeightCapacity: 400,
  largestVolumeCapacity: 2000,
}

function dropOf(orderId: string, reason: DropReason) {
  return { orderId, attempt: 1, reason }
}

/** The text a user reads in each card of a named part of the page. */
async function cardsIn(name: string): Promise<string[]> {
  const cards = within(await screen.findByRole('region', { name })).findAllByRole('listitem')
  // Intl puts a no-break space between a number and its unit.
  return (await cards).map((card) => card.textContent.replaceAll('\u00a0', ' '))
}

describe('what a plan leaves out', () => {
  let core: PlanningCore
  beforeEach(() => {
    core = startPlanningCore({ kind: 'READY' })
    core.dropped = [dropOf(ORDER_ID, TOO_HEAVY)]
    core.orders = [
      orderOnDate(OTHER_ORDER_ID, { reference: 'BS-1048', address: 'Mendele 4, Be’er Sheva' }),
      orderOnDate(ORDER_ID, { reference: 'BS-1047', address: 'Ha-Atzmaut 46, Be’er Sheva' }),
    ]
  })

  test('GivenACapacityDrop_WhenShown_ThenItGivesTheOrderItsWeightAndTheLargestCapacity', async () => {
    renderApp({ path: PLAN_PATH })

    expect(await cardsIn('Dropped orders')).toEqual([
      'BS-1047 Ha-Atzmaut 46, Be’er ShevaCapacity: 450 kg; the largest vehicle holds 400 kg',
    ])
    // Neither the heading's count nor the orders that are served are cards.
    const part = screen.getByRole('region', { name: 'Dropped orders' })
    expect(within(part).getByText('1')).toBeDefined()
    expect(within(part).queryByText('BS-1048')).toBeNull()
  })

  test('GivenATimeWindowDrop_WhenShown_ThenItGivesTheWindowEndAndTheEarliestArrival', async () => {
    core.dropped = [
      dropOf(ORDER_ID, {
        kind: 'TIME_WINDOW',
        windowEnd: '2026-11-26T07:00:00Z',
        earliestArrival: '2026-11-26T22:20:00Z',
      }),
    ]
    renderApp({ path: PLAN_PATH })

    // The screen's own delivery date decides that the arrival is on another day.
    expect((await cardsIn('Dropped orders'))[0]).toContain(
      'it ends at 09:00; the earliest arrival is at 00:20 on 27/11/2026',
    )
  })

  test('GivenADroppedOrder_WhenShown_ThenItsReferenceAndAddressNameItEachInItsOwnDirection', async () => {
    renderApp({ path: PLAN_PATH })

    expect((await screen.findByText('BS-1047')).tagName).toBe('BDI')
    expect(screen.getByText('Ha-Atzmaut 46, Be’er Sheva').tagName).toBe('BDI')
  })

  test('GivenADroppedOrderWithNoReference_WhenShown_ThenItsAddressNamesIt', async () => {
    core.orders = [orderOnDate(ORDER_ID, { address: 'Ha-Atzmaut 46, Be’er Sheva' })]
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toMatch(/^Ha-Atzmaut 46, Be’er ShevaCapacity:/)
  })

  test('GivenADroppedOrderTheDateNoLongerHas_WhenShown_ThenItsReasonStillShows', async () => {
    core.orders = []
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toMatch(
      /^An order whose details could not be foundCapacity:/,
    )
  })

  test('GivenTheOrdersAreStillOnTheirWay_WhenShown_ThenTheReasonsShowAtOnceAndTheNamesFollow', async () => {
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    renderApp({ path: PLAN_PATH })

    // Never "could not be found" of an order that nobody has looked for yet.
    expect(await cardsIn('Dropped orders')).toEqual([
      'Loading its details…Capacity: 450 kg; the largest vehicle holds 400 kg',
    ])
    answer()

    expect(await screen.findByText('BS-1047')).toBeDefined()
    expect(screen.queryByText('Loading its details…')).toBeNull()
  })

  test('GivenTheRegisterIsStillOnItsWay_WhenShown_ThenTheCausesShowAtOnceAndTheNamesFollow', async () => {
    core.dropped = []
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_DRIVER' }]
    const answer = holdTheAnswerOf(paths.register, () => ({
      depots: [],
      vehicles: [vehicleNamed(VEHICLE_ID, 'V2')],
    }))
    renderApp({ path: PLAN_PATH })

    expect(await cardsIn('Vehicles left out')).toEqual([
      'Loading its details…It was left without a driver before it made a stop.',
    ])
    answer()

    expect(await screen.findByText('V2')).toBeDefined()
  })

  // The orders are read again as the browser's tab comes back. One drop's order isn't among the
  // date's orders, so it stays unnamed meanwhile.
  test('GivenAnOrderThatCannotBeNamed_WhenTheOrdersAreReadAgain_ThenEveryReasonStays', async () => {
    core.dropped = [
      dropOf(ORDER_ID, TOO_HEAVY),
      dropOf('an-order-of-no-date', { kind: 'DISPLACED' }),
    ]
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('An order whose details could not be found')).toBeDefined()
    const before = await cardsIn('Dropped orders')
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))

    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    onTestFinished(() => focusManager.setFocused(undefined))

    await waitFor(() => expect(answer.wasAsked()).toBe(true))
    expect(await cardsIn('Dropped orders')).toEqual(before)
    answer()
  })

  test('GivenNoDrops_WhenShown_ThenItSaysEveryOrderIsServedAndReadsNoOrder', async () => {
    core.dropped = []
    renderApp({ path: PLAN_PATH })

    const part = await screen.findByRole('region', { name: 'Dropped orders' })
    expect(within(part).getByText('Every order in this plan is served.')).toBeDefined()
    expect(within(part).getByText('0')).toBeDefined()
    expect(screen.queryByRole('region', { name: 'Vehicles left out' })).toBeNull()
    // Orders are personal data: the screen doesn't read what it has no use for.
    expect(core.countRequests('GET', paths.orders)).toBe(0)
    expect(core.countRequests('GET', paths.register)).toBe(0)
  })

  // Drivers are personal data too, and only a route has one to name.
  test('GivenAPlanWithNoRoute_WhenItsDropsAndExcludedVehiclesShow_ThenNoDriverIsRead', async () => {
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_DRIVER' }]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    renderApp({ path: PLAN_PATH })
    await screen.findByText('BS-1047')
    await screen.findByText('V2')

    expect(core.countRequests('GET', paths.drivers)).toBe(0)
  })

  test('GivenAnExcludedVehicle_WhenShown_ThenItsNameAndItsCauseShow', async () => {
    core.excluded = [
      { vehicleId: VEHICLE_ID, cause: 'DEPOT_WITHOUT_LOCATION' },
      { vehicleId: '0193a5b0-0000-7000-8000-0000000000f9', cause: 'A_CAUSE_OF_A_LATER_RELEASE' },
    ]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    renderApp({ path: PLAN_PATH })

    expect(await cardsIn('Vehicles left out')).toEqual([
      'V2Its start or end depot has no location.',
      'A vehicle whose details could not be foundIt was left out when the routes were planned.',
    ])
    expect(screen.getByText('V2').tagName).toBe('BDI')
    // Beside its heading, the count of its own cards, not of the one dropped order's.
    const part = screen.getByRole('region', { name: 'Vehicles left out' })
    expect(within(part).getByText('2')).toBeDefined()
  })

  test('GivenANoVehicleAvailableDrop_WhenShown_ThenItPointsToTheExcludedVehicles', async () => {
    core.dropped = [dropOf(ORDER_ID, { kind: 'NO_VEHICLE_AVAILABLE' })]
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'DEPOT_WITHOUT_LOCATION' }]
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain('see the vehicles left out below')
    const dropped = screen.getByRole('region', { name: 'Dropped orders' })
    const excluded = screen.getByRole('region', { name: 'Vehicles left out' })
    expect(dropped.compareDocumentPosition(excluded)).toBe(Node.DOCUMENT_POSITION_FOLLOWING)
  })

  test('GivenANoVehicleAvailableDropAndNoExcludedVehicle_WhenShown_ThenItPointsToNoList', async () => {
    core.dropped = [dropOf(ORDER_ID, { kind: 'NO_VEHICLE_AVAILABLE' })]
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toMatch(
      /no vehicle can drive a route on this date$/,
    )
    expect(screen.queryByRole('region', { name: 'Vehicles left out' })).toBeNull()
  })

  test('GivenAnOrderPinnedToAVehicle_WhenShown_ThenTheRegisterNamesTheVehicle', async () => {
    core.dropped = [
      dropOf(ORDER_ID, {
        kind: 'PIN_NOT_HONOURED',
        pin: { kind: 'TO_VEHICLE', vehicleId: VEHICLE_ID },
        targetOut: true,
      }),
    ]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain(
      'the vehicle it is pinned to (V2) drives no route in this plan',
    )
  })

  test.each([
    ['Draft', { kind: 'DRAFT' }],
    ['Abandoned, never published', { kind: 'ABANDONED' }],
  ] as const)(
    'GivenAPlanNeverSolvedThatIs %s_WhenShown_ThenNothingIsSaidOfItsDrops',
    async (state, status) => {
      core.status = status
      core.dropped = []
      renderApp({ path: PLAN_PATH })

      expect(await screen.findByText(planStatus(state))).toBeDefined()
      expect(screen.queryByRole('region', { name: 'Dropped orders' })).toBeNull()
    },
  )

  test.each([
    ['published', { kind: 'PUBLISHED' }],
    ['completed', { kind: 'COMPLETED' }],
    ['abandoned after its solve', { kind: 'ABANDONED' }],
  ] as const)('GivenAPlanThatIs %s_WhenShown_ThenItsDropsStillShow', async (_, status) => {
    core.status = status
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain('BS-1047')
  })

  test('GivenTheRegisterCannotBeRead_WhenShown_ThenTheCauseStillShowsAndTheReadCanBeTriedAgain', async () => {
    const user = userEvent.setup()
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_DRIVER' }]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    server.use(http.get(paths.register, () => problem(500, 'INTERNAL'), { once: true }))
    renderApp({ path: PLAN_PATH })

    expect(await cardsIn('Vehicles left out')).toEqual([
      'A vehicle whose details could not be foundIt was left without a driver before it made a stop.',
    ])
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('V2')).toBeDefined()
  })

  // Placed since the orders were read, so it is on its way, and not yet one nobody knows.
  test('GivenANewVersionThatDropsANewOrder_WhenItsOrdersAreOnTheirWay_ThenItIsNotCalledUnknown', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('BS-1047')).toBeDefined()
    const placedSince = '0193a5b0-0000-7000-8000-000000001062'
    core.orders = [...core.orders, orderOnDate(placedSince, { reference: 'BS-1062' })]
    core.dropped = [dropOf(placedSince, { kind: 'DISPLACED' })]
    core.version += 1
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))

    await user.click(screen.getByRole('button', { name: 'Plan routes again' }))

    expect(await screen.findByText('Loading its details…')).toBeDefined()
    expect(screen.queryByText('An order whose details could not be found')).toBeNull()
    answer()
    expect(await screen.findByText('BS-1062')).toBeDefined()
  })

  // The screen never sees that plan solving: it learns of it when its own request is refused.
  test('GivenAPlanAnotherDispatcherSolvedSince_WhenItIsReadAgain_ThenItsNewDropsAreNamedToo', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('BS-1047')).toBeDefined()
    const placedSince = '0193a5b0-0000-7000-8000-000000001061'
    core.orders = [...core.orders, orderOnDate(placedSince, { reference: 'BS-1061' })]
    core.dropped = [dropOf(placedSince, { kind: 'DISPLACED' })]
    core.version += 1

    await user.click(screen.getByRole('button', { name: 'Plan routes again' }))

    expect(await screen.findByText('BS-1061')).toBeDefined()
    expect(screen.queryByText('BS-1047')).toBeNull()
  })

  test('GivenTheOrdersCannotBeRead_WhenShown_ThenTheReasonsStillShowAndTheReadCanBeTriedAgain', async () => {
    const user = userEvent.setup()
    server.use(http.get(paths.orders, () => problem(500, 'INTERNAL'), { once: true }))
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain('Capacity: 450 kg')
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    // The reasons never leave while the read runs again, and the pressed button takes no focus away.
    await waitFor(() => expect(answer.wasAsked()).toBe(true))
    expect((await cardsIn('Dropped orders'))[0]).toContain('Capacity: 450 kg')
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Plan details' }))
    answer()

    expect(await screen.findByText('BS-1047')).toBeDefined()
  })

  test('GivenNeitherReadSucceeds_WhenTriedAgain_ThenTheOrdersAndTheVehiclesAreBothNamed', async () => {
    const user = userEvent.setup()
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_DRIVER' }]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    for (const path of [paths.orders, paths.register]) {
      server.use(http.get(path, () => problem(500, 'INTERNAL'), { once: true }))
    }
    renderApp({ path: PLAN_PATH })
    await waitFor(() =>
      expect(screen.getAllByText(/whose details could not be found/)).toHaveLength(2),
    )

    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('BS-1047')).toBeDefined()
    expect(await screen.findByText('V2')).toBeDefined()
  })

  test('GivenAPlanSolvedAgain_WhenItIsReady_ThenTheNewDropsShowUnderTheirOwnOrders', async () => {
    // As in RunningSolve.test.tsx: the clock runs on by itself, and moves on by whole intervals.
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    })
    vi.setSystemTime(TEST_NOW)
    onTestFinished(() => void vi.useRealTimers())
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('BS-1047')).toBeDefined()

    fireEvent.click(screen.getByRole('button', { name: 'Plan routes again' }))
    await waitFor(() => expect(screen.queryByRole('region', { name: 'Dropped orders' })).toBeNull())
    // An order placed since the list was read is dropped in place of the first.
    const placedSince = '0193a5b0-0000-7000-8000-000000001060'
    core.orders = [...core.orders, orderOnDate(placedSince, { reference: 'BS-1060' })]
    core.dropped = [dropOf(placedSince, { kind: 'DISPLACED' })]
    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = succeeded()
    await act(() => vi.advanceTimersByTimeAsync(SOLVE_READ_INTERVAL_MS))

    expect(await screen.findByText('BS-1060')).toBeDefined()
    expect(screen.queryByText('BS-1047')).toBeNull()
  })

  test('GivenHebrew_WhenShown_ThenTheHeadingsReasonsAndCausesAreInHebrew', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_ROAD_BETWEEN_DEPOTS' }]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    renderApp({ path: PLAN_PATH })

    const [dropped] = await cardsIn('הזמנות שלא שובצו')
    expect(dropped).toContain('קיבולת:')
    expect(dropped).toContain('BS-1047')
    const [excluded] = await cardsIn('רכבים שנשארו בחוץ')
    expect(excluded).toMatch(/^V2[\u05d0-\u05ea]/)
  })
})
