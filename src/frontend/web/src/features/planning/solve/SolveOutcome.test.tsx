import { focusManager } from '@tanstack/react-query'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http } from 'msw/http'
import { expect, onTestFinished, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  failed,
  JOB_ID,
  paths,
  PLAN_PATH,
  progressOf,
  queued,
  queuedAs,
  startPlanningCore,
  succeeded,
} from '../../../test/planningCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/**
 * A core whose solves end before the screen first asks about them: the plan has already taken the
 * end by the time it is read again, so only the solve's own answer named the job.
 */
function coreWhoseSolvesEndAtOnce(reason: string) {
  const core = startPlanningCore({ kind: 'DRAFT' })
  core.progress = failed(reason)
  server.use(
    http.post(paths.solves, () => {
      core.version += 2
      return queuedAs(JOB_ID)
    }),
  )
  return core
}

test('GivenAFailedJob_WhenProgressArrives_ThenItsReasonShowsInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  const user = userEvent.setup()
  coreWhoseSolvesEndAtOnce('NO_ORDERS')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'חישוב מסלולים' }))

  const message = await screen.findByRole('alert')
  expect(within(message).getByText('אין הזמנות לחלוקה בתאריך הזה.')).toBeDefined()
  expect(within(message).getByText('יש להוסיף או לייבא הזמנות לתאריך הזה ולחשב שוב.')).toBeDefined()
})

test('GivenAJobThatFailedBeforeItWasFirstRead_WhenSolvedAgain_ThenTheNextSolveRuns', async () => {
  const user = userEvent.setup()
  const core = coreWhoseSolvesEndAtOnce('OPTIMIZER_UNAVAILABLE')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'Solve' }))

  const message = await screen.findByRole('alert')
  expect(
    within(message).getByText('The service that works out the routes could not be reached.'),
  ).toBeDefined()
  expect(await screen.findByText('Plan status: draft')).toBeDefined()

  // The second solve sends the version the plan was read at after the failure, and follows its job.
  const secondJob = '0193a5b0-0000-7000-8000-00000000000b'
  const versions: (string | null)[] = []
  server.use(
    http.post(paths.solves, ({ request }) => {
      versions.push(request.headers.get('If-Match'))
      core.status = { kind: 'SOLVING', jobId: secondJob }
      return queuedAs(secondJob)
    }),
    http.get(`/api/v1/solve-jobs/${secondJob}`, () => progressOf(secondJob, 45, queued())),
  )
  await user.click(await screen.findByRole('button', { name: 'Solve' }))

  expect(await screen.findByText('Waiting in the queue')).toBeDefined()
  expect(versions).toEqual(['"2"'])
  expect(screen.queryByRole('alert')).toBeNull()
})

test('GivenAReasonTheAppDoesNotKnow_WhenTheJobFails_ThenAGenericTextShowsAndNotTheReason', async () => {
  const user = userEvent.setup()
  coreWhoseSolvesEndAtOnce('SOMETHING_BRAND_NEW')
  renderApp({ path: PLAN_PATH })

  await user.click(await screen.findByRole('button', { name: 'Solve' }))

  expect(await screen.findByText('The solve failed.')).toBeDefined()
  expect(document.body.textContent).not.toContain('SOMETHING_BRAND_NEW')
})

test('GivenAPlanSolvedEarlier_WhenTheScreenOpens_ThenNoOutcomeIsClaimed', async () => {
  const core = startPlanningCore({ kind: 'READY' })
  core.progress = succeeded()
  renderApp({ path: PLAN_PATH })

  expect(await screen.findByText('Plan status: ready')).toBeDefined()
  expect(screen.queryByRole('alert')).toBeNull()
  expect(core.count('GET', paths.progress)).toBe(0)
})

test('GivenAFailedSolveOnTheScreen_WhenAnotherDispatcherSolvesThePlan_ThenTheOldReasonGoes', async () => {
  const user = userEvent.setup()
  const core = coreWhoseSolvesEndAtOnce('OPTIMIZER_UNAVAILABLE')
  renderApp({ path: PLAN_PATH })
  await user.click(await screen.findByRole('button', { name: 'Solve' }))
  await screen.findByRole('alert')
  await screen.findByText('Plan status: draft')

  // It was solved while this tab was hidden.
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(false))
  core.version += 2
  core.status = { kind: 'READY' }
  act(() => focusManager.setFocused(true))

  expect(await screen.findByText('Plan status: ready')).toBeDefined()
  await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
})
