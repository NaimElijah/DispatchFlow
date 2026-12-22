import { onlineManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import {
  JOB_ID,
  listed,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  plansOnDate,
  refusal,
  startPlanningCore,
} from '../../test/planningCore.ts'
import { renderApp, TEST_NOW } from '../../test/renderApp.tsx'
import { server } from '../../test/server.ts'
import { tomorrowInIsrael } from '../../lib/deliveryDate.ts'

/** The panel the planning page shows above its map. */
function panel() {
  return screen.findByRole('region', { name: 'Solve' })
}

/** Watches the page from now on, and lists the text of every alert it showed, even for a moment. */
function alertsShown(): () => string[] {
  const texts: string[] = []
  const observer = new MutationObserver(() => {
    for (const alert of document.querySelectorAll('[role="alert"]')) {
      texts.push(alert.textContent)
    }
  })
  observer.observe(document.body, { childList: true, subtree: true })
  onTestFinished(() => observer.disconnect())
  return () => texts
}

/** Makes the browser think it is offline until the test ends, and returns what brings it back. */
function goOffline(): () => void {
  const comeBack = () => onlineManager.setOnline(true)
  onlineManager.setOnline(false)
  onTestFinished(comeBack)
  return comeBack
}

/** Keeps React's and the router's own reports of the caught error out of the test output. */
function silenceTheErrorReport(): void {
  const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined)
  const warnings = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
  onTestFinished(() => {
    errors.mockRestore()
    warnings.mockRestore()
  })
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
        // Oldest first, as the core lists them.
        plansOnDate(PLAN_DATE, [
          listed({ kind: 'CANCELLED' }, '0193a5b0-0000-7000-8000-000000000002'),
          listed({ kind: 'READY' }),
        ]),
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
        core.status = { kind: 'CANCELLED' }
        return plansOnDate(PLAN_DATE, [listed({ kind: 'DRAFT' })])
      }),
    )
    renderApp({ path: PLAN_PATH })

    expect(await screen.findByRole('button', { name: 'Open a plan' })).toBeDefined()
  })

  test('GivenAPlanAnotherDispatcherJustOpened_WhenOpenIsPressed_ThenThatPlanOpens', async () => {
    const user = userEvent.setup()
    const core = startPlanningCore()
    renderApp({ path: PLAN_PATH })
    const open = await screen.findByRole('button', { name: 'Open a plan' })
    core.status = { kind: 'READY' }
    const alerts = alertsShown()

    await user.click(open)

    expect(await screen.findByText('Plan status: ready')).toBeDefined()
    expect(document.activeElement).toBe(await panel())
    // The screen does what the refusal would ask for, so it never shows it.
    expect(alerts()).toEqual([])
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

  test('GivenADoublePress_WhenAPlanIsOpened_ThenOneRequestIsSent', async () => {
    const user = userEvent.setup()
    const core = startPlanningCore()
    renderApp({ path: PLAN_PATH })

    await user.dblClick(await screen.findByRole('button', { name: 'Open a plan' }))

    expect(await screen.findByText('Plan status: draft')).toBeDefined()
    expect(core.count('POST', paths.plans)).toBe(1)
  })

  test('GivenAPlanStoredButItsAnswerLost_WhenOpened_ThenThePlanShows', async () => {
    const user = userEvent.setup()
    for (const lost of [() => HttpResponse.error(), () => refusal(500, 'UNEXPECTED_ERROR')]) {
      const core = startPlanningCore()
      server.use(
        http.post(paths.plans, () => {
          core.status = { kind: 'DRAFT' }
          return lost()
        }),
      )
      const { unmount } = renderApp({ path: PLAN_PATH })

      await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

      expect(await screen.findByText('Plan status: draft')).toBeDefined()
      unmount()
    }
  })

  test('GivenTheCoreFailedToOpenAPlan_WhenReloaded_ThenTheMessageGoesAndItCanBeOpened', async () => {
    const user = userEvent.setup()
    startPlanningCore()
    server.use(http.post(paths.plans, () => refusal(500, 'UNEXPECTED_ERROR'), { once: true }))
    renderApp({ path: PLAN_PATH })
    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

    await user.click(await screen.findByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    await user.click(screen.getByRole('button', { name: 'Open a plan' }))
    expect(await screen.findByText('Plan status: draft')).toBeDefined()
  })

  test('GivenAnAnswerThatBreaksTheContract_WhenAPlanIsOpened_ThenTheErrorPageShows', async () => {
    silenceTheErrorReport()
    const user = userEvent.setup()
    startPlanningCore()
    server.use(
      http.post(
        paths.plans,
        () =>
          new HttpResponse('{"planId":', {
            status: 201,
            headers: { 'Content-Type': 'application/json' },
          }),
      ),
    )
    renderApp({ path: PLAN_PATH })

    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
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

  test('GivenEachPlanStatus_WhenThePanelShows_ThenItsBadgeHasThatStatusesTone', async () => {
    for (const [status, words, tone] of [
      [{ kind: 'DRAFT' }, 'Plan status: draft', 'plain'],
      [{ kind: 'SOLVING', jobId: JOB_ID }, 'Plan status: solving', 'plain'],
      [{ kind: 'READY' }, 'Plan status: ready', 'good'],
      [{ kind: 'PUBLISHED' }, 'Plan status: published', 'good'],
      [{ kind: 'COMPLETED' }, 'Plan status: completed', 'good'],
      [{ kind: 'ABANDONED' }, 'Plan status: abandoned, never published', 'plain'],
    ] as const) {
      startPlanningCore(status)
      const { unmount } = renderApp({ path: PLAN_PATH })

      expect((await screen.findByText(words)).dataset.tone, status.kind).toBe(tone)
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
    // Try again is gone, so the panel takes the focus it had.
    expect(document.activeElement).toBe(await panel())
  })

  test('GivenThePlanItselfCannotBeRead_WhenTriedAgain_ThenItsStateShows', async () => {
    const user = userEvent.setup()
    startPlanningCore({ kind: 'READY' })
    let reachable = false
    server.use(http.get(paths.plan, () => (reachable ? undefined : HttpResponse.error())))
    renderApp({ path: PLAN_PATH })

    const message = await screen.findByRole('alert')
    expect(within(message).getByText('The server could not be reached.')).toBeDefined()
    reachable = true
    await user.click(within(message).getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Plan status: ready')).toBeDefined()
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
  })

  test('GivenTheCoreOutOfReachAsASolveIsAccepted_WhenTriedOnce_ThenTheSolveIsFollowed', async () => {
    const user = userEvent.setup()
    startPlanningCore({ kind: 'DRAFT' })
    renderApp({ path: PLAN_PATH })
    const solve = await screen.findByRole('button', { name: 'Solve' })
    let reachable = false
    const unlessReachable = () => (reachable ? undefined : HttpResponse.error())
    server.use(http.get(paths.plan, unlessReachable), http.get(paths.progress, unlessReachable))
    await user.click(solve)
    await screen.findByText('The server could not be reached.')

    reachable = true
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Waiting in the queue')).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenAPlanWithNoVersion_WhenItIsRead_ThenTheErrorPageShows', async () => {
    silenceTheErrorReport()
    const core = startPlanningCore({ kind: 'DRAFT' })
    server.use(
      http.get(paths.plan, () =>
        HttpResponse.json({ status: core.status, routes: [], dropped: [], excluded: [] }),
      ),
    )
    renderApp({ path: PLAN_PATH })

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
  })

  test('GivenABrowserThatIsOffline_WhenTheScreenOpens_ThenItSaysSoAndReadsOnceItIsBack', async () => {
    startPlanningCore({ kind: 'READY' })
    const comeBack = goOffline()
    let reachable = false
    server.use(http.get(paths.plans, () => (reachable ? undefined : HttpResponse.error())))
    renderApp({ path: PLAN_PATH })
    expect(await screen.findByText('The server could not be reached.')).toBeDefined()

    reachable = true
    act(comeBack)

    expect(await screen.findByText('Plan status: ready')).toBeDefined()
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

  test('GivenARefusalOnOneDate_WhenADateSeenBeforeIsOpened_ThenTheRefusalIsNotOnIt', async () => {
    const user = userEvent.setup()
    startPlanningCore()
    server.use(http.post(paths.plans, () => refusal(422, 'DATE_IN_PAST', { date: PLAN_DATE })))
    const nextDate = tomorrowInIsrael(new Date(`${PLAN_DATE}T10:00:00Z`))
    const { router } = renderApp({ path: `/plans/${nextDate}` })
    await screen.findByRole('button', { name: 'Open a plan' })
    const planDate = tomorrowInIsrael(TEST_NOW)
    await router.navigate({ to: '/plans/$date', params: { date: planDate } })
    await screen.findByRole('heading', { level: 1, name: 'Plan for 26/11/2026' })
    await user.click(await screen.findByRole('button', { name: 'Open a plan' }))
    await screen.findByText('The date 26/11/2026 has already passed.')

    await router.navigate({ to: '/plans/$date', params: { date: nextDate } })

    await screen.findByRole('heading', { level: 1, name: 'Plan for 27/11/2026' })
    expect(screen.queryByRole('alert')).toBeNull()
  })
})
