import { describe, expect, test } from 'vitest'
import { driverSchema, driverSchemaFor, type DriverFormValues } from './driver.ts'
import { refusalOf } from '../refusals.ts'

const DRIVER: DriverFormValues = {
  accountId: '0190a5e2-0000-7000-8000-000000000201',
  name: 'Dana Levi',
  phone: '050-000-0001',
  defaultShift: { start: '07:00', end: '16:00' },
  defaultVehicleId: '0190a5e2-0000-7000-8000-000000000101',
}

/** The refusals a form's values get, each as its path and code. */
function refusals(values: DriverFormValues): string[] {
  const result = driverSchema.safeParse(values, { error: (issue) => refusalOf(issue).code })
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the driver form schema', () => {
  test('GivenEveryField_WhenParsed_ThenTheBodyCarriesEachWithThePhoneAsTyped', () => {
    expect(driverSchema.parse({ ...DRIVER, name: ' Dana Levi ', phone: ' 050-000-0001 ' })).toEqual(
      DRIVER,
    )
  })

  test('GivenAnEmptyForm_WhenParsed_ThenEveryFieldIsRequired', () => {
    expect(
      refusals({
        accountId: '',
        name: ' ',
        phone: ' ',
        defaultShift: { start: '', end: '' },
        defaultVehicleId: '',
      }),
    ).toEqual([
      'accountId: REQUIRED',
      'name: REQUIRED',
      'phone: REQUIRED',
      'defaultShift.start: REQUIRED',
      'defaultShift.end: REQUIRED',
      'defaultVehicleId: REQUIRED',
    ])
  })

  test('GivenTheVehiclesInUse_WhenAnotherIsChosen_ThenItIsRefusedAndNoneChosenIsOnlyRequired', () => {
    const schema = driverSchemaFor(new Set([DRIVER.defaultVehicleId]))
    const refusalsOf = (defaultVehicleId: string) =>
      schema
        .safeParse({ ...DRIVER, defaultVehicleId }, { error: (issue) => refusalOf(issue).code })
        .error?.issues.map(({ message }) => message)

    expect(refusalsOf(DRIVER.defaultVehicleId)).toBeUndefined()
    expect(refusalsOf('0190a5e2-0000-7000-8000-000000000109')).toEqual(['VEHICLE_NOT_ACTIVE'])
    expect(refusalsOf('')).toEqual(['REQUIRED'])
  })

  test('GivenAShiftThatDoesNotEndAfterItStarts_WhenParsed_ThenTheShiftItselfIsRefused', () => {
    for (const end of ['06:00', '07:00']) {
      expect(refusals({ ...DRIVER, defaultShift: { start: '07:00', end } }), end).toEqual([
        'defaultShift: INVALID_SHIFT',
      ])
    }
  })

  test('GivenAHalfTypedShift_WhenParsed_ThenTheTimeItselfIsRefused', () => {
    expect(refusals({ ...DRIVER, defaultShift: { start: '07:00', end: '16:--' } })).toEqual([
      'defaultShift.end: WRONG_FORMAT',
    ])
  })

  test('GivenAPhoneThatIsNoNumber_WhenParsed_ThenItIsRefused', () => {
    expect(refusals({ ...DRIVER, phone: '123' })).toEqual(['phone: INVALID_PHONE_NUMBER'])
  })

  test('GivenNamesAtAndPastTheLongest_WhenParsed_ThenOnlyTheLongerIsRefused', () => {
    expect(refusals({ ...DRIVER, name: 'n'.repeat(100) })).toEqual([])
    expect(refusals({ ...DRIVER, name: 'n'.repeat(101) })).toEqual(['name: TEXT_TOO_LONG'])
  })
})
