import type { components } from '@dispatchflow/api-client'
import { http, HttpResponse } from 'msw/http'
import { server } from './server.ts'

type Schemas = components['schemas']
type PlanStatus = Schemas['PlanStatus']
type SolvePhase = Schemas['SolvePhase']

/** The delivery date the planning tests open: tomorrow, at `renderApp`'s `TEST_NOW`. */
export const PLAN_DATE = '2026-11-26'

/** The page of {@link PLAN_DATE}'s plan. */
export const PLAN_PATH = `/plans/${PLAN_DATE}`

/** The plan the fake core holds, or opens. */
export const PLAN_ID = '0193a5b0-0000-7000-8000-000000000001'

/** The job the fake core's next solve runs as. */
export const JOB_ID = '0193a5b0-0000-7000-8000-00000000000a'

/** 12:00:00 in Israel, when the fake core's solves are requested. */
const REQUESTED_AT = '2026-11-25T10:00:00Z'

const SEARCH_STARTED_AT = '2026-11-25T10:00:04Z'

/** A refusal as the core sends one. */
export function refusal(status: number, code: string, params: Record<string, unknown> = {}) {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: 'Refused',
      status,
      code,
      params,
      traceId: '0af7651916cd43dd8448eb211c80319c',
    },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** A job's progress as the core answers it: its phase, and how long its search has run. */
interface FakeProgress {
  readonly phase: SolvePhase
  readonly asOf: string
}

/** A job waiting in its queue. */
export function queued(): FakeProgress {
  return { phase: { kind: 'QUEUED' }, asOf: REQUESTED_AT }
}

/** A job whose travel-time matrix is being built. */
export function buildingMatrix(): FakeProgress {
  return { phase: { kind: 'BUILDING_MATRIX', claimedAt: REQUESTED_AT }, asOf: REQUESTED_AT }
}

/** A job the server has seen searching for this many seconds. */
export function searchingFor(seconds: number): FakeProgress {
  return {
    phase: { kind: 'RUNNING', claimedAt: REQUESTED_AT, searchStartedAt: SEARCH_STARTED_AT },
    asOf: new Date(Date.parse(SEARCH_STARTED_AT) + seconds * 1000).toISOString(),
  }
}

/** A job that ended with a result. */
export function succeeded(): FakeProgress {
  const endedAt = '2026-11-25T10:00:49Z'
  return {
    phase: {
      kind: 'SUCCEEDED',
      claimedAt: REQUESTED_AT,
      searchStartedAt: SEARCH_STARTED_AT,
      endedAt,
    },
    asOf: endedAt,
  }
}

/** A job that failed for this reason. */
export function failed(failureReason: string): FakeProgress {
  const endedAt = '2026-11-25T10:00:05Z'
  return { phase: { kind: 'FAILED', failureReason, endedAt }, asOf: endedAt }
}

/** The planning operations of a core that holds one date's plan and one job, for a test to drive. */
export interface PlanningCore {
  /** The plan's state, or `undefined` while the date has no plan. */
  status: PlanStatus | undefined
  /** The plan's version, which its `ETag` carries. */
  version: number
  /** The job's progress, as the next read answers it. */
  progress: FakeProgress
  /** Every request the screen sent, in order. */
  readonly requests: readonly Request[]
  /** How many requests of a method went to a path. */
  readonly count: (method: string, path: string) => number
}

/** The paths of the fake core's operations, for {@link PlanningCore.count}. */
export const paths = {
  plans: '/api/v1/plans',
  plan: `/api/v1/plans/${PLAN_ID}`,
  solves: `/api/v1/plans/${PLAN_ID}/solves`,
  progress: `/api/v1/solve-jobs/${JOB_ID}`,
} as const

/**
 * Starts a fake core over the planning operations, for one test: opening the date's plan and
 * requesting its solve change what its reads answer, each change moves the plan's version, and a
 * solve sent with another version is refused as stale, as the real core does.
 *
 * @param status the state of the date's plan, left out for a date with no plan
 */
export function startPlanningCore(status?: PlanStatus): PlanningCore {
  const requests: Request[] = []
  const core: PlanningCore = {
    status,
    version: 0,
    progress: queued(),
    requests,
    count: (method, path) =>
      requests.filter((sent) => sent.method === method && new URL(sent.url).pathname === path)
        .length,
  }
  const record = (request: Request) => requests.push(request.clone())
  const etag = () => `"${core.version}"`

  server.use(
    http.get(paths.plans, ({ request }) => {
      record(request)
      const date = new URL(request.url).searchParams.get('date')
      const plans =
        core.status === undefined || date !== PLAN_DATE
          ? []
          : [{ planId: PLAN_ID, status: core.status, openedAt: REQUESTED_AT }]
      return HttpResponse.json({ date, plans })
    }),
    http.post(paths.plans, ({ request }) => {
      record(request)
      core.status = { kind: 'DRAFT' }
      return HttpResponse.json(
        { planId: PLAN_ID },
        { status: 201, headers: { Location: paths.plan, ETag: etag() } },
      )
    }),
    http.get(paths.plan, ({ request }) => {
      record(request)
      return HttpResponse.json(
        {
          planId: PLAN_ID,
          date: PLAN_DATE,
          status: core.status,
          routes: [],
          dropped: [],
          excluded: [],
        },
        { headers: { ETag: etag() } },
      )
    }),
    http.post(paths.solves, ({ request }) => {
      record(request)
      if (request.headers.get('If-Match') !== etag()) {
        return refusal(412, 'STALE_VERSION')
      }
      core.status = { kind: 'SOLVING', jobId: JOB_ID }
      core.version += 1
      return HttpResponse.json(
        { jobId: JOB_ID },
        { status: 202, headers: { Location: paths.progress } },
      )
    }),
    http.get(paths.progress, ({ request }) => {
      record(request)
      return HttpResponse.json({
        jobId: JOB_ID,
        planId: PLAN_ID,
        limitSeconds: 45,
        requestedAt: REQUESTED_AT,
        ...core.progress,
      })
    }),
  )
  return core
}
