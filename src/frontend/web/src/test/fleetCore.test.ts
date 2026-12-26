import { expect, test } from 'vitest'
import { depotIdOf, startFleetCore } from './fleetCore.ts'
import { sendJson } from './sendJson.ts'

const DEPOTS = '/api/v1/fleet/depots'
const CURRENT = { 'If-Match': '"5"' }
const FIRST = { 'If-None-Match': '*' }

/** Starts a register at version 5 with an active depot, 1, and a retired one, 2. */
function startRegister() {
  return startFleetCore({
    depots: [
      { depotId: depotIdOf(1), name: 'North depot', active: true },
      { depotId: depotIdOf(2), name: 'Old depot', active: false },
    ],
  })
}

/** Sends a write, and gives the refusal's status and body. */
async function refusalOf(method: string, path: string, headers: Record<string, string>) {
  const { response, error } = await sendJson(method, path, { name: 'Main depot' }, headers)
  return { status: response.status, error }
}

// The forms' tests stand on this fake, so it refuses what the contract says the core refuses.
test.for([
  ['AnAddWithBothHeaders', 'POST', DEPOTS, { ...CURRENT, ...FIRST }, 'INVALID_VALUE'],
  ['AnAddWithNeitherHeader', 'POST', DEPOTS, {}, 'MISSING_PARAMETER'],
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
