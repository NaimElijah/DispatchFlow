import { describe, expect, test } from 'vitest'
import {
  formatDistance,
  formatDuration,
  formatNumber,
  formatQuantity,
  unitSymbol,
  type Unit,
} from './quantities.ts'

// The Hebrew symbols are CLDR's, as the ICU in Node and in the browsers carries them. So these
// tests can fail after a Node upgrade because ICU changed a symbol, with the formatter still right.
describe('formatQuantity', () => {
  test.each<[Unit, number, string, string]>([
    ['kg', 1234.5, '1,234.5 kg', '1,234.5 ק״ג'],
    ['litres', 0.25, '0.25 L', '0.25 ל׳'],
    ['minutes', 45, '45 min', '45 דק׳'],
    ['seconds', 30, '30 sec', '30 שנ׳'],
  ])(
    'GivenAQuantityIn_%s_WhenFormatted_ThenBothLanguagesShowItsUnit',
    (unit, value, english, hebrew) => {
      expect(formatQuantity(value, unit, 'en')).toBe(english)
      expect(formatQuantity(value, unit, 'he')).toBe(hebrew)
    },
  )

  test('GivenMoreThanTwoDecimals_WhenFormatted_ThenItIsRoundedToTwo', () => {
    expect(formatQuantity(12.3456, 'kg', 'en')).toBe('12.35 kg')
  })

  test('GivenAValueThatIsNotAFiniteNumber_WhenFormatted_ThenItIsRefused', () => {
    for (const value of [Number.NaN, Number.POSITIVE_INFINITY]) {
      expect(() => formatQuantity(value, 'kg', 'en')).toThrow(RangeError)
    }
  })
})

describe('formatNumber', () => {
  test('GivenAWeightInAColumnThatNamesItsUnit_WhenFormatted_ThenItIsItsDigitsAlone', () => {
    expect(formatNumber(1234.5, 'en')).toBe('1,234.5')
    expect(formatNumber(1234.5, 'he')).toBe('1,234.5')
    expect(formatNumber(12.3456, 'en')).toBe('12.35')
  })

  test('GivenAValueThatIsNotAFiniteNumber_WhenFormatted_ThenItIsRefused', () => {
    expect(() => formatNumber(Number.NaN, 'en')).toThrow(RangeError)
  })
})

describe('formatDistance', () => {
  test('GivenMetres_WhenFormatted_ThenBothLanguagesShowKilometresToOneDecimal', () => {
    expect(formatDistance(49_340, 'en')).toBe('49.3 km')
    expect(formatDistance(49_340, 'he')).toBe('49.3 ק״מ')
    expect(formatDistance(0, 'en')).toBe('0 km')
  })

  test('GivenAHundredKilometresOrMore_WhenFormatted_ThenTheyAreWhole', () => {
    expect(formatDistance(99_900, 'en')).toBe('99.9 km')
    expect(formatDistance(99_990, 'en')).toBe('100 km')
    expect(formatDistance(100_400, 'en')).toBe('100 km')
    expect(formatDistance(198_900, 'he')).toBe('199 ק״מ')
  })

  // 0.04 km rounds to 0, which would say that a vehicle that drove didn't.
  test('GivenADistanceTooShortForOneDecimal_WhenFormatted_ThenItIsTheShortestShown', () => {
    expect(formatDistance(40, 'en')).toBe('0.1 km')
  })

  test('GivenAValueThatIsNotAFiniteNumber_WhenFormatted_ThenItIsRefused', () => {
    expect(() => formatDistance(Number.POSITIVE_INFINITY, 'en')).toThrow(RangeError)
  })
})

describe('formatDuration', () => {
  // The space inside a part never breaks a line, so a narrow tile keeps a number with its unit.
  test.each([
    ['ten hours and eight minutes', 36_480, '10h 8m', '10\u00a0שע׳ 8\u00a0דק׳'],
    ['less than an hour', 2_700, '45m', '45\u00a0דק׳'],
    ['whole hours', 7_200, '2h', '2\u00a0שע׳'],
    ['nothing', 0, '0m', '0\u00a0דק׳'],
    // 59 minutes and 45 seconds: never "60m", and never "1h 0m".
    ['a minute that rounds up to the hour', 3_585, '1h', '1\u00a0שע׳'],
    ['seconds that round down', 3_689, '1h 1m', '1\u00a0שע׳ 1\u00a0דק׳'],
  ])('GivenADurationOf %s_WhenFormatted_ThenItIsHoursAndMinutes', (_, seconds, english, hebrew) => {
    expect(formatDuration(seconds, 'en')).toBe(english)
    expect(formatDuration(seconds, 'he')).toBe(hebrew)
  })

  test('GivenAValueThatIsNotADuration_WhenFormatted_ThenItIsRefused', () => {
    for (const value of [Number.NaN, -1]) {
      expect(() => formatDuration(value, 'en')).toThrow(RangeError)
    }
  })
})

test('GivenEachUnit_WhenItsSymbolIsAsked_ThenItIsTheOneItsQuantitiesShow', () => {
  expect(unitSymbol('kg', 'en')).toBe('kg')
  expect(unitSymbol('kg', 'he')).toBe('ק״ג')
  expect(unitSymbol('litres', 'he')).toBe('ל׳')
  expect(unitSymbol('minutes', 'en')).toBe('min')
})
