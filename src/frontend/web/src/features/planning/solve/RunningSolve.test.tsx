import { act, screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw/http'
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  buildingMatrix,
  failed,
  JOB_ID,
  paths,
  PLAN_PATH,
  queued,
  searchingFor,
  startPlanningCore,
  succeeded,
} from '../../../test/planningCore.ts'
import { renderApp, TEST_NOW } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import { SOLVE_READ_INTERVAL_MS } from '../planQueries.ts'

const SECOND_MS = 1000

// The faked clock also runs on by itself, at the real one's pace, so the requests' own timers and
// Testing Library's waiting still work; each test moves it on by whole intervals.
beforeEach(() => {
  vi.useFakeTimers({
    toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
    shouldAdvanceTime: true,
  })
  vi.setSystemTime(TEST_NOW)
})
afterEach(() => {
  vi.useRealTimers()
})

/** Moves the clock on, and lets what it started finish rendering. */
async function pass(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms))
}

/** A core whose plan is being solved, and the screen opened on it. */
function openWhileSolving(progress = queued()) {
  const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
  core.progress = progress
  renderApp({ path: PLAN_PATH })
  return core
}

test('GivenAJobWaitingOrBuildingItsMatrix_WhenProgressArrives_ThenThePhaseIsAnnounced', async () => {
  const core = openWhileSolving(queued())

  const status = await screen.findByRole('status')
  await waitFor(() => expect(status.textContent).toContain('Waiting in the queue'))
  // 10:00 UTC is 12:00 in Israel, whatever the computer's zone.
  expect(screen.getByText('12:00').tagName).toBe('TIME')
  expect(screen.queryByRole('progressbar')).toBeNull()

  core.progress = buildingMatrix()
  await pass(SOLVE_READ_INTERVAL_MS)

  await waitFor(() => expect(status.textContent).toContain('Working out the travel times'))
})

test('GivenARunningJob_WhenProgressArrives_ThenTheElapsedTimeOfTheLimitShows', async () => {
  openWhileSolving(searchingFor(18))

  const bar = await screen.findByRole('progressbar', { name: 'Search time' })
  expect(bar.getAttribute('aria-valuenow')).toBe('18')
  expect(bar.getAttribute('aria-valuemax')).toBe('45')
  expect(bar.getAttribute('aria-valuetext')).toBe('18 sec of 45 sec')
  expect(screen.getByText('18 sec of 45 sec')).toBeDefined()
  // The seconds tick, so they stay out of what a screen reader is told of by itself.
  expect(screen.getByRole('status').textContent).toBe(
    'Plan status: solvingSearching for the best routes',
  )
})

test('GivenAComputersClockThatIsWrong_WhenProgressArrives_ThenTheElapsedTimeIsTheServers', async () => {
  vi.setSystemTime(new Date('2031-01-01T00:00:00Z'))
  openWhileSolving(searchingFor(18))

  expect(await screen.findByText('18 sec of 45 sec')).toBeDefined()
})

test('GivenARunningJob_WhenSecondsPassBetweenAnswers_ThenTheElapsedTimeCountsOn', async () => {
  const core = openWhileSolving(searchingFor(18))
  await screen.findByText('18 sec of 45 sec')
  const reads = core.count('GET', paths.progress)

  await pass(SECOND_MS)

  expect(screen.getByText('19 sec of 45 sec')).toBeDefined()
  expect(core.count('GET', paths.progress)).toBe(reads)
})

test('GivenAJobPastItsLimit_WhenProgressArrives_ThenTheOverrunShows', async () => {
  openWhileSolving(searchingFor(48))

  expect(await screen.findByText('Past its limit of 45 sec by 3 sec')).toBeDefined()
  const bar = screen.getByRole('progressbar', { name: 'Search time' })
  expect(bar.getAttribute('aria-valuenow')).toBe('45')
  expect(bar.getAttribute('aria-valuetext')).toBe('Past its limit of 45 sec by 3 sec')
})

test('GivenARunningJob_WhenTheIntervalPasses_ThenItsProgressIsReadAgain', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 45 sec')
  const reads = core.count('GET', paths.progress)
  core.progress = searchingFor(30)

  await pass(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('30 sec of 45 sec')).toBeDefined()
  expect(core.count('GET', paths.progress)).toBe(reads + 1)
})

test('GivenAJobThatIsFinishedOrFailed_WhenItsProgressArrives_ThenPollingStops', async () => {
  for (const ended of [succeeded(), failed('SOLVER_FAILED')]) {
    const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
    core.progress = searchingFor(10)
    const { unmount } = renderApp({ path: PLAN_PATH })
    await screen.findByText('10 sec of 45 sec')

    core.status = { kind: 'READY' }
    core.progress = ended
    await pass(SOLVE_READ_INTERVAL_MS)
    await screen.findByText('Plan status: ready')
    const progressReads = core.count('GET', paths.progress)
    const planReads = core.count('GET', paths.plan)

    await pass(5 * SOLVE_READ_INTERVAL_MS)

    expect(core.count('GET', paths.progress), ended.phase.kind).toBe(progressReads)
    expect(core.count('GET', paths.plan), ended.phase.kind).toBe(planReads)
    unmount()
  }
})

test('GivenAJobThatEnded_WhenPollingStops_ThenThePlanIsReadUntilItTakesTheResult', async () => {
  const core = openWhileSolving(searchingFor(44))
  await screen.findByText('44 sec of 45 sec')

  // The job has ended, and the plan hasn't taken its result yet.
  core.progress = succeeded()
  await pass(SOLVE_READ_INTERVAL_MS)
  await waitFor(() =>
    expect(screen.getByRole('status').textContent).toBe('Plan status: solvingFinishing'),
  )
  const reads = core.count('GET', paths.plan)
  await pass(SOLVE_READ_INTERVAL_MS)
  expect(core.count('GET', paths.plan)).toBeGreaterThan(reads)
  expect(screen.queryByRole('button', { name: 'Solve' })).toBeNull()

  core.status = { kind: 'READY' }
  core.version += 1
  await pass(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('Plan status: ready')).toBeDefined()
  expect(screen.getByText('The solve has finished.')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Solve' })).toBeDefined()
})

test('GivenTheConnectionLostWhileAJobRuns_WhenItComesBack_ThenTheScreenFollowsTheJobAgain', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 45 sec')
  let reachable = false
  server.use(http.get(paths.progress, () => (reachable ? undefined : HttpResponse.error())))

  await pass(SOLVE_READ_INTERVAL_MS)
  expect(await screen.findByText('The server could not be reached.')).toBeDefined()
  // What was last known stays, and the time never passes the limit on the browser's word alone.
  await pass(60 * SECOND_MS)
  expect(screen.getByText('45 sec of 45 sec')).toBeDefined()

  reachable = true
  core.progress = searchingFor(40)
  await pass(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('40 sec of 45 sec')).toBeDefined()
  expect(screen.queryByText('The server could not be reached.')).toBeNull()
})

test('GivenAJobTheCoreRefusesToShow_WhenItIsRead_ThenItIsNotAskedForOverAndOver', async () => {
  const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
  let asked = 0
  server.use(
    http.get(paths.progress, () => {
      asked += 1
      return HttpResponse.json(
        {
          type: 'about:blank',
          title: 'Not found',
          status: 404,
          code: 'NOT_FOUND',
          params: {},
          traceId: '0af7651916cd43dd8448eb211c80319c',
        },
        { status: 404, headers: { 'Content-Type': 'application/problem+json' } },
      )
    }),
  )
  renderApp({ path: PLAN_PATH })
  await screen.findByText('This record no longer exists.')

  await pass(5 * SOLVE_READ_INTERVAL_MS)

  expect(asked).toBe(1)
  expect(core.count('GET', paths.plan)).toBe(1)
})

test('GivenARunningJob_WhenShownInHebrew_ThenTheTimesAndThePhaseAreInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  openWhileSolving(searchingFor(18))

  expect(await screen.findByText(/^\D*18\D+45\D*$/)).toBeDefined()
  expect(screen.getByText('מתבצע חיפוש של המסלולים הטובים ביותר')).toBeDefined()
})
