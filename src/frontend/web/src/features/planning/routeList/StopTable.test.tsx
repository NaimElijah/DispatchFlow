import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  holdTheAnswerOf,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  routeServing,
  startPlanningCore,
  stopIdOf,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { usePlanSelection } from '../selectionStore.ts'
import classes from './StopTable.module.css'
import stylesheet from './StopTable.module.css?inline'

/** The cells of each stop's row, as a user reads them. */
async function rowsOf(table: string): Promise<string[][]> {
  const [, ...rows] = within(await screen.findByRole('table', { name: table })).getAllByRole('row')
  return rows.map((row) =>
    within(row)
      .getAllByRole('cell')
      .map((cell) => cell.textContent),
  )
}

/** Opens the screen, and chooses a route by its card. */
async function openAndChoose(route: string) {
  const user = userEvent.setup()
  renderApp({ path: PLAN_PATH })
  await user.click(await screen.findByRole('button', { name: route }))
  return user
}

/** Records each element that is scrolled into sight from here on. */
function watchScrolling() {
  const scrolled = vi.spyOn(Element.prototype, 'scrollIntoView')
  onTestFinished(() => scrolled.mockRestore())
  return scrolled
}

describe('the stop table', () => {
  let core: PlanningCore
  beforeEach(() => {
    core = startPlanningCore({ kind: 'READY' })
    core.orders = [
      // The date's list is by window, not by route.
      orderOnDate('c', {
        reference: 'BS-1042',
        weight: 35,
        window: { start: '08:00', end: '10:00' },
      }),
      orderOnDate('a', {
        reference: 'BS-1023',
        customerName: 'Dana Peretz',
        address: 'Rothschild 58, Be’er Sheva',
        weight: 12,
        window: { start: '07:00', end: '09:00' },
      }),
      orderOnDate('b', { reference: 'BS-1027', weight: 25.5 }),
      orderOnDate('d', { reference: 'BS-1099', weight: 7 }),
    ]
    core.vehicles = [vehicleNamed('v1', 'Truck 1'), vehicleNamed('v2', 'Truck 2')]
    core.routes = [routeServing(1, 'v1', ['a', 'b', 'c']), routeServing(2, 'v2', ['d'])]
  })

  test('GivenAPlanWithTwoRoutes_WhenShown_ThenEachListsItsStopsInPlannedOrder', async () => {
    const user = await openAndChoose('Route 1 Truck 1')
    await screen.findByText('BS-1023')
    expect((await rowsOf('Stops of route 1')).map(([number, , order]) => [number, order])).toEqual([
      ['1', 'BS-1023'],
      ['2', 'BS-1027'],
      ['3', 'BS-1042'],
    ])

    await user.click(screen.getByRole('button', { name: 'Route 2 Truck 2' }))
    expect((await rowsOf('Stops of route 2')).map(([, , order]) => order)).toEqual(['BS-1099'])
    expect(screen.queryByRole('table', { name: 'Stops of route 1' })).toBeNull()
  })

  test('GivenOrdersFromListOrdersOnDate_WhenShown_ThenEachStopShowsItsReferenceAddressAndWindow', async () => {
    await openAndChoose('Route 1 Truck 1')
    await screen.findByText('BS-1023')

    const table = screen.getByRole('table', { name: 'Stops of route 1' })
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((header) => header.textContent),
    ).toEqual(['#', 'Arrival', 'Order', 'Customer', 'Address', 'Window', 'Kg', 'Load after (kg)'])
    expect((await rowsOf('Stops of route 1'))[0]).toEqual([
      '1',
      '08:05',
      'BS-1023',
      'Dana Peretz',
      'Rothschild 58, Be’er Sheva',
      '07:00–09:00',
      '12',
      '60.5',
    ])
  })

  test('GivenARouteWithThreeStops_WhenShown_ThenLoadAfterFallsByEachStopsWeight', async () => {
    await openAndChoose('Route 1 Truck 1')
    await screen.findByText('BS-1023')

    expect((await rowsOf('Stops of route 1')).map((row) => row.slice(-2))).toEqual([
      ['12', '60.5'],
      ['25.5', '35'],
      ['35', '0'],
    ])
  })

  test('GivenAStopPlannedAt0605Utc_WhenShown_ThenItsArrivalShowsAs0805InWinter', async () => {
    await openAndChoose('Route 1 Truck 1')

    const arrival = await screen.findByText('08:05')
    expect(arrival.tagName).toBe('TIME')
    expect(arrival.getAttribute('datetime')).toBe('2026-11-26T06:05:00.000Z')
  })

  test('GivenAnArrivalPastMidnight_WhenShown_ThenItsDateShowsToo', async () => {
    const stop = { stopId: 's', orderId: 'a', attempt: 1, plannedArrival: '2026-11-26T22:20:00Z' }
    core.routes = [routeServing(1, 'v1', [], { stops: [stop] })]
    await openAndChoose('Route 1 Truck 1')

    expect(await screen.findByText('00:20 on 27/11/2026')).toBeDefined()
  })

  test('GivenAStopTheValidatorHasNotTimed_WhenShown_ThenItSaysSo', async () => {
    core.routes = [
      routeServing(1, 'v1', [], { stops: [{ stopId: 's', orderId: 'a', attempt: 1 }] }),
    ]
    await openAndChoose('Route 1 Truck 1')

    expect((await rowsOf('Stops of route 1'))[0][1]).toBe('Not timed')
  })

  test('GivenAnOrderTheDateNoLongerHas_WhenShown_ThenItsRowSaysSoAndNoLoadIsGuessed', async () => {
    core.orders = core.orders.filter(({ orderId }) => orderId !== 'b')
    await openAndChoose('Route 1 Truck 1')
    await screen.findByText('An order whose details could not be found')

    const rows = await rowsOf('Stops of route 1')
    expect(rows[1].slice(2)).toEqual([
      'An order whose details could not be found',
      '',
      '',
      '',
      '',
      '',
    ])
    expect(rows.map((row) => row.at(-1))).toEqual(['', '', ''])
  })

  test('GivenARow_WhenItIsClickedAnywhere_ThenItsStopIsSelected', async () => {
    const user = await openAndChoose('Route 1 Truck 1')

    await user.click(await screen.findByText('Dana Peretz'))

    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('a'))
    const row = screen.getByRole('button', { name: 'Stop 1' })
    expect(row.getAttribute('aria-pressed')).toBe('true')
    expect(screen.getByRole('button', { name: 'Stop 2' }).getAttribute('aria-pressed')).toBe(
      'false',
    )
  })

  test('GivenARowFocusedByKeyboard_WhenEnterIsPressed_ThenItsStopIsSelected', async () => {
    const user = await openAndChoose('Route 1 Truck 1')

    screen.getByRole('button', { name: 'Stop 2' }).focus()
    await user.keyboard('{Enter}')

    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('b'))
    // The route stays chosen, and the button keeps the focus, for the next arrow or tab.
    expect(
      screen.getByRole('button', { name: 'Route 1 Truck 1' }).getAttribute('aria-pressed'),
    ).toBe('true')
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Stop 2' }))
  })

  test('GivenAStopSelectedElsewhere_WhenTheListRenders_ThenItsRowIsHighlightedAndInSight', async () => {
    const scrolled = watchScrolling()
    await openAndChoose('Route 2 Truck 2')
    await screen.findByRole('table', { name: 'Stops of route 2' })
    scrolled.mockClear()

    // As the map does, for a stop of another route.
    act(() => usePlanSelection.getState().selectStop(stopIdOf('c')))

    const table = await screen.findByRole('table', { name: 'Stops of route 1' })
    const highlighted = within(table)
      .getAllByRole('row')
      .filter((row) => row.getAttribute('aria-current') === 'true')
    expect(highlighted).toHaveLength(1)
    expect(within(highlighted[0]).getByText('3')).toBeDefined()
    await waitFor(() => expect(scrolled.mock.contexts).toEqual(highlighted))
  })

  // Its row is under the pointer or holds the focus. To move it would put another stop under the
  // second press of a double click.
  test('GivenAStop_WhenItIsChosenInTheTable_ThenTheTableDoesNotScroll', async () => {
    const user = await openAndChoose('Route 1 Truck 1')
    const customer = await screen.findByText('Dana Peretz')
    const scrolled = watchScrolling()

    await user.click(customer)
    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('a'))
    await user.click(screen.getByRole('button', { name: 'Stop 2' }))
    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('b'))
    screen.getByRole('button', { name: 'Stop 3' }).focus()
    await user.keyboard('{Enter}')
    expect(usePlanSelection.getState().stopId).toBe(stopIdOf('c'))

    expect(scrolled).not.toHaveBeenCalled()
  })

  test.each([
    { presses: 1, times: 'OnePress' },
    // The second press changes nothing, so it must leave nothing behind for the map's next choice.
    { presses: 2, times: 'TwoPresses' },
  ])(
    'GivenAStopChosenInTheTable_WhenTheMapChoosesAnotherAndThenItAgain_ThenBothAreScrolledToAfter$times',
    async ({ presses }) => {
      const user = await openAndChoose('Route 1 Truck 1')
      const number = await screen.findByRole('button', { name: 'Stop 1' })
      const scrolled = watchScrolling()
      for (let press = 0; press < presses; press++) {
        await user.click(number)
      }

      // As the map does.
      act(() => usePlanSelection.getState().selectStop(stopIdOf('c')))
      act(() => usePlanSelection.getState().selectStop(stopIdOf('a')))

      expect(scrolled.mock.contexts).toEqual([
        screen.getByRole('button', { name: 'Stop 3' }).closest('tr'),
        number.closest('tr'),
      ])
    },
  )

  // Placed since the orders were read, so it is on its way, and not yet one nobody knows.
  test('GivenANewVersionWithANewOrderOnTheChosenRoute_WhenItsOrdersAreOnTheirWay_ThenItIsNotCalledUnknown', async () => {
    const user = await openAndChoose('Route 1 Truck 1')
    await screen.findByText('BS-1023')
    core.orders = [...core.orders, orderOnDate('e', { reference: 'BS-1062' })]
    core.routes = [routeServing(1, 'v1', ['a', 'e'])]
    core.version += 1
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))

    await user.click(screen.getByRole('button', { name: 'Plan routes again' }))

    expect(await screen.findByText('Loading its details…')).toBeDefined()
    expect(screen.queryByText('An order whose details could not be found')).toBeNull()
    answer()
    expect(await screen.findByText('BS-1062')).toBeDefined()
  })

  // Another dispatcher solved the plan while this one was in another tab.
  test('GivenAStopFocusedByKeyboard_WhenThePlanChanges_ThenTheFocusStaysWithTheStops', async () => {
    await openAndChoose('Route 1 Truck 1')
    screen.getByRole('button', { name: 'Stop 2' }).focus()
    core.routes = [routeServing(1, 'v1', ['a', 'c'])]
    core.version += 1

    fireEvent(window, new Event('visibilitychange'))

    await waitFor(() => expect(screen.queryByRole('button', { name: 'Stop 3' })).toBeNull())
    await waitFor(() =>
      expect(document.activeElement).toBe(
        screen.getByRole('group', { name: 'Stops of the chosen route' }),
      ),
    )
  })

  test('GivenNoRouteChosen_WhenShown_ThenThereIsNoTable', async () => {
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('button', { name: 'Route 1 Truck 1' })

    expect(screen.queryByRole('table')).toBeNull()
  })

  test('GivenARouteChosen_WhenItsStopsAreShown_ThenTheBoxThatScrollsIsRightInsideTheTablesOwn', async () => {
    await openAndChoose('Route 1 Truck 1')

    // The stylesheet names the box that scrolls by this place, to keep room for the heading in it.
    const box = (await screen.findByRole('table')).parentElement
    expect([...(box?.parentElement?.classList ?? [])]).toContain(classes.table)
  })

  test('GivenALatinOrderReference_WhenShownInHebrew_ThenItSitsInABdi', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    await openAndChoose('מסלול 1 Truck 1')

    for (const text of ['BS-1023', 'Dana Peretz', 'Rothschild 58, Be’er Sheva', '07:00–09:00']) {
      expect((await screen.findByText(text)).tagName, text).toBe('BDI')
    }
    expect(screen.getByRole('table', { name: 'התחנות של מסלול 1' })).toBeDefined()
  })
})

describe('the layout', () => {
  test('GivenTheStopTable_WhenLaidOut_ThenOnlyTheSharedBoxScrolls', () => {
    // jsdom lays nothing out, so the stylesheet itself says it: a second box that scrolls, around
    // DataTable's own, would stop the heading from sticking.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    const tableRules = [...rules.matchAll(/(?:^|\})\s*\.[\w-]*table[\w-]*\s*\{([^}]*)\}/g)]
    expect(tableRules).toHaveLength(1)
    expect(tableRules[0][1]).not.toMatch(/\boverflow(?:-(?:x|y|inline|block))?\s*:/)
  })

  test('GivenAHeadingThatStays_WhenAControlOrARowIsScrolledTo_ThenItsRoomIsKeptOnceInTheBoxThatScrolls', () => {
    // The browser keeps the padding free of what it scrolls to, so a control that takes the focus
    // never stops behind the heading (WCAG 2.2, 2.4.11). A margin on the rows as well would add to it.
    const rules = stylesheet.replaceAll(/\/\*.*?\*\//gs, '')
    const room =
      /\.[\w-]*table[\w-]*\s*>\s*div\s*\{[^}]*\bscroll-padding-block(?:-start)?\s*:\s*([\d.]+)rem/.exec(
        rules,
      )
    // One line of the heading alone takes about this much.
    expect(Number(room?.[1])).toBeGreaterThan(2)
    expect(rules).not.toMatch(/\bscroll-margin/)
  })
})
