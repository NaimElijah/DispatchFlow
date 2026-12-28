import { expect, test } from 'vitest'
import { depotIdOf, startFleetCore, vehicleIdOf } from './fleetCore.ts'
import { sendJson } from './sendJson.ts'

const DEPOTS = '/api/v1/fleet/depots'
const VEHICLES = '/api/v1/fleet/vehicles'
const CURRENT = { 'If-Match': '"5"' }
const FIRST = { 'If-None-Match': '*' }

/** A vehicle's details, between these two depots. */
const detailsOf = (start: number, end: number, name = 'V01') => ({
  name,
  plate: '1234567',
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: depotIdOf(start),
  endDepotId: depotIdOf(end),
})

/** Starts a register at version 5 with an active depot and vehicle, 1, and a retired one of each, 2. */
function startRegister() {
  return startFleetCore({
    depots: [
      { depotId: depotIdOf(1), name: 'North depot', active: true },
      { depotId: depotIdOf(2), name: 'Old depot', active: false },
    ],
    vehicles: [
      { vehicleId: vehicleIdOf(1), active: true, ...detailsOf(1, 1) },
      { vehicleId: vehicleIdOf(2), active: false, ...detailsOf(1, 1, 'V02') },
    ],
  })
}

/** Sends a write, and gives the refusal's status and body. */
async function refusalOf(
  method: string,
  path: string,
  headers: Record<string, string>,
  body: object = { name: 'Main depot' },
) {
  const { response, error } = await sendJson(method, path, body, headers)
  return { status: response.status, error }
}

// The forms' tests stand on this fake, so it refuses what the contract says the core refuses.
test.for([
  ['AnAddWithBothHeaders', 'POST', DEPOTS, { ...CURRENT, ...FIRST }, 'INVALID_VALUE'],
  ['AnAddWithNeitherHeader', 'POST', DEPOTS, {}, 'MISSING_PARAMETER'],
  ['AVehicleWithBothHeaders', 'POST', VEHICLES, { ...CURRENT, ...FIRST }, 'INVALID_VALUE'],
  ['AVehicleWithNeitherHeader', 'POST', VEHICLES, {}, 'MISSING_PARAMETER'],
  ['AChangeWithNoIfMatch', 'PUT', `${DEPOTS}/${depotIdOf(1)}`, FIRST, 'MISSING_PARAMETER'],
] as const)(
  'Given%s_WhenSent_ThenTheFakeCoreAnswers400',
  async ([, method, path, headers, code]) => {
    startRegister()

    expect(await refusalOf(method, path, headers)).toMatchObject({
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
    startRegister()

    expect(await refusalOf('PUT', DEPOTS + path, CURRENT)).toMatchObject({
      status: 422,
      error: { code: 'UNKNOWN_DEPOT', params: { depot } },
    })
  },
)

test('GivenAnOlderVersion_WhenARetiredDepotIsChanged_ThenTheVersionIsRefusedFirst', async () => {
  startRegister()

  expect(await refusalOf('PUT', `${DEPOTS}/${depotIdOf(2)}`, { 'If-Match': '"4"' })).toMatchObject({
    status: 412,
    error: { code: 'STALE_VERSION' },
  })
})

test.for([
  ['ARetiredStartDepot', 'POST', '', detailsOf(2, 1), 'UNKNOWN_DEPOT', { depot: depotIdOf(2) }],
  [
    'AnUnknownEndDepot',
    'PUT',
    `/${vehicleIdOf(1)}`,
    detailsOf(1, 9),
    'UNKNOWN_DEPOT',
    { depot: depotIdOf(9) },
  ],
  [
    'ARetiredVehicle',
    'PUT',
    `/${vehicleIdOf(2)}`,
    detailsOf(1, 1),
    'VEHICLE_NOT_ACTIVE',
    { vehicle: vehicleIdOf(2) },
  ],
  [
    'AnUnknownVehicle',
    'PUT',
    `/${vehicleIdOf(9)}`,
    detailsOf(1, 1),
    'UNKNOWN_VEHICLE',
    { vehicle: vehicleIdOf(9) },
  ],
] as const)(
  'Given%s_WhenAVehicleIsSavedAtTheCurrentVersion_ThenTheFakeCoreAnswers422',
  async ([, method, path, details, code, params]) => {
    startRegister()

    expect(await refusalOf(method, VEHICLES + path, CURRENT, details)).toMatchObject({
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
    startRegister()
    const details = { ...detailsOf(1, 1), ...changed }

    expect(await refusalOf('POST', VEHICLES, CURRENT, details)).toMatchObject({
      status: 422,
      error: { code, params: { usedBy: vehicleIdOf(1) } },
    })
  },
)

test.for([
  ['ItsOwnNameAndPlate', 'PUT', `/${vehicleIdOf(1)}`, detailsOf(1, 1), 204],
  ['ARetiredVehiclesName', 'POST', '', { ...detailsOf(1, 1, 'V02'), plate: '7654321' }, 201],
] as const)(
  'Given%s_WhenAVehicleIsSaved_ThenTheFakeCoreStoresIt',
  async ([, method, path, details, status]) => {
    startRegister()

    const { response } = await sendJson(method, VEHICLES + path, details, CURRENT)

    expect(response.status).toBe(status)
  },
)

test('GivenNoRegisterYet_WhenAVehicleIsAdded_ThenItsDepotIsUnknown', async () => {
  startFleetCore()

  expect(await refusalOf('POST', VEHICLES, FIRST, detailsOf(1, 1))).toMatchObject({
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
      ...detailsOf(1, 1, `V${index}`),
    })),
  })

  expect(await refusalOf('POST', VEHICLES, CURRENT, detailsOf(1, 1))).toMatchObject({
    status: 422,
    error: { code: 'FLEET_FULL', params: { limit: 15 } },
  })
})
