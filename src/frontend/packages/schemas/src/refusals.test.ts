import { expect, test } from 'vitest'
import { z } from './zod.ts'
import { depotSchema } from './fleet/depot.ts'
import { driverSchema } from './fleet/driver.ts'
import { exampleSchema } from './example.ts'
import { requestSolveSchema } from './requestSolve.ts'
import { placeOrderSchema } from './placeOrder.ts'
import { registerCustomerSchema } from './registerCustomer.ts'
import { refusalOf } from './refusals.ts'
import { rosterRowSchemaFor } from './fleet/rosterRow.ts'
import { vehicleSchema } from './fleet/vehicle.ts'

const SENTINEL = 'translated by the error map'

// A message set in a schema wins over the error map an app passes when it parses, and would reach
// the screen untranslated (NFR-143). Every refusal of a form left entirely wrong must come from the
// map.
test('GivenTheExampleFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const result = exampleSchema.safeParse(
    {
      name: '',
      notes: 'x'.repeat(501),
      phone: '123',
      depot: '',
      date: '2026-02-30',
      window: { start: '08:00', end: '' },
      weightKg: 0,
      volumeLitres: 1.234,
      serviceMinutes: 0,
      priority: 9,
    },
    { error: () => SENTINEL },
  )

  expect(result.success).toBe(false)
  const issues = result.error?.issues ?? []
  expect(issues.map((issue) => issue.path.join('.')).sort()).toEqual([
    'date',
    'depot',
    'name',
    'notes',
    'phone',
    'priority',
    'serviceMinutes',
    'volumeLitres',
    'weightKg',
    'window',
  ])
  for (const issue of issues) {
    expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
  }
})

test('GivenASolveRequestLeftWrong_WhenParsedWithAnErrorMap_ThenItsMessageComesFromTheMap', () => {
  for (const limitSeconds of [null, 4, 61, 7.5]) {
    const result = requestSolveSchema.safeParse({ limitSeconds }, { error: () => SENTINEL })

    expect(
      result.error?.issues.map((issue) => issue.message),
      String(limitSeconds),
    ).toEqual([SENTINEL])
  }
})

test('GivenZodsOwnChecksInAFeaturesSchema_WhenRefused_ThenTheyMapOntoTheSameCodes', () => {
  const codes = (schema: z.ZodType, value: unknown) =>
    schema
      .safeParse(value, { error: (issue) => JSON.stringify(refusalOf(issue)) })
      .error?.issues.map((issue) => JSON.parse(issue.message) as unknown)

  expect(codes(z.string().max(3), 'abcd')).toEqual([
    { code: 'TEXT_TOO_LONG', params: { maxLength: 3 } },
  ])
  expect(codes(z.string().min(1), '')).toEqual([{ code: 'REQUIRED', params: {} }])
  expect(codes(z.number().min(2), 1)).toEqual([{ code: 'TOO_SMALL', params: { min: 2 } }])
  expect(codes(z.number(), 'seven')).toEqual([{ code: 'WRONG_FORMAT', params: {} }])
  expect(codes(z.enum(['a', 'b']), 'c')).toEqual([{ code: 'INVALID_VALUE', params: {} }])
})

test('GivenACustomCheckThatNamesNoKnownCode_WhenRefused_ThenTheMapFailsLoudly', () => {
  const schema = z.string().refine(() => false, { params: { code: 'MADE_UP' } })

  // Zod runs the error map when the issues are first read, not when it parses.
  const result = schema.safeParse('x', { error: (issue) => refusalOf(issue).code })

  expect(() => result.error?.issues).toThrow(/MADE_UP/)
})

/** An issue as Zod hands it to an error map, with only the fields a format check's refusal reads. */
function issueOf(code: string): z.core.$ZodRawIssue {
  return { code, input: 'x', path: [], message: '' } as unknown as z.core.$ZodRawIssue
}

test('GivenEachOfZodsOtherChecks_WhenRead_ThenItIsAWrongFormat', () => {
  for (const code of [
    'invalid_format',
    'invalid_element',
    'invalid_key',
    'invalid_union',
    'not_multiple_of',
    'unrecognized_keys',
  ]) {
    expect(refusalOf(issueOf(code)), code).toEqual({ code: 'WRONG_FORMAT', params: {} })
  }
})

test('GivenACodeZodsTypesDoNotName_WhenRead_ThenItIsAWrongFormat', () => {
  expect(refusalOf(issueOf('a_check_of_a_later_zod'))).toEqual({ code: 'WRONG_FORMAT', params: {} })
})

test('GivenTheCustomerFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const wrong = [
    {
      name: '',
      phone: '123',
      address: 'x'.repeat(201),
      note: 'x'.repeat(501),
      defaults: { window: { start: '12:00', end: '08:00' }, serviceTimeMinutes: 1441 },
    },
    {
      name: 'Dana',
      phone: '0500012345',
      address: 'Herzl 5',
      note: '',
      defaults: { window: { start: '', end: '' }, serviceTimeMinutes: 10 },
    },
  ]

  const paths = wrong.map((values) => {
    const result = registerCustomerSchema.safeParse(values, { error: () => SENTINEL })
    const issues = result.error?.issues ?? []
    for (const issue of issues) {
      expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
    }
    return issues.map((issue) => issue.path.join('.')).sort()
  })

  expect(paths).toEqual([
    ['address', 'defaults.serviceTimeMinutes', 'defaults.window', 'name', 'note', 'phone'],
    ['defaults.window'],
  ])
})

test('GivenTheOrderFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const result = placeOrderSchema.safeParse(
    {
      customerId: '',
      date: '2026-02-30',
      window: { start: '08:00', end: '' },
      weight: 1.234,
      volume: 0,
      serviceTimeMinutes: 1441,
      priority: 6,
      reference: 'x'.repeat(101),
      note: 'x'.repeat(501),
      recipientName: 'x'.repeat(101),
      recipientPhone: '123',
      floor: 'x'.repeat(101),
      apartment: 'x'.repeat(101),
      entranceCode: 'x'.repeat(101),
    },
    { error: () => SENTINEL },
  )

  const issues = result.error?.issues ?? []
  expect(issues.map((issue) => issue.path.join('.')).sort()).toEqual([
    'apartment',
    'customerId',
    'date',
    'entranceCode',
    'floor',
    'note',
    'priority',
    'recipientName',
    'recipientPhone',
    'reference',
    'serviceTimeMinutes',
    'volume',
    'weight',
    'window',
  ])
  for (const issue of issues) {
    expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
  }
})

test('GivenTheDepotFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const wrong = [
    { name: '', location: { latitude: 91, longitude: -181 }, hours: { start: '08:00', end: '' } },
    {
      name: 'x'.repeat(101),
      location: { latitude: 31.25, longitude: null },
      hours: { start: '12:00', end: '08:00' },
    },
    { name: 'D', location: { latitude: null, longitude: 34.79 }, hours: { start: '', end: '' } },
  ]

  const paths = wrong.map((values) => {
    const issues = depotSchema.safeParse(values, { error: () => SENTINEL }).error?.issues ?? []
    for (const issue of issues) {
      expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
    }
    return issues.map((issue) => issue.path.join('.')).sort()
  })

  expect(paths).toEqual([
    ['hours', 'location.latitude', 'location.longitude', 'name'],
    ['hours', 'location.longitude', 'name'],
    ['location.latitude'],
  ])
})

test('GivenTheVehicleFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const wrong = [
    {},
    {
      name: 'x'.repeat(101),
      plate: '12345678901',
      capacityKg: 0,
      capacityLitres: 1.234,
      startDepotId: '',
      endDepotId: '',
    },
    { name: '', plate: '', capacityKg: 1_000_000, capacityLitres: null },
  ]

  for (const values of wrong) {
    const issues = vehicleSchema.safeParse(values, { error: () => SENTINEL }).error?.issues ?? []
    expect(issues.map((issue) => issue.path.join('.')).sort()).toEqual([
      'capacityKg',
      'capacityLitres',
      'endDepotId',
      'name',
      'plate',
      'startDepotId',
    ])
    for (const issue of issues) {
      expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
    }
  }
})

test('GivenTheDriverFormLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const wrong = [
    { accountId: '', name: '', phone: '', defaultShift: { start: '16:00', end: '07:00' } },
    {
      name: 'x'.repeat(101),
      phone: '123',
      defaultShift: { start: '07:00', end: '07:00' },
      defaultVehicleId: '',
    },
  ]

  for (const values of wrong) {
    const issues = driverSchema.safeParse(values, { error: () => SENTINEL }).error?.issues ?? []
    expect(issues.map((issue) => issue.path.join('.')).sort()).toEqual([
      'accountId',
      'defaultShift',
      'defaultVehicleId',
      'name',
      'phone',
    ])
    for (const issue of issues) {
      expect(issue.message, issue.path.join('.')).toBe(SENTINEL)
    }
  }
})

test('GivenARosterRowLeftWrong_WhenParsedWithAnErrorMap_ThenEveryMessageComesFromTheMap', () => {
  const schema = rosterRowSchemaFor({
    own: undefined,
    takenByOthers: new Set(['taken']),
    inUse: new Set(),
  })
  for (const vehicleId of ['taken', 'retired']) {
    const result = schema.safeParse(
      { shift: { start: '16:00', end: '07:00' }, vehicleId },
      { error: () => SENTINEL },
    )

    expect(
      result.error?.issues.map(({ path, message }) => [path.join('.'), message]),
      vehicleId,
    ).toEqual([
      ['shift', SENTINEL],
      ['vehicleId', SENTINEL],
    ])
  }
})
