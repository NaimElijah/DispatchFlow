import { schemaCodes } from '@dispatchflow/schemas'
import type { TFunction } from 'i18next'
import { describe, expect, test } from 'vitest'
import { createI18n } from '../i18n.ts'
import { isProblemCode, problemText } from './problemText.ts'

/** A translator that answers with what it was asked, so a test can read the values it was given. */
const echo = ((key: string, options: { replace: Record<string, unknown> }) =>
  JSON.stringify({ key, replace: options.replace })) as unknown as TFunction<'problems'>

function valuesFilledIn(params: Record<string, unknown>): unknown {
  return JSON.parse(problemText(echo, 'TEXT_TOO_LONG', params).text).replace
}

describe('problemText', () => {
  // NFR-144: a refusal a schema raises shows its own text, never the general one.
  test('GivenEveryCodeASchemaRaises_WhenLookedUp_ThenEachHasItsOwnText', () => {
    for (const code of schemaCodes) {
      expect(isProblemCode(code), code).toBe(true)
    }
  })

  test('GivenParamsWithAnIsraelDateATimeAndAnInstant_WhenFilledIn_ThenEachIsShownAsTheScreensShowIt', () => {
    expect(
      valuesFilledIn({
        date: '2026-11-26',
        time: '08:30:00',
        at: '2026-03-31T22:30:00Z',
        limit: 3,
        name: 'NAME',
        ids: ['a', 'b'],
        reason: { code: 'DATE_IN_PAST', params: {} },
      }),
    ).toEqual({ date: '26/11/2026', time: '08:30', at: '01/04/2026 01:30', limit: 3, name: 'NAME' })
  })

  // The core refuses an hour the clock skips (BR-111), and names it as a local date and time, with
  // no offset.
  test('GivenASkippedHourAsALocalDateAndTime_WhenFilledIn_ThenOnlyItsTimeIsShown', () => {
    expect(valuesFilledIn({ localTime: '2027-03-26T02:30:00' })).toEqual({ localTime: '02:30' })
    expect(valuesFilledIn({ localTime: '2027-03-26T02:30' })).toEqual({ localTime: '02:30' })
  })

  test('GivenAnInstantParamNoCalendarHas_WhenFilledIn_ThenItIsShownAsSentRatherThanFailing', () => {
    expect(valuesFilledIn({ at: '2026-13-01T10:00Z' })).toEqual({ at: '2026-13-01T10:00Z' })
  })

  test('GivenAParamNamedLikeAnI18nextOption_WhenFilledIn_ThenTheCodesOwnTextIsShown', () => {
    const t = createI18n('en').getFixedT('en', 'problems')

    expect(
      problemText(t, 'TEXT_TOO_LONG', { maxLength: 5, lng: 'he', returnDetails: true, ns: 'x' }),
    ).toEqual({ text: 'This text is too long.', nextStep: 'Shorten it to 5 characters or fewer.' })
  })

  test('GivenAnOrderDatedTooFarAhead_WhenWorded_ThenItNamesTheDateAndTheLatestOneAllowed', () => {
    const params = { date: '9999-12-31', latest: '2027-12-22' }

    expect(
      problemText(createI18n('en').getFixedT('en', 'problems'), 'DATE_TOO_FAR_AHEAD', params),
    ).toEqual({
      text: 'The date 31/12/9999 is more than a year away.',
      nextStep: 'Check the year. The latest date you can choose is 22/12/2027.',
    })
    expect(
      problemText(createI18n('he').getFixedT('he', 'problems'), 'DATE_TOO_FAR_AHEAD', params),
    ).toEqual({
      text: 'התאריך 31/12/9999 רחוק מהיום ביותר משנה.',
      nextStep: 'יש לבדוק את השנה. התאריך המאוחר ביותר שאפשר לבחור הוא 22/12/2027.',
    })
  })

  test('GivenACodeWithNoTextOfItsOwn_WhenLookedUp_ThenTheGeneralTextIsShown', () => {
    const t = createI18n('he').getFixedT('he', 'problems')

    expect(problemText(t, 'BRAND_NEW_RULE')).toEqual({
      text: 'משהו השתבש.',
      nextStep: 'יש לנסות שוב. אם זה חוזר, יש לפנות למנהל המערכת.',
    })
  })
})
