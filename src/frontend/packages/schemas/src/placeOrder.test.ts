import { describe, expect, test } from 'vitest'
import { placeOrderSchema, type PlaceOrderFormValues } from './placeOrder.ts'
import { refusalOf } from './refusals.ts'

const CUSTOMER_ID = '0190a5e2-0000-7000-8000-000000000001'

/** An order form filled in with what is required, and nothing else. */
const REQUIRED_ONLY: PlaceOrderFormValues = {
  customerId: CUSTOMER_ID,
  date: '2026-11-26',
  window: { start: '', end: '' },
  weight: 12.5,
  volume: 40,
  serviceTimeMinutes: null,
  priority: 3,
  reference: '',
  note: '',
  recipientName: '',
  recipientPhone: '',
  floor: '',
  apartment: '',
  entranceCode: '',
}

/** The refusals a form's values get, each as its path and code. */
function refusals(values: PlaceOrderFormValues): string[] {
  const result = placeOrderSchema.safeParse(values, {
    error: (issue) => refusalOf(issue).code,
  })
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the order form schema', () => {
  test('GivenOnlyWhatIsRequired_WhenParsed_ThenTheBodyLeavesOutEveryOptionalField', () => {
    const parsed = placeOrderSchema.parse(REQUIRED_ONLY)

    expect(JSON.parse(JSON.stringify(parsed))).toEqual({
      customerId: CUSTOMER_ID,
      date: '2026-11-26',
      weight: 12.5,
      volume: 40,
      priority: 3,
    })
  })

  test('GivenEveryField_WhenParsed_ThenTheBodyCarriesEachTrimmed', () => {
    expect(
      placeOrderSchema.parse({
        ...REQUIRED_ONLY,
        window: { start: '08:00', end: '12:30' },
        serviceTimeMinutes: 15,
        priority: 1,
        reference: ' SO-1042 ',
        note: 'Gate 2',
        recipientName: 'Noa Cohen',
        recipientPhone: '050-001-2345',
        floor: '3',
        apartment: '12',
        entranceCode: '#1234',
      }),
    ).toEqual({
      customerId: CUSTOMER_ID,
      date: '2026-11-26',
      window: { start: '08:00', end: '12:30' },
      weight: 12.5,
      volume: 40,
      serviceTimeMinutes: 15,
      priority: 1,
      reference: 'SO-1042',
      note: 'Gate 2',
      recipientName: 'Noa Cohen',
      recipientPhone: '050-001-2345',
      floor: '3',
      apartment: '12',
      entranceCode: '#1234',
    })
  })

  test('GivenNoCustomerNoDateAndNoAmounts_WhenParsed_ThenEachIsRequired', () => {
    expect(
      refusals({
        ...REQUIRED_ONLY,
        customerId: '',
        date: '',
        weight: undefined as unknown as number,
        volume: undefined as unknown as number,
      }),
    ).toEqual(['customerId: REQUIRED', 'date: REQUIRED', 'weight: REQUIRED', 'volume: REQUIRED'])
  })

  test('GivenOnlyAWindowStart_WhenParsed_ThenTheWindowIsIncomplete', () => {
    expect(refusals({ ...REQUIRED_ONLY, window: { start: '08:00', end: '' } })).toEqual([
      'window: INCOMPLETE_TIME_WINDOW',
    ])
  })

  test('GivenAWeightWithThreeDecimalsAndAZeroVolume_WhenParsed_ThenBothAreRefused', () => {
    expect(refusals({ ...REQUIRED_ONLY, weight: 1.234, volume: 0 })).toEqual([
      'weight: WRONG_FORMAT',
      'volume: NON_POSITIVE_QUANTITY',
    ])
  })

  test('GivenAPriorityOutsideOneToFive_WhenParsed_ThenItIsRefused', () => {
    expect(refusals({ ...REQUIRED_ONLY, priority: 0 })).toEqual(['priority: TOO_SMALL'])
    expect(refusals({ ...REQUIRED_ONLY, priority: 6 })).toEqual(['priority: TOO_LARGE'])
    expect(refusals({ ...REQUIRED_ONLY, priority: 5 })).toEqual([])
  })

  test('GivenAServiceTimeOverADay_WhenParsed_ThenItIsRefusedWithItsOwnCode', () => {
    expect(refusals({ ...REQUIRED_ONLY, serviceTimeMinutes: 1441 })).toEqual([
      'serviceTimeMinutes: SERVICE_TIME_TOO_LONG',
    ])
  })

  test('GivenTextsAtAndPastTheirLimits_WhenParsed_ThenOnlyThoseOverTheLimitAreRefused', () => {
    const short = ['reference', 'recipientName', 'floor', 'apartment', 'entranceCode'] as const
    const at = Object.fromEntries(short.map((key) => [key, 'x'.repeat(100)]))
    const past = Object.fromEntries(short.map((key) => [key, 'x'.repeat(101)]))

    expect(refusals({ ...REQUIRED_ONLY, ...at, note: 'n'.repeat(500) })).toEqual([])
    expect(refusals({ ...REQUIRED_ONLY, ...past, note: 'n'.repeat(501) })).toEqual([
      'reference: TEXT_TOO_LONG',
      'note: TEXT_TOO_LONG',
      'recipientName: TEXT_TOO_LONG',
      'floor: TEXT_TOO_LONG',
      'apartment: TEXT_TOO_LONG',
      'entranceCode: TEXT_TOO_LONG',
    ])
  })

  test('GivenARecipientPhoneThatIsNoNumber_WhenParsed_ThenItIsRefused', () => {
    expect(refusals({ ...REQUIRED_ONLY, recipientPhone: '123' })).toEqual([
      'recipientPhone: INVALID_PHONE_NUMBER',
    ])
  })
})
