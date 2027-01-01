import { focusManager, onlineManager } from '@tanstack/react-query'
import { act, fireEvent, screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw/http'
import { afterEach, beforeEach, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  buildingMatrix,
  failed,
  JOB_ID,
  paths,
  PLAN_PATH,
  planStatus,
  queued,
  problem,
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
async function advanceClock(ms: number) {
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
  await advanceClock(SOLVE_READ_INTERVAL_MS)

  await waitFor(() => expect(status.textContent).toContain('Working out the travel times'))
})

test('GivenARunningJob_WhenProgressArrives_ThenTheElapsedTimeOfTheLimitShows', async () => {
  openWhileSolving(searchingFor(18))

  const bar = await screen.findByRole('progressbar', { name: 'Search time' })
  expect(bar.getAttribute('aria-valuenow')).toBe('18')
  expect(bar.getAttribute('aria-valuemax')).toBe('30')
  expect(bar.getAttribute('aria-valuetext')).toBe('18 sec of 30 sec')
  expect(screen.getByText('18 sec of 30 sec')).toBeDefined()
  // The seconds tick, so they stay out of what a screen reader is told of by itself.
  expect(screen.getByRole('status').textContent).toBe(
    'Plan status: Planning routesSearching for the best routes',
  )
})

test('GivenAComputersClockThatIsWrong_WhenProgressArrives_ThenTheElapsedTimeIsTheServers', async () => {
  vi.setSystemTime(new Date('2031-01-01T00:00:00Z'))
  openWhileSolving(searchingFor(18))

  expect(await screen.findByText('18 sec of 30 sec')).toBeDefined()
})

test('GivenARunningJob_WhenSecondsPassBetweenAnswers_ThenTheElapsedTimeCountsOn', async () => {
  const core = openWhileSolving(searchingFor(18))
  await screen.findByText('18 sec of 30 sec')
  const reads = core.countRequests('GET', paths.progress)

  await advanceClock(SECOND_MS)

  expect(screen.getByText('19 sec of 30 sec')).toBeDefined()
  expect(core.countRequests('GET', paths.progress)).toBe(reads)
})

test('GivenAJobPastItsLimit_WhenProgressArrives_ThenTheOverrunShows', async () => {
  openWhileSolving(searchingFor(33))

  expect(await screen.findByText('Past its limit of 30 sec by 3 sec')).toBeDefined()
  const bar = screen.getByRole('progressbar', { name: 'Search time' })
  expect(bar.getAttribute('aria-valuenow')).toBe('30')
  expect(bar.getAttribute('aria-valuetext')).toBe('Past its limit of 30 sec by 3 sec')
})

test('GivenARunningJob_WhenTheIntervalPasses_ThenItsProgressIsReadAgain', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 30 sec')
  const reads = core.countRequests('GET', paths.progress)
  core.progress = searchingFor(25)

  await advanceClock(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('25 sec of 30 sec')).toBeDefined()
  expect(core.countRequests('GET', paths.progress)).toBe(reads + 1)
})

test('GivenAJobThatIsFinishedOrFailed_WhenItsProgressArrives_ThenPollingStops', async () => {
  for (const ended of [succeeded(), failed('SOLVER_FAILED')]) {
    const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
    core.progress = searchingFor(10)
    const { unmount } = renderApp({ path: PLAN_PATH })
    await screen.findByText('10 sec of 30 sec')

    core.status = { kind: 'READY' }
    core.progress = ended
    await advanceClock(SOLVE_READ_INTERVAL_MS)
    await screen.findByText(planStatus('Ready'))
    const progressReads = core.countRequests('GET', paths.progress)
    const planReads = core.countRequests('GET', paths.plan)

    await advanceClock(5 * SOLVE_READ_INTERVAL_MS)

    expect(core.countRequests('GET', paths.progress), ended.phase.kind).toBe(progressReads)
    expect(core.countRequests('GET', paths.plan), ended.phase.kind).toBe(planReads)
    unmount()
  }
})

test('GivenAJobThatEnded_WhenPollingStops_ThenThePlanIsReadUntilItTakesTheResult', async () => {
  const core = openWhileSolving(searchingFor(29))
  await screen.findByText('29 sec of 30 sec')

  // The job has ended, and the plan hasn't taken its result yet.
  core.progress = succeeded()
  await advanceClock(SOLVE_READ_INTERVAL_MS)
  await waitFor(() =>
    expect(screen.getByRole('status').textContent).toBe('Plan status: Planning routesFinishing'),
  )
  const reads = core.countRequests('GET', paths.plan)
  await advanceClock(SOLVE_READ_INTERVAL_MS)
  expect(core.countRequests('GET', paths.plan)).toBeGreaterThan(reads)
  expect(screen.queryByRole('button', { name: /^Plan routes/ })).toBeNull()
  // Nothing says the plan is ready until it is.
  expect(screen.queryByRole('alert')).toBeNull()

  core.status = { kind: 'READY' }
  core.version += 1
  await advanceClock(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText(planStatus('Ready'))).toBeDefined()
  expect(screen.getByText('The routes are planned.')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Plan routes again' })).toBeDefined()
})

test('GivenTheConnectionLostWhileAJobRuns_WhenItComesBack_ThenTheScreenFollowsTheJobAgain', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 30 sec')
  let reachable = false
  server.use(http.get(paths.progress, () => (reachable ? undefined : HttpResponse.error())))

  await advanceClock(SOLVE_READ_INTERVAL_MS)
  expect(await screen.findByText('The server could not be reached.')).toBeDefined()
  // What was last known stays, and the time never passes the limit on the browser's word alone.
  await advanceClock(60 * SECOND_MS)
  expect(screen.getByText('30 sec of 30 sec')).toBeDefined()

  reachable = true
  core.progress = searchingFor(22)
  await advanceClock(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('22 sec of 30 sec')).toBeDefined()
  expect(screen.queryByText('The server could not be reached.')).toBeNull()
})

test('GivenAPlanTheCoreStopsShowing_WhenItsJobHasEnded_ThenItIsNotAskedForOverAndOver', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 30 sec')
  let asked = 0
  server.use(
    http.get(paths.plan, () => {
      asked += 1
      return problem(404, 'NOT_FOUND')
    }),
  )
  core.progress = succeeded()
  await advanceClock(SOLVE_READ_INTERVAL_MS)
  await screen.findByText('This record no longer exists.')
  const askedByThen = asked

  await advanceClock(5 * SOLVE_READ_INTERVAL_MS)

  expect(asked).toBe(askedByThen)
})

test('GivenTheFirstReadOfAJobFails_WhenTimePasses_ThenItsMessageStaysStillUntilTriedAgain', async () => {
  const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
  core.progress = searchingFor(10)
  let works = false
  server.use(http.get(paths.progress, () => (works ? undefined : problem(500, 'UNEXPECTED_ERROR'))))
  renderApp({ path: PLAN_PATH })
  const message = await screen.findByRole('alert')

  await advanceClock(5 * SOLVE_READ_INTERVAL_MS)

  // The same element, so a screen reader hears it once and its button stays under the pointer.
  expect(screen.getByRole('alert')).toBe(message)
  works = true
  fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
  expect(await screen.findByText('10 sec of 30 sec')).toBeDefined()
})

test('GivenABrowserThatGoesOffline_WhenAJobRuns_ThenTheDispatcherIsTold', async () => {
  openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 30 sec')
  server.use(http.get(paths.progress, () => HttpResponse.error()))
  onTestFinished(() => onlineManager.setOnline(true))
  act(() => onlineManager.setOnline(false))

  await advanceClock(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('The server could not be reached.')).toBeDefined()
})

test('GivenAHiddenTab_WhenTimePasses_ThenNothingIsReadUntilItShowsAgain', async () => {
  const core = openWhileSolving(searchingFor(10))
  await screen.findByText('10 sec of 30 sec')
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(false))
  const reads = core.countRequests('GET', paths.progress)

  await advanceClock(5 * SOLVE_READ_INTERVAL_MS)
  expect(core.countRequests('GET', paths.progress)).toBe(reads)

  core.progress = searchingFor(25)
  act(() => focusManager.setFocused(true))

  expect(await screen.findByText('25 sec of 30 sec')).toBeDefined()
})

test('GivenAPlanAnotherDispatcherIsSolving_WhenThatSolveEnds_ThenOnlyItsEndShows', async () => {
  const core = startPlanningCore({ kind: 'READY' })
  renderApp({ path: PLAN_PATH })
  const solve = await screen.findByRole('button', { name: 'Plan routes again' })
  core.version = 7
  core.status = { kind: 'SOLVING', jobId: JOB_ID }
  core.progress = searchingFor(10)
  fireEvent.click(solve)
  await screen.findByText(/^The plan changed after it was opened here/)
  await screen.findByText('10 sec of 30 sec')

  core.version = 8
  core.status = { kind: 'READY' }
  core.progress = succeeded()
  await advanceClock(SOLVE_READ_INTERVAL_MS)

  expect(await screen.findByText('The routes are planned.')).toBeDefined()
  expect(screen.queryByText(/^The plan changed after it was opened here/)).toBeNull()
})

test('GivenAJobTheCoreRefusesToShow_WhenItIsRead_ThenItIsNotAskedForOverAndOver', async () => {
  const core = startPlanningCore({ kind: 'SOLVING', jobId: JOB_ID })
  let asked = 0
  server.use(
    http.get(paths.progress, () => {
      asked += 1
      return problem(404, 'NOT_FOUND')
    }),
  )
  renderApp({ path: PLAN_PATH })
  await screen.findByText('This record no longer exists.')

  await advanceClock(5 * SOLVE_READ_INTERVAL_MS)

  expect(asked).toBe(1)
  expect(core.countRequests('GET', paths.plan)).toBe(1)
})

test('GivenARunningJob_WhenShownInHebrew_ThenTheTimesAndThePhaseAreInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  openWhileSolving(searchingFor(18))

  expect(await screen.findByText(/^\D*18\D+30\D*$/)).toBeDefined()
  expect(screen.getByText('מתבצע חיפוש של המסלולים הטובים ביותר')).toBeDefined()
})
