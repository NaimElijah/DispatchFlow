import { describe, expect, test } from 'vitest'
import { refusalOf } from './refusals.ts'
import { registerCustomerSchema, type RegisterCustomerFormValues } from './registerCustomer.ts'

/** A customer form filled in with what is required, and no defaults. */
const REQUIRED_ONLY: RegisterCustomerFormValues = {
  name: '  Dana Levi  ',
  phone: '050-001-2345',
  address: 'Herzl 5, Be’er Sheva',
  note: '',
  defaults: { window: { start: '', end: '' }, serviceTimeMinutes: null },
}

/** The refusals a form's values get, each as its path and code. */
function refusals(values: RegisterCustomerFormValues): string[] {
  const result = registerCustomerSchema.safeParse(values, {
    error: (issue) => refusalOf(issue).code,
  })
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the customer form schema', () => {
  test('GivenOnlyWhatIsRequired_WhenParsed_ThenTheBodyLeavesOutTheNoteAndTheDefaults', () => {
    expect(registerCustomerSchema.parse(REQUIRED_ONLY)).toEqual({
      name: 'Dana Levi',
      phone: '050-001-2345',
      address: 'Herzl 5, Be’er Sheva',
      note: undefined,
      defaults: undefined,
    })
  })

  test('GivenAWindowAndAServiceTime_WhenParsed_ThenTheDefaultsCarryBoth', () => {
    const parsed = registerCustomerSchema.parse({
      ...REQUIRED_ONLY,
      note: 'Ring twice',
      defaults: { window: { start: '08:00', end: '12:00' }, serviceTimeMinutes: 15 },
    })

    expect(parsed.note).toBe('Ring twice')
    expect(parsed.defaults).toEqual({
      window: { start: '08:00', end: '12:00' },
      serviceTimeMinutes: 15,
    })
  })

  test('GivenAWindowWithoutAServiceTime_WhenParsed_ThenTheDefaultsCarryTheWindowAlone', () => {
    const parsed = registerCustomerSchema.parse({
      ...REQUIRED_ONLY,
      defaults: { window: { start: '08:00', end: '12:00' }, serviceTimeMinutes: null },
    })

    expect(parsed.defaults).toEqual({
      window: { start: '08:00', end: '12:00' },
      serviceTimeMinutes: undefined,
    })
  })

  test('GivenAServiceTimeWithNoWindow_WhenParsed_ThenTheWindowIsAskedFor', () => {
    expect(
      refusals({
        ...REQUIRED_ONLY,
        defaults: { window: { start: '', end: '' }, serviceTimeMinutes: 10 },
      }),
    ).toEqual(['defaults.window: SERVICE_TIME_NEEDS_WINDOW'])
  })

  test('GivenAWindowThatDoesNotEndAfterItStarts_WhenParsed_ThenItGetsTheServersCodeForADefaultWindow', () => {
    for (const end of ['08:00', '12:00']) {
      expect(
        refusals({
          ...REQUIRED_ONLY,
          defaults: { window: { start: '12:00', end }, serviceTimeMinutes: null },
        }),
        end,
      ).toEqual(['defaults.window: INVALID_DAILY_WINDOW'])
    }
  })

  test('GivenAServiceTimeOutsideOneMinuteToADay_WhenParsed_ThenItIsRefused', () => {
    const window = { start: '08:00', end: '12:00' }

    expect(refusals({ ...REQUIRED_ONLY, defaults: { window, serviceTimeMinutes: 0 } })).toEqual([
      'defaults.serviceTimeMinutes: TOO_SMALL',
    ])
    expect(refusals({ ...REQUIRED_ONLY, defaults: { window, serviceTimeMinutes: 1441 } })).toEqual([
      'defaults.serviceTimeMinutes: SERVICE_TIME_TOO_LONG',
    ])
    expect(refusals({ ...REQUIRED_ONLY, defaults: { window, serviceTimeMinutes: 1440 } })).toEqual(
      [],
    )
  })

  test('GivenTextsAtAndPastTheirLimits_WhenParsed_ThenOnlyThoseOverTheLimitAreRefused', () => {
    const atLimits = { name: 'n'.repeat(100), address: 'a'.repeat(200), note: 'x'.repeat(500) }
    const pastLimits = { name: 'n'.repeat(101), address: 'a'.repeat(201), note: 'x'.repeat(501) }

    expect(refusals({ ...REQUIRED_ONLY, ...atLimits })).toEqual([])
    expect(refusals({ ...REQUIRED_ONLY, ...pastLimits })).toEqual([
      'name: TEXT_TOO_LONG',
      'address: TEXT_TOO_LONG',
      'note: TEXT_TOO_LONG',
    ])
  })

  test('GivenTextsAtTheirLimitsCopiedWithADirectionMark_WhenParsed_ThenTheyAreTakenWithoutIt', () => {
    const values = { name: 'n'.repeat(100), address: 'a'.repeat(200), note: 'x'.repeat(500) }
    const copied = {
      name: `${values.name}\u200f`,
      address: `${values.address}\u200f`,
      note: `${values.note}\u200f`,
    }

    expect(registerCustomerSchema.safeParse({ ...REQUIRED_ONLY, ...copied }).data).toMatchObject(
      values,
    )
  })

  test('GivenEmptyRequiredFields_WhenParsed_ThenEachIsRequired', () => {
    expect(refusals({ ...REQUIRED_ONLY, name: ' ', phone: '', address: '' })).toEqual([
      'name: REQUIRED',
      'phone: REQUIRED',
      'address: REQUIRED',
    ])
  })
})
