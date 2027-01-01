import { MAX_ROUTE_INDEX, routeColour } from '@dispatchflow/map-style'
import { luminance } from '@mantine/core'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http } from 'msw/http'
import theme from '../../../styles/theme.css?raw'
import { beforeEach, describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  driverNamed,
  driverIdOf,
  holdTheAnswerOf,
  orderOnDate,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  problem,
  routeServing,
  startPlanningCore,
  vehicleNamed,
  type PlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/** The text a user reads in each route's card, with Intl's no-break spaces as plain ones. */
async function cards(): Promise<string[]> {
  const items = within(await screen.findByRole('region', { name: 'Routes' })).getAllByRole(
    'listitem',
  )
  return items.map((card) => card.textContent.replaceAll('\u00a0', ' '))
}

/** How much of a card's load bar is filled, from 0 to 1. The bar is for the eye alone. */
function loadShareOf(route: string): string | undefined {
  return screen
    .getByRole('button', { name: route })
    .closest('li')
    ?.querySelector<HTMLElement>('[style*="--load-share"]')
    ?.style.getPropertyValue('--load-share')
}

/** The colour a card is outlined in, or `''` for none. */
function outlineOf(cardButton: HTMLElement): string | undefined {
  return cardButton.closest('section')?.style.getPropertyValue('--card-outline-colour')
}

describe('the route cards', () => {
  let core: PlanningCore
  beforeEach(() => {
    core = startPlanningCore({ kind: 'READY' })
    core.orders = [
      orderOnDate('a', { weight: 120.5 }),
      orderOnDate('b', { weight: 147.5 }),
      orderOnDate('c', { weight: 40 }),
    ]
    core.vehicles = [vehicleNamed('v1', 'Truck 1'), vehicleNamed('v2', 'Truck 2')]
    // Not in the order of their routes, as the core lists them by when they were registered.
    core.drivers = [
      driverNamed(driverIdOf('v2'), 'Rina Shapiro'),
      driverNamed(driverIdOf('v1'), 'Eli Ben-David'),
    ]
    core.routes = [
      routeServing(1, 'v1', ['a', 'b']),
      routeServing(4, 'v2', ['c'], { distanceMetres: 37_440 }),
    ]
  })

  test('GivenAPlanWithTwoRoutes_WhenShown_ThenEachCardHasItsTimesStopsDistanceAndLoad', async () => {
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('button', { name: 'Route 1 Truck 1' })
    await screen.findByText('268 / 400 kg')
    await screen.findByText('Eli Ben-David')

    expect(await cards()).toEqual([
      'Route 1 Truck 107:30–11:17Driver: Eli Ben-David2 stops49.3 km268 / 400 kg',
      'Route 4 Truck 207:30–11:17Driver: Rina Shapiro1 stop37.4 km40 / 400 kg',
    ])
  })

  test('GivenARoute_WhenShown_ThenItsLabelShowsBesideItsColour', async () => {
    renderApp({ path: PLAN_PATH })

    const button = await screen.findByRole('button', { name: 'Route 4 Truck 2' })
    const label = within(button).getByText('4')
    expect(label.style.getPropertyValue('--route-colour')).toBe(routeColour(4))
  })

  test('GivenALoad_WhenShown_ThenItsBarFillsByItsShareAndNeverPastItsEnd', async () => {
    core.vehicles = [vehicleNamed('v1', 'Truck 1'), { ...vehicleNamed('v2', 'V2'), capacityKg: 30 }]
    renderApp({ path: PLAN_PATH })

    // 40 kg in a vehicle that carries 30: the words say so, and the bar is full.
    expect(await screen.findByText('40 / 30 kg')).toBeDefined()
    expect(loadShareOf('Route 4 V2')).toBe('1')
    expect(loadShareOf('Route 1 Truck 1')).toBe('0.67')
  })

  test('GivenTheOrdersAreStillOnTheirWay_WhenShown_ThenNoLoadIsCalledUnknown', async () => {
    const answer = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('button', { name: 'Route 1 Truck 1' })

    expect(screen.queryByText('Load not known')).toBeNull()
    answer()
    expect(await screen.findByText('268 / 400 kg')).toBeDefined()
  })

  test('GivenARouteWithNoDistance_WhenShown_ThenItSaysNoneRatherThanZero', async () => {
    core.routes = [
      routeServing(1, 'v1', ['a'], { distanceMetres: undefined, drivingSeconds: undefined }),
    ]
    renderApp({ path: PLAN_PATH })
    await screen.findByText('120.5 / 400 kg')

    expect((await cards())[0]).not.toContain('km')
  })

  test('GivenARouteThatReturnsPastMidnight_WhenShown_ThenTheReturnsDateShowsToo', async () => {
    core.routes = [routeServing(1, 'v1', ['a'], { returnsAt: '2026-11-26T22:20:00Z' })]
    renderApp({ path: PLAN_PATH })

    await screen.findByRole('button', { name: 'Route 1 Truck 1' })
    expect((await cards())[0]).toContain('07:30–00:20 (27/11/2026)')
    // The space is outside the date's own element: inside it, Hebrew would put it on the far side.
    expect(screen.getByText('(27/11/2026)').textContent).toBe('(27/11/2026)')
  })

  test('GivenARouteTheValidatorHasNotTimed_WhenShown_ThenItHasNoTimes', async () => {
    core.routes = [routeServing(1, 'v1', ['a'], { leavesAt: undefined, returnsAt: undefined })]
    renderApp({ path: PLAN_PATH })

    await screen.findByRole('button', { name: 'Route 1 Truck 1' })
    expect((await cards())[0]).not.toMatch(/\d\d:\d\d/)
  })

  test('GivenAWithdrawnRoute_WhenShown_ThenItsCardSaysSo', async () => {
    core.routes = [routeServing(1, 'v1', ['a'], { withdrawn: true }), core.routes[1]]
    renderApp({ path: PLAN_PATH })

    await screen.findByRole('button', { name: 'Route 1 Truck 1' })
    const [first, second] = await cards()
    expect(first).toContain('Withdrawn')
    expect(second).not.toContain('Withdrawn')
  })

  test('GivenACard_WhenPressedTwice_ThenItsRouteIsChosenAndThenNoneIs', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    const first = await screen.findByRole('button', { name: 'Route 1 Truck 1' })
    const second = screen.getByRole('button', { name: 'Route 4 Truck 2' })
    expect(screen.getByText('Choose a route to see its stops.')).toBeDefined()

    await user.click(second)
    expect(second.getAttribute('aria-pressed')).toBe('true')
    expect(first.getAttribute('aria-pressed')).toBe('false')
    expect([outlineOf(first), outlineOf(second)]).toEqual(['', routeColour(4)])
    expect(screen.getByText(/^Selected:/).textContent).toBe('Selected: Route 4 Truck 2')

    await user.click(second)
    expect(second.getAttribute('aria-pressed')).toBe('false')
    expect(screen.getByText('Choose a route to see its stops.')).toBeDefined()
  })

  test('GivenACardFocusedByKeyboard_WhenEnterIsPressed_ThenItsRouteIsChosen', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    const card = await screen.findByRole('button', { name: 'Route 1 Truck 1' })

    card.focus()
    await user.keyboard('{Enter}')

    expect(card.getAttribute('aria-pressed')).toBe('true')
    expect(await screen.findByRole('table', { name: 'Stops of route 1' })).toBeDefined()
  })

  test('GivenAnOrderTheDateNoLongerHas_WhenShown_ThenTheLoadIsNotKnownRatherThanTooSmall', async () => {
    core.orders = [orderOnDate('a', { weight: 120.5 }), orderOnDate('c', { weight: 40 })]
    renderApp({ path: PLAN_PATH })
    await screen.findByText('Load not known')

    const [first, second] = await cards()
    expect(first).not.toContain('400 kg')
    expect(second).toContain('40 / 400 kg')
  })

  test('GivenNothingButThePlanCanBeRead_WhenShown_ThenOneMessageSaysSoAndRetriesEveryRead', async () => {
    const user = userEvent.setup()
    for (const path of [paths.orders, paths.register, paths.drivers]) {
      server.use(http.get(path, () => problem(500, 'INTERNAL'), { once: true }))
    }
    renderApp({ path: PLAN_PATH })
    expect(
      await screen.findAllByRole('button', { name: /^Route [14] Vehicle not known$/ }),
    ).toHaveLength(2)
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('button', { name: 'Route 1 Truck 1' })).toBeDefined()
    expect(await screen.findByText('268 / 400 kg')).toBeDefined()
    expect(await screen.findByText('Eli Ben-David')).toBeDefined()
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })

  test('GivenTheOrdersAndTheRegisterCouldNotBeRead_WhileTheyAreReadAgain_ThenNothingIsCalledUnknown', async () => {
    const user = userEvent.setup()
    for (const path of [paths.orders, paths.register]) {
      server.use(http.get(path, () => problem(500, 'INTERNAL'), { once: true }))
    }
    renderApp({ path: PLAN_PATH })
    await screen.findAllByRole('button', { name: /^Route [14] Vehicle not known$/ })
    expect(await screen.findAllByText('Load not known')).toHaveLength(2)
    const orders = holdTheAnswerOf(paths.orders, () => ({ date: PLAN_DATE, orders: core.orders }))
    const register = holdTheAnswerOf(paths.register, () => ({
      depots: core.depots,
      vehicles: core.vehicles,
    }))

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    await waitFor(() => expect(orders.wasAsked() && register.wasAsked()).toBe(true))

    expect(screen.getByRole('button', { name: 'Route 1 Loading its details…' })).toBeDefined()
    expect(screen.queryByText('Load not known')).toBeNull()
    orders()
    register()
    expect(await screen.findByText('268 / 400 kg')).toBeDefined()
  })

  test('GivenHebrew_WhenShown_ThenTheCardsAreInHebrewAndNamesKeepTheirDirection', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    renderApp({ path: PLAN_PATH })

    const card = await screen.findByRole('button', { name: 'מסלול 1 Truck 1' })
    expect(within(card).getByText('Truck 1').tagName).toBe('BDI')
    expect(screen.getByText('שתי תחנות')).toBeDefined()
    expect(screen.getByText('תחנה אחת')).toBeDefined()
    expect(screen.getAllByText('49.3 ק״מ')).toHaveLength(1)
  })

  describe('the driver of each route', () => {
    /** The text a user reads in the line of a route's card that names its driver. */
    async function driverLines(): Promise<(string | undefined)[]> {
      return (await cards()).map((text) => /Driver.*?(?=\d+ stop)/.exec(text)?.[0])
    }

    test('GivenAPlanWithTwoRoutes_WhenShown_ThenEachCardNamesItsDriver', async () => {
      renderApp({ path: PLAN_PATH })
      await screen.findByText('Eli Ben-David')

      expect(await driverLines()).toEqual(['Driver: Eli Ben-David', 'Driver: Rina Shapiro'])
    })

    test('GivenAChosenRoute_WhenShown_ThenItsButtonTheBarAndTheLegendNameNoDriver', async () => {
      const user = userEvent.setup()
      renderApp({ path: PLAN_PATH })
      await screen.findByText('Rina Shapiro')

      await user.click(screen.getByRole('button', { name: 'Route 4 Truck 2' }))

      expect(screen.getByText(/^Selected:/).textContent).toBe('Selected: Route 4 Truck 2')
      const legend = screen.getByRole('list', { name: 'Map legend' })
      expect(within(legend).getByText('Truck 2')).toBeDefined()
      expect(screen.getAllByText('Rina Shapiro')).toHaveLength(1)
    })

    // A plan of last month keeps the names of those who drove it (FR-193).
    test('GivenARetiredDriver_WhenShown_ThenTheCardStillNamesThem', async () => {
      core.drivers = [
        driverNamed(driverIdOf('v2'), 'Rina Shapiro'),
        driverNamed(driverIdOf('v1'), 'Eli Ben-David', { active: false }),
      ]
      renderApp({ path: PLAN_PATH })
      await screen.findByText('Rina Shapiro')

      expect(await driverLines()).toEqual(['Driver: Eli Ben-David', 'Driver: Rina Shapiro'])
    })

    test('GivenADriverTheRegisterNoLongerHas_WhenShown_ThenTheCardSaysSo', async () => {
      core.drivers = [driverNamed(driverIdOf('v2'), 'Rina Shapiro')]
      renderApp({ path: PLAN_PATH })
      await screen.findByText('Rina Shapiro')

      expect(await driverLines()).toEqual(['Driver not known', 'Driver: Rina Shapiro'])
    })

    // The core lists an anonymized driver with no name (BR-98).
    test('GivenADriverWhoseNameWasRemoved_WhenShown_ThenTheCardSaysTheyAreNotKnown', async () => {
      core.drivers = [
        driverNamed(driverIdOf('v2'), 'Rina Shapiro'),
        driverNamed(driverIdOf('v1'), '', { name: undefined, phone: undefined, active: false }),
      ]
      renderApp({ path: PLAN_PATH })
      await screen.findByText('Rina Shapiro')

      expect(await driverLines()).toEqual(['Driver not known', 'Driver: Rina Shapiro'])
    })

    /** The cards of the two routes with nothing where their drivers' names go. */
    const CARDS_WITH_NO_DRIVER_LINE = [
      'Route 1 Truck 107:30–11:172 stops49.3 km268 / 400 kg',
      'Route 4 Truck 207:30–11:171 stop37.4 km40 / 400 kg',
    ]

    test('GivenTheDriversAreStillOnTheirWay_WhenShown_ThenTheirLinesAreEmpty', async () => {
      const answer = holdTheAnswerOf(paths.drivers, () => ({ drivers: core.drivers }))
      renderApp({ path: PLAN_PATH })
      await screen.findByRole('button', { name: 'Route 1 Truck 1' })
      await screen.findByText('268 / 400 kg')
      await waitFor(() => expect(answer.wasAsked()).toBe(true))

      expect(await cards()).toEqual(CARDS_WITH_NO_DRIVER_LINE)
      answer()
      expect(await screen.findByText('Eli Ben-David')).toBeDefined()
    })

    // The message goes as the new try starts, so nothing would say why a driver isn't known.
    test('GivenTheDriversCouldNotBeRead_WhileTheyAreReadAgain_ThenTheirLinesAreEmpty', async () => {
      const user = userEvent.setup()
      server.use(http.get(paths.drivers, () => problem(500, 'INTERNAL'), { once: true }))
      renderApp({ path: PLAN_PATH })
      await screen.findByText('268 / 400 kg')
      await screen.findAllByText('Driver not known')
      const answer = holdTheAnswerOf(paths.drivers, () => ({ drivers: core.drivers }))

      await user.click(screen.getByRole('button', { name: 'Try again' }))
      await waitFor(() => expect(answer.wasAsked()).toBe(true))

      expect(await cards()).toEqual(CARDS_WITH_NO_DRIVER_LINE)
      answer()
      expect(await screen.findByText('Eli Ben-David')).toBeDefined()
    })

    // The failure stays in the cache, which every plan shares, and this one has no driver to name.
    test('GivenTheDriversCouldNotBeRead_WhenThePlanIsLeftWithNoRoute_ThenNoFailureShows', async () => {
      const user = userEvent.setup()
      server.use(http.get(paths.drivers, () => problem(500, 'INTERNAL')))
      renderApp({ path: PLAN_PATH })
      await screen.findByRole('button', { name: 'Try again' })

      // Another dispatcher solved it since, and every order was dropped.
      core.routes = []
      core.version += 1
      await user.click(screen.getByRole('button', { name: 'Plan routes again' }))
      await screen.findByText('No vehicle drives in this plan.')

      expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    })

    test('GivenTheDriversCannotBeRead_WhenShown_ThenTheRoutesStillShowAndTheReadCanBeTriedAgain', async () => {
      const user = userEvent.setup()
      server.use(http.get(paths.drivers, () => problem(500, 'INTERNAL'), { once: true }))
      renderApp({ path: PLAN_PATH })
      await screen.findByText('268 / 400 kg')
      expect(await screen.findAllByText('Driver not known')).toHaveLength(2)
      expect(screen.getByRole('button', { name: 'Route 1 Truck 1' })).toBeDefined()
      expect(screen.getAllByRole('alert')).toHaveLength(1)
      const orderReads = core.countRequests('GET', paths.orders)

      await user.click(screen.getByRole('button', { name: 'Try again' }))

      expect(await screen.findByText('Eli Ben-David')).toBeDefined()
      expect(screen.queryByText('Driver not known')).toBeNull()
      expect(screen.queryByRole('alert')).toBeNull()
      // Only what failed is read again.
      expect(core.countRequests('GET', paths.orders)).toBe(orderReads)
    })

    test('GivenHebrew_WhenShown_ThenTheDriversNameKeepsItsDirection', async () => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
      core.drivers = [driverNamed(driverIdOf('v1'), 'Eli Ben-David')]
      renderApp({ path: PLAN_PATH })

      const name = await screen.findByText('Eli Ben-David')
      expect(name.tagName).toBe('BDI')
      expect(name.closest('p')?.textContent).toBe('נהג: Eli Ben-David')
      expect(screen.getByText('נהג לא ידוע')).toBeDefined()
    })
  })
})

// The label is written in the cards' colour on the route's (RouteName.module.css).
test('GivenEveryRouteColour_WhenItsLabelIsWrittenOnIt_ThenItReaches4Point5To1', () => {
  const label = /--app-color-card:\s*(#\w+);/.exec(theme)?.[1] ?? 'not set'
  for (let index = 1; index <= MAX_ROUTE_INDEX; index += 1) {
    const contrast = (luminance(label) + 0.05) / (luminance(routeColour(index)) + 0.05)
    expect(contrast, `route ${index}`).toBeGreaterThanOrEqual(4.5)
  }
})
