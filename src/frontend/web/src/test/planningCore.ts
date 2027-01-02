import type { components } from '@dispatchflow/api-client'
import type { JsonBodyType } from 'msw'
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

/** The limit of a solve requested with none, as the planning settings start with it (FR-19). */
const DEFAULT_LIMIT_SECONDS = 60

/** The limit of a solve that was running before the test, unlike the default. */
const RUNNING_LIMIT_SECONDS = 30

/** The paths of the fake core's operations, for `server.use` and {@link PlanningCore.countRequests}. */
export const paths = {
  plans: '/api/v1/plans',
  plan: `/api/v1/plans/${PLAN_ID}`,
  solves: `/api/v1/plans/${PLAN_ID}/solves`,
  progress: `/api/v1/solve-jobs/${JOB_ID}`,
  orders: '/api/v1/orders',
  register: '/api/v1/fleet/register',
  drivers: '/api/v1/fleet/drivers',
  shapes: '/api/v1/routes/:routeId/shape',
} as const

/** The path of one route's shape, for {@link PlanningCore.countRequests}. */
export function shapePath(routeId: string): string {
  return `/api/v1/routes/${encodeURIComponent(routeId)}/shape`
}

/**
 * The line the fake core answers for a route with stops that it has no `shapes` entry for: two
 * invented points near the depot, so a test that isn't about the line still gets one.
 */
export const SOME_LINE: readonly Schemas['GeoPoint'][] = [
  { latitude: 31.244, longitude: 34.812 },
  { latitude: 31.25, longitude: 34.8 },
]

/**
 * Matches the badge that says a plan's state, by all that a screen reader hears of it: the words
 * before the state are hidden from the eye alone, so they are in an element of their own.
 *
 * @param state the state as the badge shows it, such as `Ready`
 */
export function planStatus(state: string) {
  return (_: string, element: Element | null) =>
    element instanceof HTMLElement &&
    element.dataset.tone !== undefined &&
    element.textContent === `Plan status: ${state}`
}

/** A problem the core answers with, with a 400's items when a test names them. */
export function problem(
  status: number,
  code: string,
  params: Record<string, unknown> = {},
  errors?: readonly Schemas['ProblemItem'][],
) {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: 'Refused',
      status,
      code,
      params,
      traceId: '0af7651916cd43dd8448eb211c80319c',
      ...(errors === undefined ? {} : { errors }),
    } satisfies Schemas['Problem'],
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/**
 * Takes over the answers of a read: each request of the path from now on waits until the returned
 * function is called, and is answered `body()`. Its `wasAsked()` says whether a request has come.
 */
export function holdTheAnswerOf(path: string, body: () => JsonBodyType) {
  let release = () => {}
  let asked = false
  const released = new Promise<void>((resolve) => {
    release = resolve
  })
  server.use(
    http.get(path, async () => {
      asked = true
      await released
      return HttpResponse.json(body())
    }),
  )
  return Object.assign(() => release(), { wasAsked: () => asked })
}

/** A plan as a date's list names it. */
export function listedPlan(status: PlanStatus, planId: string = PLAN_ID): Schemas['DatePlan'] {
  return { planId, status, openedAt: REQUESTED_AT }
}

/** The answer to a date's plans, oldest first. */
export function plansOnDate(date: string, plans: readonly Schemas['DatePlan'][]) {
  return HttpResponse.json({ date, plans } satisfies Schemas['DatePlans'])
}

/** The answer to a solve that is queued as a job. */
export function solveQueuedAs(jobId: string) {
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

/** The depot every vehicle of {@link vehicleNamed} starts from and returns to. */
export const DEPOT_ID = '0193a5b0-0000-7000-8000-00000000d001'

/** A vehicle of the fleet register, under its name. */
export function vehicleNamed(vehicleId: string, name: string): Schemas['VehicleView'] {
  return {
    vehicleId,
    name,
    plate: '12-345-67',
    capacityKg: 400,
    capacityLitres: 2000,
    startDepotId: DEPOT_ID,
    endDepotId: DEPOT_ID,
    active: true,
  }
}

/**
 * A driver's record, under their name; a test names what it is about. {@link routeServing} gives a
 * route the driver whose ID {@link driverIdOf} gives for its vehicle.
 */
export function driverNamed(
  accountId: string,
  name: string,
  details: Partial<Schemas['DriverView']> = {},
): Schemas['DriverView'] {
  return {
    accountId,
    name,
    phone: '+972500000001',
    defaultShift: { start: '07:00', end: '16:00' },
    defaultVehicleId: 'v1',
    active: true,
    etag: '"0"',
    ...details,
  }
}

/** The ID of the driver of a vehicle's route in {@link routeServing}. */
export function driverIdOf(vehicleId: string): string {
  return `driver of ${vehicleId}`
}

/** A depot of the fleet register, with a place unless `details` takes it away. */
export function depotNamed(
  name: string,
  details: Partial<Schemas['DepotView']> = {},
): Schemas['DepotView'] {
  return {
    depotId: DEPOT_ID,
    name,
    location: { latitude: 31.244, longitude: 34.812 },
    active: true,
    ...details,
  }
}

/** The ID of the stop that serves an order in {@link routeServing}. */
export function stopIdOf(orderId: string): string {
  return `stop of ${orderId}`
}

/**
 * A route of {@link PLAN_DATE}'s plan that serves some orders, 20 minutes apart from 08:05 in Israel,
 * as the validator timed it; a test names what it is about.
 *
 * @param index its index, which is its label and its colour
 * @param vehicleId its vehicle
 * @param orderIds its orders, in the order it serves them
 */
export function routeServing(
  index: number,
  vehicleId: string,
  orderIds: readonly string[],
  details: Partial<Schemas['Route']> = {},
): Schemas['Route'] {
  const firstArrival = Date.parse('2026-11-26T06:05:00Z')
  return {
    routeId: `route ${index}`,
    index,
    vehicleId,
    driverId: driverIdOf(vehicleId),
    withdrawn: false,
    leavesAt: '2026-11-26T05:30:00Z',
    returnsAt: '2026-11-26T09:17:00Z',
    distanceMetres: 49_300,
    drivingSeconds: 6_000,
    stops: orderIds.map((orderId, position) => ({
      stopId: stopIdOf(orderId),
      orderId,
      attempt: 1,
      plannedArrival: new Date(firstArrival + position * 20 * 60_000).toISOString(),
    })),
    ...details,
  }
}

/** The planning operations of a core that holds one date's plan and one job, for a test to drive. */
export interface PlanningCore {
  /** The plan's state, or `undefined` while the date has no plan. */
  status: PlanStatus | undefined
  /** The plan's version, which its `ETag` carries. */
  version: number
  /** The plan's routes, and what the validator says of them. */
  routes: readonly Schemas['Route'][]
  ruleCheck: Schemas['RuleCheck'] | undefined
  /** The orders the plan leaves unserved, and the vehicles its last solve left out. */
  dropped: readonly Schemas['DroppedOrder'][]
  excluded: readonly Schemas['ExcludedVehicle'][]
  /**
   * The date's orders, the fleet register and the drivers, which name what the plan gives by ID
   * alone.
   */
  orders: readonly Schemas['DateOrder'][]
  vehicles: readonly Schemas['VehicleView'][]
  depots: readonly Schemas['DepotView'][]
  drivers: readonly Schemas['DriverView'][]
  /**
   * Each route's line along the roads by its ID, or `'unavailable'` for one whose read answers 503
   * `ROAD_NETWORK_UNAVAILABLE`. A route with no entry answers {@link SOME_LINE}, or an empty line
   * when it has no stops.
   */
  shapes: Record<string, readonly Schemas['GeoPoint'][] | 'unavailable'>
  /** The job's progress, as the next read answers it. */
  progress: FakeProgress
  /**
   * The job's limit. Before any solve request it is that of a job already running; after one, what
   * it asked for, or the default when it asked for none.
   */
  limitSeconds: number
  /** Every request the fake core's own handlers answered, in order. */
  readonly requests: readonly Request[]
  /** How many of those requests had this method and went to this path. */
  readonly countRequests: (method: string, path: string) => number
}

/**
 * Starts a fake core over the planning operations, for one test. As in the real one, opening the
 * date's plan and requesting its solve change what its reads answer, a solve request moves the
 * plan's version, and it refuses a second plan for the date, a solve sent with another version, and
 * a solve of a plan in another state. Its answers are typed by the contract.
 *
 * @param status the state of the date's plan, left out for a date with no plan
 */
export function startPlanningCore(status?: PlanStatus): PlanningCore {
  const requests: Request[] = []
  const core: PlanningCore = {
    status,
    version: 0,
    routes: [],
    ruleCheck: undefined,
    dropped: [],
    excluded: [],
    orders: [],
    vehicles: [],
    depots: [],
    drivers: [],
    shapes: {},
    progress: queued(),
    limitSeconds: RUNNING_LIMIT_SECONDS,
    requests,
    countRequests: (method, path) =>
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
        core.status === undefined || date !== PLAN_DATE ? [] : [listedPlan(core.status)],
      )
    }),
    http.post(paths.plans, ({ request }) => {
      record(request)
      if (core.status !== undefined && core.status.kind !== 'CANCELLED') {
        return problem(422, 'PLAN_ALREADY_EXISTS', { date: PLAN_DATE, existing: PLAN_ID })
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
        return problem(404, 'NOT_FOUND')
      }
      return HttpResponse.json(
        {
          planId: PLAN_ID,
          date: PLAN_DATE,
          status: core.status,
          routes: core.routes,
          dropped: core.dropped,
          excluded: core.excluded,
          ...(core.ruleCheck === undefined ? {} : { ruleCheck: core.ruleCheck }),
        } satisfies Schemas['PlanWorkspace'],
        { headers: { ETag: etag() } },
      )
    }),
    http.post(paths.solves, async ({ request }) => {
      record(request)
      if (request.headers.get('If-Match') !== etag()) {
        return problem(412, 'STALE_VERSION')
      }
      if (core.status?.kind !== 'DRAFT' && core.status?.kind !== 'READY') {
        return problem(422, 'PLAN_NOT_DRAFT_OR_READY', { plan: PLAN_ID })
      }
      const { limitSeconds = DEFAULT_LIMIT_SECONDS } =
        (await request.json()) as Schemas['RequestSolveRequest']
      core.limitSeconds = limitSeconds
      core.status = { kind: 'SOLVING', jobId: JOB_ID }
      core.version += 1
      return solveQueuedAs(JOB_ID)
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
        depots: core.depots,
        vehicles: core.vehicles,
      } satisfies Schemas['FleetRegister'])
    }),
    http.get(paths.drivers, ({ request }) => {
      record(request)
      return HttpResponse.json({ drivers: core.drivers } satisfies Schemas['Drivers'])
    }),
    http.get(paths.shapes, ({ request, params }) => {
      record(request)
      const routeId = String(params['routeId'])
      const route = core.routes.find((served) => served.routeId === routeId)
      if (route === undefined) {
        return problem(404, 'NOT_FOUND')
      }
      const shape = core.shapes[routeId] ?? (route.stops.length === 0 ? [] : SOME_LINE)
      if (shape === 'unavailable') {
        const answer = problem(503, 'ROAD_NETWORK_UNAVAILABLE')
        answer.headers.set('Retry-After', '30')
        return answer
      }
      return HttpResponse.json({
        routeId,
        index: route.index,
        line: [...shape],
      } satisfies Schemas['RouteShape'])
    }),
  )
  return core
}
