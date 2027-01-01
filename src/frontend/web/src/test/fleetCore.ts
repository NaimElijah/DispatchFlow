import type { components, Problem } from '@dispatchflow/api-client'
import { parsePhoneNumberFromString } from 'libphonenumber-js/min'
import { http, HttpResponse } from 'msw/http'
import { server } from './server.ts'

type Schemas = components['schemas']
type Depot = Schemas['DepotView']
type Vehicle = Schemas['VehicleView']
type Driver = Schemas['DriverView']
type Account = Schemas['UnlinkedDriverAccount']
type RosterEntry = Schemas['RosterEntryView']

/** The writes the fake core takes, by their `operationId` in the contract. */
export type FleetWrite =
  | 'addDepot'
  | 'changeDepot'
  | 'changeDepotHours'
  | 'addVehicle'
  | 'changeVehicle'
  | 'registerDriver'
  | 'changeDriverDetails'
  | 'fillDayRoster'
  | 'changeShift'
  | 'assignVehicle'
  | 'unassignVehicle'

/** A write the fake core received: which one, the version it was sent with, and its body, if any. */
export interface ReceivedWrite {
  readonly operation: FleetWrite
  /** The driver a change of a roster is about, by account ID; no other write gives one. */
  readonly driver?: string
  readonly ifMatch: string | null
  readonly ifNoneMatch: string | null
  readonly body: unknown
}

/** The register, the drivers, the free accounts and the rosters the fake core starts with. */
export interface FleetCoreOptions {
  readonly depots?: readonly Depot[]
  readonly vehicles?: readonly Vehicle[]
  readonly drivers?: readonly Driver[]
  /** The driver accounts with no driver record. */
  readonly accounts?: readonly Account[]
  /** Each rostered date's entries, by its date; every other date has no roster yet. */
  readonly rosters?: Readonly<Record<string, readonly RosterEntry[]>>
}

/** A depot's ID, told apart by its last digit. */
export const depotIdOf = (digit: number) => `0190a5e2-0000-7000-8000-00000000000${digit}`

/** A vehicle's ID, told apart by its last two digits. */
export const vehicleIdOf = (number: number) =>
  `0190a5e2-0000-7000-8000-0000000001${String(number).padStart(2, '0')}`

/** An account's ID, told apart by its last digit. */
export const accountIdOf = (digit: number) => `0190a5e2-0000-7000-8000-00000000020${digit}`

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
 *
 * Beside the register it keeps the drivers, each at a version of their own, and the driver accounts
 * with no driver record. Registering a driver takes no version, and refuses an account that has a
 * driver with `DRIVER_ALREADY_REGISTERED` and any other it doesn't list as free with
 * `NOT_AN_ACTIVE_DRIVER`. As the core does, it never checks a default vehicle. It leaves the rules on
 * a driver's own values, their name, phone and shift, for a test to queue.
 *
 * It keeps each date's roster, and fills one as the core does (ADR-103): it sets only what nobody
 * set, and skips a driver whose default vehicle is retired, unknown or another driver's that date, or
 * whose status there is `NOT_A_DRIVER`. It takes the changes of a shift and a vehicle at the roster's
 * own version, and refuses what the core's rules on drivers and vehicles do. It has no clock, so a
 * test queues the refusals of a past date and of an hour the clock skips.
 */
export function startFleetCore({
  depots: openingDepots = [],
  vehicles: openingVehicles = [],
  drivers: openingDrivers = [],
  accounts: openingAccounts = [],
  rosters: openingRosters = {},
}: FleetCoreOptions = {}) {
  let depots = [...openingDepots]
  let vehicles = [...openingVehicles]
  let drivers = [...openingDrivers]
  let accounts = [...openingAccounts]
  const rosters = new Map(
    Object.entries(openingRosters).map(([date, entries]) => [
      date,
      { entries: [...entries], version: 0 },
    ]),
  )
  let version = depots.length === 0 ? undefined : FIRST_VERSION
  let reads = 0
  let readsMayAnswer = Promise.resolve()
  const writes: ReceivedWrite[] = []
  const answers: { operation: FleetWrite; answer: () => Response | Promise<Response> }[] = []

  const etag = () => `"${version}"`
  const moveVersion = () => {
    version = version === undefined ? 0 : version + 1
  }
  const storeDepots = (next: Depot[]) => {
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
   *
   * @param isCurrent whether the version sent is the record's own: the register's when left out
   * @param driver the driver a change of a roster is about
   */
  async function recordAndAnswerWrite(
    operation: FleetWrite,
    request: Request,
    apply: (body: never) => Response,
    isCurrent = () =>
      version === undefined
        ? request.headers.get('If-None-Match') === '*'
        : request.headers.get('If-Match') === etag(),
    driver?: string,
  ): Promise<Response> {
    // A fill has no body.
    const sent = await request.text()
    const body: unknown = sent === '' ? undefined : JSON.parse(sent)
    const ifMatch = request.headers.get('If-Match')
    const ifNoneMatch = request.headers.get('If-None-Match')
    writes.push({ operation, ...(driver && { driver }), ifMatch, ifNoneMatch, body })
    const broken = findVersionHeaderProblem(operation, ifMatch, ifNoneMatch)
    if (broken !== undefined) {
      return problem(400, 'INVALID_REQUEST', {}, [broken])
    }
    const queued = answers.findIndex((each) => each.operation === operation)
    if (queued >= 0) {
      return answers.splice(queued, 1)[0].answer()
    }
    return isCurrent() ? apply(body as never) : problem(412, 'STALE_VERSION')
  }

  const changed204 = () => new HttpResponse(null, { status: 204, headers: { ETag: etag() } })
  const changeDepotAndAnswer = (depotId: unknown, changed: (depot: Depot) => Depot) => {
    if (!depots.some((depot) => depot.depotId === depotId && depot.active)) {
      return problem(422, 'UNKNOWN_DEPOT', { depot: depotId })
    }
    storeDepots(depots.map((depot) => (depot.depotId === depotId ? changed(depot) : depot)))
    return changed204()
  }

  /** The refusal of a vehicle whose start or end depot is not in use: the start one is checked first. */
  const findDepotRefusal = ({ startDepotId, endDepotId }: Schemas['AddVehicleRequest']) => {
    const unknown = [startDepotId, endDepotId].find(
      (id) => !depots.some(({ depotId, active }) => depotId === id && active),
    )
    return unknown === undefined ? undefined : problem(422, 'UNKNOWN_DEPOT', { depot: unknown })
  }
  /**
   * The refusal of a vehicle with the name or the plate of another active one (BR-48): the name is
   * checked first. `self` is the vehicle changed, which may keep its own.
   */
  const findDuplicateRefusal = ({ name, plate }: Schemas['AddVehicleRequest'], self?: unknown) => {
    const others = vehicles.filter(({ active, vehicleId }) => active && vehicleId !== self)
    const named = others.find((other) => other.name === name)
    if (named !== undefined) {
      return problem(422, 'DUPLICATE_VEHICLE_NAME', { usedBy: named.vehicleId })
    }
    const plated = others.find((other) => other.plate === toStoredPlate(plate))
    return plated && problem(422, 'DUPLICATE_PLATE', { usedBy: plated.vehicleId })
  }
  /** The refusal of a change of a vehicle the register does not have, or has retired. */
  const findVehicleRefusal = (vehicleId: unknown) => {
    const vehicle = vehicles.find((each) => each.vehicleId === vehicleId)
    if (vehicle === undefined) {
      return problem(422, 'UNKNOWN_VEHICLE', { vehicle: vehicleId })
    }
    return vehicle.active ? undefined : problem(422, 'VEHICLE_NOT_ACTIVE', { vehicle: vehicleId })
  }

  const findDriver = (accountId: unknown) => drivers.find((each) => each.accountId === accountId)
  /** A driver's record with these details, at the version after `etag`, or at the first one. */
  const storedDriver = (
    accountId: string,
    { name, phone, defaultShift, defaultVehicleId }: Schemas['ChangeDriverDetailsRequest'],
    previous?: string,
  ): Driver => ({
    accountId,
    name,
    phone: toStoredPhone(phone),
    defaultShift,
    defaultVehicleId,
    active: true,
    etag: previous === undefined ? '"0"' : nextTag(previous),
  })

  /** Why a driver's default vehicle can't be theirs on a date, if it can't. */
  const findDefaultVehicleRefusal = (
    { defaultVehicleId }: Driver,
    entries: readonly RosterEntry[],
  ): Omit<Schemas['SkippedDriver'], 'accountId'> | undefined => {
    if (!vehicles.some(({ vehicleId, active }) => vehicleId === defaultVehicleId && active)) {
      return { code: 'VEHICLE_NOT_ACTIVE', params: { vehicle: defaultVehicleId } }
    }
    const holder = entries.find((entry) => isAssigned(entry, defaultVehicleId))
    return (
      holder && {
        code: 'VEHICLE_ALREADY_ASSIGNED',
        params: { vehicle: defaultVehicleId, driver: holder.accountId },
      }
    )
  }
  /** Fills a date from the active drivers' defaults, in the order they were registered. */
  const fillRoster = (date: string): Response => {
    const stored = rosters.get(date)
    let entries = stored?.entries ?? []
    const filled: string[] = []
    const skipped: Schemas['SkippedDriver'][] = []
    for (const driver of drivers.filter(({ active }) => active)) {
      const { accountId, defaultShift, defaultVehicleId } = driver
      const current = entries.find((entry) => entry.accountId === accountId)
      if (current !== undefined && current.vehicle.kind !== 'NOT_SET') {
        continue
      }
      if (current?.status === 'NOT_A_DRIVER') {
        skipped.push({ accountId, code: 'NOT_AN_ACTIVE_DRIVER', params: { driver: accountId } })
        continue
      }
      const refused = findDefaultVehicleRefusal(driver, entries)
      if (refused !== undefined) {
        skipped.push({ accountId, ...refused })
        continue
      }
      const vehicle = { kind: 'ASSIGNED', vehicleId: defaultVehicleId } as const
      entries =
        current === undefined
          ? [
              ...entries,
              { accountId, shift: defaultShift, vehicle, available: true, status: 'ACTIVE' },
            ]
          : entries.map((entry) => (entry === current ? { ...entry, vehicle } : entry))
      filled.push(accountId)
    }
    if (filled.length > 0) {
      rosters.set(date, { entries, version: stored === undefined ? 0 : stored.version + 1 })
    }
    return HttpResponse.json({ filled, skipped }, { headers: rosterTag(date) })
  }
  /** A date's roster version as its header, or none for a date nobody rostered. */
  const rosterTag = (date: string): Record<string, string> => {
    const stored = rosters.get(date)
    return stored === undefined ? {} : { ETag: `"${stored.version}"` }
  }

  /** Answers a change of one driver on a date's roster, at the roster's own version. */
  const answerRosterChange = (
    operation: 'changeShift' | 'assignVehicle' | 'unassignVehicle',
    request: Request,
    { date, accountId }: { readonly date: string; readonly accountId: string },
    change: (entry: RosterEntry | undefined, body: never) => Response | RosterEntry,
  ) =>
    recordAndAnswerWrite(
      operation,
      request,
      (body) => {
        const stored = rosters.get(date)
        const entries = stored?.entries ?? []
        const current = entries.find((entry) => entry.accountId === accountId)
        // Taking a vehicle off asks nothing of the driver, so one who can't drive can be freed of it.
        const isActive =
          findDriver(accountId)?.active === true && (current?.status ?? 'ACTIVE') === 'ACTIVE'
        if (!isActive && operation !== 'unassignVehicle') {
          return problem(422, 'NOT_AN_ACTIVE_DRIVER', { driver: accountId })
        }
        const changed = change(current, body)
        if (changed instanceof Response) {
          return changed
        }
        rosters.set(date, {
          entries:
            current === undefined
              ? [...entries, changed]
              : entries.map((entry) => (entry === current ? changed : entry)),
          version: stored === undefined ? 0 : stored.version + 1,
        })
        return new HttpResponse(null, { status: 204, headers: rosterTag(date) })
      },
      () => {
        const tag = rosterTag(date).ETag
        return tag === undefined
          ? request.headers.get('If-None-Match') === '*'
          : request.headers.get('If-Match') === tag
      },
      accountId,
    )

  server.use(
    http.put<{ date: string; accountId: string }>(
      '/api/v1/fleet/rosters/:date/drivers/:accountId/shift',
      ({ request, params }) =>
        answerRosterChange('changeShift', request, params, (entry, shift: Schemas['ShiftHours']) =>
          entry === undefined
            ? {
                accountId: params.accountId,
                shift,
                vehicle: { kind: 'NOT_SET' },
                available: true,
                status: 'ACTIVE',
              }
            : { ...entry, shift },
        ),
    ),
    http.put<{ date: string; accountId: string }>(
      '/api/v1/fleet/rosters/:date/drivers/:accountId/vehicle',
      ({ request, params }) =>
        answerRosterChange(
          'assignVehicle',
          request,
          params,
          (entry, { vehicleId }: Schemas['AssignVehicleRequest']) => {
            if (!vehicles.some((each) => each.vehicleId === vehicleId && each.active)) {
              return problem(422, 'VEHICLE_NOT_ACTIVE', { vehicle: vehicleId })
            }
            if (entry === undefined) {
              return problem(422, 'DRIVER_NOT_ROSTERED', { driver: params.accountId })
            }
            const holder = rosters
              .get(params.date)
              ?.entries.find((each) => isAssigned(each, vehicleId) && each !== entry)
            if (holder !== undefined) {
              return problem(422, 'VEHICLE_ALREADY_ASSIGNED', {
                vehicle: vehicleId,
                driver: holder.accountId,
              })
            }
            if (entry.vehicle.kind === 'ASSIGNED' && entry.vehicle.vehicleId !== vehicleId) {
              return problem(422, 'DRIVER_ALREADY_HAS_VEHICLE', {
                driver: params.accountId,
                vehicle: entry.vehicle.vehicleId,
              })
            }
            return { ...entry, vehicle: { kind: 'ASSIGNED', vehicleId } }
          },
        ),
    ),
    http.delete<{ date: string; accountId: string }>(
      '/api/v1/fleet/rosters/:date/drivers/:accountId/vehicle',
      ({ request, params }) =>
        answerRosterChange('unassignVehicle', request, params, (entry) =>
          entry === undefined
            ? problem(422, 'DRIVER_NOT_ROSTERED', { driver: params.accountId })
            : { ...entry, vehicle: { kind: 'NO_VEHICLE' } },
        ),
    ),
    http.get<{ date: string }>('/api/v1/fleet/rosters/:date', async ({ params: { date } }) => {
      const answer = HttpResponse.json(
        { date, entries: rosters.get(date)?.entries ?? [], unavailableVehicleIds: [] },
        { headers: rosterTag(date) },
      )
      await readsMayAnswer
      return answer
    }),
    http.post<{ date: string }>('/api/v1/fleet/rosters/:date/fill', ({ request, params }) =>
      recordAndAnswerWrite(
        'fillDayRoster',
        request,
        () => fillRoster(params.date),
        () => true,
      ),
    ),
    http.get('/api/v1/fleet/drivers', async () => {
      const answer = HttpResponse.json({ drivers })
      await readsMayAnswer
      return answer
    }),
    http.get('/api/v1/fleet/unlinked-driver-accounts', async () => {
      const answer = HttpResponse.json({ accounts })
      await readsMayAnswer
      return answer
    }),
    http.post('/api/v1/fleet/drivers', ({ request }) =>
      recordAndAnswerWrite(
        'registerDriver',
        request,
        ({ accountId, ...details }: Schemas['RegisterDriverRequest']) => {
          if (findDriver(accountId) !== undefined) {
            return problem(422, 'DRIVER_ALREADY_REGISTERED', { driver: accountId })
          }
          if (!accounts.some((each) => each.accountId === accountId)) {
            return problem(422, 'NOT_AN_ACTIVE_DRIVER', { driver: accountId })
          }
          const driver = storedDriver(accountId, details)
          drivers = [...drivers, driver]
          accounts = accounts.filter((each) => each.accountId !== accountId)
          return HttpResponse.json(
            { accountId },
            {
              status: 201,
              headers: { Location: `/api/v1/fleet/drivers/${accountId}`, ETag: driver.etag },
            },
          )
        },
        () => true,
      ),
    ),
    http.put('/api/v1/fleet/drivers/:accountId', ({ request, params }) => {
      const driver = findDriver(params.accountId)
      return recordAndAnswerWrite(
        'changeDriverDetails',
        request,
        (body: Schemas['ChangeDriverDetailsRequest']) => {
          if (driver === undefined) {
            return problem(404, 'NOT_FOUND', { kind: 'Driver', id: params.accountId })
          }
          if (!driver.active) {
            return problem(422, 'NOT_AN_ACTIVE_DRIVER', { driver: driver.accountId })
          }
          const changed = storedDriver(driver.accountId, body, driver.etag)
          drivers = drivers.map((each) => (each === driver ? changed : each))
          return new HttpResponse(null, { status: 204, headers: { ETag: changed.etag } })
        },
        // An unknown driver has no version to compare, and answers 404.
        () => driver === undefined || request.headers.get('If-Match') === driver.etag,
      )
    }),
    http.get('/api/v1/fleet/register', async () => {
      reads += 1
      const answer = HttpResponse.json(
        { depots, vehicles },
        version === undefined ? {} : { headers: { ETag: etag() } },
      )
      await readsMayAnswer
      return answer
    }),
    http.post('/api/v1/fleet/depots', ({ request }) =>
      recordAndAnswerWrite('addDepot', request, (body: Schemas['AddDepotRequest']) => {
        const depotId = depotIdOf(depots.length + 1)
        storeDepots([...depots, { depotId, active: true, ...body }])
        return HttpResponse.json(
          { depotId },
          { status: 201, headers: { Location: `/api/v1/fleet/depots/${depotId}`, ETag: etag() } },
        )
      }),
    ),
    http.put('/api/v1/fleet/depots/:depotId', ({ request, params }) =>
      recordAndAnswerWrite(
        'changeDepot',
        request,
        ({ name, location }: Schemas['ChangeDepotRequest']) =>
          changeDepotAndAnswer(params.depotId, (depot) => ({ ...depot, name, location })),
      ),
    ),
    http.put('/api/v1/fleet/depots/:depotId/hours', ({ request, params }) =>
      recordAndAnswerWrite(
        'changeDepotHours',
        request,
        ({ hours }: Schemas['ChangeDepotHoursRequest']) =>
          changeDepotAndAnswer(params.depotId, (depot) => ({ ...depot, hours })),
      ),
    ),
    http.post('/api/v1/fleet/vehicles', ({ request }) =>
      recordAndAnswerWrite('addVehicle', request, (body: Schemas['AddVehicleRequest']) => {
        if (vehicles.filter(({ active }) => active).length >= MOST_ACTIVE_VEHICLES) {
          return problem(422, 'FLEET_FULL', { limit: MOST_ACTIVE_VEHICLES })
        }
        const refused = findDepotRefusal(body) ?? findDuplicateRefusal(body)
        if (refused !== undefined) {
          return refused
        }
        const vehicleId = vehicleIdOf(vehicles.length + 1)
        storeVehicles([
          ...vehicles,
          { vehicleId, active: true, ...body, plate: toStoredPlate(body.plate) },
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
      recordAndAnswerWrite('changeVehicle', request, (body: Schemas['ChangeVehicleRequest']) => {
        const refused =
          findVehicleRefusal(params.vehicleId) ??
          findDepotRefusal(body) ??
          findDuplicateRefusal(body, params.vehicleId)
        if (refused !== undefined) {
          return refused
        }
        storeVehicles(
          vehicles.map((vehicle) =>
            vehicle.vehicleId === params.vehicleId
              ? { ...vehicle, ...body, plate: toStoredPlate(body.plate) }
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
    countReads: () => reads,
    /**
     * Keeps every read from now on waiting, until the function it gives is called. Each then answers
     * what was stored as it came, not what is stored by then.
     */
    holdReads: () => {
      let releaseAnswers: () => void = () => undefined
      readsMayAnswer = new Promise((resolve) => {
        releaseAnswers = resolve
      })
      return releaseAnswers
    },
    /** Answers the next write of this kind so, storing nothing. */
    answerNext: (operation: FleetWrite, answer: () => Response | Promise<Response>) => {
      answers.push({ operation, answer })
    },
    /** Someone else changes the register: its depots become these, at the next version. */
    changeDepotsElsewhere: (changed: (depots: readonly Depot[]) => Depot[]) =>
      storeDepots(changed(depots)),
    /** Someone else changes the register: its vehicles become these, at the next version. */
    changeVehiclesElsewhere: (changed: (vehicles: readonly Vehicle[]) => Vehicle[]) =>
      storeVehicles(changed(vehicles)),
    /** Someone else changes the drivers: they become these, at the versions the test gives them. */
    changeDriversElsewhere: (changed: (drivers: readonly Driver[]) => Driver[]) => {
      drivers = changed(drivers)
    },
    /** Someone else changes a date's roster: its entries become these, at the next version. */
    changeRosterElsewhere: (
      date: string,
      changed: (entries: readonly RosterEntry[]) => RosterEntry[],
    ) => {
      const stored = rosters.get(date)
      rosters.set(date, {
        entries: changed(stored?.entries ?? []),
        version: stored === undefined ? 0 : stored.version + 1,
      })
    },
    /** The driver accounts with no driver record become these. */
    changeAccountsElsewhere: (changed: readonly Account[]) => {
      accounts = [...changed]
    },
  }
}

/** Whether a rostered driver has this vehicle on the date. */
const isAssigned = ({ vehicle }: RosterEntry, vehicleId: string) =>
  vehicle.kind === 'ASSIGNED' && vehicle.vehicleId === vehicleId

/** A phone as the core keeps it, in international form (FR-377). */
const toStoredPhone = (typed: string) => parsePhoneNumberFromString(typed, 'IL')?.number ?? typed

/** The version after this one, both as an `ETag`. */
const nextTag = (tag: string) => `"${Number(tag.replaceAll('"', '')) + 1}"`

/** A plate as the core keeps it (ADR-103). */
const toStoredPlate = (typed: string) => typed.replaceAll(/[ -]/g, '').toUpperCase()

/**
 * What a write's version headers break of the contract, if anything (ADR-157): an add sends
 * `If-Match` or `If-None-Match`, never both and never neither, and a change sends `If-Match`, but for a
 * change of a roster, which a date with none yet takes with `If-None-Match`. A
 * driver's registration takes neither, and nor does a roster's fill.
 */
function findVersionHeaderProblem(
  operation: FleetWrite,
  ifMatch: string | null,
  ifNoneMatch: string | null,
): Schemas['ProblemItem'] | undefined {
  if (operation === 'registerDriver' || operation === 'fillDayRoster') {
    return undefined
  }
  const mayBeFirst = (
    ['addDepot', 'addVehicle', 'changeShift', 'assignVehicle', 'unassignVehicle'] as FleetWrite[]
  ).includes(operation)
  const creates = mayBeFirst && ifNoneMatch !== null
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
