import type { components, Problem } from '@dispatchflow/api-client'
import { http, HttpResponse } from 'msw/http'
import { server } from './server.ts'

type Schemas = components['schemas']
type Depot = Schemas['DepotView']
type Vehicle = Schemas['VehicleView']

/** The writes the fake core takes, by their `operationId` in the contract. */
export type FleetWrite =
  'addDepot' | 'changeDepot' | 'changeDepotHours' | 'addVehicle' | 'changeVehicle'

/** A write the fake core received: which one, the version it was sent with, and its body. */
export interface ReceivedWrite {
  readonly operation: FleetWrite
  readonly ifMatch: string | null
  readonly ifNoneMatch: string | null
  readonly body: unknown
}

/** The register the fake core starts with. */
export interface FleetCoreOptions {
  readonly depots?: readonly Depot[]
  readonly vehicles?: readonly Vehicle[]
}

/** A depot's ID, told apart by its last digit. */
export const depotIdOf = (digit: number) => `0190a5e2-0000-7000-8000-00000000000${digit}`

/** A vehicle's ID, told apart by its last two digits. */
export const vehicleIdOf = (number: number) =>
  `0190a5e2-0000-7000-8000-0000000001${String(number).padStart(2, '0')}`

/** The version a register that holds depots starts at. */
const FIRST_VERSION = 5

/** The most vehicles the core lets be active at once (BR-36). */
const MOST_ACTIVE_VEHICLES = 15

/**
 * A fake core over the fleet register, as the contract has it: it keeps the depots, the vehicles and
 * the register's version, and answers each write with the next `ETag`. It refuses a write without
 * the one version header it takes with a 400, one that names an older version as `STALE_VERSION`,
 * and a change of a depot that is unknown or retired as `UNKNOWN_DEPOT`. It refuses a vehicle that
 * is unknown or retired, one whose depot is, one with the name or plate of another active one, and a
 * sixteenth active one, and leaves the rules on a vehicle's own values, such as a plate too long, for
 * a test to queue. It compares names as they are written, where the core also takes lookalikes for
 * one name. A register with no depot was never stored, so it has no version.
 */
export function startFleetCore({
  depots: openingDepots = [],
  vehicles: openingVehicles = [],
}: FleetCoreOptions = {}) {
  let depots = [...openingDepots]
  let vehicles = [...openingVehicles]
  let version = depots.length === 0 ? undefined : FIRST_VERSION
  let reads = 0
  let readsMayAnswer = Promise.resolve()
  const writes: ReceivedWrite[] = []
  const answers: { operation: FleetWrite; answer: () => Response | Promise<Response> }[] = []

  const etag = () => `"${version}"`
  const moveVersion = () => {
    version = version === undefined ? 0 : version + 1
  }
  const store = (next: Depot[]) => {
    depots = next
    moveVersion()
  }
  const storeVehicles = (next: Vehicle[]) => {
    vehicles = next
    moveVersion()
  }

  /**
   * Records a write, then answers with a 400 for its version headers, what the test queued for it, a
   * 412, or what `apply` gives.
   */
  async function take(
    operation: FleetWrite,
    request: Request,
    apply: (body: never) => Response,
  ): Promise<Response> {
    const body: unknown = await request.json()
    const ifMatch = request.headers.get('If-Match')
    const ifNoneMatch = request.headers.get('If-None-Match')
    writes.push({ operation, ifMatch, ifNoneMatch, body })
    const broken = brokenVersionHeader(operation, ifMatch, ifNoneMatch)
    if (broken !== undefined) {
      return problem(400, 'INVALID_REQUEST', {}, [broken])
    }
    const queued = answers.findIndex((each) => each.operation === operation)
    if (queued >= 0) {
      return answers.splice(queued, 1)[0].answer()
    }
    const isCurrent = version === undefined ? ifNoneMatch === '*' : ifMatch === etag()
    return isCurrent ? apply(body as never) : problem(412, 'STALE_VERSION')
  }

  const changed204 = () => new HttpResponse(null, { status: 204, headers: { ETag: etag() } })
  const change = (depotId: unknown, changed: (depot: Depot) => Depot) => {
    if (!depots.some((depot) => depot.depotId === depotId && depot.active)) {
      return problem(422, 'UNKNOWN_DEPOT', { depot: depotId })
    }
    store(depots.map((depot) => (depot.depotId === depotId ? changed(depot) : depot)))
    return changed204()
  }

  /** The refusal of a vehicle whose start or end depot is not in use: the start one is checked first. */
  const refusedDepot = ({ startDepotId, endDepotId }: Schemas['AddVehicleRequest']) => {
    const unknown = [startDepotId, endDepotId].find(
      (id) => !depots.some(({ depotId, active }) => depotId === id && active),
    )
    return unknown === undefined ? undefined : problem(422, 'UNKNOWN_DEPOT', { depot: unknown })
  }
  /**
   * The refusal of a vehicle with the name or the plate of another active one (BR-48): the name is
   * checked first. `self` is the vehicle changed, which may keep its own.
   */
  const refusedDuplicate = ({ name, plate }: Schemas['AddVehicleRequest'], self?: unknown) => {
    const others = vehicles.filter(({ active, vehicleId }) => active && vehicleId !== self)
    const named = others.find((other) => other.name === name)
    if (named !== undefined) {
      return problem(422, 'DUPLICATE_VEHICLE_NAME', { usedBy: named.vehicleId })
    }
    const plated = others.find((other) => other.plate === storedPlate(plate))
    return plated && problem(422, 'DUPLICATE_PLATE', { usedBy: plated.vehicleId })
  }
  /** The refusal of a change of a vehicle the register does not have, or has retired. */
  const refusedVehicle = (vehicleId: unknown) => {
    const vehicle = vehicles.find((each) => each.vehicleId === vehicleId)
    if (vehicle === undefined) {
      return problem(422, 'UNKNOWN_VEHICLE', { vehicle: vehicleId })
    }
    return vehicle.active ? undefined : problem(422, 'VEHICLE_NOT_ACTIVE', { vehicle: vehicleId })
  }

  server.use(
    http.get('/api/v1/fleet/register', async () => {
      reads += 1
      await readsMayAnswer
      return HttpResponse.json(
        { depots, vehicles },
        version === undefined ? {} : { headers: { ETag: etag() } },
      )
    }),
    http.post('/api/v1/fleet/depots', ({ request }) =>
      take('addDepot', request, (body: Schemas['AddDepotRequest']) => {
        const depotId = depotIdOf(depots.length + 1)
        store([...depots, { depotId, active: true, ...body }])
        return HttpResponse.json(
          { depotId },
          { status: 201, headers: { Location: `/api/v1/fleet/depots/${depotId}`, ETag: etag() } },
        )
      }),
    ),
    http.put('/api/v1/fleet/depots/:depotId', ({ request, params }) =>
      take('changeDepot', request, ({ name, location }: Schemas['ChangeDepotRequest']) =>
        change(params.depotId, (depot) => ({ ...depot, name, location })),
      ),
    ),
    http.put('/api/v1/fleet/depots/:depotId/hours', ({ request, params }) =>
      take('changeDepotHours', request, ({ hours }: Schemas['ChangeDepotHoursRequest']) =>
        change(params.depotId, (depot) => ({ ...depot, hours })),
      ),
    ),
    http.post('/api/v1/fleet/vehicles', ({ request }) =>
      take('addVehicle', request, (body: Schemas['AddVehicleRequest']) => {
        if (vehicles.filter(({ active }) => active).length >= MOST_ACTIVE_VEHICLES) {
          return problem(422, 'FLEET_FULL', { limit: MOST_ACTIVE_VEHICLES })
        }
        const refused = refusedDepot(body) ?? refusedDuplicate(body)
        if (refused !== undefined) {
          return refused
        }
        const vehicleId = vehicleIdOf(vehicles.length + 1)
        storeVehicles([
          ...vehicles,
          { vehicleId, active: true, ...body, plate: storedPlate(body.plate) },
        ])
        return HttpResponse.json(
          { vehicleId },
          {
            status: 201,
            headers: { Location: `/api/v1/fleet/vehicles/${vehicleId}`, ETag: etag() },
          },
        )
      }),
    ),
    http.put('/api/v1/fleet/vehicles/:vehicleId', ({ request, params }) =>
      take('changeVehicle', request, (body: Schemas['ChangeVehicleRequest']) => {
        const refused =
          refusedVehicle(params.vehicleId) ??
          refusedDepot(body) ??
          refusedDuplicate(body, params.vehicleId)
        if (refused !== undefined) {
          return refused
        }
        storeVehicles(
          vehicles.map((vehicle) =>
            vehicle.vehicleId === params.vehicleId
              ? { ...vehicle, ...body, plate: storedPlate(body.plate) }
              : vehicle,
          ),
        )
        return changed204()
      }),
    ),
  )

  return {
    /** Every write received, in order. */
    writes: writes as readonly ReceivedWrite[],
    /** How often the register was read. */
    reads: () => reads,
    /** Keeps every read from now on waiting, until the function it gives is called. */
    holdReads: () => {
      let answer: () => void = () => undefined
      readsMayAnswer = new Promise((resolve) => {
        answer = resolve
      })
      return answer
    },
    /** Answers the next write of this kind so, storing nothing. */
    answerNext: (operation: FleetWrite, answer: () => Response | Promise<Response>) => {
      answers.push({ operation, answer })
    },
    /** Someone else changes the register: its depots become these, at the next version. */
    changeElsewhere: (changed: (depots: readonly Depot[]) => Depot[]) => store(changed(depots)),
    /** Someone else changes the register: its vehicles become these, at the next version. */
    changeVehiclesElsewhere: (changed: (vehicles: readonly Vehicle[]) => Vehicle[]) =>
      storeVehicles(changed(vehicles)),
  }
}

/** A plate as the core keeps it (ADR-103). */
const storedPlate = (typed: string) => typed.replaceAll(/[ -]/g, '').toUpperCase()

/**
 * What a write's version headers break of the contract, if anything (ADR-157): an add sends
 * `If-Match` or `If-None-Match`, never both and never neither, and a change sends `If-Match`.
 */
function brokenVersionHeader(
  operation: FleetWrite,
  ifMatch: string | null,
  ifNoneMatch: string | null,
): Schemas['ProblemItem'] | undefined {
  const isAdd = operation === 'addDepot' || operation === 'addVehicle'
  const creates = isAdd && ifNoneMatch !== null
  if (creates && ifMatch !== null) {
    return { code: 'INVALID_VALUE', parameter: { name: 'If-None-Match', in: 'header' } }
  }
  return creates || ifMatch !== null
    ? undefined
    : { code: 'MISSING_PARAMETER', parameter: { name: 'If-Match', in: 'header' } }
}

/** A problem the core answers with, as `application/problem+json`; a 400 names its `errors`. */
export function problem(
  status: number,
  code: string,
  params: Problem['params'] = {},
  errors?: Problem['errors'],
): Response {
  const body: Problem = {
    type: 'about:blank',
    title: code,
    status,
    code,
    params,
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    errors,
  }
  return HttpResponse.json(body, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })
}
