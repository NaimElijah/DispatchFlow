import { useMutation, type UseMutationResult } from '@tanstack/react-query'
import { requireAnswer, type Answer, type SendResult } from './coreCalls.ts'

/**
 * The precondition headers a versioned write sends for a view's `ETag`: `If-Match` with the tag for
 * a view that has a version, `If-None-Match: *` for one that has none yet. The type follows the
 * `ETag`, so a write whose operation requires `If-Match`, as `requestSolve` does, takes them as its
 * `header` as they are, and the headers of a view that may have no version fail to compile there.
 */
export type PreconditionHeaders<TEtag extends string | null> = TEtag extends string
  ? { readonly 'If-Match': string }
  : { readonly 'If-None-Match': '*' }

/**
 * The precondition a versioned write sends: the version the view was read at, as its `ETag`
 * (ADR-057), or none yet.
 *
 * `null` is what `response.headers.get('ETag')` gives for a view that has no version, such as the
 * fleet register before its first depot, and such a view's first change sends `If-None-Match: *`
 * (ADR-121, as ADR-126 amends it). A read that forgot to pass its `ETag` fails safe, and never
 * overwrites the record: an operation that takes `If-None-Match: *` answers `STALE_VERSION` when
 * the record exists (ADR-140), and one that requires `If-Match`, as `requestSolve` does, answers 400
 * `INVALID_REQUEST` with a `MISSING_PARAMETER` item (ADR-157).
 *
 * @param etag the `ETag` the view was read with, sent back exactly as it arrived, quotes included
 */
export function preconditionHeaders<TEtag extends string | null>(
  etag: TEtag,
): PreconditionHeaders<TEtag> {
  // TypeScript can't narrow a generic through the conditional type, so the branch is asserted here.
  return (
    etag === null ? { 'If-None-Match': '*' } : { 'If-Match': etag }
  ) as PreconditionHeaders<TEtag>
}

/**
 * One versioned write: the body, and the `ETag` of the view it changes, or `null` for none yet.
 * `TEtag` is `string` for a view that always has a version.
 */
export interface SaveRequest<TBody, TEtag extends string | null = string | null> {
  readonly body: TBody
  readonly etag: TEtag
}

/** How {@link useVersionedSave} sends a write, and what it does once one is stored. */
export interface VersionedSaveOptions<TBody, TData, TEtag extends string | null = string | null> {
  /**
   * Sends the body with the precondition headers. It is the only part that knows the operation:
   * a call of `coreClient`, the generated client (ADR-161), which fetches through `fetchFromCore`,
   * so a call that failed on the way rejects with a `RequestError`; anything else it throws is a
   * bug, and the save fails with it as it is.
   */
  readonly send: (body: TBody, headers: PreconditionHeaders<TEtag>) => Promise<SendResult<TData>>
  /**
   * Called once a write is stored, with the core's answer and the record's new `ETag`, such as to
   * keep the version and show a notification. It must not throw: the write is stored, and the
   * mutation would report the throw as the save's failure.
   */
  readonly onSaved?: (saved: Answer<TData>, request: SaveRequest<TBody, TEtag>) => void
}

/**
 * A versioned write as a TanStack Query mutation: `mutateAsync({ body, etag })` sends the body with
 * the view's version (BR-76), and resolves to the core's answer and the record's new `ETag`.
 *
 * `TEtag` says whether the view may have no version yet. Left out, it is `string | null`, and
 * `send` gets either header. A write whose operation requires `If-Match`, such as `requestSolve`,
 * names it `string`, as in `useVersionedSave<Body, Data, string>`, so `send` gets `If-Match` alone
 * and `mutate` refuses a `null` `ETag` when it compiles.
 *
 * A failed call rejects with a `RequestError` whose `failure` says what the screen shows, and a
 * bug in `send` rejects as itself, so the error is typed as any `Error`. Nothing is ever sent twice
 * on its own: a stale or refused write needs the user, and after an unexpected one the change may
 * already be stored. The mutation runs whether or not the browser thinks it is online, so a lost
 * connection fails at once and says so, rather than leaving the save pending.
 */
export function useVersionedSave<
  TBody,
  TData = unknown,
  TEtag extends string | null = string | null,
>({
  send,
  onSaved,
}: VersionedSaveOptions<TBody, TData, TEtag>): UseMutationResult<
  Answer<TData>,
  Error,
  SaveRequest<TBody, TEtag>
> {
  return useMutation<Answer<TData>, Error, SaveRequest<TBody, TEtag>>({
    mutationFn: async ({ body, etag }) =>
      requireAnswer(await send(body, preconditionHeaders(etag))),
    onSuccess: onSaved,
    retry: false,
    networkMode: 'always',
  })
}
