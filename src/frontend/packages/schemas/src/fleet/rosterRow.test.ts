import { describe, expect, test } from 'vitest'
import { refusalOf } from '../refusals.ts'
import { NO_VEHICLE, rosterRowSchemaFor, type RosterRowFormValues } from './rosterRow.ts'

const ROW: RosterRowFormValues = { shift: { start: '07:00', end: '16:00' }, vehicleId: 'mine' }

const schema = rosterRowSchemaFor({
  own: 'mine',
  takenByOthers: new Set(['theirs', 'theirs and retired']),
  inUse: new Set(['free', 'theirs']),
})

/** The refusals a row's values get, each as its path and code. */
function refusals(changes: Partial<RosterRowFormValues>): string[] {
  const result = schema.safeParse(
    { ...ROW, ...changes },
    { error: (issue) => refusalOf(issue).code },
  )
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the roster row schema', () => {
  test('GivenAVehicleTheRowMayHold_WhenParsed_ThenItIsTakenAsItIs', () => {
    // The driver's own is kept even when it went out of use; an empty one is not chosen yet.
    for (const vehicleId of ['mine', 'free', NO_VEHICLE, '']) {
      expect(schema.parse({ ...ROW, vehicleId })).toEqual({ ...ROW, vehicleId })
    }
  })

  test('GivenAVehicleAnotherDriverTook_WhenParsed_ThenItIsRefusedAsTakenAlone', () => {
    expect(refusals({ vehicleId: 'theirs' })).toEqual(['vehicleId: VEHICLE_ALREADY_ASSIGNED'])
    expect(refusals({ vehicleId: 'theirs and retired' })).toEqual([
      'vehicleId: VEHICLE_ALREADY_ASSIGNED',
    ])
  })

  test('GivenAVehicleThatWentOutOfUse_WhenParsed_ThenItIsRefused', () => {
    expect(refusals({ vehicleId: 'gone' })).toEqual(['vehicleId: VEHICLE_NOT_ACTIVE'])
  })

  test('GivenAShiftLeftWrong_WhenParsed_ThenItsWindowOrItsEndSaysWhy', () => {
    expect(refusals({ shift: { start: '16:00', end: '07:00' } })).toEqual(['shift: INVALID_SHIFT'])
    expect(refusals({ shift: { start: '07:00', end: '' } })).toEqual(['shift.end: REQUIRED'])
  })
})
