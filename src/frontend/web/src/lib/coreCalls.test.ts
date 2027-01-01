import { http, HttpResponse } from 'msw/http'
import { describe, expect, test, vi } from 'vitest'
import { server } from '../test/server.ts'
import { requireAnswer, requireBody, fetchFromCore, shouldRetryRead } from './coreCalls.ts'
import type { Problem } from '@dispatchflow/api-client'
import { RequestError } from './problems.ts'

const PATH = '/api/v1/examples/e1'
const address = () => new URL(PATH, window.location.origin)

const refusal: Problem = {
  type: 'about:blank',
  title: 'Refused',
  status: 422,
  code: 'INVALID_PHONE_NUMBER',
  params: {},
  traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
}

/** What a call threw, or a failed expectation when it threw nothing. */
async function thrownBy(call: () => unknown): Promise<unknown> {
  try {
    await call()
  } catch (error) {
    return error
  }
  throw new Error('The call threw nothing')
}

describe('calls to the core', () => {
  test('GivenARequestThatGetsNoAnswer_WhenFetched_ThenItRejectsAsUnreachable', async () => {
    server.use(http.get(PATH, () => HttpResponse.error()))

    const thrown = await thrownBy(() => fetchFromCore(address()))

    expect(thrown).toBeInstanceOf(RequestError)
    expect((thrown as RequestError).failure).toEqual({ kind: 'network' })
  })

  test('GivenAnAnswerThatBreaksOffWhileItsBodyComesIn_WhenFetched_ThenItRejectsAsUnexpected', async () => {
    // A browser's fetch resolves once the headers are in, and rejects the body's read with a
    // TypeError when the connection drops mid-answer. With MSW here, a mocked body that breaks off,
    // even on its second chunk, made fetch itself reject, as though no answer came, so this one
    // test hands over such an answer itself.
    let chunks = 0
    const brokenOff = new ReadableStream<Uint8Array>({
      pull(controller) {
        chunks += 1
        if (chunks === 1) {
          controller.enqueue(new TextEncoder().encode('{"id":'))
        } else {
          controller.error(new TypeError('network error'))
        }
      },
    })
    vi.stubGlobal('fetch', () => Promise.resolve(new Response(brokenOff, { status: 200 })))

    let thrown: unknown
    try {
      thrown = await thrownBy(() => fetchFromCore(address()))
    } finally {
      vi.unstubAllGlobals()
    }

    // The request arrived, so a write may be stored: the user reloads rather than resends.
    expect(thrown).toBeInstanceOf(RequestError)
    expect((thrown as RequestError).failure).toEqual({ kind: 'unexpected', problem: undefined })
  })

  test('GivenARequestAbortedWhileItsBodyComesIn_WhenFetched_ThenItRejectsAsTheAbort', async () => {
    // fetch rejects the body's read with an AbortError once the request's signal aborts.
    let chunks = 0
    const aborted = new ReadableStream<Uint8Array>({
      pull(controller) {
        chunks += 1
        if (chunks === 1) {
          controller.enqueue(new TextEncoder().encode('{"id":'))
        } else {
          controller.error(new DOMException('The request was aborted.', 'AbortError'))
        }
      },
    })
    vi.stubGlobal('fetch', () => Promise.resolve(new Response(aborted, { status: 200 })))

    let thrown: unknown
    try {
      thrown = await thrownBy(() => fetchFromCore(address()))
    } finally {
      vi.unstubAllGlobals()
    }

    expect(thrown).not.toBeInstanceOf(RequestError)
    expect((thrown as Error).name).toBe('AbortError')
  })

  test('GivenAnAbortedRequest_WhenFetched_ThenItRejectsAsTheAbortAndNotAsUnreachable', async () => {
    server.use(http.get(PATH, () => HttpResponse.json({ id: 'e1' })))
    const controller = new AbortController()
    controller.abort()

    const thrown = await thrownBy(() => fetchFromCore(address(), { signal: controller.signal }))

    expect(thrown).not.toBeInstanceOf(RequestError)
    expect((thrown as Error).name).toBe('AbortError')
  })

  test('GivenAnAnswerThatIsAFailure_WhenFetched_ThenItIsReturnedForTheCallerToRead', async () => {
    server.use(http.get(PATH, () => new HttpResponse(null, { status: 500 })))

    const response = await fetchFromCore(address())

    expect(response.status).toBe(500)
  })

  test('GivenASuccess_WhenItsAnswerIsRead_ThenItGivesTheDataAndTheETag', () => {
    const response = new Response(null, { status: 200, headers: { ETag: '"7"' } })

    expect(requireAnswer({ response, data: { id: 'e1' } })).toEqual({
      data: { id: 'e1' },
      etag: '"7"',
    })
  })

  test('GivenASuccessWithNoETag_WhenItsAnswerIsRead_ThenItsVersionIsNone', () => {
    const response = new Response(null, { status: 204 })

    expect(requireAnswer({ response })).toEqual({ data: undefined, etag: null })
  })

  test('GivenAnAnswerWithABody_WhenItsBodyIsRead_ThenItIsThatBody', () => {
    expect(requireBody({ data: { id: 'e1' }, etag: null })).toEqual({ id: 'e1' })
  })

  // A bug rather than a failed call, so it reaches the error page and no "try again".
  test('GivenAnAnswerWithNoBody_WhenItsBodyIsRead_ThenItThrowsAnErrorThatIsNoFailedCall', async () => {
    const thrown = await thrownBy(() => requireBody({ data: undefined, etag: null }))

    expect(thrown).toBeInstanceOf(Error)
    expect(thrown).not.toBeInstanceOf(RequestError)
  })

  test('GivenARefusal_WhenItsAnswerIsRead_ThenItThrowsHowTheCallFailed', async () => {
    const response = new Response(null, { status: 422 })

    const thrown = await thrownBy(() => requireAnswer({ response, error: refusal }))

    expect(thrown).toBeInstanceOf(RequestError)
    expect((thrown as RequestError).failure).toEqual({ kind: 'refused', problem: refusal })
  })

  test('GivenAReadThatFailedOnTheWay_WhenItFails_ThenItIsTriedAgainUpToThreeTimes', () => {
    // No answer, a busy core, or a proxy's page or a broken-off answer: each passes, and a read
    // changes nothing.
    for (const error of [
      new RequestError({ kind: 'network' }),
      new RequestError({ kind: 'busy', problem: undefined }),
      new RequestError({ kind: 'unexpected', problem: undefined }),
    ]) {
      const kind = error.failure.kind
      expect(
        [0, 1, 2].map((failures) => shouldRetryRead(failures, error)),
        kind,
      ).toEqual([true, true, true])
      expect(shouldRetryRead(3, error), kind).toBe(false)
    }
  })

  test('GivenAReadTheCoreRefusedOrFailedOn_WhenItFails_ThenItIsNotTriedAgain', () => {
    // It would fail the same way again, so the screen shows why at once.
    const coreFailure = { ...refusal, status: 500, code: 'UNEXPECTED_ERROR' }
    for (const error of [
      new RequestError({ kind: 'refused', problem: refusal }),
      new RequestError({ kind: 'stale', problem: refusal }),
      new RequestError({ kind: 'unexpected', problem: coreFailure }),
      new Error('A bug in the screen'),
    ]) {
      expect(shouldRetryRead(0, error), error.message).toBe(false)
    }
  })
})

describe('a success in a type the call did not ask for', () => {
  const askingForJson = { headers: { Accept: 'application/json, application/problem+json' } }

  test('GivenAPageInPlaceOfTheJsonTheCallAccepts_WhenFetched_ThenItRejectsAsUnexpected', async () => {
    server.use(http.get(PATH, () => HttpResponse.html('<html>Sign in to the network</html>')))

    const thrown = await thrownBy(() => fetchFromCore(address(), askingForJson))

    expect(thrown).toBeInstanceOf(RequestError)
    expect((thrown as RequestError).failure).toEqual({ kind: 'unexpected', problem: undefined })
  })

  test('GivenTheAcceptOnTheRequestItself_WhenAPageComes_ThenItRejectsAsUnexpected', async () => {
    server.use(http.get(PATH, () => HttpResponse.html('<html>Sign in to the network</html>')))

    const thrown = await thrownBy(() => fetchFromCore(new Request(address(), askingForJson)))

    expect((thrown as RequestError).failure).toEqual({ kind: 'unexpected', problem: undefined })
  })

  test('GivenJsonWithItsCharset_WhenFetchedAskingForJson_ThenItIsHandedOn', async () => {
    server.use(
      http.get(
        PATH,
        () =>
          new HttpResponse('{"id":"e1"}', {
            headers: { 'Content-Type': 'application/json; charset=utf-8' },
          }),
      ),
    )

    const answer = await fetchFromCore(address(), askingForJson)

    expect(await answer.json()).toEqual({ id: 'e1' })
  })

  test('GivenASuccessWithNoBody_WhenFetchedAskingForJson_ThenItIsHandedOn', async () => {
    server.use(http.get(PATH, () => new HttpResponse(null, { status: 204 })))

    const answer = await fetchFromCore(address(), askingForJson)

    expect(answer.status).toBe(204)
  })

  test('GivenARequestThatNamesNoAcceptOrAnyType_WhenAPageComes_ThenItIsHandedOn', async () => {
    server.use(http.get(PATH, () => HttpResponse.html('<html>a page</html>')))

    for (const init of [
      undefined,
      { headers: { Accept: '*/*' } },
      { headers: { Accept: 'text/*' } },
    ]) {
      const answer = await fetchFromCore(address(), init)
      expect(await answer.text(), JSON.stringify(init)).toBe('<html>a page</html>')
    }
  })

  test('GivenAFailureInAPage_WhenFetchedAskingForJson_ThenItIsHandedOnForTheCallerToRead', async () => {
    server.use(http.get(PATH, () => HttpResponse.html('<html>Bad Gateway</html>', { status: 502 })))

    const answer = await fetchFromCore(address(), askingForJson)

    expect(answer.status).toBe(502)
  })

  test('GivenASuccessWithABodyAndNoMediaType_WhenFetchedAskingForJson_ThenItRejectsAsUnexpected', async () => {
    // A body given as bytes, unlike a string, carries no Content-Type of its own.
    server.use(http.get(PATH, () => new HttpResponse(new TextEncoder().encode('{"id":"e1"}'))))

    const thrown = await thrownBy(() => fetchFromCore(address(), askingForJson))

    expect(thrown).toBeInstanceOf(RequestError)
    expect((thrown as RequestError).failure).toEqual({ kind: 'unexpected', problem: undefined })
  })

  test('GivenAMediaTypeInCapitals_WhenFetchedAskingForJson_ThenItIsHandedOn', async () => {
    // Media types are case-insensitive (RFC 9110 §8.3.1).
    server.use(
      http.get(
        PATH,
        () => new HttpResponse('{"id":"e1"}', { headers: { 'Content-Type': 'Application/JSON' } }),
      ),
    )

    const answer = await fetchFromCore(address(), askingForJson)

    expect(await answer.json()).toEqual({ id: 'e1' })
  })

  test('GivenInitHeadersWithoutAccept_WhenARequestThatAcceptsJsonIsFetched_ThenTheyReplaceItsAccept', async () => {
    // As in fetch, an init's headers replace the request's own, its Accept included, so the
    // request names no type and takes any answer.
    const accepts: (string | null)[] = []
    server.use(
      http.get(PATH, ({ request }) => {
        accepts.push(request.headers.get('Accept'))
        return HttpResponse.html('<html>a page</html>')
      }),
    )

    const answer = await fetchFromCore(new Request(address(), askingForJson), {
      headers: { 'X-Trace': '1' },
    })

    expect(await answer.text()).toBe('<html>a page</html>')
    expect(accepts).toEqual(['*/*'])
  })
})
