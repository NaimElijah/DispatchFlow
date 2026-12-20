import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  failed,
  JOB_ID,
  paths,
  PLAN_PATH,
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
      return HttpResponse.json(
        { jobId: JOB_ID },
        { status: 202, headers: { Location: paths.progress } },
      )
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
      return HttpResponse.json({ jobId: secondJob }, { status: 202 })
    }),
    http.get(`/api/v1/solve-jobs/${secondJob}`, () =>
      HttpResponse.json({
        jobId: secondJob,
        planId: paths.plan.split('/').at(-1),
        limitSeconds: 45,
        requestedAt: '2026-11-25T10:01:00Z',
        phase: { kind: 'QUEUED' },
        asOf: '2026-11-25T10:01:00Z',
      }),
    ),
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
