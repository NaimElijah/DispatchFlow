import { resources } from '@dispatchflow/i18n'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  JOB_ID,
  paths,
  PLAN_DATE,
  PLAN_ID,
  PLAN_PATH,
  planStatus,
  refusal,
  startPlanningCore,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/** The form's one field, named with its unit. */
function limitField() {
  return screen.findByRole('textbox', { name: /^Time limit/ })
}

test('GivenADraftPlan_WhenSolveIsPressed_ThenItSendsIfMatchAndTheLimit', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  core.version = 3
  renderApp({ path: PLAN_PATH })
  const limit = await limitField()
  expect(limit).toHaveProperty('value', '45')

  await user.clear(limit)
  await user.type(limit, '20')
  await user.click(screen.getByRole('button', { name: 'Solve' }))

  expect(await screen.findByText(planStatus('Solving'))).toBeDefined()
  expect(core.count('POST', paths.solves)).toBe(1)
  const sent = core.requests.find((request) => request.method === 'POST')
  expect(sent?.headers.get('If-Match')).toBe('"3"')
  expect(await sent?.json()).toEqual({ limitSeconds: 20 })
  // Its version moved, so the plan is read again.
  await waitFor(() => expect(core.count('GET', paths.plan)).toBe(2))
  // The form is gone, so a keyboard user's focus moves to the panel, not to the page.
  expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Solve' }))
})

test('GivenALimitOf4Seconds_WhenSubmitted_ThenTheFormRefusesIt', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  const limit = await limitField()

  await user.clear(limit)
  await user.type(limit, '4')
  await user.click(screen.getByRole('button', { name: 'Solve' }))

  expect(await screen.findByText(/less than the smallest value allowed/)).toBeDefined()
  expect(limit.getAttribute('aria-invalid')).toBe('true')
  expect(document.activeElement).toBe(limit)
  expect(core.count('POST', paths.solves)).toBe(0)
})

test('GivenA412_WhenSolving_ThenThePlanIsRefetchedAndTheDispatcherIsTold', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  const limit = await limitField()
  await user.clear(limit)
  await user.type(limit, '20')
  const readsBefore = core.count('GET', paths.plan)
  // Another dispatcher's change, which this screen hasn't read.
  core.version = 7

  await user.click(screen.getByRole('button', { name: 'Solve' }))

  const message = await screen.findByRole('alert')
  expect(within(message).getByText(/^The plan changed after it was opened here/)).toBeDefined()
  expect(core.count('GET', paths.plan)).toBeGreaterThan(readsBefore)
  // The reload the dispatcher would otherwise be asked for has already happened.
  expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull()

  // The next solve carries the version just read and the limit still in the form, and takes the
  // message away.
  await user.click(await screen.findByRole('button', { name: 'Solve' }))
  expect(await screen.findByText(planStatus('Solving'))).toBeDefined()
  expect(screen.queryByText(/^The plan changed after/)).toBeNull()
  expect(core.limitSeconds).toBe(20)
})

test('GivenA412AndThenNoConnection_WhenThePlanIsReadAtLast_ThenOnlyThenIsItCalledCurrent', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  await limitField()
  core.version = 7
  let reachable = false
  server.use(http.get(paths.plan, () => (reachable ? undefined : HttpResponse.error())))

  await user.click(screen.getByRole('button', { name: 'Solve' }))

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
  await limitField()
  core.version = 7
  core.status = { kind: 'SOLVING', jobId: JOB_ID }

  await user.click(screen.getByRole('button', { name: 'Solve again' }))

  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(screen.getByText(/^The plan changed after it was opened here/)).toBeDefined()
  expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Solve' }))
})

test('GivenTheQueueIsFull_WhenSolving_ThenTheRefusalSaysSoAndTheFormStays', async () => {
  const user = userEvent.setup()
  startPlanningCore({ kind: 'DRAFT' })
  server.use(
    http.post(paths.solves, () => refusal(422, 'SOLVE_QUEUE_FULL', { lane: 'DAILY', limit: 5 })),
  )
  renderApp({ path: PLAN_PATH })
  await limitField()

  await user.click(screen.getByRole('button', { name: 'Solve' }))

  expect(
    await screen.findByText('The queue is full: it holds at most 5 waiting solves.'),
  ).toBeDefined()
  expect(screen.getByRole('button', { name: 'Solve' })).toBeDefined()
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
    server.use(http.post(paths.solves, () => refusal(422, code, params)))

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
    await limitField()

    await user.click(screen.getByRole('button', { name: 'Solve' }))

    expect(await screen.findByText('Waiting in the queue')).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Solve' }))
    unmount()
  }
})

test('GivenNoConnectionOrABusyCore_WhenTheSolveIsTriedAgain_ThenItRuns', async () => {
  const user = userEvent.setup()
  for (const [answer, words] of [
    [() => HttpResponse.error(), 'The server could not be reached.'],
    [
      () => refusal(503, 'TRY_AGAIN_LATER'),
      'The server is busy and could not finish this just now.',
    ],
  ] as const) {
    const core = startPlanningCore({ kind: 'DRAFT' })
    server.use(http.post(paths.solves, answer, { once: true }))
    const { unmount } = renderApp({ path: PLAN_PATH })
    await limitField()

    await user.click(screen.getByRole('button', { name: 'Solve' }))
    expect(await screen.findByText(words)).toBeDefined()
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Waiting in the queue'), words).toBeDefined()
    expect(core.count('POST', paths.solves), words).toBe(1)
    unmount()
  }
})

test('GivenAPlanPublishedMeanwhile_WhenTheSolveIsRefused_ThenThePlanShowsAsItIs', async () => {
  const user = userEvent.setup()
  const core = startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  await limitField()
  core.status = { kind: 'PUBLISHED' }

  await user.click(screen.getByRole('button', { name: 'Solve again' }))

  expect(await screen.findByText(planStatus('Published'))).toBeDefined()
  expect(screen.queryByRole('button', { name: /^Solve/ })).toBeNull()
})

test('GivenARefusedLimit_WhenTheLanguageIsChangedInTheBar_ThenTheRefusalTurnsHebrewAndTheInputStays', async () => {
  const user = userEvent.setup()
  startPlanningCore({ kind: 'DRAFT' })
  renderApp({ path: PLAN_PATH })
  const limit = await limitField()
  await user.clear(limit)
  await user.type(limit, '4')
  await user.click(screen.getByRole('button', { name: 'Solve' }))
  expect(await screen.findByText(/less than the smallest value allowed/)).toBeDefined()

  await user.click(screen.getByRole('button', { name: 'עברית' }))

  const hebrew = resources.he.problems.codes.TOO_SMALL
  expect(await screen.findByText(`${hebrew.text} ${hebrew.nextStep}`)).toBeDefined()
  expect(screen.queryByText(/less than the smallest value allowed/)).toBeNull()
  expect(limit).toHaveProperty('value', '4')
})

// Of a page's buttons only its main action is filled (ADR-216): once solved, that is publishing.
test('GivenAPlanNotSolvedYetOrSolved_WhenShown_ThenOnlyTheFirstSolveIsTheMainAction', async () => {
  startPlanningCore({ kind: 'DRAFT' })
  const { unmount } = renderApp({ path: PLAN_PATH })
  const first = await screen.findByRole('button', { name: 'Solve' })
  expect(first.dataset.variant).toBe('filled')
  unmount()

  startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  const again = await screen.findByRole('button', { name: 'Solve again' })
  expect(again.dataset.variant).toBe('default')
})
