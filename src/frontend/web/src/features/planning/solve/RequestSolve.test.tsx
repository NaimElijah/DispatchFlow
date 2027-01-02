import { resources } from '@dispatchflow/i18n'
import { focusManager } from '@tanstack/react-query'
import { act, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { expect, onTestFinished, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  JOB_ID,
  paths,
  PLAN_DATE,
  PLAN_ID,
  PLAN_PATH,
  planStatus,
  problem,
  startPlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/** The button that requests the solve, once the plan is read. */
function solveButton(name: 'Plan routes' | 'Plan routes again') {
  return screen.findByRole('button', { name })
}

/** Holds a requested solve back from the fake core until the returned function is called. */
function holdTheSolve() {
  let releaseSolve = () => {}
  const released = new Promise<undefined>((resolve) => {
    releaseSolve = () => resolve(undefined)
  })
  // Lets the held answer go however the test ends, so a failure reads as itself.
  onTestFinished(() => releaseSolve())
  server.use(http.post(paths.solves, () => released))
  return () => releaseSolve()
}

test('GivenADraftPlan_WhenPlanRoutesIsPressed_ThenItSendsIfMatchAndNoLimit', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  core.version = 3
  renderApp({ path: PLAN_PATH })

  await user.click(await solveButton('Plan routes'))

  expect(await screen.findByText(planStatus('Planning routes'))).toBeDefined()
  expect(core.countRequests('POST', paths.solves)).toBe(1)
  const sent = core.requests.find((request) => request.method === 'POST')
  expect(sent?.headers.get('If-Match')).toBe('"3"')
  // The core then takes the planning settings' default (FR-19).
  expect(await sent?.json()).toEqual({})
  // Its version moved, so the plan is read again.
  await waitFor(() => expect(core.countRequests('GET', paths.plan)).toBe(2))
  // The button is gone, so a keyboard user's focus moves to the bar's Plan routes region, not to
  // the page.
  expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Plan routes' }))
})

test('GivenAPlanToSolve_WhenShown_ThenThereIsNoTimeLimitBox', async () => {
  for (const [status, name] of [
    ['DRAFT', 'Plan routes'],
    ['READY', 'Plan routes again'],
  ] as const) {
    startPlanningCore({ kind: status })
    const { unmount } = renderApp({ path: PLAN_PATH })
    await solveButton(name)

    const bar = screen.getByRole('region', { name: 'Plan routes' })
    expect(within(bar).queryByRole('textbox'), status).toBeNull()
    expect(within(bar).queryByText(/time limit/i), status).toBeNull()
    unmount()
  }
})

test('GivenTwoPressesWithNoPause_WhenSolving_ThenOneSolveIsSentAndTheButtonSaysItIsBusy', async () => {
  const core = startPlanningCore({ kind: 'DRAFT' })
  const release = holdTheSolve()
  renderApp({ path: PLAN_PATH })
  const solve = await solveButton('Plan routes')

  fireEvent.click(solve)
  fireEvent.click(solve)

  await waitFor(() => expect(solve.getAttribute('aria-busy')).toBe('true'))
  // Disabled, it would drop a keyboard user's focus to the page.
  expect(solve).toHaveProperty('disabled', false)
  release()
  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(core.countRequests('POST', paths.solves)).toBe(1)
  expect(screen.queryByRole('alert')).toBeNull()
})

test('GivenA412_WhenSolving_ThenThePlanIsRefetchedAndTheDispatcherIsTold', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  const solve = await solveButton('Plan routes')
  const readsBefore = core.countRequests('GET', paths.plan)
  // Another dispatcher's change, which this screen hasn't read.
  core.version = 7

  await user.click(solve)

  const message = await screen.findByRole('alert')
  expect(within(message).getByText(/^The plan changed after it was opened here/)).toBeDefined()
  expect(core.countRequests('GET', paths.plan)).toBeGreaterThan(readsBefore)
  // The reload the dispatcher would otherwise be asked for has already happened.
  expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull()

  // The next solve carries the version just read, and takes the message away.
  await user.click(await solveButton('Plan routes'))
  expect(await screen.findByText(planStatus('Planning routes'))).toBeDefined()
  expect(screen.queryByText(/^The plan changed after/)).toBeNull()
})

test('GivenA412AndThenNoConnection_WhenThePlanIsReadAtLast_ThenOnlyThenIsItCalledCurrent', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  const solve = await solveButton('Plan routes')
  core.version = 7
  let reachable = false
  server.use(http.get(paths.plan, () => (reachable ? undefined : HttpResponse.error())))

  await user.click(solve)

  expect(await screen.findByText('The server could not be reached.')).toBeDefined()
  expect(screen.queryByText(/^The plan changed after it was opened here/)).toBeNull()

  reachable = true
  await user.click(screen.getByRole('button', { name: 'Try again' }))

  expect(await screen.findByText(/^The plan changed after it was opened here/)).toBeDefined()
})

test('GivenAnotherDispatchersSolveRunning_WhenSolving_ThenTheScreenFollowsThatSolve', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  const solveAgain = await solveButton('Plan routes again')
  core.version = 7
  core.status = { kind: 'SOLVING', jobId: JOB_ID }

  await user.click(solveAgain)

  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(screen.getByText(/^The plan changed after it was opened here/)).toBeDefined()
  expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Plan routes' }))
})

test('GivenAPlanReadAsSolvingBeforeA412Arrives_WhenItArrives_ThenTheDispatcherIsStillTold', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'READY' })
  const release = holdTheSolve()
  renderApp({ path: PLAN_PATH })
  const solveAgain = await solveButton('Plan routes again')
  core.version = 7
  core.status = { kind: 'SOLVING', jobId: JOB_ID }
  await user.click(solveAgain)

  // Coming back to the tab reads the plan, which takes the button away.
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(false))
  act(() => focusManager.setFocused(true))
  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(screen.queryByRole('button', { name: 'Plan routes again' })).toBeNull()
  release()

  expect(await screen.findByText(/^The plan changed after it was opened here/)).toBeDefined()
})

test('GivenTheQueueIsFull_WhenSolving_ThenTheRefusalTakesTheFocusAndTheButtonStays', async () => {
  const user = userEvent.setup()
  startPlanningCore({ kind: 'DRAFT' })
  server.use(
    http.post(paths.solves, () => problem(422, 'SOLVE_QUEUE_FULL', { lane: 'DAILY', limit: 5 })),
  )
  renderApp({ path: PLAN_PATH })

  await user.click(await solveButton('Plan routes'))

  const message = await screen.findByRole('alert')
  expect(
    within(message).getByText(
      'The queue is full: it holds at most 5 waiting requests to plan routes.',
    ),
  ).toBeDefined()
  expect(document.activeElement).toBe(message)
  expect(screen.getByRole('button', { name: 'Plan routes' })).toBeDefined()
})

// It happens only when the app and the core are of different releases.
test('GivenARequestTheCoreCannotRead_WhenSolving_ThenTheMessageSaysToReloadTheApp', async () => {
  const user = userEvent.setup()
  startPlanningCore({ kind: 'DRAFT' })
  server.use(
    http.post(paths.solves, () =>
      problem(400, 'INVALID_REQUEST', {}, [{ code: 'REQUIRED', pointer: '/limitSeconds' }]),
    ),
  )
  renderApp({ path: PLAN_PATH })

  await user.click(await solveButton('Plan routes'))

  const { text, nextStep } = resources.en.problems.mismatch
  const message = await screen.findByRole('alert')
  expect(within(message).getByText(`${text} ${nextStep}`)).toBeDefined()
})

test('GivenARuleRefusesTheSolve_WhenSolvingInHebrew_ThenTheRefusalShowsInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  const user = userEvent.setup()
  startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })

  for (const [code, params, words] of [
    ['DATE_IN_PAST', { date: PLAN_DATE }, 'התאריך 26/11/2026 כבר עבר.'],
    ['PLAN_NOT_DRAFT_OR_READY', { plan: PLAN_ID }, 'אי אפשר לחשב מסלולים לתוכנית במצבה הנוכחי.'],
  ] as const) {
    server.use(http.post(paths.solves, () => problem(422, code, params)))

    await user.click(await screen.findByRole('button', { name: 'חישוב מסלולים' }))

    expect(await screen.findByText(words), code).toBeDefined()
  }
})

test('GivenASolveWhoseAnswerIsLost_WhenItWasStoredAllTheSame_ThenTheScreenFollowsIt', async () => {
  const user = userEvent.setup()
  for (const lost of [
    () => HttpResponse.error(),
    () =>
      new HttpResponse('<html>Bad gateway</html>', {
        status: 502,
        headers: { 'Content-Type': 'text/html' },
      }),
  ]) {
    const core = startPlanningCore({ kind: 'DRAFT' })
    server.use(
      http.post(paths.solves, () => {
        core.version += 1
        core.status = { kind: 'SOLVING', jobId: JOB_ID }
        return lost()
      }),
    )
    const { unmount } = renderApp({ path: PLAN_PATH })

    await user.click(await solveButton('Plan routes'))

    expect(await screen.findByText('Waiting in the queue')).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Plan routes' }))
    unmount()
  }
})

test('GivenNoConnectionOrABusyCore_WhenTheSolveIsTriedAgain_ThenItRuns', async () => {
  const user = userEvent.setup()
  for (const [answer, words] of [
    [() => HttpResponse.error(), 'The server could not be reached.'],
    [
      () => problem(503, 'TRY_AGAIN_LATER'),
      'The server is busy and could not finish this just now.',
    ],
  ] as const) {
    const core = startPlanningCore({ kind: 'DRAFT' })
    server.use(http.post(paths.solves, answer, { once: true }))
    const { unmount } = renderApp({ path: PLAN_PATH })

    await user.click(await solveButton('Plan routes'))
    expect(await screen.findByText(words)).toBeDefined()
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Waiting in the queue'), words).toBeDefined()
    expect(core.countRequests('POST', paths.solves), words).toBe(1)
    unmount()
  }
})

test('GivenAPlanPublishedMeanwhile_WhenTheSolveIsRefused_ThenThePlanShowsAsItIs', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  const solveAgain = await solveButton('Plan routes again')
  core.status = { kind: 'PUBLISHED' }

  await user.click(solveAgain)

  expect(await screen.findByText(planStatus('Published'))).toBeDefined()
  expect(screen.queryByRole('button', { name: /^Plan routes/ })).toBeNull()
})

test('GivenAFailureOfTheCore_WhenReloadIsPressed_ThenTheMessageGoesAndThePlanIsReadAgain', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  server.use(http.post(paths.solves, () => problem(500, 'UNEXPECTED_ERROR')))
  renderApp({ path: PLAN_PATH })
  await user.click(await solveButton('Plan routes'))
  const reload = await screen.findByRole('button', { name: 'Reload' })
  // The failure itself has the plan read, since the solve may be stored.
  await waitFor(() => expect(core.countRequests('GET', paths.plan)).toBe(2))

  await user.click(reload)

  await waitFor(() => expect(core.countRequests('GET', paths.plan)).toBe(3))
  expect(screen.queryByRole('alert')).toBeNull()
  expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Plan routes' }))
})

// Of a page's buttons only its main action is filled (ADR-216). A solved plan's is publishing,
// which is not built yet.
test('GivenAPlanNotSolvedYetOrSolved_WhenShown_ThenOnlyTheFirstSolveIsTheMainAction', async () => {
  startPlanningCore({ kind: 'DRAFT' })
  const { unmount } = renderApp({ path: PLAN_PATH })
  const first = await solveButton('Plan routes')
  expect(first.dataset.variant).toBe('filled')
  unmount()

  startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  const again = await solveButton('Plan routes again')
  expect(again.dataset.variant).toBe('default')
})
