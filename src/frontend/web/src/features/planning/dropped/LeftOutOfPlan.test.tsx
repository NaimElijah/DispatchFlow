import type { components } from '@dispatchflow/api-client'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { beforeEach, describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  refusal,
  startPlanningCore,
  succeeded,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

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

  test('GivenTheOrdersAreStillOnTheirWay_WhenShown_ThenTheCardsWaitRatherThanSayNoOrderWasFound', async () => {
    let answer = () => {}
    const answered = new Promise<void>((resolve) => {
      answer = resolve
    })
    server.use(
      http.get(paths.orders, async () => {
        await answered
        return HttpResponse.json({ date: PLAN_DATE, orders: core.orders })
      }),
    )
    renderApp({ path: PLAN_PATH })

    const part = await screen.findByRole('region', { name: 'Dropped orders' })
    expect(within(part).getByLabelText('Loading the orders')).toBeDefined()
    expect(within(part).queryByRole('listitem')).toBeNull()
    answer()

    expect((await cardsIn('Dropped orders'))[0]).toContain('BS-1047')
    expect(screen.queryByLabelText('Loading the orders')).toBeNull()
  })

  test('GivenNoDrops_WhenShown_ThenItSaysEveryOrderIsServedAndReadsNoOrder', async () => {
    core.dropped = []
    renderApp({ path: PLAN_PATH })

    const part = await screen.findByRole('region', { name: 'Dropped orders' })
    expect(within(part).getByText('Every order in this plan is served.')).toBeDefined()
    expect(within(part).getByText('0')).toBeDefined()
    expect(screen.queryByRole('region', { name: 'Vehicles left out' })).toBeNull()
    // Orders are personal data: the screen doesn't read what it has no use for.
    expect(core.count('GET', paths.orders)).toBe(0)
    expect(core.count('GET', paths.register)).toBe(0)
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
      'A vehicle whose details could not be foundThe solve left this vehicle out.',
    ])
    expect(screen.getByText('V2').tagName).toBe('BDI')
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
    ['draft', { kind: 'DRAFT' }],
    ['abandoned', { kind: 'ABANDONED' }],
  ] as const)('GivenAPlanThatIs %s_WhenShown_ThenNothingIsSaidOfItsDrops', async (word, status) => {
    core.status = status
    core.dropped = []
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByText(new RegExp(`Plan status: ${word}`))).toBeDefined()
    expect(screen.queryByRole('region', { name: 'Dropped orders' })).toBeNull()
  })

  test.each([
    ['published', { kind: 'PUBLISHED' }],
    ['completed', { kind: 'COMPLETED' }],
  ] as const)('GivenAPlanThatIs %s_WhenShown_ThenItsDropsStillShow', async (_, status) => {
    core.status = status
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain('BS-1047')
  })

  test('GivenTheRegisterCannotBeRead_WhenShown_ThenTheCauseStillShowsAndTheReadCanBeTriedAgain', async () => {
    const user = userEvent.setup()
    core.excluded = [{ vehicleId: VEHICLE_ID, cause: 'NO_DRIVER' }]
    core.vehicles = [vehicleNamed(VEHICLE_ID, 'V2')]
    server.use(http.get(paths.register, () => refusal(500, 'INTERNAL'), { once: true }))
    renderApp({ path: PLAN_PATH })

    expect(await cardsIn('Vehicles left out')).toEqual([
      'A vehicle whose details could not be foundIt was left without a driver before it made a stop.',
    ])
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('V2')).toBeDefined()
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

    await user.click(screen.getByRole('button', { name: 'Solve' }))

    expect(await screen.findByText('BS-1061')).toBeDefined()
    expect(screen.queryByText('BS-1047')).toBeNull()
  })

  test('GivenTheOrdersCannotBeRead_WhenShown_ThenTheReasonsStillShowAndTheReadCanBeTriedAgain', async () => {
    const user = userEvent.setup()
    server.use(http.get(paths.orders, () => refusal(500, 'INTERNAL'), { once: true }))
    renderApp({ path: PLAN_PATH })

    expect((await cardsIn('Dropped orders'))[0]).toContain('Capacity: 450 kg')
    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('BS-1047')).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenAPlanSolvedAgain_WhenItIsReady_ThenTheNewDropsShowUnderTheirOwnOrders', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('BS-1047')).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Solve' }))
    await waitFor(() => expect(screen.queryByRole('region', { name: 'Dropped orders' })).toBeNull())
    // An order placed since the list was read is dropped in place of the first.
    const placedSince = '0193a5b0-0000-7000-8000-000000001060'
    core.orders = [...core.orders, orderOnDate(placedSince, { reference: 'BS-1060' })]
    core.dropped = [dropOf(placedSince, { kind: 'DISPLACED' })]
    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = succeeded()

    expect(await screen.findByText('BS-1060', undefined, { timeout: 5000 })).toBeDefined()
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
