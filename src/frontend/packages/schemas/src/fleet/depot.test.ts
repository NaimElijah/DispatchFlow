import { describe, expect, test } from 'vitest'
import { depotSchema, type DepotFormValues } from './depot.ts'
import { refusalOf } from '../refusals.ts'

/** A depot form filled in with its name alone. */
const NAME_ONLY: DepotFormValues = {
  name: '  North depot  ',
  location: { latitude: null, longitude: null },
  hours: { start: '', end: '' },
}

/** The refusals a form's values get, each as its path and code. */
function refusals(values: DepotFormValues): string[] {
  const result = depotSchema.safeParse(values, { error: (issue) => refusalOf(issue).code })
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join('.')}: ${issue.message}`)
}

describe('the depot form schema', () => {
  test('GivenANameAlone_WhenParsed_ThenTheLocationAndTheHoursAreLeftOut', () => {
    expect(depotSchema.parse(NAME_ONLY)).toEqual({
      name: 'North depot',
      location: undefined,
      hours: undefined,
    })
  })

  test('GivenALocationAndHours_WhenParsed_ThenTheyAreAsTheRequestTakesThem', () => {
    expect(
      depotSchema.parse({
        name: 'North depot',
        location: { latitude: 31.2586832, longitude: 34.7976453 },
        hours: { start: '06:00', end: '20:00' },
      }),
    ).toEqual({
      name: 'North depot',
      location: { latitude: 31.2586832, longitude: 34.7976453 },
      hours: { opens: '06:00', closes: '20:00' },
    })
  })

  test('GivenOneCoordinateWithoutTheOther_WhenParsed_ThenTheEmptyOneIsRefused', () => {
    expect(refusals({ ...NAME_ONLY, location: { latitude: 31.25, longitude: null } })).toEqual([
      'location.longitude: INCOMPLETE_LOCATION',
    ])
    expect(refusals({ ...NAME_ONLY, location: { latitude: null, longitude: 34.79 } })).toEqual([
      'location.latitude: INCOMPLETE_LOCATION',
    ])
  })

  test('GivenCoordinatesAtAndPastTheirRanges_WhenParsed_ThenOnlyThosePastThemAreRefused', () => {
    for (const [latitude, longitude, expected] of [
      [90, 180, []],
      [-90, -180, []],
      [0, 0, []],
      [
        90.1,
        180.1,
        ['location.latitude: COORDINATE_TOO_LARGE', 'location.longitude: COORDINATE_TOO_LARGE'],
      ],
      [-90.1, -180.1, ['location.latitude: TOO_SMALL', 'location.longitude: TOO_SMALL']],
    ] as const) {
      expect(
        refusals({ ...NAME_ONLY, location: { latitude, longitude } }),
        `${latitude}, ${longitude}`,
      ).toEqual(expected)
    }
  })

  test('GivenHoursThatAreIncompleteOrDoNotCloseAfterTheyOpen_WhenParsed_ThenTheHoursAreRefused', () => {
    for (const [start, end, code] of [
      ['06:00', '', 'INCOMPLETE_TIME_WINDOW'],
      ['20:00', '06:00', 'INVALID_DEPOT_HOURS'],
      ['06:00', '06:00', 'INVALID_DEPOT_HOURS'],
    ]) {
      expect(refusals({ ...NAME_ONLY, hours: { start, end } })).toEqual([`hours: ${code}`])
    }
  })

  test('GivenABlankNameAndOneTooLong_WhenParsed_ThenEachIsRefused', () => {
    expect(refusals({ ...NAME_ONLY, name: '  ' })).toEqual(['name: REQUIRED'])
    expect(refusals({ ...NAME_ONLY, name: 'n'.repeat(100) })).toEqual([])
    expect(refusals({ ...NAME_ONLY, name: 'n'.repeat(101) })).toEqual(['name: TEXT_TOO_LONG'])
  })
})
