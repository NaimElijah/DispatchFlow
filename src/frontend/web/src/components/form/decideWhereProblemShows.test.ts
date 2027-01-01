import { describe, expect, test } from 'vitest'
import { z } from 'zod'
import type { Problem } from '@dispatchflow/api-client'
import { decideWhereProblemShows } from './decideWhereProblemShows.ts'

const schema = z.object({
  name: z.string(),
  'a/b~c': z.string(),
  window: z.object({ start: z.string(), end: z.string() }),
  stops: z.array(z.object({ name: z.string() })),
  note: z.string().optional(),
})

type Values = z.input<typeof schema>

function invalidRequest(errors: Problem['errors']): Problem {
  return {
    type: 'about:blank',
    title: 'Bad Request',
    status: 400,
    code: 'INVALID_REQUEST',
    params: {},
    traceId: '0af7651916cd43dd8448eb211c80319c',
    errors,
  }
}

function ruleRefusal(code: string, params: Problem['params']): Problem {
  return { ...invalidRequest(undefined), title: 'Unprocessable Content', status: 422, code, params }
}

describe('decideWhereProblemShows', () => {
  test('GivenPointersToTheSchemasFields_WhenDecidingWhereItShows_ThenEachLandsOnItsField', () => {
    const plan = decideWhereProblemShows<Values>(
      invalidRequest([
        { code: 'WRONG_SIZE', pointer: '/name', params: { max: 100 } },
        { code: 'REQUIRED', pointer: '/window/start' },
        { code: 'REQUIRED', pointer: '/stops/0/name' },
        { code: 'WRONG_FORMAT', pointer: '/note' },
      ]),
      schema,
    )

    expect(plan.onFields.map(({ path }) => path)).toEqual([
      'name',
      'window.start',
      'stops.0.name',
      'note',
    ])
    expect(plan.onFields[0]).toEqual({ path: 'name', code: 'WRONG_SIZE', params: { max: 100 } })
    expect(plan.items).toEqual([])
    expect(plan.onField).toBe(false)
  })

  test('GivenAPointerToAListAsAWhole_WhenDecidingWhereItShows_ThenItStaysForTheSummary', () => {
    const tooMany = { code: 'WRONG_SIZE', pointer: '/stops', params: { max: 500 } }

    const plan = decideWhereProblemShows<Values>(invalidRequest([tooMany]), schema)

    expect(plan.onFields).toEqual([])
    expect(plan.items).toEqual([tooMany])
  })

  test('GivenAPointerWithEscapedCharacters_WhenDecidingWhereItShows_ThenItIsUnescapedPerRfc6901', () => {
    const plan = decideWhereProblemShows<Values>(
      invalidRequest([{ code: 'REQUIRED', pointer: '/a~1b~0c' }]),
      schema,
    )

    expect(plan.onFields.map(({ path }) => path)).toEqual(['a/b~c'])
  })

  test('GivenItemsTheFormHasNoFieldFor_WhenDecidingWhereItShows_ThenTheyStayForTheSummary', () => {
    const items = [
      { code: 'REQUIRED', pointer: '/address' },
      { code: 'UNREADABLE_BODY', pointer: '' },
      { code: 'REQUIRED', pointer: '/stops/first/name' },
      { code: 'MISSING_PARAMETER', parameter: { name: 'If-Match', in: 'header' as const } },
      { code: 'DUPLICATE_PROPERTY' },
    ]

    const plan = decideWhereProblemShows<Values>(invalidRequest(items), schema, () => undefined)

    expect(plan.onFields).toEqual([])
    expect(plan.items).toEqual(items)
  })

  test('GivenItemsWithoutAPointer_WhenTheFormMapsTheirCodes_ThenOnlyTheOneNamingNoParameterLandsOnAField', () => {
    const parameterItem = {
      code: 'MISSING_PARAMETER',
      parameter: { name: 'If-Match', in: 'header' as const },
    }

    const plan = decideWhereProblemShows<Values>(
      invalidRequest([{ code: 'DUPLICATE_PROPERTY' }, parameterItem]),
      schema,
      () => 'name',
    )

    expect(plan.onFields).toEqual([{ path: 'name', code: 'DUPLICATE_PROPERTY', params: {} }])
    expect(plan.items).toEqual([parameterItem])
  })

  test('GivenARuleRefusalTheFormMapsToAField_WhenDecidingWhereItShows_ThenItLandsThereAndTheSummaryNeedNotRepeatIt', () => {
    const plan = decideWhereProblemShows<Values>(
      ruleRefusal('TEXT_TOO_LONG', { maxLength: 9 }),
      schema,
      (code) => (code === 'TEXT_TOO_LONG' ? 'name' : undefined),
    )

    expect(plan).toEqual({
      onFields: [{ path: 'name', code: 'TEXT_TOO_LONG', params: { maxLength: 9 } }],
      items: [],
      onField: true,
    })
  })

  test('GivenARuleRefusalThatNamesItsField_WhenDecidingWhereItShows_ThenItLandsThereWithNoMapFromTheForm', () => {
    const params = { kind: 'NAME', field: 'note' }

    const plan = decideWhereProblemShows<Values>(
      ruleRefusal('TEXT_HAS_FORBIDDEN_CHARACTERS', params),
      schema,
    )

    expect(plan).toEqual({
      onFields: [{ path: 'note', code: 'TEXT_HAS_FORBIDDEN_CHARACTERS', params }],
      items: [],
      onField: true,
    })
  })

  test('GivenARuleRefusalThatNamesItsField_WhenTheFormMapsItsCodeElsewhere_ThenTheNamedFieldWins', () => {
    const plan = decideWhereProblemShows<Values>(
      ruleRefusal('TEXT_TOO_LONG', { field: 'note' }),
      schema,
      () => 'name',
    )

    expect(plan.onFields.map(({ path }) => path)).toEqual(['note'])
  })

  test('GivenAListedRefusalThatNamesItsField_WhenDecidingWhereItShows_ThenItLandsThereAndNotInTheSummary', () => {
    const params = { field: 'note' }

    const plan = decideWhereProblemShows<Values>(
      invalidRequest([{ code: 'TEXT_TOO_LONG', params }]),
      schema,
    )

    expect(plan.onFields).toEqual([{ path: 'note', code: 'TEXT_TOO_LONG', params }])
    expect(plan.items).toEqual([])
  })

  test.each([
    ['no field of the form', 'floor'],
    ['a name every object inherits', 'constructor'],
    ['a list', 'stops'],
    ['no name at all', 7],
  ])(
    'GivenARuleRefusalThatNames %s_WhenDecidingWhereItShows_ThenTheFormsMapDecidesAndElseTheSummary',
    (_, field) => {
      const refusal = ruleRefusal('TEXT_TOO_LONG', { field })

      expect(decideWhereProblemShows<Values>(refusal, schema, () => 'name').onFields).toEqual([
        { path: 'name', code: 'TEXT_TOO_LONG', params: { field } },
      ])
      expect(decideWhereProblemShows<Values>(refusal, schema)).toEqual({
        onFields: [],
        items: [],
        onField: false,
      })
    },
  )

  test('GivenARuleRefusalTheFormDoesNotMap_WhenDecidingWhereItShows_ThenTheSummaryShowsItAlone', () => {
    const plan = decideWhereProblemShows<Values>(ruleRefusal('DATE_FULL', {}), schema)

    expect(plan).toEqual({ onFields: [], items: [], onField: false })
  })
})
