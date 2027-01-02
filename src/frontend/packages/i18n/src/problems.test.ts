import { expect, test } from 'vitest'
import { languages, resources } from './index.ts'

/** The contract's pattern for a `code` (contracts/client-api/v1, Problem.code). */
const CODE = /^[A-Z][A-Z0-9]*(_[A-Z0-9]+)*$/

// NFR-144: every error code has Hebrew and English text and a next step. The Hebrew file's type and
// resources.test.ts hold the two languages to the same keys, so neither of them catches an entry
// that lacks its next step in both languages. This test does.
test('GivenEveryRefusalCode_WhenItsTextsAreRead_ThenEachLanguageHasTextAndANextStep', () => {
  for (const language of languages) {
    for (const [code, entry] of Object.entries(resources[language].problems.codes)) {
      expect(code, code).toMatch(CODE)
      expect(Object.keys(entry).sort(), `${language} ${code}`).toEqual(['nextStep', 'text'])
      expect(entry.text, `${language} ${code}`).toMatch(/\S/)
      expect(entry.nextStep, `${language} ${code}`).toMatch(/\S/)
    }
  }
})
