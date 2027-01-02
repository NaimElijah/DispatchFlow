import type {
  Client,
  ClientPathsWithMethod,
  MaybeOptionalInit,
  ParseAsResponse,
} from 'openapi-fetch'
import type { paths } from './generated/client-api.ts'
import type { Problem } from './problems.ts'

/** The success statuses of openapi-fetch's types, whose body {@link CoreAnswer} types as `data`. */
type SuccessStatus = 200 | 201 | 202 | 203 | 204 | 206 | 207

/** The HTTP methods an operation of the contract may have, as the generated types name them. */
export type HttpMethod = 'get' | 'put' | 'post' | 'delete' | 'patch'

/** A response's body, or `undefined` for one that has none, such as a 204. */
type BodyOf<TResponse> = TResponse extends { readonly content: infer TContent }
  ? TContent[keyof TContent]
  : undefined

/** The body an operation answers a success with, exactly as the contract types it. */
type SuccessBody<TOperation> = TOperation extends { readonly responses: infer TResponses }
  ? BodyOf<TResponses[keyof TResponses & SuccessStatus]>
  : never

/**
 * What a call answers, in openapi-fetch's shape: `data` for a success, `error` for a refusal, whose
 * body is the contract's `Problem` for every operation (ADR-043), and the response itself.
 */
export type CoreAnswer<TOperation, TInit> =
  | {
      readonly data: ParseAsResponse<SuccessBody<TOperation>, TInit>
      readonly error?: never
      readonly response: Response
    }
  | { readonly data?: never; readonly error: Problem; readonly response: Response }

/**
 * A call of one HTTP method: openapi-fetch's own in what it takes, a path of the contract with the
 * parameters and body its operation needs, and the contract's in what it answers.
 *
 * openapi-fetch 0.17.0 would type the answer through its `Readable`, which knows only a mutable
 * array for a list. The generated types are read-only, so it would turn each list into an object
 * whose methods are `{}`, and every screen that reads one would have to assert the contract's type.
 * openapi-fetch is frozen (ADR-161), so no release will fix it (ADR-217).
 */
export type CoreCall<TMethod extends HttpMethod> = <
  TPath extends ClientPathsWithMethod<Client<paths>, TMethod> & keyof paths,
  TInit extends MaybeOptionalInit<paths[TPath], TMethod>,
>(
  path: TPath,
  ...init: object extends TInit ? [init?: TInit] : [init: TInit]
) => Promise<CoreAnswer<paths[TPath][TMethod], TInit>>
