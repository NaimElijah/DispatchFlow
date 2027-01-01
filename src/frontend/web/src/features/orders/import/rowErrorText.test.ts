import { languages, resources } from '@dispatchflow/i18n'
import { describe, expect, test } from 'vitest'
import contract from '../../../../../../../contracts/client-api/v1/openapi.yaml?raw'
import { createI18n } from '../../../i18n.ts'
import { codesInContractTable } from '../../../test/contractTable.ts'
import { rowErrorText } from './rowErrorText.ts'

/** The `refusal` values a `FIELD_REFUSED` may carry, as the contract's `OrderImportRowError` lists them. */
function refusalsInContract(): string[] {
  const listed = /`refusal` is one of ([^]*?)\.\n\s+required:/.exec(contract)?.[1] ?? ''
  return [...listed.matchAll(/`([A-Z][A-Z0-9_]*)`/g)].map((match) => match[1])
}

const englishTranslator = () => createI18n('en').getFixedT('en', 'orders')

describe('a row error in words', () => {
  test('GivenEachRowErrorCodeTheContractLists_WhenLookedUp_ThenBothLanguagesHaveItsTextAndNextStep', () => {
    const codes = codesInContractTable('OrderImportRowError')

    expect(codes).toContain('AMBIGUOUS_ADDRESS')
    expect(codes).toContain('NONEXISTENT_LOCAL_TIME')
    for (const language of languages) {
      expect(Object.keys(resources[language].orders.importErrors.codes).sort(), language).toEqual(
        [...codes].sort(),
      )
    }
  })

  test('GivenEachRefusalTheContractLists_WhenLookedUp_ThenBothLanguagesHaveItsTextAndNextStep', () => {
    const refusals = refusalsInContract()

    expect(refusals).toHaveLength(13)
    for (const language of languages) {
      const table = resources[language].orders.importErrors.refusals
      expect(Object.keys(table).sort(), language).toEqual([...refusals].sort())
      for (const [refusal, { text, nextStep }] of Object.entries(table)) {
        expect(text, `${language} ${refusal}`).toMatch(/\S/)
        expect(nextStep, `${language} ${refusal}`).toMatch(/\S/)
      }
    }
  })

  test('GivenEachColumnTheCoreNames_WhenLookedUp_ThenBothLanguagesHaveItsLabel', () => {
    // The core's ImportColumn, in ADR-086's order (FR-309).
    const columns = [
      'CUSTOMER_NAME',
      'ADDRESS',
      'PHONE',
      'DATE',
      'WINDOW_START',
      'WINDOW_END',
      'WEIGHT_KG',
      'VOLUME_L',
      'SERVICE_MIN',
      'PRIORITY',
      'LEAVE_AT_DOOR',
      'REFERENCE',
      'DELIVERY_NOTE',
      'FLOOR',
      'APARTMENT',
      'ENTRANCE_CODE',
      'RECIPIENT_NAME',
      'RECIPIENT_PHONE',
    ]
    for (const language of languages) {
      expect(Object.keys(resources[language].orders.importColumns), language).toEqual(columns)
    }
  })

  test('GivenAFieldRefusal_WhenWorded_ThenItNamesItsColumnByLabelThenItsRefusalAndNextStep', () => {
    expect(
      rowErrorText(englishTranslator(), {
        code: 'FIELD_REFUSED',
        params: { column: 'PRIORITY', refusal: 'PRIORITY_OUT_OF_RANGE' },
      }),
    ).toEqual({
      text: 'Priority: The priority is not from 1 to 5.',
      nextStep: 'Write a priority from 1, the most important, to 5.',
    })
  })

  test('GivenADateInTheParams_WhenWorded_ThenItIsWrittenAsEveryScreenWritesADate', () => {
    expect(
      rowErrorText(englishTranslator(), {
        code: 'DATE_FULL',
        params: { date: '2026-11-26', limit: 1000 },
      }).text,
    ).toBe(
      'The date 26/11/2026 already holds the most orders a day can take, 1000, counting the rows above this one.',
    )
  })

  test.each([
    [
      'ROW_WIDTH_MISMATCH',
      { cells: 11, expected: 12 },
      'The row has 11 cells, and the header 12.',
      'Look for a missing or an extra comma in the row.',
    ],
    [
      'DATE_TOO_FAR_AHEAD',
      { date: '2028-01-05', latest: '2027-11-25' },
      'The date 05/01/2028 is more than a year away.',
      'Check the year: the latest date is 25/11/2027.',
    ],
    [
      // The core names the skipped hour as a local date and time; the text already says the day.
      'NONEXISTENT_LOCAL_TIME',
      { localTime: '2027-03-26T02:30:00' },
      'The default window starts or ends at 02:30, in the hour the clock skips that day.',
      'Give the row its own window, outside the skipped hour.',
    ],
    [
      // A mistyped year reaches the screen as the core read it.
      'DATE_IN_PAST',
      { date: '0027-01-05' },
      'The date 05/01/0027 has already passed.',
      'Change it to today or a later date.',
    ],
  ])(
    'GivenA%sWithTheContractsParams_WhenWorded_ThenTheWholeSentenceReads',
    (code, params, text, nextStep) => {
      expect(rowErrorText(englishTranslator(), { code, params })).toEqual({ text, nextStep })
    },
  )

  test.each([
    ['DATE', 'Write it as day/month/year, such as 05/01/2027.'],
    ['WINDOW_START', 'Write hours and minutes only, such as 08:00.'],
    ['WINDOW_END', 'Write hours and minutes only, such as 08:00.'],
    ['WEIGHT_KG', 'Write a number only, with no unit and no comma, such as 12.5.'],
    ['VOLUME_L', 'Write a number only, with no unit and no comma, such as 12.5.'],
    ['SERVICE_MIN', 'Write a number only, with no unit and no comma, such as 12.5.'],
    ['PRIORITY', 'Write a whole number from 1 to 5.'],
    ['LEAVE_AT_DOOR', 'Write yes or no.'],
  ])(
    'GivenAnUnreadable%sCell_WhenWorded_ThenTheNextStepSaysTheFormatItsValueTakes',
    (column, nextStep) => {
      expect(
        rowErrorText(englishTranslator(), { code: 'FIELD_UNREADABLE', params: { column } })
          .nextStep,
      ).toBe(nextStep)
    },
  )

  test.each([
    ['en', 'Several customers have this address.', 'Several customers have this address:'],
    ['he', 'כמה לקוחות רשומים בכתובת הזו.', 'כמה לקוחות רשומים בכתובת הזו:'],
  ] as const)(
    'GivenASharedAddressIn%s_WhenItsCustomersAreNotAtHand_ThenTheTextIsWholeWithoutTheirList',
    (language, whole, beforeAList) => {
      const t = createI18n(language).getFixedT(language, 'orders')
      const error = { code: 'AMBIGUOUS_ADDRESS', params: {} }
      const match = { customerId: 'id', name: 'Dana Levi', address: 'Herzl 5' }

      expect(rowErrorText(t, { ...error, matches: [] }).text).toBe(whole)
      expect(rowErrorText(t, { ...error, matches: [match] }).text).toBe(beforeAList)
      expect(rowErrorText(t, { ...error, matches: [] }).nextStep).toBe(
        rowErrorText(t, { ...error, matches: [match] }).nextStep,
      )
    },
  )

  test('GivenAnUnreadableCellInHebrew_WhenWorded_ThenTheFormatIsSaidInHebrew', () => {
    const he = createI18n('he').getFixedT('he', 'orders')

    expect(
      rowErrorText(he, { code: 'FIELD_UNREADABLE', params: { column: 'DATE' } }).nextStep,
    ).toBe('יש לכתוב יום/חודש/שנה, למשל 05/01/2027.')
  })

  test.each([
    ['an unknown code', { code: 'A_CODE_OF_A_LATER_RELEASE', params: {} }],
    ['a code named like an object member', { code: 'toString', params: {} }],
    ['an unknown column', { code: 'FIELD_MISSING', params: { column: 'SHOE_SIZE' } }],
    [
      'an unknown refusal',
      { code: 'FIELD_REFUSED', params: { column: 'PHONE', refusal: 'A_LATER_REFUSAL' } },
    ],
  ])('GivenARowErrorWith%s_WhenWorded_ThenAGeneralTextShowsAndNeverTheCode', (_, error) => {
    const { text, nextStep } = rowErrorText(englishTranslator(), error)

    expect(text).toBe('This row has an error the app cannot describe.')
    expect(nextStep).toBe('Check the row. If it keeps happening, tell your administrator.')
  })
})
