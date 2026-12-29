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

// The screen has no limit to change (ADR-234).
test('GivenASearchThatFoundNoRoutes_WhenWorded_ThenItSaysToSolveAgainAndNotWithALongerLimit', () => {
  for (const [language, nextStep] of [
    ['en', 'Plan the routes again. If it keeps happening, tell your administrator.'],
    ['he', 'יש לחשב שוב. אם זה חוזר, יש לפנות למנהל המערכת.'],
  ] as const) {
    const t = createI18n(language).getFixedT(language, 'planning')

    expect(solveFailureText(t, 'NO_SOLUTION_WITHIN_BUDGET').nextStep, language).toBe(nextStep)
  }
})

test('GivenAReasonTheAppDoesNotKnow_WhenWorded_ThenAGenericTextShowsAndNeverTheReason', () => {
  const t = createI18n('en').getFixedT('en', 'planning')

  // Names every object has, and one a later core may send.
  for (const reason of ['A_REASON_OF_A_LATER_RELEASE', 'toString', 'constructor']) {
    expect(solveFailureText(t, reason), reason).toEqual({
      text: 'The routes could not be planned.',
      nextStep: 'Plan the routes again. If it keeps happening, tell your administrator.',
    })
  }
})
