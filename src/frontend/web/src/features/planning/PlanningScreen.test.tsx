import type { components } from '@dispatchflow/api-client'
import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../lib/languageSetting.ts'
import {
  failed,
  JOB_ID,
  orderOnDate,
  PLAN_DATE,
  PLAN_PATH,
  planStatus,
  routeServing,
  searchingFor,
  startPlanningCore,
  stopIdOf,
  succeeded,
  vehicleNamed,
  type PlanningCore,
} from '../../test/planningCore.ts'
import { renderApp, TEST_NOW } from '../../test/renderApp.tsx'
import { renderComponent } from '../../test/renderComponent.tsx'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import layout from './PlanningScreen.module.css?inline'
import { PlanningScreen } from './PlanningScreen.tsx'
import { SOLVE_READ_INTERVAL_MS } from './planQueries.ts'
import { selectionIn, usePlanSelection } from './selectionStore.ts'
import { useSolvedPlan } from './solvedPlan.ts'

type RuleCheck = components['schemas']['RuleCheck']

/** Each figure's name with what it says, in the order they show. */
function figures(): [string, string][] {
  return screen
    .getAllByRole('term')
    .map((name) => [
      name.textContent,
      [...(name.parentElement?.querySelectorAll('dd') ?? [])]
        .map((said) => said.textContent.replaceAll('\u00a0', ' '))
        .join(' '),
    ])
}

let core: PlanningCore
beforeEach(() => {
  core = startPlanningCore({ kind: 'READY' })
  core.orders = ['a', 'b', 'c', 'd'].map((id) => orderOnDate(id, { reference: `BS-${id}` }))
  core.vehicles = [vehicleNamed('v1', 'Truck 1'), vehicleNamed('v2', 'Truck 2')]
  core.routes = [
    routeServing(1, 'v1', ['a', 'b']),
    routeServing(2, 'v2', ['c'], { distanceMetres: 37_400, drivingSeconds: 30_480 }),
  ]
  core.dropped = [{ orderId: 'd', attempt: 1, reason: { kind: 'DISPLACED' } }]
  core.ruleCheck = 'EVERY_RULE_KEPT'
})

describe('a solved plan', () => {
  test('GivenAReadyPlan_WhenTheScreenOpens_ThenTheMapRoutesAndDropsShowTogether', async () => {
    renderApp({ path: PLAN_PATH })

    const panel = await screen.findByRole('region', { name: 'Plan details' })
    expect(await within(panel).findByRole('button', { name: 'Route 1 Truck 1' })).toBeDefined()
    expect(within(panel).getByRole('button', { name: 'Route 2 Truck 2' })).toBeDefined()
    expect(within(panel).getByRole('region', { name: 'Dropped orders' })).toBeDefined()
    expect(await within(panel).findByText('BS-d')).toBeDefined()
    expect(screen.getByRole('region', { name: 'Map' })).toBeDefined()
    expect(screen.getByText(planStatus('Ready'))).toBeDefined()
  })

  test('GivenAReadyPlan_WhenTheScreenOpens_ThenItsSixFiguresSumItUp', async () => {
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('region', { name: 'Routes' })

    expect(figures()).toEqual([
      ['Orders', '4'],
      ['Planned', '3'],
      ['Dropped', '1'],
      ['Vehicles', '2'],
      ['Distance', '86.7 km'],
      ['Driving', '10h 8m'],
    ])
  })

  test('GivenARouteTheValidatorHasNotTimed_WhenShown_ThenTheTotalsSayTheyAreNotKnown', async () => {
    core.routes = [
      core.routes[0],
      routeServing(2, 'v2', ['c'], { distanceMetres: undefined, drivingSeconds: undefined }),
    ]
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('region', { name: 'Routes' })

    expect(figures().slice(-2)).toEqual([
      ['Distance', '– Not known yet'],
      ['Driving', '– Not known yet'],
    ])
  })

  test.each<[RuleCheck, string, string]>([
    ['EVERY_RULE_KEPT', 'Validator: every rule kept', 'good'],
    ['RULES_BROKEN', 'Validator: a rule is broken', 'refused'],
    ['NOT_YET_CHECKED', 'Validator: not checked yet', 'warning'],
  ])('GivenTheRuleCheck %s_WhenShown_ThenTheCardSaysThatAlone', async (ruleCheck, words, tone) => {
    core.ruleCheck = ruleCheck
    renderApp({ path: PLAN_PATH })

    const verdict = await screen.findByText(words)
    expect(verdict.closest('section')?.dataset.tone).toBe(tone)
    expect(screen.getAllByText(/^Validator:/)).toHaveLength(1)
  })

  // A ready plan is no proof that its rules were checked: only the core says so.
  test('GivenAReadyPlanWithNoRuleCheck_WhenShown_ThenNothingIsClaimedOfItsRules', async () => {
    core.ruleCheck = undefined
    renderApp({ path: PLAN_PATH })
    await screen.findByRole('region', { name: 'Routes' })

    expect(screen.queryByText(/Validator/)).toBeNull()
  })

  test('GivenAPlanThatDropsEveryOrder_WhenShown_ThenItSaysNoVehicleDrives', async () => {
    core.routes = []
    core.ruleCheck = undefined
    renderApp({ path: PLAN_PATH })

    const routes = await screen.findByRole('region', { name: 'Routes' })
    expect(within(routes).getByText('No vehicle drives in this plan.')).toBeDefined()
    expect(screen.queryByText('Choose a route to see its stops.')).toBeNull()
  })
})

describe('the slot for the route lines', () => {
  /** Stands in for PlanRouteLines: a button for each stop, as a user would click it on the canvas. */
  function StandInRouteLines({ date }: { readonly date: DeliveryDate }) {
    const routes = useSolvedPlan(date)?.plan.routes ?? []
    const selection = usePlanSelection()
    const { route: chosen, stopId: highlighted } = selectionIn(routes, selection)
    return routes.map((route) => (
      <div key={route.routeId} role="group" aria-label={`Line of ${route.routeId}`}>
        {route === chosen && 'wide'}
        {route.stops.map(({ stopId }) => (
          <button key={stopId} type="button" onClick={() => selection.selectStop(stopId)}>
            {stopId === highlighted ? `${stopId}, highlighted` : stopId}
          </button>
        ))}
      </div>
    ))
  }

  function openWithRouteLines() {
    const date = PLAN_DATE as DeliveryDate
    renderComponent(<PlanningScreen date={date} routeLines={<StandInRouteLines date={date} />} />)
  }

  test('GivenAReadyPlan_WhenTheScreenOpens_ThenTheMapMountsWithASlotForTheRouteLines', async () => {
    openWithRouteLines()

    const line = await screen.findByRole('group', { name: 'Line of route 1' })
    // Beside the map's own controls, so inside the map, where a layer finds it.
    const zoom = screen.getByRole('button', { name: 'Zoom in' })
    expect(zoom.parentElement?.parentElement?.contains(line)).toBe(true)
  })

  test('GivenAStopClickedOnTheMap_WhenTheListRenders_ThenItsRowIsSelected', async () => {
    const user = userEvent.setup()
    openWithRouteLines()

    await user.click(await screen.findByRole('button', { name: stopIdOf('b') }))

    const table = await screen.findByRole('table', { name: 'Stops of route 1' })
    const selected = within(table).getByRole('button', { name: 'Stop 2' })
    expect(selected.getAttribute('aria-pressed')).toBe('true')
    expect(screen.getByRole('button', { name: /^Route 1/ }).getAttribute('aria-pressed')).toBe(
      'true',
    )
  })

  test('GivenARowSelected_WhenTheMapRenders_ThenItsStopIsHighlighted', async () => {
    const user = userEvent.setup()
    openWithRouteLines()

    await user.click(await screen.findByRole('button', { name: /^Route 1/ }))
    const line = screen.getByRole('group', { name: 'Line of route 1' })
    expect(within(line).getByText('wide')).toBeDefined()
    await user.click(await screen.findByRole('button', { name: 'Stop 1' }))

    expect(screen.getByRole('button', { name: `${stopIdOf('a')}, highlighted` })).toBeDefined()
    expect(screen.getAllByText(/highlighted/)).toHaveLength(1)
  })
})

describe('each state of the plan', () => {
  test('GivenNoPlan_WhenTheScreenOpens_ThenTheMapShowsWithTheOfferToOpenOne', async () => {
    core.status = undefined
    renderApp({ path: PLAN_PATH })

    const panel = await screen.findByRole('region', { name: 'Plan details' })
    expect(await within(panel).findByRole('button', { name: 'Open a plan' })).toBeDefined()
    expect(screen.getByRole('region', { name: 'Map' })).toBeDefined()
    expect(screen.queryByRole('list', { name: 'Map legend' })).toBeNull()
  })

  // A plan being solved again still holds its last routes, which the solve is about to replace.
  test('GivenASolvingPlan_WhenTheScreenOpens_ThenTheProgressShowsAndNoRouteIsListed', async () => {
    core.status = { kind: 'SOLVING', jobId: JOB_ID }
    core.progress = searchingFor(10)
    usePlanSelection.getState().selectRoute('route 1')
    renderApp({ path: PLAN_PATH })

    const panel = await screen.findByRole('region', { name: 'Plan details' })
    expect(await within(panel).findByRole('progressbar', { name: 'Search time' })).toBeDefined()
    expect(screen.queryByRole('region', { name: 'Routes' })).toBeNull()
    expect(screen.queryByRole('region', { name: 'Dropped orders' })).toBeNull()
    expect(screen.queryAllByRole('term')).toEqual([])
    expect(screen.queryByText(/^Selected:/)).toBeNull()
    expect(screen.queryByRole('table')).toBeNull()
    expect(screen.queryByRole('list', { name: 'Map legend' })).toBeNull()
  })

  test('GivenASolveThatFails_WhenItEnds_ThenItsReasonShowsBesideTheRoutesThePlanKept', async () => {
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    })
    vi.setSystemTime(TEST_NOW)
    onTestFinished(() => void vi.useRealTimers())
    renderApp({ path: PLAN_PATH })
    fireEvent.click(await screen.findByRole('button', { name: 'Plan routes again' }))
    await screen.findByText(planStatus('Planning routes'))

    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = failed('SOLVER_FAILED')
    await act(() => vi.advanceTimersByTimeAsync(SOLVE_READ_INTERVAL_MS))

    const panel = screen.getByRole('region', { name: 'Plan details' })
    expect(
      await within(panel).findByText('The search for routes failed before it finished.'),
    ).toBeDefined()
    expect(await within(panel).findByRole('button', { name: 'Route 1 Truck 1' })).toBeDefined()
  })

  test('GivenARouteChosen_WhenThePlanIsSolvedAgain_ThenTheSameRouteIsStillChosen', async () => {
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    })
    vi.setSystemTime(TEST_NOW)
    onTestFinished(() => void vi.useRealTimers())
    renderApp({ path: PLAN_PATH })
    fireEvent.click(await screen.findByRole('button', { name: 'Route 2 Truck 2' }))
    fireEvent.click(screen.getByRole('button', { name: 'Plan routes again' }))
    await waitFor(() => expect(screen.queryByRole('table')).toBeNull())

    // The vehicle keeps its route's ID and index, and the route takes in an order placed since.
    core.orders = [...core.orders, orderOnDate('e', { reference: 'BS-e' })]
    core.routes = [core.routes[0], routeServing(2, 'v2', ['e', 'c'])]
    core.status = { kind: 'READY' }
    core.version += 1
    core.progress = succeeded()
    await act(() => vi.advanceTimersByTimeAsync(SOLVE_READ_INTERVAL_MS))

    const table = await screen.findByRole('table', { name: 'Stops of route 2' })
    expect(await within(table).findByText('BS-e')).toBeDefined()
  })
})

describe('the layout', () => {
  test('GivenTheKeyboard_WhenTabbing_ThenFocusRunsControlsRoutesDropsMapStopTable', async () => {
    const user = userEvent.setup()
    renderApp({ path: PLAN_PATH })
    await user.click(await screen.findByRole('button', { name: 'Route 2 Truck 2' }))
    await screen.findByRole('button', { name: 'Stop 1' })
    await screen.findByRole('button', { name: 'Zoom in' })

    // Back from the route just chosen, over route 1, to the button before the routes.
    await user.tab({ shift: true })
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Plan routes again' }))
    const reached: (string | null)[] = []
    for (let step = 0; step < 7; step += 1) {
      await user.tab()
      const { activeElement } = document
      reached.push(activeElement?.getAttribute('aria-label') ?? activeElement?.textContent ?? null)
    }

    expect(reached).toEqual([
      'Route 1 Truck 1',
      'Route 2 Truck 2',
      'Map',
      'Zoom in',
      'Zoom out',
      'Drag to rotate the map, click to turn north up',
      'Stop 1',
    ])
    // The dropped orders hold nothing to focus: they are read between the routes and the map.
    const inOrder = [
      screen.getByRole('region', { name: 'Routes' }),
      screen.getByRole('region', { name: 'Dropped orders' }),
      screen.getByRole('region', { name: 'Map' }),
      screen.getByRole('table', { name: 'Stops of route 2' }),
    ]
    for (const [i, part] of inOrder.slice(1).entries()) {
      expect(inOrder[i].compareDocumentPosition(part)).toBe(Node.DOCUMENT_POSITION_FOLLOWING)
    }
  })

  test('GivenHebrew_WhenTheScreenRenders_ThenTheDocumentIsRightToLeftAndThePanelUsesTheStartSide', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByRole('region', { name: 'פרטי התוכנית' })).toBeDefined()
    expect(document.documentElement.dir).toBe('rtl')

    // jsdom lays nothing out, so the stylesheet itself says where the panel is: the grid's first
    // column, which is the start side in either direction. No rule here names a physical side.
    const rules = layout.replaceAll(/\/\*.*?\*\//gs, '')
    expect(rules).toMatch(/['"]heading bar['"]\s*['"]heading map['"]\s*['"]panel map['"]/)
    expect(rules).toMatch(/panel[^{},]*\{[^}]*grid-area:\s*panel\b/)
    expect(rules).toMatch(/map[^{},]*\{[^}]*grid-area:\s*map\b/)
    expect(rules).not.toMatch(/\b(?:left|right)\b/)
  })
})
