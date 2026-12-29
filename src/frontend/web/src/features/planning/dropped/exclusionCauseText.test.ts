import { languages } from '@dispatchflow/i18n'
import { expect, test } from 'vitest'
import { createI18n } from '../../../i18n.ts'
import { codesInContractTable } from '../../../test/contractTable.ts'
import { exclusionCauseText } from './exclusionCauseText.ts'

test('GivenEachCauseTheContractLists_WhenWorded_ThenBothLanguagesHaveTheirOwnText', () => {
  const causes = codesInContractTable('ExcludedVehicle')
  expect(causes).toContain('DEPOT_WITHOUT_LOCATION')
  expect(causes).toContain('WITHDRAWN')

  for (const language of languages) {
    const t = createI18n(language).getFixedT(language, 'planning')
    const texts = causes.map((cause) => exclusionCauseText(t, cause))
    expect(texts, language).not.toContain(exclusionCauseText(t, 'A_CAUSE_OF_A_LATER_RELEASE'))
    expect(new Set(texts).size, language).toBe(causes.length)
  }
})

test('GivenACauseTheAppDoesNotKnow_WhenWorded_ThenAGenericTextShowsAndNeverTheCause', () => {
  const t = createI18n('en').getFixedT('en', 'planning')

  // Names every object has, and one a later core may send.
  for (const cause of ['A_CAUSE_OF_A_LATER_RELEASE', 'toString', 'constructor']) {
    expect(exclusionCauseText(t, cause), cause).toBe(
      'It was left out when the routes were planned.',
    )
  }
})
