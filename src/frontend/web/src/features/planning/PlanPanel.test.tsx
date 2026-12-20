import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import {
  paths,
  PLAN_DATE,
  PLAN_ID,
  PLAN_PATH,
  refusal,
  startPlanningCore,
} from '../../test/planningCore.ts'
import { renderApp } from '../../test/renderApp.tsx'
import { server } from '../../test/server.ts'
import { tomorrowInIsrael } from './planDate.ts'

/** The panel the planning page shows above its map. */
function panel() {
  return screen.findByRole('region', { name: 'Solve' })
}

describe('opening a plan', () => {
  test('GivenADateWithNoPlan_WhenTheScreenOpens_ThenOpenPlanIsOffered', async () => {
    startPlanningCore()
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByRole('button', { name: 'Open a plan' })).toBeDefined()
    expect(screen.getByText('There is no plan for this date.')).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Solve' })).toBeNull()
  })

  test('GivenADateWithNoPlan_WhenAPlanIsOpened_ThenItShowsReadyToBeSolved', async () => {
    const user = userEvent.setup()
    const core = startPlanningCore()
    renderApp({ path: PLAN_PATH })

    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

    expect(await screen.findByText('Plan status: draft')).toBeDefined()
    expect(screen.getByRole('button', { name: 'Solve' })).toBeDefined()
    const opened = core.requests.find((sent) => sent.method === 'POST')
    expect(await opened?.json()).toEqual({ date: PLAN_DATE })
    // The pressed button is gone, so a keyboard user's focus moves to the panel, not to the page.
    expect(document.activeElement).toBe(await panel())
  })

  test('GivenADateWhosePlansAreAllCancelled_WhenTheScreenOpens_ThenOpenPlanIsOffered', async () => {
    startPlanningCore({ kind: 'CANCELLED' })
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByRole('button', { name: 'Open a plan' })).toBeDefined()
  })

  test('GivenADateWithACancelledPlanAndALiveOne_WhenTheScreenOpens_ThenTheLiveOneShows', async () => {
    startPlanningCore({ kind: 'READY' })
    server.use(
      http.get(paths.plans, () =>
        HttpResponse.json({
          date: PLAN_DATE,
          // Oldest first, as the core lists them.
          plans: [
            { planId: 'the-cancelled-plan', status: { kind: 'CANCELLED' } },
            { planId: PLAN_ID, status: { kind: 'READY' } },
          ],
        }),
      ),
    )
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByText('Plan status: ready')).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Open a plan' })).toBeNull()
  })

  test('GivenAPlanCancelledSinceTheListWasRead_WhenItIsRead_ThenOpenPlanIsOffered', async () => {
    const core = startPlanningCore({ kind: 'DRAFT' })
    server.use(
      http.get(paths.plans, () => {
        const plans = [{ planId: PLAN_ID, status: { kind: 'DRAFT' } }]
        core.status = { kind: 'CANCELLED' }
        return HttpResponse.json({ date: PLAN_DATE, plans })
      }),
    )
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByRole('button', { name: 'Open a plan' })).toBeDefined()
  })

  test('GivenAPlanAnotherDispatcherJustOpened_WhenOpenIsPressed_ThenThatPlanOpens', async () => {
    const user = userEvent.setup()
    const core = startPlanningCore()
    server.use(
      http.post(paths.plans, () => {
        core.status = { kind: 'DRAFT' }
        return refusal(422, 'PLAN_ALREADY_EXISTS', { date: PLAN_DATE, existing: 'another-id' })
      }),
    )
    renderApp({ path: PLAN_PATH })

    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

    expect(await screen.findByText('Plan status: draft')).toBeDefined()
    expect(document.activeElement).toBe(await panel())
  })

  test('GivenAPastDate_WhenOpenIsPressed_ThenTheRefusalSaysWhyAndTheButtonStays', async () => {
    const user = userEvent.setup()
    startPlanningCore()
    server.use(http.post(paths.plans, () => refusal(422, 'DATE_IN_PAST', { date: PLAN_DATE })))
    renderApp({ path: PLAN_PATH })

    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

    const message = await screen.findByRole('alert')
    expect(within(message).getByText('The date 26/11/2026 has already passed.')).toBeDefined()
    expect(within(message).getByText('Choose today or a later date.')).toBeDefined()
    expect(screen.getByRole('button', { name: 'Open a plan' })).toBeDefined()
  })

  test('GivenTheConnectionLostWhileOpening_WhenTriedAgain_ThenThePlanOpens', async () => {
    const user = userEvent.setup()
    startPlanningCore()
    server.use(http.post(paths.plans, () => HttpResponse.error(), { once: true }))
    renderApp({ path: PLAN_PATH })

    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))
    expect(await screen.findByText('The server could not be reached.')).toBeDefined()
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Plan status: draft')).toBeDefined()
  })
})

describe('reading the plan', () => {
  test('GivenAPublishedCompletedOrAbandonedPlan_WhenShown_ThenItsStateShowsWithNoSolve', async () => {
    for (const [kind, words] of [
      ['PUBLISHED', 'Plan status: published'],
      ['COMPLETED', 'Plan status: completed'],
      ['ABANDONED', 'Plan status: abandoned, never published'],
    ] as const) {
      startPlanningCore({ kind })
      const { unmount } = renderApp({ path: PLAN_PATH })

      expect(await screen.findByText(words), kind).toBeDefined()
      expect(screen.queryByRole('button', { name: 'Solve' }), kind).toBeNull()
      expect(screen.queryByRole('button', { name: 'Open a plan' }), kind).toBeNull()
      unmount()
    }
  })

  test('GivenThePlansCannotBeRead_WhenTriedAgain_ThenThePlanShows', async () => {
    const user = userEvent.setup()
    startPlanningCore({ kind: 'READY' })
    let reachable = false
    server.use(http.get(paths.plans, () => (reachable ? undefined : HttpResponse.error())))
    renderApp({ path: PLAN_PATH })

    const message = await screen.findByRole('alert')
    expect(within(message).getByText('The server could not be reached.')).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Open a plan' })).toBeNull()
    reachable = true
    await user.click(within(message).getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Plan status: ready')).toBeDefined()
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })

  test('GivenAnotherDate_WhenItIsOpened_ThenNothingOfTheFirstDatesPlanStays', async () => {
    startPlanningCore({ kind: 'READY' })
    const { router } = renderApp({ path: PLAN_PATH })
    await screen.findByText('Plan status: ready')

    const nextDate = tomorrowInIsrael(new Date(`${PLAN_DATE}T10:00:00Z`))
    await router.navigate({ to: '/plans/$date', params: { date: nextDate } })

    expect(await screen.findByRole('button', { name: 'Open a plan' })).toBeDefined()
    expect(screen.queryByText('Plan status: ready')).toBeNull()
  })
})
