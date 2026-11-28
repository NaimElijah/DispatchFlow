import createClient, {
  defaultPathSerializer,
  type Client,
  type Middleware,
  type PathSerializer,
} from 'openapi-fetch'
import type { paths } from './generated/client-api.ts'

/** The path every operation of the client API's major version 1 sits under (ADR-160). */
const API_BASE_PATH = '/api/v1'

/**
 * What every call accepts: the success's JSON and the refusal's problem. An operation whose only
 * body is the error body declares `application/problem+json` alone, so a call that named only
 * `application/json` would be refused 406 (ADR-160 decision 4).
 */
const ACCEPT = 'application/json, application/problem+json'

/**
 * One number of a release as the core keeps it in the audit record: `Caller` takes one to nine
 * digits, and `AppVersion` then refuses a leading zero (ADR-082, ADR-110).
 */
const RELEASE_PART = '(0|[1-9][0-9]{0,8})'
const RELEASE = new RegExp(`^${RELEASE_PART}[.]${RELEASE_PART}[.]${RELEASE_PART}$`)

/**
 * The path values a URL resolves away: `..` and `.` move the call to another path, and an empty
 * value joins two segments.
 */
const DOT_SEGMENTS: ReadonlySet<string> = new Set(['', '.', '..'])

/** The apps the core tells apart, exactly as `X-App` names them (ADR-082). */
export type AppName = 'web' | 'phone'

/**
 * A client of the client API, typed by the contract's operations: openapi-fetch's own client, so
 * a call reads `{ data, error, response }`, without `use` and `eject`, which would let one feature
 * change every other feature's calls. The type only keeps honest code from reaching for them: the
 * guarantee is the fetch the client wraps (ADR-162), which refuses, before anything is sent, a call
 * whose final URL is not under the origin's `/api/v1/`, whatever a call's own middleware or
 * `Request` did; {@link createCoreClient} lists what else a call is refused for.
 *
 * The type gives `error` as the contract's `Problem`, but nothing checks it: a proxy's page
 * arrives as text, an empty answer as `''`, or as `undefined` when it says `Content-Length: 0`.
 * Read every answer through the app's own guard, the web app's `answerOf`, never `error` itself.
 * A success that isn't JSON throws openapi-fetch's bare `SyntaxError`, unless the app's fetch
 * rejects it first, as the web app's `fetchFromCore` does.
 */
export type CoreClient = Omit<Client<paths>, 'use' | 'eject'>

/** What {@link createCoreClient} needs from the app that calls the core. */
export interface CoreClientOptions {
  /** The core's origin, alone, such as the page's own `window.location.origin`. */
  readonly origin: string
  /**
   * The fetch every call goes through, the app's own: the web app's `fetchFromCore`, which tells a
   * lost connection from a broken answer (ADR-154). No shared package imports an app, so the app
   * hands it in. The client calls it with the final `Request`, once that has passed its checks.
   */
  readonly fetch: (input: Request) => Promise<Response>
  /** The app that calls, for `X-App`. */
  readonly app: AppName
  /** The app's release, three numbers such as `1.4.0`, for `X-App-Version`. */
  readonly version: string
}

/**
 * Makes the client every call of an app goes through (TS §12, ADR-161, ADR-162): openapi-fetch
 * over the types generated from `contracts/client-api/v1`, under `/api/v1` at the app's origin.
 * Each call carries the client's own `X-App` and `X-App-Version`, whatever the call or a middleware
 * set, and `Accept: application/json, application/problem+json` unless the call names its own,
 * such as `text/csv` for a file to download.
 *
 * openapi-fetch calls the given fetch through a wrapper, last, with the final `Request`, so what a
 * call's own middleware, its own `Request` or a path built by interpolation did is checked there.
 *
 * @param options the app's origin, fetch, name and release
 * @returns the client
 * @throws Error when the origin carries more than an origin, whose path the client would drop,
 *     or when the release isn't three numbers as the core reads them, which it would drop from
 *     every record without saying so. A call through the client rejects with an `Error` before
 *     anything is sent:
 *     - when its final URL is not under this origin's `/api/v1/`;
 *     - when it is `no-cors`, which a browser sends without `X-App` and `X-App-Version`;
 *     - when a path value is `..`, `.`, empty, `undefined`, `null`, an object or a list, which the
 *       URL would resolve to another path or openapi-fetch would write into it as it is: a screen
 *       passes route parameters, which a link can set;
 *     - when it brings its own `baseUrl`, `fetch` or `pathSerializer`, which openapi-fetch would
 *       take over the client's.
 *     A success that isn't JSON rejects with openapi-fetch's bare `SyntaxError`, unless the app's
 *     fetch rejects it first, as the web app's `fetchFromCore` does.
 */
export function createCoreClient(options: CoreClientOptions): CoreClient {
  if (!isOrigin(options.origin)) {
    throw new Error(`The core's origin is a scheme, a host and a port alone, not ${options.origin}`)
  }
  if (!RELEASE.test(options.version)) {
    throw new Error(`An app's release is three numbers, such as 1.4.0, not ${options.version}`)
  }
  const baseUrl = new URL(API_BASE_PATH, options.origin).href
  const fetchWithin = guardedFetch(`${baseUrl}/`, options)
  const client = createClient<paths>({
    baseUrl,
    fetch: fetchWithin,
    pathSerializer: refusingUnsafePathValues,
  })
  client.use(refusingReplacedOptions(baseUrl, fetchWithin))
  return client
}

function isOrigin(text: string): boolean {
  return URL.canParse(text) && new URL(text).origin === text
}

/**
 * The app's fetch behind the checks every call passes, whatever ran before it: openapi-fetch calls
 * it last, after every middleware, with the final `Request`.
 *
 * It checks and sends a copy: the copy's `url` is the one fetch sends to, where a subclass of
 * `Request` could override the getter, and an object that is no `Request` would be sent to what
 * its `toString` says.
 *
 * @param apiRoot the URL every call must sit under, ending in `/`
 * @param options the app's fetch, name and release
 */
function guardedFetch(
  apiRoot: string,
  { fetch, app, version }: CoreClientOptions,
): (input: Request) => Promise<Response> {
  return async (input) => {
    const request = new Request(input)
    if (!request.url.startsWith(apiRoot)) {
      throw new Error(`A call must stay under ${apiRoot}, not go to ${request.url}`)
    }
    // A browser silently drops every header but a few from a no-cors request, X-App among them,
    // so the core would record the call with no app (ADR-110).
    if (request.mode === 'no-cors') {
      throw new Error("A call may not be no-cors, which would send it without the client's headers")
    }
    request.headers.set('X-App', app)
    request.headers.set('X-App-Version', version)
    if (!request.headers.has('Accept')) {
      request.headers.set('Accept', ACCEPT)
    }
    return fetch(request)
  }
}

/**
 * openapi-fetch's own path serializer, after refusing a value that would move the call or leave a
 * hole in it: a dot segment, `undefined` or `null`, for which openapi-fetch leaves the literal
 * `{name}` in the path, or an object or a list, whose keys and items it writes in as they are.
 */
const refusingUnsafePathValues: PathSerializer = (pathname, pathParams) => {
  for (const [name, value] of Object.entries(pathParams)) {
    if (value === undefined || value === null) {
      throw new Error(`The path value ${name} may not be ${String(value)}`)
    }
    if (typeof value === 'object') {
      throw new Error(`The path value ${name} may not be an object or a list`)
    }
    if (DOT_SEGMENTS.has(String(value))) {
      throw new Error(`The path value ${name} may not be '${String(value)}'`)
    }
  }
  return defaultPathSerializer(pathname, pathParams)
}

/**
 * Refuses a call that brought its own base URL, fetch or path serializer, which openapi-fetch takes
 * over the client's: its own fetch would also replace the guarded one.
 *
 * @param baseUrl the client's base URL
 * @param fetchWithin the guarded fetch the client hands openapi-fetch
 */
function refusingReplacedOptions(
  baseUrl: string,
  fetchWithin: (input: Request) => Promise<Response>,
): Middleware {
  return {
    onRequest({ options }) {
      if (
        options.baseUrl !== baseUrl ||
        options.fetch !== fetchWithin ||
        options.pathSerializer !== refusingUnsafePathValues
      ) {
        throw new Error("A call may not replace the client's base URL, fetch or path serializer")
      }
    },
  }
}
