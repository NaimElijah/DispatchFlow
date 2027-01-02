import { describe, expect, test } from 'vitest'
import { z } from './zod.ts'
import {
  choice,
  localDate,
  optionalNumber,
  optionalPhoneNumber,
  optionalText,
  optionalTimeWindow,
  phoneNumber,
  requiredText,
  serviceTimeMinutes,
  timeOfDay,
  timeWindow,
  volumeLitres,
  weightKg,
  wholeNumber,
} from './fields.ts'
import { refusalOf } from './refusals.ts'

/** Parses a value and lists each refusal by its path, as an error map built on refusalOf reads it. */
function refusalsOf(schema: z.ZodType, value: unknown) {
  const result = schema.safeParse(value, { error: (issue) => JSON.stringify(refusalOf(issue)) })
  return result.success
    ? []
    : result.error.issues.map((issue) => ({
        path: issue.path.join('.'),
        ...(JSON.parse(issue.message) as object),
      }))
}

describe('texts', () => {
  test('GivenAnEmptyOrBlankRequiredText_WhenChecked_ThenItIsRequired', () => {
    for (const value of ['', '   ']) {
      expect(refusalsOf(requiredText(100), value)).toEqual([
        { path: '', code: 'REQUIRED', params: {} },
      ])
    }
  })

  test('GivenATextLongerThanItsLimit_WhenChecked_ThenItIsTooLongWithTheLimit', () => {
    expect(refusalsOf(requiredText(3), 'abcd')).toEqual([
      { path: '', code: 'TEXT_TOO_LONG', params: { maxLength: 3 } },
    ])
  })

  test('GivenATextWithSpacesAround_WhenParsed_ThenItIsTrimmed', () => {
    expect(requiredText(3).parse('  Ada ')).toBe('Ada')
  })

  test('GivenATextAtItsLimitWithAnInvisibleCharacterAtEachEnd_WhenParsed_ThenItIsTakenWithoutThem', () => {
    // One or more of each kind the server's `PlainText` trims.
    for (const invisible of [
      '\n', // a line feed
      '\t', // a tab
      '\u001f', // a control character Java counts as whitespace
      '\u00a0', // a space separator
      '\u2028', // a line separator
      '\u200f', // the mark a text copied from a Hebrew page carries
      '\u0600', // a format character that Unicode doesn't call ignorable
      '\u3164', // a Hangul filler, ignorable but no format character
      '\u2800', // a blank Braille pattern
      '\u{1d159}', // a musical null notehead
      ' \u200f\u00a0', // several together
    ]) {
      const text = `${invisible}Ada${invisible}`
      expect(requiredText(3).safeParse(text).data, JSON.stringify(text)).toBe('Ada')
      expect(optionalText(3).safeParse(text).data, JSON.stringify(text)).toBe('Ada')
    }
  })

  test('GivenInvisibleCharactersInsideAText_WhenParsed_ThenTheyStay', () => {
    expect(requiredText(20).parse('Dana\u200f \u200eLevi')).toBe('Dana\u200f \u200eLevi')
  })

  test('GivenOnlyInvisibleCharacters_WhenParsed_ThenARequiredTextIsRequiredAndAnOptionalOneIsLeftOut', () => {
    for (const value of ['\u200f', ' \u3164\u2800 ', '\ufe0f']) {
      expect(refusalsOf(requiredText(100), value), JSON.stringify(value)).toEqual([
        { path: '', code: 'REQUIRED', params: {} },
      ])
      expect(optionalText(500).parse(value), JSON.stringify(value)).toBeUndefined()
    }
  })

  test('GivenAVariationSelectorAfterTheLastVisibleCharacter_WhenParsed_ThenItStaysAndIsNotCounted', () => {
    // The server keeps a heart's U+FE0F, which makes it an emoji, and trims one after a letter from
    // a name but not from a note. The app keeps each, and leaves the choice to the server.
    for (const text of ['Ad\u2764\ufe0f', 'Ada\ufe0f', 'Ada\u{e0100}']) {
      expect(requiredText(3).safeParse(text).data, JSON.stringify(text)).toBe(text)
      expect(optionalText(3).safeParse(text).data, JSON.stringify(text)).toBe(text)
    }
    expect(requiredText(3).safeParse('Ad\u2764\ufe0f \u200f').data).toBe('Ad\u2764\ufe0f')
  })

  test('GivenAVariationSelectorAfterAnInvisibleCharacter_WhenParsed_ThenBothAreTrimmed', () => {
    expect(requiredText(3).safeParse('Ada \ufe0f').data).toBe('Ada')
  })

  test('GivenAnEmptyOptionalText_WhenParsed_ThenItIsAcceptedAndLeftOutOfTheBody', () => {
    expect(refusalsOf(optionalText(500), '')).toEqual([])
    expect(optionalText(500).parse('  ')).toBeUndefined()
  })

  test('GivenATextOfEmoji_WhenChecked_ThenItsLengthIsCountedAsTheServerCountsIt', () => {
    // Four emoji are eight UTF-16 units but four code points, the server's count (ADR-106).
    const trucks = '\u{1F69A}'.repeat(4)
    expect(refusalsOf(requiredText(4), trucks)).toEqual([])
    expect(refusalsOf(requiredText(3), trucks)).toEqual([
      { path: '', code: 'TEXT_TOO_LONG', params: { maxLength: 3 } },
    ])
  })

  test('GivenALetterTypedWithASeparateAccent_WhenChecked_ThenTheTwoCountAsTheOneTheServerMakesOfThem', () => {
    expect(refusalsOf(requiredText(3), 'Ade\u0301')).toEqual([])
  })

  test('GivenAVariationSelectorInsideAText_WhenChecked_ThenItCounts', () => {
    // Three visible characters, so only the selector takes it past the limit.
    expect(refusalsOf(requiredText(3), 'A\u2764\ufe0fd')).toEqual([
      { path: '', code: 'TEXT_TOO_LONG', params: { maxLength: 3 } },
    ])
  })

  test('GivenAnOptionalTextLongerThanItsLimit_WhenChecked_ThenItIsTooLongWithTheLimit', () => {
    expect(refusalsOf(optionalText(3), 'abcd')).toEqual([
      { path: '', code: 'TEXT_TOO_LONG', params: { maxLength: 3 } },
    ])
  })

  test('GivenNoChoice_WhenChecked_ThenAChoiceIsRequired', () => {
    expect(refusalsOf(choice, '')).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
  })
})

describe('dates and times', () => {
  test('GivenTimesOfDay_WhenChecked_ThenOnlyAFilledHHmmIsAccepted', () => {
    expect(refusalsOf(timeOfDay, '')).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
    expect(refusalsOf(timeOfDay, '8:30')).toEqual([{ path: '', code: 'WRONG_FORMAT', params: {} }])
    expect(refusalsOf(timeOfDay, '08:30')).toEqual([])
  })

  test('GivenDates_WhenChecked_ThenOnlyARealYYYYMMDDDateIsAccepted', () => {
    expect(refusalsOf(localDate, '')).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
    expect(refusalsOf(localDate, '2026-02-30')).toEqual([
      { path: '', code: 'WRONG_FORMAT', params: {} },
    ])
    expect(refusalsOf(localDate, '2026-11-26')).toEqual([])
  })

  test('GivenAWindowThatEndsBeforeItStarts_WhenChecked_ThenTheWindowItselfIsRefused', () => {
    expect(refusalsOf(timeWindow, { start: '12:00', end: '08:00' })).toEqual([
      { path: '', code: 'INVALID_TIME_WINDOW', params: {} },
    ])
  })

  test('GivenAWindowThatEndsWhenItStarts_WhenChecked_ThenTheWindowItselfIsRefused', () => {
    expect(refusalsOf(timeWindow, { start: '08:00', end: '08:00' })).toEqual([
      { path: '', code: 'INVALID_TIME_WINDOW', params: {} },
    ])
  })

  test('GivenAWindowWithOneEndReadWithSeconds_WhenChecked_ThenItsEndsCompareAsTimes', () => {
    // A record read from the API may carry seconds, which the time field keeps until it changes.
    const endsWhenItStarts = [{ path: '', code: 'INVALID_TIME_WINDOW', params: {} }]
    expect(refusalsOf(timeWindow, { start: '09:30', end: '09:30:00' })).toEqual(endsWhenItStarts)
    expect(refusalsOf(optionalTimeWindow, { start: '09:30', end: '09:30:00' })).toEqual(
      endsWhenItStarts,
    )
    expect(refusalsOf(timeWindow, { start: '09:30:00', end: '09:31' })).toEqual([])
  })

  test('GivenAWindowWithAHalfTypedEnd_WhenChecked_ThenOnlyThatEndIsRefused', () => {
    expect(refusalsOf(timeWindow, { start: '08:00', end: '12:--' })).toEqual([
      { path: 'end', code: 'WRONG_FORMAT', params: {} },
    ])
    expect(refusalsOf(timeWindow, { start: '08:--', end: '12:00' })).toEqual([
      { path: 'start', code: 'WRONG_FORMAT', params: {} },
    ])
  })

  test('GivenAWindowWithoutItsStart_WhenChecked_ThenTheStartIsRequired', () => {
    expect(refusalsOf(timeWindow, { start: '', end: '08:00' })).toEqual([
      { path: 'start', code: 'REQUIRED', params: {} },
    ])
  })

  test('GivenAnOptionalWindowWithBothOrNeitherEnd_WhenChecked_ThenItIsAccepted', () => {
    expect(refusalsOf(optionalTimeWindow, { start: '', end: '' })).toEqual([])
    expect(optionalTimeWindow.parse({ start: '', end: '' })).toBeUndefined()
    expect(refusalsOf(optionalTimeWindow, { start: '08:00', end: '12:00' })).toEqual([])
  })

  test('GivenAnOptionalWindowWithOneEnd_WhenChecked_ThenItSaysBothOrNeither', () => {
    expect(refusalsOf(optionalTimeWindow, { start: '08:00', end: '' })).toEqual([
      { path: '', code: 'INCOMPLETE_TIME_WINDOW', params: {} },
    ])
  })

  test('GivenAnOptionalWindowThatEndsBeforeItStarts_WhenChecked_ThenItIsRefused', () => {
    expect(refusalsOf(optionalTimeWindow, { start: '12:00', end: '08:00' })).toEqual([
      { path: '', code: 'INVALID_TIME_WINDOW', params: {} },
    ])
  })

  test('GivenAnOptionalWindowWithAMalformedEnd_WhenChecked_ThenItIsInTheWrongFormat', () => {
    expect(refusalsOf(optionalTimeWindow, { start: '08:00', end: '25:00' })).toEqual([
      { path: '', code: 'WRONG_FORMAT', params: {} },
    ])
  })
})

describe('numbers', () => {
  test('GivenAWeightOfZero_WhenChecked_ThenItMustBePositive', () => {
    expect(refusalsOf(weightKg, 0)).toEqual([
      { path: '', code: 'NON_POSITIVE_QUANTITY', params: {} },
    ])
  })

  test('GivenAWeightWithThreeDecimals_WhenChecked_ThenItIsInTheWrongFormat', () => {
    expect(refusalsOf(weightKg, 1.234)).toEqual([{ path: '', code: 'WRONG_FORMAT', params: {} }])
    expect(refusalsOf(weightKg, 12.35)).toEqual([])
  })

  test('GivenALargeAmountWithTwoDecimals_WhenChecked_ThenItIsAccepted', () => {
    // Each times 100 lands beside a whole number: a float holds fewer decimals the larger it is.
    for (const amount of [131_115.48, 131_344.42, 999_999.99]) {
      expect(refusalsOf(weightKg, amount), String(amount)).toEqual([])
      expect(refusalsOf(volumeLitres, amount), String(amount)).toEqual([])
    }
    expect(refusalsOf(weightKg, 131_115.485)).toEqual([
      { path: '', code: 'WRONG_FORMAT', params: {} },
    ])
  })

  test('GivenAWeightAndAVolumeAtAndPastTheMostTheServerKeeps_WhenChecked_ThenOnlyThosePastItAreRefused', () => {
    const outOfRange = [{ path: '', code: 'QUANTITY_OUT_OF_RANGE', params: {} }]

    expect(refusalsOf(weightKg, 999_999.99)).toEqual([])
    expect(refusalsOf(weightKg, 1_000_000)).toEqual(outOfRange)
    expect(refusalsOf(volumeLitres, 9_999_999.99)).toEqual([])
    expect(refusalsOf(volumeLitres, 10_000_000)).toEqual(outOfRange)
  })

  test('GivenNoWeight_WhenChecked_ThenItIsRequired', () => {
    expect(refusalsOf(weightKg, undefined)).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
  })

  test('GivenWholeNumbersOutsideTheirRange_WhenChecked_ThenEachNamesItsLimit', () => {
    expect(refusalsOf(wholeNumber(1, 5), 0)).toEqual([
      { path: '', code: 'TOO_SMALL', params: { min: 1 } },
    ])
    expect(refusalsOf(wholeNumber(1, 5), 6)).toEqual([
      { path: '', code: 'TOO_LARGE', params: { max: 5 } },
    ])
  })

  test('GivenANumberThatIsNotWhole_WhenChecked_ThenItIsRefusedOnlyForThat', () => {
    // 0.5 is below the first block's range too, but its decimals are what to put right first.
    for (const value of [2.5, 0.5]) {
      for (const block of [wholeNumber(1, 5), serviceTimeMinutes]) {
        expect(refusalsOf(block, value), String(value)).toEqual([
          { path: '', code: 'NOT_A_WHOLE_NUMBER', params: {} },
        ])
      }
    }
  })

  test('GivenWholeNumbersAtEitherEndOfTheirRange_WhenChecked_ThenBothAreAccepted', () => {
    expect(refusalsOf(wholeNumber(1, 5), 1)).toEqual([])
    expect(refusalsOf(wholeNumber(1, 5), 5)).toEqual([])
  })

  test('GivenAnOptionalNumberLeftEmpty_WhenParsed_ThenItIsAcceptedAndLeftOutOfTheBody', () => {
    // `null` is what the number field holds once its box is emptied; `undefined`, before any typing.
    for (const empty of [null, undefined]) {
      expect(refusalsOf(optionalNumber(serviceTimeMinutes), empty), String(empty)).toEqual([])
      expect(optionalNumber(serviceTimeMinutes).parse(empty), String(empty)).toBeUndefined()
    }
  })

  test('GivenAnOptionalNumberFilledIn_WhenChecked_ThenItsBlocksChecksStillApply', () => {
    expect(refusalsOf(optionalNumber(serviceTimeMinutes), 0)).toEqual([
      { path: '', code: 'TOO_SMALL', params: { min: 1 } },
    ])
    expect(optionalNumber(serviceTimeMinutes).parse(15)).toBe(15)
  })

  test('GivenAServiceTimeOfNoMinutes_WhenChecked_ThenItIsTooSmall', () => {
    expect(refusalsOf(serviceTimeMinutes, 0)).toEqual([
      { path: '', code: 'TOO_SMALL', params: { min: 1 } },
    ])
    expect(refusalsOf(serviceTimeMinutes, 1)).toEqual([])
  })

  test('GivenAServiceTimeOverADay_WhenChecked_ThenItIsRefusedAsTooLong', () => {
    expect(refusalsOf(serviceTimeMinutes, 1440)).toEqual([])
    expect(refusalsOf(serviceTimeMinutes, 1441)).toEqual([
      { path: '', code: 'SERVICE_TIME_TOO_LONG', params: {} },
    ])
  })
})

describe('phones', () => {
  test('GivenIsraeliNumbersInTheirUsualForms_WhenChecked_ThenEachIsAccepted', () => {
    for (const value of ['050-123-4567', '0501234567', '+972501234567', '02-6234567']) {
      expect(refusalsOf(phoneNumber, value), value).toEqual([])
    }
  })

  test('GivenAForeignNumberInItsInternationalForm_WhenChecked_ThenItIsAccepted', () => {
    expect(refusalsOf(phoneNumber, '+44 20 7946 0958')).toEqual([])
  })

  test('GivenAPhoneCopiedWithInvisibleDirectionMarks_WhenChecked_ThenItIsAcceptedWithoutThem', () => {
    for (const value of [
      '\u200f050-123-4567',
      '\u202a 050-123-4567\u202c',
      '050\u200e-123-4567',
      '\u061c050-123-4567',
    ]) {
      expect(phoneNumber.parse(value), value).toBe('050-123-4567')
      expect(optionalPhoneNumber.parse(value), value).toBe('050-123-4567')
    }
    expect(refusalsOf(phoneNumber, '\u200f')).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
    expect(optionalPhoneNumber.parse('\u200f')).toBeUndefined()
  })

  test('GivenAPhoneWithAnInvisibleCharacterAtAnEnd_WhenChecked_ThenItIsAcceptedWithoutIt', () => {
    // A grapheme joiner, a blank Braille pattern, and the zero-width non-joiner and joiner.
    for (const invisible of ['\u034f', '\u2800', '\u200c', '\u200d']) {
      for (const value of [`${invisible}052-345-6789`, `052-345-6789${invisible}`]) {
        const shown = JSON.stringify(value)
        expect(phoneNumber.safeParse(value).data, shown).toBe('052-345-6789')
        expect(optionalPhoneNumber.safeParse(value).data, shown).toBe('052-345-6789')
      }
    }
  })

  test('GivenTextsThatAreNotPhoneNumbers_WhenChecked_ThenEachIsRefusedAsAPhoneNumber', () => {
    for (const value of ['12345', '050123456', 'phone']) {
      expect(refusalsOf(phoneNumber, value), value).toEqual([
        { path: '', code: 'INVALID_PHONE_NUMBER', params: {} },
      ])
    }
  })

  test('GivenAnEmptyPhone_WhenChecked_ThenARequiredOneIsRequiredAndAnOptionalOneIsAccepted', () => {
    expect(refusalsOf(phoneNumber, '')).toEqual([{ path: '', code: 'REQUIRED', params: {} }])
    expect(refusalsOf(optionalPhoneNumber, '')).toEqual([])
    expect(optionalPhoneNumber.parse('')).toBeUndefined()
  })

  test('GivenAnOptionalPhoneThatIsNoPhoneNumber_WhenChecked_ThenItIsRefusedAsAPhoneNumber', () => {
    expect(refusalsOf(optionalPhoneNumber, '12345')).toEqual([
      { path: '', code: 'INVALID_PHONE_NUMBER', params: {} },
    ])
  })
})
