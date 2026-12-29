import { describe, expect, test } from 'vitest'
import { refusalOf } from '../refusals.ts'
import { vehicleSchema, type VehicleFormValues } from './vehicle.ts'

const DEPOT_ID = '0190a5e2-0000-7000-8000-000000000001'

const VEHICLE: VehicleFormValues = {
  name: 'V01',
  plate: '12-345-67',
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: DEPOT_ID,
  endDepotId: DEPOT_ID,
}

/** The refusals a form's values get, each as its path and code. */
function refusals(values: VehicleFormValues): string[] {
  const result = vehicleSchema.safeParse(values, { error: (issue) => refusalOf(issue).code })
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the vehicle form schema', () => {
  test('GivenEveryField_WhenParsed_ThenTheBodyCarriesEachWithThePlateAsTyped', () => {
    expect(vehicleSchema.parse({ ...VEHICLE, name: ' V01 ', plate: ' 12-345-67 ' })).toEqual(
      VEHICLE,
    )
  })

  test('GivenPlatesTheServerTakes_WhenParsed_ThenEachIsAccepted', () => {
    for (const plate of ['1234567', '12 345 67', '793-45-571', 'ab-12', 'A', '1234567890']) {
      expect(refusals({ ...VEHICLE, plate }), plate).toEqual([])
    }
  })

  test('GivenAPlateCopiedWithInvisibleDirectionMarks_WhenParsed_ThenTheBodyLeavesThemOut', () => {
    for (const plate of ['\u200f12-345-67\u200f', '\u202b 12-345-67\u202c', '12-\u200e345-67']) {
      expect(vehicleSchema.parse({ ...VEHICLE, plate }).plate, escape(plate)).toBe('12-345-67')
    }
    expect(refusals({ ...VEHICLE, plate: '\u200f' })).toEqual(['plate: REQUIRED'])
  })

  test('GivenPlatesTheServerRefuses_WhenParsed_ThenEachIsRefused', () => {
    for (const plate of [
      '12345678901',
      '123-456-789-01',
      '-',
      '12.345',
      '12\t345',
      'אב-12',
      'É1',
    ]) {
      expect(refusals({ ...VEHICLE, plate }), plate).toEqual(['plate: INVALID_PLATE'])
    }
  })

  test('GivenAWeightWithThreeDecimals_WhenParsed_ThenItIsRefused', () => {
    expect(refusals({ ...VEHICLE, capacityKg: 180.555 })).toEqual(['capacityKg: WRONG_FORMAT'])
  })

  test('GivenAmountsOutsideWhatTheServerKeeps_WhenParsed_ThenEachIsRefused', () => {
    expect(refusals({ ...VEHICLE, capacityKg: 0, capacityLitres: 10_000_000 })).toEqual([
      'capacityKg: NON_POSITIVE_QUANTITY',
      'capacityLitres: QUANTITY_OUT_OF_RANGE',
    ])
  })

  test('GivenAnEmptyForm_WhenParsed_ThenEveryFieldIsRequired', () => {
    const empty = {
      name: ' ',
      plate: ' ',
      capacityKg: null,
      startDepotId: '',
      endDepotId: '',
    } as unknown as VehicleFormValues

    expect(refusals(empty)).toEqual([
      'name: REQUIRED',
      'plate: REQUIRED',
      'capacityKg: REQUIRED',
      'capacityLitres: REQUIRED',
      'startDepotId: REQUIRED',
      'endDepotId: REQUIRED',
    ])
  })

  test('GivenNamesAtAndPastTheLongest_WhenParsed_ThenOnlyTheLongerIsRefused', () => {
    expect(refusals({ ...VEHICLE, name: 'n'.repeat(100) })).toEqual([])
    expect(refusals({ ...VEHICLE, name: 'n'.repeat(101) })).toEqual(['name: TEXT_TOO_LONG'])
  })
})
