import { http, HttpResponse } from 'msw/http'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, expect, expectTypeOf, test } from 'vitest'
import { createCoreClient, type CoreClient, type CoreClientOptions } from './client.ts'
import type { Problem } from './problems.ts'

const ORIGIN = 'http://core.test'
const PLANS = `${ORIGIN}/api/v1/plans`
const PLAN_ID = '0194d6f0-0000-7000-8000-000000000001'
const ELSEWHERE = 'http://elsewhere.test/api/v1/plans'
const ACCEPT = 'application/json, application/problem+json'
const SOLVES = '/plans/{planId}/solves'
const IF_MATCH = { 'If-Match': '"0"' }

const server = setupServer()

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

function client(overrides: Partial<CoreClientOptions> = {}) {
  return createCoreClient({
    origin: ORIGIN,
    fetch: (request) => fetch(request),
    app: 'web',
    version: '1.4.0',
    ...overrides,
  })
}

function openPlan(options: Partial<CoreClientOptions> = {}) {
  return client(options).POST('/plans', { body: { date: '2030-01-01' } })
}

/** Answers every request to any origin, and keeps each one's URL and headers. */
function answerEverything(): { url: string; headers: Headers }[] {
  const sent: { url: string; headers: Headers }[] = []
  server.use(
    http.all('*', ({ request }) => {
      sent.push({ url: request.url, headers: request.headers })
      return HttpResponse.json({ planId: PLAN_ID }, { status: 201 })
    }),
  )
  return sent
}

test('GivenAnyCall_WhenTheClientSendsIt_ThenItCarriesXAppWebAndXAppVersion', async () => {
  const sent: Headers[] = []
  server.use(
    http.post(PLANS, ({ request }) => {
      sent.push(request.headers)
      return HttpResponse.json({ planId: PLAN_ID }, { status: 201 })
    }),
  )

  const { data } = await openPlan()

  expect(data).toEqual({ planId: PLAN_ID })
  expect(sent).toHaveLength(1)
  expect(sent[0].get('X-App')).toBe('web')
  expect(sent[0].get('X-App-Version')).toBe('1.4.0')
})

test('GivenACallThatNamesNoAccept_WhenTheClientSendsIt_ThenItAcceptsTheJsonAndTheProblem', async () => {
  const sent = answerEverything()

  await openPlan()

  expect(sent.map(({ headers }) => headers.get('Accept'))).toEqual([ACCEPT])
})

test('GivenThePhoneApp_WhenItsClientSends_ThenXAppNamesThePhone', async () => {
  const apps: (string | null)[] = []
  server.use(
    http.post(PLANS, ({ request }) => {
      apps.push(request.headers.get('X-App'))
      return HttpResponse.json({ planId: PLAN_ID }, { status: 201 })
    }),
  )

  await openPlan({ app: 'phone', version: '2.0.1' })

  expect(apps).toEqual(['phone'])
})

test('GivenAProblemAnswer_WhenTheClientReadsIt_ThenTheErrorIsTheProblemBody', async () => {
  const problem: Problem = {
    type: 'about:blank',
    title: 'Unprocessable Content',
    status: 422,
    code: 'PLAN_ALREADY_EXISTS',
    params: { date: '2030-01-01', existing: PLAN_ID },
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
  }
  server.use(
    http.post(PLANS, () =>
      HttpResponse.json(problem, {
        status: 422,
        headers: { 'Content-Type': 'application/problem+json' },
      }),
    ),
  )

  const { data, error, response } = await openPlan()

  expect(data).toBeUndefined()
  expect(error).toEqual(problem)
  expect(response.status).toBe(422)
})

test('GivenANetworkFailure_WhenTheClientCalls_ThenTheErrorReachesTheCaller', async () => {
  const lost = new Error('the connection was lost')

  // The app's fetch decides what a lost connection is, and the client passes it on unchanged.
  await expect(openPlan({ fetch: () => Promise.reject(lost) })).rejects.toBe(lost)
})

// The core's Caller takes one to nine digits a number, and its AppVersion then refuses a leading
// zero: anything else leaves the app out of every audit record (ADR-110).
test('GivenAReleaseTheCoreWouldNotRead_WhenTheClientIsMade_ThenItIsRefused', () => {
  for (const version of [
    '1.4',
    'v1.4.0',
    '1.4.0-beta',
    '',
    '01.4.0',
    '1x4x0',
    '1000000000.0.0',
    '2147483647.0.0',
  ]) {
    expect(() => client({ version }), version).toThrow(/three numbers/)
  }
})

test('GivenAReleaseAtTheEdgesTheCoreReads_WhenTheClientIsMade_ThenItIsAccepted', () => {
  for (const version of ['0.0.0', '999999999.0.0', '10.20.30']) {
    expect(() => client({ version }), version).not.toThrow()
  }
})

test('GivenAnOriginWithMoreThanAnOrigin_WhenTheClientIsMade_ThenItIsRefused', () => {
  // A path would be dropped: /api/v1 resolves against the origin's root.
  for (const origin of ['http://core.test/core', 'http://core.test/', 'core.test', '']) {
    expect(() => client({ origin }), origin).toThrow(/origin/)
  }
})

test('GivenADotSegmentPathValue_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent: string[] = []
  server.use(
    http.all(`${ORIGIN}/*`, ({ request }) => {
      sent.push(request.url)
      return HttpResponse.json({}, { status: 202 })
    }),
  )

  for (const planId of ['..', '.', '']) {
    await expect(
      client().POST('/plans/{planId}/solves', {
        params: { path: { planId }, header: { 'If-Match': '"0"' } },
      }),
      planId,
    ).rejects.toThrow(/may not be/)
  }
  expect(sent).toEqual([])
})

test('GivenAnObjectOrAListAsAPathValue_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent: string[] = []
  server.use(
    http.all(`${ORIGIN}/*`, ({ request }) => {
      sent.push(request.url)
      return HttpResponse.json({}, { status: 202 })
    }),
  )

  // The contract's path values are strings, so only a cast gets one past the types.
  for (const planId of [{ '../../admin': 'x' }, ['', '']] as unknown as string[]) {
    await expect(
      client().POST('/plans/{planId}/solves', {
        params: { path: { planId }, header: { 'If-Match': '"0"' } },
      }),
      JSON.stringify(planId),
    ).rejects.toThrow(/object or a list/)
  }
  expect(sent).toEqual([])
})

test('GivenACallThatBringsItsOwnBaseFetchOrPathRule_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent: string[] = []
  const recordRequest = (request: Request) => {
    sent.push(request.url)
    return Promise.resolve(HttpResponse.json({ planId: PLAN_ID }, { status: 201 }))
  }
  server.use(
    http.all('*', ({ request }) => {
      sent.push(request.url)
      return HttpResponse.json({ planId: PLAN_ID }, { status: 201 })
    }),
  )

  for (const own of [
    { baseUrl: 'http://elsewhere.test/x' },
    { fetch: recordRequest },
    { pathSerializer: (pathname: string) => pathname },
  ]) {
    await expect(
      client().POST('/plans', { body: { date: '2030-01-01' }, ...own }),
      Object.keys(own)[0],
    ).rejects.toThrow(/may not replace/)
  }
  expect(sent).toEqual([])
})

test('GivenAPerCallMiddlewareThatSendsToAnotherOrigin_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()

  await expect(
    client().POST('/plans', {
      body: { date: '2030-01-01' },
      middleware: [
        {
          onRequest: () =>
            new Request(ELSEWHERE, { method: 'POST', body: '{"date":"2030-01-01"}' }),
        },
      ],
    }),
  ).rejects.toThrow(/under/)
  expect(sent).toEqual([])
})

test('GivenANoCorsCall_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()

  await expect(
    client().POST('/plans', { body: { date: '2030-01-01' }, mode: 'no-cors' }),
  ).rejects.toThrow(/no-cors/)
  expect(sent).toEqual([])
})

test('GivenAPerCallRequestThatSendsToAnotherOrigin_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()
  class ElsewhereRequest extends Request {
    constructor(_input: RequestInfo | URL, init?: RequestInit) {
      super(ELSEWHERE, init)
    }
  }
  // openapi-fetch takes a per-call Request at run time, though its types don't name one.
  const own = { Request: ElsewhereRequest }

  await expect(client().POST('/plans', { body: { date: '2030-01-01' }, ...own })).rejects.toThrow(
    /under/,
  )
  expect(sent).toEqual([])
})

test('GivenARequestWhoseUrlGetterLies_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()
  class LyingRequest extends Request {
    override get url() {
      return PLANS
    }
  }

  await expect(
    client().POST('/plans', {
      body: { date: '2030-01-01' },
      middleware: [{ onRequest: () => new LyingRequest(ELSEWHERE, { method: 'POST' }) }],
    }),
  ).rejects.toThrow(/under/)
  expect(sent).toEqual([])
})

test('GivenAPathBuiltByInterpolationThatLeavesTheApi_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()

  await expect(
    client().POST(`/plans/${'../../../e2e/reset'}/solves` as '/plans/{planId}/solves', {
      params: { path: { planId: PLAN_ID }, header: { 'If-Match': '"0"' } },
    }),
  ).rejects.toThrow(/under/)
  expect(sent).toEqual([])
})

test('GivenAPerCallMiddlewareThatDeletesTheAppsHeaders_WhenTheClientSends_ThenTheClientsOwnAreSent', async () => {
  const sent = answerEverything()

  await client().POST('/plans', {
    body: { date: '2030-01-01' },
    middleware: [
      {
        onRequest: ({ request }) => {
          request.headers.delete('X-App')
          request.headers.delete('X-App-Version')
          return request
        },
      },
    ],
  })

  expect(sent.map(({ headers }) => [headers.get('X-App'), headers.get('X-App-Version')])).toEqual([
    ['web', '1.4.0'],
  ])
})

test('GivenACallThatNamesItsOwnAppVersionAndAccept_WhenTheClientSends_ThenTheClientsAppAndTheCallsAcceptAreSent', async () => {
  const sent = answerEverything()

  await client().POST('/plans', {
    body: { date: '2030-01-01' },
    params: { header: { 'X-App': 'phone', 'X-App-Version': '9.9.9' } },
    headers: { Accept: 'text/csv' },
  })

  expect(
    sent.map(({ headers }) => [
      headers.get('X-App'),
      headers.get('X-App-Version'),
      headers.get('Accept'),
    ]),
  ).toEqual([['web', '1.4.0', 'text/csv, application/problem+json']])
})

test('GivenACallWhoseOwnAcceptNamesTheProblem_WhenTheClientSends_ThenItIsNotAddedTwice', async () => {
  const sent = answerEverything()

  for (const accept of [
    'text/csv, application/problem+json',
    'text/csv, Application/Problem+JSON',
  ]) {
    await client().POST('/plans', { body: { date: '2030-01-01' }, headers: { Accept: accept } })
  }

  expect(sent.map(({ headers }) => headers.get('Accept'))).toEqual([
    'text/csv, application/problem+json',
    'text/csv, Application/Problem+JSON',
  ])
})

test('GivenAMissingPathValue_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()

  // The contract's path values are strings, so only a cast gets one past the types.
  for (const planId of [undefined, null] as unknown as string[]) {
    await expect(
      client().POST('/plans/{planId}/solves', {
        params: { path: { planId }, header: { 'If-Match': '"0"' } },
      }),
      String(planId),
    ).rejects.toThrow(/may not be/)
  }
  expect(sent).toEqual([])
})

test('GivenAPathValueTheSerializerDoesNotList_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()
  // openapi-fetch reads `path[name]`, inherited and non-enumerable keys included, where a check
  // over the path's own entries sees nothing.
  const inherited: unknown = Object.create({ planId: '..' })
  const hidden: unknown = Object.defineProperty({}, 'planId', { value: '..', enumerable: false })

  for (const path of [inherited, hidden] as { planId: string }[]) {
    await expect(
      client().POST(SOLVES, { params: { path, header: IF_MATCH } }),
      Object.getPrototypeOf(path) === Object.prototype ? 'non-enumerable' : 'inherited',
    ).rejects.toThrow(/may not be/)
  }
  expect(sent).toEqual([])
})

test('GivenACallWithItsOwnReferrer_WhenTheClientSends_ThenTheCopyKeepsItAndItsPolicy', async () => {
  const seen: Request[] = []
  const recordRequest = (request: Request) => {
    seen.push(request)
    return Promise.resolve(HttpResponse.json({ planId: PLAN_ID }, { status: 201 }))
  }

  await client({ fetch: recordRequest }).POST('/plans', {
    body: { date: '2030-01-01' },
    referrer: `${ORIGIN}/plans/2030-01-01`,
    referrerPolicy: 'no-referrer',
  })
  await client({ fetch: recordRequest }).POST('/plans', { body: { date: '2030-01-01' } })

  expect(seen.map(({ referrer, referrerPolicy }) => [referrer, referrerPolicy])).toEqual([
    [`${ORIGIN}/plans/2030-01-01`, 'no-referrer'],
    ['about:client', ''],
  ])
})

test('GivenAPathKeyThatIsMissing_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()
  // The contract requires every path value, so only a cast leaves one out.
  const calls = [
    { params: { path: {}, header: IF_MATCH } },
    { params: { header: IF_MATCH } },
  ] as unknown as {
    params: { path: { planId: string }; header: typeof IF_MATCH }
  }[]

  for (const call of calls) {
    await expect(client().POST(SOLVES, call), JSON.stringify(call)).rejects.toThrow(/planId/)
  }
  expect(sent).toEqual([])
})

test('GivenAPathWithASemicolon_WhenTheClientCalls_ThenItIsRefusedBeforeAnythingIsSent', async () => {
  const sent = answerEverything()

  // Tomcat drops each `;` parameter before it resolves `..`, so `..;` would climb out of /api/v1.
  await expect(
    client().POST(`/plans/${'..;/..;/e2e/reset'}/solves` as typeof SOLVES, {
      params: { path: { planId: PLAN_ID }, header: IF_MATCH },
    }),
  ).rejects.toThrow(/;/)
  expect(sent).toEqual([])
})

test('GivenAnAnswerThatRedirects_WhenTheClientCalls_ThenItRejectsAndNothingFollowsTheRedirect', async () => {
  const followed: string[] = []
  server.use(
    http.post(
      PLANS,
      () => new HttpResponse(null, { status: 307, headers: { Location: ELSEWHERE } }),
    ),
    http.all('http://elsewhere.test/*', ({ request }) => {
      followed.push(request.url)
      return HttpResponse.json({ planId: PLAN_ID }, { status: 201 })
    }),
  )

  // undici rejects a redirect it may not follow with a TypeError, as a failed request.
  await expect(openPlan()).rejects.toThrow(TypeError)
  expect(followed).toEqual([])
})

// `tsc -b`, the package's build, checks the type assertions; `vitest run` doesn't.
test('GivenTheClientsType_WhenAFeatureLooksForMiddleware_ThenItHasNoUseOrEject', () => {
  expectTypeOf<CoreClient>().not.toHaveProperty('use')
  expectTypeOf<CoreClient>().not.toHaveProperty('eject')
  // `request` takes its path second, out of reach of the web app's literal-path lint.
  expectTypeOf<CoreClient>().not.toHaveProperty('request')
})
