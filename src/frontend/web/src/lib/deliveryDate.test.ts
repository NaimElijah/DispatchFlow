import { describe, expect, test } from 'vitest'
import {
  deliveryDateAfter,
  isDeliveryDate,
  todayInIsrael,
  tomorrowInIsrael,
  yearAfter,
} from './deliveryDate.ts'

describe('tomorrowInIsrael', () => {
  test('GivenMiddayInIsrael_WhenTomorrowIsAsked_ThenItIsTheNextDay', () => {
    expect(tomorrowInIsrael(new Date('2026-11-25T10:00:00Z'))).toBe('2026-11-26')
  })

  test('GivenJustAfterMidnightInIsraelButNotInUtc_WhenTomorrowIsAsked_ThenItCountsFromIsraelsDate', () => {
    // 22:30 UTC on 25 November is 00:30 on 26 November in Israel (UTC+2 in winter).
    expect(tomorrowInIsrael(new Date('2026-11-25T22:30:00Z'))).toBe('2026-11-27')
  })

  test('GivenJustBeforeMidnightInIsraelInSummer_WhenTomorrowIsAsked_ThenItCountsFromIsraelsDate', () => {
    // 20:59 UTC on 1 July is 23:59 on 1 July in Israel (UTC+3 in summer).
    expect(tomorrowInIsrael(new Date('2026-07-01T20:59:00Z'))).toBe('2026-07-02')
  })

  test('GivenJustAfterMidnightInIsraelInSummer_WhenTomorrowIsAsked_ThenItCountsFromIsraelsDate', () => {
    // 21:30 UTC on 1 July is 00:30 on 2 July in Israel (UTC+3), but 23:30 on 1 July at UTC+2: a
    // fixed winter offset would answer 2 July.
    expect(tomorrowInIsrael(new Date('2026-07-01T21:30:00Z'))).toBe('2026-07-03')
  })

  test('GivenTheLastDayOfAMonthAndOfAYear_WhenTomorrowIsAsked_ThenItRollsOver', () => {
    expect(tomorrowInIsrael(new Date('2026-04-30T09:00:00Z'))).toBe('2026-05-01')
    expect(tomorrowInIsrael(new Date('2026-12-31T09:00:00Z'))).toBe('2027-01-01')
    expect(tomorrowInIsrael(new Date('2028-02-28T09:00:00Z'))).toBe('2028-02-29')
  })
})

/** A date the test writes, as the type the helper takes. */
function deliveryDate(text: string) {
  if (!isDeliveryDate(text)) {
    throw new Error(`The test's own date ${text} is not one`)
  }
  return text
}

describe('deliveryDateAfter', () => {
  test('GivenADate_WhenDaysAreAdded_ThenItIsThatManyDaysLaterAcrossMonthsYearsAndLeapDays', () => {
    for (const [date, days, expected] of [
      ['2026-11-26', 1, '2026-11-27'],
      ['2026-11-30', 1, '2026-12-01'],
      ['2026-12-31', 1, '2027-01-01'],
      ['2027-01-01', -1, '2026-12-31'],
      ['2028-02-28', 1, '2028-02-29'],
      ['2027-02-28', 1, '2027-03-01'],
    ] as const) {
      expect(deliveryDateAfter(deliveryDate(date), days), `${date} and ${days}`).toBe(expected)
    }
  })

  // The suite runs in New York's zone, whose clocks change on these nights (vite.config.ts).
  test('GivenANightTheBrowsersClocksChange_WhenADayIsAdded_ThenTheNextDateFollows', () => {
    expect(deliveryDateAfter(deliveryDate('2026-03-08'), 1)).toBe('2026-03-09')
    expect(deliveryDateAfter(deliveryDate('2026-11-01'), 1)).toBe('2026-11-02')
    expect(deliveryDateAfter(deliveryDate('2026-11-02'), -1)).toBe('2026-11-01')
  })
})

describe('isDeliveryDate', () => {
  test('GivenRealDates_WhenChecked_ThenEachIsADeliveryDate', () => {
    for (const text of ['2026-11-26', '2028-02-29', '2026-12-31', '2027-01-01']) {
      expect(isDeliveryDate(text), text).toBe(true)
    }
  })

  test('GivenTextsThatAreNotRealDates_WhenChecked_ThenNoneIsADeliveryDate', () => {
    for (const text of [
      '2027-02-29',
      '2026-02-30',
      '2026-04-31',
      '2026-13-01',
      '2026-00-10',
      '2026-11-00',
      '2026-1-5',
      '26/11/2026',
      '2026-11-26T00:00',
      ' 2026-11-26',
      '',
    ]) {
      expect(isDeliveryDate(text), text).toBe(false)
    }
  })
})

describe('todayInIsrael', () => {
  test('GivenJustAfterMidnightInIsraelButNotInUtc_WhenTodayIsAsked_ThenItIsIsraelsDate', () => {
    // 22:30 UTC on 25 November is 00:30 on 26 November in Israel (UTC+2 in winter).
    expect(todayInIsrael(new Date('2026-11-25T22:30:00Z'))).toBe('2026-11-26')
    expect(todayInIsrael(new Date('2026-11-25T10:00:00Z'))).toBe('2026-11-25')
  })
})

describe('yearAfter', () => {
  test('GivenADate_WhenAYearIsAdded_ThenItIsTheSameDayAndALeapDayBecomesTheLastOfFebruary', () => {
    expect(yearAfter(deliveryDate('2026-11-25'))).toBe('2027-11-25')
    expect(yearAfter(deliveryDate('2028-02-29'))).toBe('2029-02-28')
    expect(yearAfter(deliveryDate('2027-02-28'))).toBe('2028-02-28')
    // 366 days on, over 29 February 2028: a year is no fixed number of days.
    expect(yearAfter(deliveryDate('2027-03-01'))).toBe('2028-03-01')
  })
})
