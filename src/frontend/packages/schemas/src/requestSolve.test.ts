import { describe, expect, test } from 'vitest'
import { refusalOf } from './refusals.ts'
import { requestSolveSchema, SOLVE_LIMIT_SECONDS } from './requestSolve.ts'

/** The refusal a limit raises, by its field, or nothing when the schema takes it. */
function refusalsOf(limitSeconds: unknown) {
  const result = requestSolveSchema.safeParse(
    { limitSeconds },
    { error: (issue) => JSON.stringify(refusalOf(issue)) },
  )
  return (result.error?.issues ?? []).map((issue) => ({
    path: issue.path.join('.'),
    ...(JSON.parse(issue.message) as object),
  }))
}

describe('requestSolveSchema', () => {
  test('GivenALimitFrom5To60Seconds_WhenChecked_ThenItIsAccepted', () => {
    for (const seconds of [5, 45, 60]) {
      expect(refusalsOf(seconds), String(seconds)).toEqual([])
    }
  })

  test('GivenALimitJustOutsideTheRange_WhenChecked_ThenTheFieldNamesTheEndItPassed', () => {
    expect(refusalsOf(4)).toEqual([{ path: 'limitSeconds', code: 'TOO_SMALL', params: { min: 5 } }])
    expect(refusalsOf(61)).toEqual([
      { path: 'limitSeconds', code: 'TOO_LARGE', params: { max: 60 } },
    ])
  })

  test('GivenNoLimitOrPartOfASecond_WhenChecked_ThenItIsRefused', () => {
    // An emptied number field holds null.
    expect(refusalsOf(null)).toEqual([{ path: 'limitSeconds', code: 'REQUIRED', params: {} }])
    expect(refusalsOf(7.5)).toEqual([
      { path: 'limitSeconds', code: 'NOT_A_WHOLE_NUMBER', params: {} },
    ])
  })

  test('GivenTheLimitAFormOpensWith_WhenChecked_ThenItIs45SecondsAndAccepted', () => {
    expect(SOLVE_LIMIT_SECONDS.default).toBe(45)
    expect(refusalsOf(SOLVE_LIMIT_SECONDS.default)).toEqual([])
  })
})
