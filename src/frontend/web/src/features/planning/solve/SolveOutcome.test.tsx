import { focusManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { expect, onTestFinished, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  failed,
  JOB_ID,
  listedPlan,
  paths,
  PLAN_DATE,
  PLAN_PATH,
  plansOnDate,
  planStatus,
  progressOf,
  queued,
  solveQueuedAs,
  problem,
  startPlanningCore,
  succeeded,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/**
 * A core whose solves end before the screen first asks about them: the plan has already taken the
 * end by the time it is read again, so only the solve's own answer named the job.
 */
function startCoreFailingSolves(reason: string) {
  const core = startPlanningCore({ kind: 'DRAFT' })
  core.progress = failed(reason)
  server.use(
    http.post(paths.solves, () => {
      core.version += 2
      return solveQueuedAs(JOB_ID)
    }),
  )
  return core
}

test('GivenAFailedJob_WhenProgressArrives_ThenItsReasonShowsInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  const user = userEvent.setup()
  startCoreFailingSolves('NO_ORDERS')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'חישוב מסלולים' }))

  const message = await screen.findByRole('alert')
  expect(within(message).getByText('אין הזמנות לחלוקה בתאריך הזה.')).toBeDefined()
  expect(within(message).getByText('יש להוסיף או לייבא הזמנות לתאריך הזה ולחשב שוב.')).toBeDefined()
})

test('GivenAJobThatFailedBeforeItWasFirstRead_WhenSolvedAgain_ThenTheNextSolveRuns', async () => {
  const user = userEvent.setup()
  const core = startCoreFailingSolves('OPTIMIZER_UNAVAILABLE')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))

  const message = await screen.findByRole('alert')
  expect(
    within(message).getByText('The service that works out the routes could not be reached.'),
  ).toBeDefined()
  expect(await screen.findByText(planStatus('Draft'))).toBeDefined()

  // The second solve sends the version the plan was read at after the failure, and follows its job.
  const secondJob = '0193a5b0-0000-7000-8000-00000000000b'
  const versions: (string | null)[] = []
  server.use(
    http.post(paths.solves, ({ request }) => {
      versions.push(request.headers.get('If-Match'))
      core.status = { kind: 'SOLVING', jobId: secondJob }
      return solveQueuedAs(secondJob)
    }),
    http.get(`/api/v1/solve-jobs/${secondJob}`, () => progressOf(secondJob, 45, queued())),
  )
  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))

  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(versions).toEqual(['"2"'])
  expect(screen.queryByRole('alert')).toBeNull()
})

test('GivenAReasonTheAppDoesNotKnow_WhenTheJobFails_ThenAGenericTextShowsAndNotTheReason', async () => {
  const user = userEvent.setup()
  startCoreFailingSolves('SOMETHING_BRAND_NEW')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))

  expect(await screen.findByText('The routes could not be planned.')).toBeDefined()
  expect(document.body.textContent).not.toContain('SOMETHING_BRAND_NEW')
})

test('GivenAPlanSolvedEarlier_WhenTheScreenOpens_ThenNoOutcomeIsClaimed', async () => {
  const core = startPlanningCore({ kind: 'READY' })
  core.progress = succeeded()
  renderApp({ path: PLAN_PATH })

  expect(await screen.findByText(planStatus('Ready'))).toBeDefined()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(core.countRequests('GET', paths.progress)).toBe(0)
})

test('GivenAFailedSolveOnTheScreen_WhenAnotherDispatcherSolvesThePlan_ThenTheOldReasonGoes', async () => {
  const user = userEvent.setup()
  const core = startCoreFailingSolves('OPTIMIZER_UNAVAILABLE')
  renderApp({ path: PLAN_PATH })
  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))
  await screen.findByRole('alert')
  await screen.findByText(planStatus('Draft'))

  // It was solved while this tab was hidden.
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(false))
  core.version += 2
  core.status = { kind: 'READY' }
  act(() => focusManager.setFocused(true))

  expect(await screen.findByText(planStatus('Ready'))).toBeDefined()
  await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
})

// A new plan's versions count from 0 again, so one can match the version the last plan failed at.
test('GivenAFailedSolveOnAPlanCancelledSince_WhenAnotherPlanIsOpened_ThenTheOldReasonIsNotOnIt', async () => {
  const user = userEvent.setup()
  const core = startCoreFailingSolves('SOLVER_FAILED')
  renderApp({ path: PLAN_PATH })
  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))
  const reason = 'The search for routes failed before it finished.'
  expect(await screen.findByText(reason)).toBeDefined()

  // Another dispatcher cancels the plan, which this screen learns when its next solve is refused.
  core.status = { kind: 'CANCELLED' }
  core.version += 1
  server.use(http.post(paths.solves, () => problem(412, 'STALE_VERSION')))
  await user.click(await screen.findByRole('button', { name: 'Plan routes' }))
  const nextPlanId = '0193a5b0-0000-7000-8000-000000000002'
  server.use(
    http.post(paths.plans, () => HttpResponse.json({ planId: nextPlanId }, { status: 201 })),
    http.get(paths.plans, () =>
      plansOnDate(PLAN_DATE, [
        listedPlan({ kind: 'CANCELLED' }),
        listedPlan({ kind: 'DRAFT' }, nextPlanId),
      ]),
    ),
    http.get(`/api/v1/plans/${nextPlanId}`, () =>
      HttpResponse.json(
        {
          planId: nextPlanId,
          date: PLAN_DATE,
          status: { kind: 'DRAFT' },
          routes: [],
          dropped: [],
          excluded: [],
        },
        { headers: { ETag: '"2"' } },
      ),
    ),
  )
  await user.click(await screen.findByRole('button', { name: 'Open a plan' }))

  expect(await screen.findByText(planStatus('Draft'))).toBeDefined()
  expect(screen.queryByText(reason)).toBeNull()
})
