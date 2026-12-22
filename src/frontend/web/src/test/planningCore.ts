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

/** The limit of a solve that was running before the test, unlike the form's own 45 seconds. */
const RUNNING_LIMIT_SECONDS = 30

/** The paths of the fake core's operations, for `server.use` and {@link PlanningCore.count}. */
export const paths = {
  plans: '/api/v1/plans',
  plan: `/api/v1/plans/${PLAN_ID}`,
  solves: `/api/v1/plans/${PLAN_ID}/solves`,
  progress: `/api/v1/solve-jobs/${JOB_ID}`,
  orders: '/api/v1/orders',
  register: '/api/v1/fleet/register',
} as const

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
    } satisfies Schemas['Problem'],
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** A plan as a date's list names it. */
export function listed(status: PlanStatus, planId: string = PLAN_ID): Schemas['DatePlan'] {
  return { planId, status, openedAt: REQUESTED_AT }
}

/** The answer to a date's plans, oldest first. */
export function plansOnDate(date: string, plans: readonly Schemas['DatePlan'][]) {
  return HttpResponse.json({ date, plans } satisfies Schemas['DatePlans'])
}

/** The answer to a solve that is queued as a job. */
export function queuedAs(jobId: string) {
  return HttpResponse.json({ jobId } satisfies Schemas['RequestedSolve'], {
    status: 202,
    headers: { Location: `/api/v1/solve-jobs/${jobId}` },
  })
}

/** A job's progress as the core answers it: its phase, and the server's time. */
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
  const endedAt = '2026-11-25T10:00:34Z'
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

/** The answer to a job's progress. */
export function progressOf(jobId: string, limitSeconds: number, progress: FakeProgress) {
  return HttpResponse.json({
    jobId,
    planId: PLAN_ID,
    limitSeconds,
    requestedAt: REQUESTED_AT,
    ...progress,
  } satisfies Schemas['SolveProgress'])
}

/** An order of {@link PLAN_DATE}, as the date's list has it; a test names what it is about. */
export function orderOnDate(
  orderId: string,
  details: Partial<Schemas['DateOrder']> = {},
): Schemas['DateOrder'] {
  return {
    orderId,
    customerId: '0193a5b0-0000-7000-8000-00000000c001',
    window: { start: '08:00', end: '09:00' },
    weight: 12,
    volume: 40,
    priority: 3,
    leaveAtDoor: false,
    cancelled: false,
    flags: [],
    ...details,
  }
}

/** A vehicle of the fleet register, under its name. */
export function vehicleNamed(vehicleId: string, name: string): Schemas['VehicleView'] {
  const depotId = '0193a5b0-0000-7000-8000-00000000d001'
  return {
    vehicleId,
    name,
    plate: '12-345-67',
    capacityKg: 400,
    capacityLitres: 2000,
    startDepotId: depotId,
    endDepotId: depotId,
    active: true,
  }
}

/** The planning operations of a core that holds one date's plan and one job, for a test to drive. */
export interface PlanningCore {
  /** The plan's state, or `undefined` while the date has no plan. */
  status: PlanStatus | undefined
  /** The plan's version, which its `ETag` carries. */
  version: number
  /** The orders the plan leaves unserved, and the vehicles its last solve left out. */
  dropped: readonly Schemas['DroppedOrder'][]
  excluded: readonly Schemas['ExcludedVehicle'][]
  /** The date's orders and the fleet register's vehicles, which name what the plan leaves out. */
  orders: readonly Schemas['DateOrder'][]
  vehicles: readonly Schemas['VehicleView'][]
  /** The job's progress, as the next read answers it. */
  progress: FakeProgress
  /** The job's limit: what the last solve asked for. */
  limitSeconds: number
  /** Every request the screen sent, in order. */
  readonly requests: readonly Request[]
  /** How many requests of a method went to a path. */
  readonly count: (method: string, path: string) => number
}

/**
 * Starts a fake core over the planning operations, for one test. As in the real one, opening the
 * date's plan and requesting its solve change what its reads answer, each change moves the plan's
 * version, and it refuses a second plan for the date, a solve sent with another version, and a solve
 * of a plan in another state. Its answers are typed by the contract.
 *
 * @param status the state of the date's plan, left out for a date with no plan
 */
export function startPlanningCore(status?: PlanStatus): PlanningCore {
  const requests: Request[] = []
  const core: PlanningCore = {
    status,
    version: 0,
    dropped: [],
    excluded: [],
    orders: [],
    vehicles: [],
    progress: queued(),
    limitSeconds: RUNNING_LIMIT_SECONDS,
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
      const date = new URL(request.url).searchParams.get('date') ?? ''
      return plansOnDate(
        date,
        core.status === undefined || date !== PLAN_DATE ? [] : [listed(core.status)],
      )
    }),
    http.post(paths.plans, ({ request }) => {
      record(request)
      if (core.status !== undefined && core.status.kind !== 'CANCELLED') {
        return refusal(422, 'PLAN_ALREADY_EXISTS', { date: PLAN_DATE, existing: PLAN_ID })
      }
      core.status = { kind: 'DRAFT' }
      return HttpResponse.json({ planId: PLAN_ID } satisfies Schemas['OpenedPlan'], {
        status: 201,
        headers: { Location: paths.plan, ETag: etag() },
      })
    }),
    http.get(paths.plan, ({ request }) => {
      record(request)
      if (core.status === undefined) {
        return refusal(404, 'NOT_FOUND')
      }
      return HttpResponse.json(
        {
          planId: PLAN_ID,
          date: PLAN_DATE,
          status: core.status,
          routes: [],
          dropped: core.dropped,
          excluded: core.excluded,
        } satisfies Schemas['PlanWorkspace'],
        { headers: { ETag: etag() } },
      )
    }),
    http.post(paths.solves, async ({ request }) => {
      record(request)
      if (request.headers.get('If-Match') !== etag()) {
        return refusal(412, 'STALE_VERSION')
      }
      if (core.status?.kind !== 'DRAFT' && core.status?.kind !== 'READY') {
        return refusal(422, 'PLAN_NOT_DRAFT_OR_READY', { plan: PLAN_ID })
      }
      const { limitSeconds } = (await request.json()) as Required<Schemas['RequestSolveRequest']>
      core.limitSeconds = limitSeconds
      core.status = { kind: 'SOLVING', jobId: JOB_ID }
      core.version += 1
      return queuedAs(JOB_ID)
    }),
    http.get(paths.progress, ({ request }) => {
      record(request)
      return progressOf(JOB_ID, core.limitSeconds, core.progress)
    }),
    http.get(paths.orders, ({ request }) => {
      record(request)
      const date = new URL(request.url).searchParams.get('date') ?? ''
      return HttpResponse.json({
        date,
        orders: date === PLAN_DATE ? core.orders : [],
      } satisfies Schemas['DateOrders'])
    }),
    http.get(paths.register, ({ request }) => {
      record(request)
      return HttpResponse.json({
        depots: [],
        vehicles: core.vehicles,
      } satisfies Schemas['FleetRegister'])
    }),
  )
  return core
}
