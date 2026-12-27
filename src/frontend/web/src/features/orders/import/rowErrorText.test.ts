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

const en = () => createI18n('en').getFixedT('en', 'orders')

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
      rowErrorText(en(), {
        code: 'FIELD_REFUSED',
        params: { column: 'PRIORITY', refusal: 'PRIORITY_OUT_OF_RANGE' },
      }),
    ).toEqual({
      text: 'Priority: The priority is not from 1 to 5.',
      nextStep: 'Write a priority from 1, the most important, to 5, then upload the file again.',
    })
  })

  test('GivenADateInTheParams_WhenWorded_ThenItIsWrittenAsEveryScreenWritesADate', () => {
    expect(
      rowErrorText(en(), { code: 'DATE_FULL', params: { date: '2026-11-26', limit: 1000 } }).text,
    ).toBe(
      'The date 26/11/2026 already holds the most orders a day can take, 1000, counting the rows above this one.',
    )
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
    const { text, nextStep } = rowErrorText(en(), error)

    expect(text).toBe('This row has an error the app cannot describe.')
    expect(nextStep).toMatch(/upload the file again/)
  })
})
