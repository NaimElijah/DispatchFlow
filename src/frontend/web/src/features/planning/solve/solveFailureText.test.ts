import { languages } from '@dispatchflow/i18n'
import { expect, test } from 'vitest'
import { createI18n } from '../../../i18n.ts'
import { codesInContractTable } from '../../../test/contractTable.ts'
import { solveFailureText } from './solveFailureText.ts'

test('GivenEachReasonTheContractLists_WhenWorded_ThenBothLanguagesHaveTheirOwnText', () => {
  const reasons = codesInContractTable('SolveFailed')
  expect(reasons).toContain('NO_ORDERS')
  expect(reasons).toContain('REQUEST_REFUSED')

  for (const language of languages) {
    const t = createI18n(language).getFixedT(language, 'planning')
    const unknown = solveFailureText(t, 'A_REASON_OF_A_LATER_RELEASE')
    const texts = reasons.map((reason) => solveFailureText(t, reason).text)
    expect(texts, language).not.toContain(unknown.text)
    expect(new Set(texts).size, language).toBe(reasons.length)
  }
})

test('GivenAReasonTheAppDoesNotKnow_WhenWorded_ThenAGenericTextShowsAndNeverTheReason', () => {
  const t = createI18n('en').getFixedT('en', 'planning')

  // Names every object has, and one a later core may send.
  for (const reason of ['A_REASON_OF_A_LATER_RELEASE', 'toString', 'constructor']) {
    expect(solveFailureText(t, reason), reason).toEqual({
      text: 'The solve failed.',
      nextStep: 'Solve again. If it keeps happening, tell your administrator.',
    })
  }
})
