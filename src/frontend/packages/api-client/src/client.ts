import createClient, {
  defaultPathSerializer,
  type Middleware,
  type PathSerializer,
} from 'openapi-fetch'
import type { CoreCall, HttpMethod } from './coreCall.ts'
import type { paths } from './generated/client-api.ts'

/** The path every operation of the client API's major version 1 sits under (ADR-160). */
const API_BASE_PATH = '/api/v1'

/**
 * The refusal's media type, which every call accepts, whatever else it asks for, so a refusal still
 * arrives as a problem (ADR-162 decision 1). An operation whose only body is the error body
 * declares this type alone, so a call that accepted only `application/json` there would be refused
 * 406 (ADR-160 decision 4).
 */
const PROBLEM_TYPE = 'application/problem+json'

/** What a call that names no `Accept` of its own accepts: the success's JSON and the problem. */
const ACCEPT = `application/json, ${PROBLEM_TYPE}`

/** A path template's `{name}` placeholder, as openapi-fetch finds it. */
const PATH_PLACEHOLDER = /\{([^{}]+)\}/g

/**
 * One number of a release as the core keeps it in the audit record: `Caller` takes one to nine
 * digits, and `AppVersion` then refuses a leading zero (ADR-082, ADR-110).
 */
const RELEASE_PART = '(0|[1-9][0-9]{0,8})'
const RELEASE = new RegExp(`^${RELEASE_PART}[.]${RELEASE_PART}[.]${RELEASE_PART}$`)

/**
 * The path values that would change which path is called: the URL resolves `..` and `.` away, and
 * an empty value leaves its segment empty.
 */
const DOT_SEGMENTS: ReadonlySet<string> = new Set(['', '.', '..'])

/** The apps the core tells apart, exactly as `X-App` names them (ADR-082). */
export type AppName = 'web' | 'phone'

/**
 * A client of the client API, typed by the contract's operations: openapi-fetch's own client, so
 * a call reads `{ data, error, response }`, with each answer typed as the contract has it, lists
 * included ({@link CoreCall}). It has no `use` and `eject`, which would let one feature change every
 * other feature's calls, and no `request`, which takes its path as its second argument, out of the
 * web app's literal-path lint. The type only keeps honest code from them: the
 * guarantee is the fetch the client wraps (ADR-162), which refuses, before anything is sent, a call
 * whose final URL is not under the origin's `/api/v1/`, whatever a call's own middleware or
 * `Request` did; {@link createCoreClient} lists what else a call is refused for. That check relies
 * on the platform's `Request` resolving the URL, `..` included, as browsers and undici do: a phone
 * app's polyfill must be checked for it when the phone app takes this package (ADR-161). A call's
 * own `onError` middleware can answer in place of a refusal, but nothing is sent either way.
 *
 * The type gives `error` as the contract's `Problem`, but nothing checks it: a proxy's page
 * arrives as text, an empty answer as `''`, or as `undefined` when it says `Content-Length: 0`.
 * Read every answer through the app's own guard, the web app's `requireAnswer`, never `error` itself.
 * A success read as JSON, the default, that isn't JSON throws openapi-fetch's bare `SyntaxError`,
 * unless the app's fetch rejects it first, as the web app's `fetchFromCore` does one in a media
 * type the call didn't accept.
 */
export type CoreClient = {
  readonly [TMethod in HttpMethod as Uppercase<TMethod>]: CoreCall<TMethod>
}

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
 * set, and `Accept: application/json, application/problem+json`. A call that names its own
 * `Accept`, such as `text/csv` for a file to download, keeps it, with `application/problem+json`
 * added when it doesn't name that, so a refusal still arrives as a problem. No call follows a
 * redirect: the contract has none, and a followed one would carry the body and the headers to a
 * URL nothing checked.
 *
 * openapi-fetch reaches the given fetch through a wrapper, which it calls after every middleware's
 * `onRequest` with the final `Request`, so what a call's own middleware, its own `Request` or a
 * path built by interpolation did is checked there.
 * The check relies on the platform's `Request` resolving the URL, as browsers and undici do; a
 * phone app's polyfill must be checked when the phone app takes this package (ADR-161). A call's
 * own `onError` middleware can answer in place of a refusal, but nothing is sent either way. The
 * wrapper checks and sends a copy of the `Request`, which keeps the call's `referrer` and
 * `referrerPolicy`.
 *
 * @param options the app's origin, fetch, name and release
 * @returns the client
 * @throws Error when the origin isn't written as `URL` writes an origin, with no path, trailing
 *     slash or default port (the client would drop a path), or when the release isn't three numbers
 *     as the core reads them, since the core would leave it out of every audit record without
 *     saying so. A call through the client rejects with an `Error` before anything is sent:
 *     - when its final URL is not under this origin's `/api/v1/`, or its path holds a `;`, which
 *       the core's server drops with the rest of its segment before it resolves `..`;
 *     - when it is `no-cors`, which a browser sends without `X-App` and `X-App-Version`;
 *     - when a path value is `..`, `.`, empty, `undefined`, `null`, missing, an object or a list,
 *       which the URL would resolve to another path, or openapi-fetch would write into it as it is
 *       or leave as the literal `{name}`: a screen passes route parameters, which a link can set;
 *     - when it brings its own `baseUrl`, `fetch` or `pathSerializer`, which openapi-fetch would
 *       take over the client's.
 *     An answer that redirects rejects as the given fetch rejects a failed request: the web app's
 *     `fetchFromCore` as a `network` `RequestError`. A success read as JSON that isn't JSON
 *     rejects with openapi-fetch's bare `SyntaxError`, unless the app's fetch rejects it first, as
 *     the web app's `fetchFromCore` does one in a media type the call didn't accept.
 */
export function createCoreClient(options: CoreClientOptions): CoreClient {
  if (!isOrigin(options.origin)) {
    throw new Error(`The core's origin is a scheme, a host and a port alone, not ${options.origin}`)
  }
  if (!RELEASE.test(options.version)) {
    throw new Error(`An app's release is three numbers, such as 1.4.0, not ${options.version}`)
  }
  const baseUrl = new URL(API_BASE_PATH, options.origin).href
  const fetchWithin = buildGuardedFetch(`${baseUrl}/`, options)
  const client = createClient<paths>({
    baseUrl,
    fetch: fetchWithin,
    pathSerializer: serializeSafePath,
  })
  client.use(buildCallGuard(baseUrl, fetchWithin))
  // The same object, with its answers' lists typed as lists: `CoreCall` says why.
  return client as CoreClient
}

function isOrigin(text: string): boolean {
  return URL.canParse(text) && new URL(text).origin === text
}

/**
 * The app's fetch behind the checks every call passes, whatever ran before it: openapi-fetch calls
 * it after every middleware's `onRequest`, with the final `Request`.
 *
 * It checks and sends a copy: the copy's `url` is the one fetch sends to, where a subclass of
 * `Request` could override the getter, and an object that is no `Request` would be sent to what
 * its `toString` says. The copy never follows a redirect, whose target nothing here would check,
 * and keeps the call's `referrer` and `referrerPolicy`, which a `Request` built with an init would
 * otherwise reset to the defaults.
 *
 * @param apiRoot the URL every call must sit under, ending in `/`
 * @param options the app's fetch, name and release
 */
function buildGuardedFetch(
  apiRoot: string,
  { fetch, app, version }: CoreClientOptions,
): (input: Request) => Promise<Response> {
  return async (input) => {
    const request = new Request(input, {
      redirect: 'error',
      referrer: input.referrer,
      referrerPolicy: input.referrerPolicy,
    })
    if (!request.url.startsWith(apiRoot)) {
      throw new Error(`A call must stay under ${apiRoot}, not go to ${request.url}`)
    }
    // No contract path holds a `;`, and the path serializer encodes one in a value, but Tomcat
    // drops `;` and the rest of its segment before it resolves `..`, so `..;/` climbs out of
    // /api/v1 on the server though the URL here stays inside it.
    if (new URL(request.url).pathname.includes(';')) {
      throw new Error(`A call's path may not hold a ';', as ${request.url} does`)
    }
    // A browser silently drops all but a few headers from a no-cors request, and X-App is one it
    // drops, so the core would record the call with no app (ADR-110).
    if (request.mode === 'no-cors') {
      throw new Error("A call may not be no-cors, which would send it without the client's headers")
    }
    request.headers.set('X-App', app)
    request.headers.set('X-App-Version', version)
    const accept = request.headers.get('Accept')
    request.headers.set('Accept', accept === null ? ACCEPT : addProblemType(accept))
    return fetch(request)
  }
}

/** A call's own `Accept`, with the problem's media type added when the call didn't name it. */
function addProblemType(accept: string): string {
  const named = accept.split(',').map((range) => range.split(';')[0].trim().toLowerCase())
  return named.includes(PROBLEM_TYPE) ? accept : `${accept}, ${PROBLEM_TYPE}`
}

/**
 * Refuses a path value that would move the call or leave a hole in it:
 *
 * - a dot segment or an empty value;
 * - `undefined` or `null`, for which openapi-fetch leaves the literal `{name}` in the path;
 * - an object or a list, which openapi-fetch would join into the path: an object's keys unencoded,
 *   so a key can hold `../`, and a list of dots as dot segments.
 */
function refuseUnsafePathValue(name: string, value: unknown): void {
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

/** openapi-fetch's own path serializer, after refusing each unsafe value the call lists. */
const serializeSafePath: PathSerializer = (pathname, pathParams) => {
  for (const [name, value] of Object.entries(pathParams)) {
    refuseUnsafePathValue(name, value)
  }
  return defaultPathSerializer(pathname, pathParams)
}

/**
 * Makes the middleware that refuses a call that brought its own base URL, fetch or path serializer,
 * which openapi-fetch takes over the client's: its own fetch would also replace the guarded one. It
 * refuses too a call whose path's placeholder has no value or an unsafe one, read as openapi-fetch
 * reads it, `path[name]`: the serializer sees only the values the call lists as its own, enumerable
 * keys, and openapi-fetch fills the path from inherited and hidden keys too, or leaves the literal
 * `{name}` for none.
 *
 * @param baseUrl the client's base URL
 * @param fetchWithin the guarded fetch the client hands openapi-fetch
 */
function buildCallGuard(
  baseUrl: string,
  fetchWithin: (input: Request) => Promise<Response>,
): Middleware {
  return {
    onRequest({ schemaPath, params, options }) {
      if (
        options.baseUrl !== baseUrl ||
        options.fetch !== fetchWithin ||
        options.pathSerializer !== serializeSafePath
      ) {
        throw new Error("A call may not replace the client's base URL, fetch or path serializer")
      }
      for (const name of placeholdersOf(schemaPath)) {
        refuseUnsafePathValue(name, params.path?.[name])
      }
    },
  }
}

/**
 * The names of a path template's placeholders, without the style marks openapi-fetch also reads:
 * a leading `.` or `;` and a trailing `*`.
 */
function placeholdersOf(schemaPath: string): string[] {
  return [...schemaPath.matchAll(PATH_PLACEHOLDER)].map(([, name]) =>
    name.replace(/^[.;]/, '').replace(/[*]$/, ''),
  )
}
