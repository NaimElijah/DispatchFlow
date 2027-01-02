import { expect, test } from 'vitest'
import { accountIdOf, depotIdOf, startFleetCore, vehicleIdOf } from './fleetCore.ts'
import { sendJson } from './sendJson.ts'

const DEPOTS = '/api/v1/fleet/depots'
const VEHICLES = '/api/v1/fleet/vehicles'
const CURRENT = { 'If-Match': '"5"' }
const FIRST = { 'If-None-Match': '*' }

/** A vehicle's details, between these two depots. */
const vehicleDetailsBetween = (start: number, end: number, name = 'V01') => ({
  name,
  plate: '1234567',
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: depotIdOf(start),
  endDepotId: depotIdOf(end),
})

/** Starts a register at version 5 with an active depot and vehicle, 1, and a retired one of each, 2. */
function startCoreWithRegister() {
  return startFleetCore({
    depots: [
      { depotId: depotIdOf(1), name: 'North depot', active: true },
      { depotId: depotIdOf(2), name: 'Old depot', active: false },
    ],
    vehicles: [
      { vehicleId: vehicleIdOf(1), active: true, ...vehicleDetailsBetween(1, 1) },
      { vehicleId: vehicleIdOf(2), active: false, ...vehicleDetailsBetween(1, 1, 'V02') },
    ],
  })
}

/** Sends a write, and gives the refusal's status and body. */
async function sendAndGetRefusal(
  method: string,
  path: string,
  headers: Record<string, string>,
  body: object = { name: 'Main depot' },
) {
  const { response, error } = await sendJson(method, path, body, headers)
  return { status: response.status, error }
}

// The forms' tests stand on this fake, so these tests pin what it refuses, as the contract has it.
test.for([
  ['AnAddWithBothHeaders', 'POST', DEPOTS, { ...CURRENT, ...FIRST }, 'INVALID_VALUE'],
  ['AnAddWithNeitherHeader', 'POST', DEPOTS, {}, 'MISSING_PARAMETER'],
  ['AVehicleWithBothHeaders', 'POST', VEHICLES, { ...CURRENT, ...FIRST }, 'INVALID_VALUE'],
  ['AVehicleWithNeitherHeader', 'POST', VEHICLES, {}, 'MISSING_PARAMETER'],
  ['AChangeWithNoIfMatch', 'PUT', `${DEPOTS}/${depotIdOf(1)}`, FIRST, 'MISSING_PARAMETER'],
] as const)(
  'Given%s_WhenSent_ThenTheFakeCoreAnswers400',
  async ([, method, path, headers, code]) => {
    startCoreWithRegister()

    expect(await sendAndGetRefusal(method, path, headers)).toMatchObject({
      status: 400,
      error: { code: 'INVALID_REQUEST', errors: [{ code }] },
    })
  },
)

test.for([
  ['ARetiredDepot', `/${depotIdOf(2)}`, depotIdOf(2)],
  ['AnUnknownDepot', `/${depotIdOf(9)}/hours`, depotIdOf(9)],
] as const)(
  'Given%s_WhenChangedAtTheCurrentVersion_ThenTheFakeCoreAnswers422',
  async ([, path, depot]) => {
    startCoreWithRegister()

    expect(await sendAndGetRefusal('PUT', DEPOTS + path, CURRENT)).toMatchObject({
      status: 422,
      error: { code: 'UNKNOWN_DEPOT', params: { depot } },
    })
  },
)

test('GivenAnOlderVersion_WhenARetiredDepotIsChanged_ThenTheVersionIsRefusedFirst', async () => {
  startCoreWithRegister()

  expect(
    await sendAndGetRefusal('PUT', `${DEPOTS}/${depotIdOf(2)}`, { 'If-Match': '"4"' }),
  ).toMatchObject({
    status: 412,
    error: { code: 'STALE_VERSION' },
  })
})

test.for([
  [
    'ARetiredStartDepot',
    'POST',
    '',
    vehicleDetailsBetween(2, 1),
    'UNKNOWN_DEPOT',
    { depot: depotIdOf(2) },
  ],
  [
    'AnUnknownEndDepot',
    'PUT',
    `/${vehicleIdOf(1)}`,
    vehicleDetailsBetween(1, 9),
    'UNKNOWN_DEPOT',
    { depot: depotIdOf(9) },
  ],
  [
    'ARetiredVehicle',
    'PUT',
    `/${vehicleIdOf(2)}`,
    vehicleDetailsBetween(1, 1),
    'VEHICLE_NOT_ACTIVE',
    { vehicle: vehicleIdOf(2) },
  ],
  [
    'AnUnknownVehicle',
    'PUT',
    `/${vehicleIdOf(9)}`,
    vehicleDetailsBetween(1, 1),
    'UNKNOWN_VEHICLE',
    { vehicle: vehicleIdOf(9) },
  ],
] as const)(
  'Given%s_WhenAVehicleIsSavedAtTheCurrentVersion_ThenTheFakeCoreAnswers422',
  async ([, method, path, details, code, params]) => {
    startCoreWithRegister()

    expect(await sendAndGetRefusal(method, VEHICLES + path, CURRENT, details)).toMatchObject({
      status: 422,
      error: { code, params },
    })
  },
)

test.for([
  ['TheNameOfAnActiveVehicle', { plate: '7654321' }, 'DUPLICATE_VEHICLE_NAME'],
  ['ThePlateOfAnActiveVehicleWithHyphens', { name: 'V03', plate: '12-345-67' }, 'DUPLICATE_PLATE'],
] as const)(
  'Given%s_WhenAnotherVehicleIsAdded_ThenTheFakeCoreAnswers422',
  async ([, changed, code]) => {
    startCoreWithRegister()
    const details = { ...vehicleDetailsBetween(1, 1), ...changed }

    expect(await sendAndGetRefusal('POST', VEHICLES, CURRENT, details)).toMatchObject({
      status: 422,
      error: { code, params: { usedBy: vehicleIdOf(1) } },
    })
  },
)

test.for([
  ['Name', { ...vehicleDetailsBetween(1, 1, 'V01'), plate: '7654321' }, 'DUPLICATE_VEHICLE_NAME'],
  ['Plate', { ...vehicleDetailsBetween(1, 1, 'V03'), plate: '12-345-67' }, 'DUPLICATE_PLATE'],
] as const)(
  'GivenAnActiveVehicle_WhenAnotherIsChangedToIts%s_ThenTheFakeCoreAnswers422',
  async ([, details, code]) => {
    startFleetCore({
      depots: [{ depotId: depotIdOf(1), name: 'North depot', active: true }],
      vehicles: [
        {
          vehicleId: vehicleIdOf(1),
          active: true,
          ...vehicleDetailsBetween(1, 1, 'V01'),
          plate: '1234567',
        },
        {
          vehicleId: vehicleIdOf(2),
          active: true,
          ...vehicleDetailsBetween(1, 1, 'V02'),
          plate: '2222222',
        },
      ],
    })

    expect(
      await sendAndGetRefusal('PUT', `${VEHICLES}/${vehicleIdOf(2)}`, CURRENT, details),
    ).toMatchObject({ status: 422, error: { code, params: { usedBy: vehicleIdOf(1) } } })
  },
)

test.for([
  ['ItsOwnNameAndPlate', 'PUT', `/${vehicleIdOf(1)}`, vehicleDetailsBetween(1, 1), 204],
  [
    'ARetiredVehiclesName',
    'POST',
    '',
    { ...vehicleDetailsBetween(1, 1, 'V02'), plate: '7654321' },
    201,
  ],
] as const)(
  'Given%s_WhenAVehicleIsSaved_ThenTheFakeCoreStoresIt',
  async ([, method, path, details, status]) => {
    startCoreWithRegister()

    const { response } = await sendJson(method, VEHICLES + path, details, CURRENT)

    expect(response.status).toBe(status)
  },
)

test('GivenNoRegisterYet_WhenAVehicleIsAdded_ThenItsDepotIsUnknown', async () => {
  startFleetCore()

  expect(
    await sendAndGetRefusal('POST', VEHICLES, FIRST, vehicleDetailsBetween(1, 1)),
  ).toMatchObject({
    status: 422,
    error: { code: 'UNKNOWN_DEPOT' },
  })
})

test('GivenFifteenActiveVehicles_WhenOneMoreIsAdded_ThenTheFleetIsFull', async () => {
  startFleetCore({
    depots: [{ depotId: depotIdOf(1), name: 'North depot', active: true }],
    vehicles: Array.from({ length: 15 }, (_, index) => ({
      vehicleId: vehicleIdOf(index + 1),
      active: true,
      ...vehicleDetailsBetween(1, 1, `V${index}`),
    })),
  })

  expect(
    await sendAndGetRefusal('POST', VEHICLES, CURRENT, vehicleDetailsBetween(1, 1)),
  ).toMatchObject({
    status: 422,
    error: { code: 'FLEET_FULL', params: { limit: 15 } },
  })
})

const DRIVERS = '/api/v1/fleet/drivers'

/** A driver's details, as a change sends them. */
const DRIVER_DETAILS = {
  name: 'Dana Levi',
  phone: '050-000-0001',
  defaultShift: { start: '07:00', end: '16:00' },
  defaultVehicleId: vehicleIdOf(1),
}

/** Starts a core with an active driver, 1, a retired one, 2, both at version 3, and a free account, 3. */
function startCoreWithDrivers() {
  return startFleetCore({
    drivers: [
      { accountId: accountIdOf(1), active: true, etag: '"3"', ...DRIVER_DETAILS },
      { accountId: accountIdOf(2), active: false, etag: '"3"', ...DRIVER_DETAILS },
    ],
    accounts: [{ accountId: accountIdOf(3), address: 'driver-3@dispatchflow.test' }],
  })
}

test.for([
  ['ARegisteredAccount', 1, 'DRIVER_ALREADY_REGISTERED'],
  ['ARetiredDriversAccount', 2, 'DRIVER_ALREADY_REGISTERED'],
  ['AnAccountThatIsNoDrivers', 9, 'NOT_AN_ACTIVE_DRIVER'],
] as const)(
  'Given%s_WhenADriverIsRegisteredForIt_ThenTheFakeCoreAnswers422',
  async ([, digit, code]) => {
    startCoreWithDrivers()
    const accountId = accountIdOf(digit)

    expect(
      await sendAndGetRefusal('POST', DRIVERS, {}, { accountId, ...DRIVER_DETAILS }),
    ).toMatchObject({
      status: 422,
      error: { code, params: { driver: accountId } },
    })
  },
)

test.for([
  ['NoIfMatch', 1, {}, 400, 'INVALID_REQUEST'],
  ['TheRegistersVersion', 1, CURRENT, 412, 'STALE_VERSION'],
  ['AnOlderVersionOfARetiredDriver', 2, { 'If-Match': '"2"' }, 412, 'STALE_VERSION'],
  ['ARetiredDriver', 2, { 'If-Match': '"3"' }, 422, 'NOT_AN_ACTIVE_DRIVER'],
  ['AnUnknownDriver', 9, { 'If-Match': '"3"' }, 404, 'NOT_FOUND'],
] as const)(
  'Given%s_WhenADriverIsChanged_ThenTheFakeCoreRefusesIt',
  async ([, digit, headers, status, code]) => {
    startCoreWithDrivers()

    expect(
      await sendAndGetRefusal(
        'PUT',
        `${DRIVERS}/${accountIdOf(digit)}`,
        { ...headers },
        DRIVER_DETAILS,
      ),
    ).toMatchObject({ status, error: { code } })
  },
)
