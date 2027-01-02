import type { components, Problem } from '@dispatchflow/api-client'
import {
  useIsFetching,
  useIsMutating,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from '@tanstack/react-query'
import type { TFunction } from 'i18next'
import {
  requireAnswer,
  requireBody,
  isBug,
  type Answer,
  type ReadOptions,
} from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import { preconditionHeaders } from '../../../lib/versionedSave.ts'

type Schemas = components['schemas']

/** A preview, as the upload answers it: every row, with its fields and its errors (FR-203). */
export type OrderImportPreview = Schemas['OrderImportPreview']

/** One row of a preview. */
export type OrderImportRow = Schemas['OrderImportRow']

/** A row's fields, as the core read them, on a row it could read whole. */
export type OrderImportFields = Schemas['OrderImportFields']

/** One error of a row, with its code, its `params` and, on an `AMBIGUOUS_ADDRESS`, its matches. */
export type OrderImportRowError = Schemas['OrderImportRowError']

/** An import as `getOrderImport` reads it: a preview, or a confirmed import. */
export type OrderImport = Schemas['OrderImport']

/** What a confirmation imported, by ID, and the rows it left out, by number with their reasons. */
export type OrderImportOutcome = Schemas['OrderImportOutcome']

/** A row an import left out, by its number with every reason, and never its contents (FR-414). */
export type RejectedImportRow = Schemas['RejectedImportRow']

/** The code `confirmOrderImport` refuses with when no row is valid now (FR-413). */
export const NOTHING_TO_IMPORT = 'NOTHING_TO_IMPORT'

/** The code of each item of a {@link NOTHING_TO_IMPORT}: one error of one row. */
const ROW_REFUSED = 'ROW_REFUSED'

/**
 * The largest file the core reads, 5 MiB, as Spring's `max-file-size=5MB` counts it (NFR-37). A
 * larger file is refused before it is sent, with the same text the core's 413 gets.
 */
export const MAX_FILE_BYTES = 5 * 1024 * 1024

/** The code the core refuses a file over {@link MAX_FILE_BYTES} with, before reading it. */
export const BODY_TOO_LARGE = 'BODY_TOO_LARGE'

/** Every import the screen keeps, for removing them all once it is left (NFR-230). */
export const ORDER_IMPORTS_KEY = ['orderImport'] as const

/** Where the query cache keeps an import, with its `ETag`, for confirming or discarding it. */
export const orderImportKey = (importId: string) => [...ORDER_IMPORTS_KEY, importId] as const

/** What the upload, the confirmation and the discard share, so that only one is on its way. */
const IMPORT_CALL_KEY = ['orderImportCall'] as const

/** What the confirmations share, so that the screen finds one it was left during. */
export const CONFIRM_CALL_KEY = [...IMPORT_CALL_KEY, 'confirm'] as const

/** A file that changed on disk after it was chosen, which the browser then refuses to read or send. */
export class FileChangedError extends Error {}

/**
 * Uploads an orders file and previews it (FR-10, FR-203): `mutate(file)` sends it to
 * `previewOrderImport` as `multipart/form-data`, in a `file` part, and resolves with the answer and
 * its `ETag`. The caller keeps it with {@link keepOrderImport} from the call's own `onSuccess`,
 * which TanStack Query skips once the screen is gone, so an answer that arrives after the screen was
 * left is never written back (NFR-230). A sign-out that clears the cache must leave the screen too,
 * or an answer still on its way would write its rows back (NFR-269). A refusal or a lost connection
 * rejects with a `RequestError`, and a file that changed on disk with a {@link FileChangedError},
 * both of which the step shows; an answer with no body, or one that can't be read, is a bug and
 * goes to the error page.
 *
 * Nothing is sent twice on its own: each upload stores a new preview. The rows are personal data,
 * kept in memory only and never logged (NFR-19, NFR-230).
 */
export function useUploadOrderFile() {
  return useMutation<Answer<OrderImportPreview>, Error, File>({
    mutationKey: IMPORT_CALL_KEY,
    mutationFn: async (file) => {
      // Read before it is sent: `fetch` would call a changed file a lost connection.
      await file
        .slice(0, 1)
        .arrayBuffer()
        .catch((cause: unknown) => {
          throw new FileChangedError('The file changed after it was chosen', { cause })
        })
      const answer = requireAnswer(
        await coreClient.POST('/order-imports', {
          body: { file },
          // openapi-fetch drops `Content-Type` for a `FormData`, so the browser sets the boundary.
          bodySerializer: ({ file: part }) => {
            const form = new FormData()
            form.append('file', part, file.name)
            return form
          },
        }),
      )
      // The contract always gives a preview: one missing is a bug, not a refused file.
      requireBody(answer)
      return answer
    },
    throwOnError: (error) => !(error instanceof FileChangedError) && isBug(error),
    retry: false,
    // An upload offline fails at once and says so, rather than wait for a connection unseen.
    networkMode: 'always',
    // The file and its rows are personal data: the entry keepOrderImport writes is the one copy.
    gcTime: 0,
  })
}

/**
 * Keeps an uploaded preview, with its `ETag`, where {@link useOrderImport} reads it.
 *
 * @param queryClient the app's query cache
 * @param answer the upload's answer
 * @returns the import's ID
 */
export function keepOrderImport(
  queryClient: QueryClient,
  answer: Answer<OrderImportPreview>,
): string {
  const { importId } = requireBody(answer)
  queryClient.setQueryData<Answer<OrderImport>>(orderImportKey(importId), answer)
  return importId
}

/**
 * The import an upload stored, with its `ETag`, from the query cache, where the upload put it. It
 * reads `getOrderImport` only once the cache has dropped it, or when the screen asks with `refetch`
 * what became of the preview. Nothing reads it again in the background, not even after a read that
 * failed, which TanStack Query would otherwise repeat as the window is shown: an answer the screen
 * didn't ask for would take the preview away without a word. A refusal or a failed call is the
 * screen's to show; any other error is a bug, for the error page.
 *
 * @param importId the import's ID, or `undefined` before any upload, which reads nothing
 * @param options `enabled: false` for an import whose confirmation's own answer is known, which only
 *   `refetch` then reads
 */
export function useOrderImport(importId: string | undefined, { enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: orderImportKey(importId ?? ''),
    queryFn: async () => {
      const answer = requireAnswer(
        await coreClient.GET('/order-imports/{importId}', {
          params: { path: { importId: importId ?? '' } },
        }),
      )
      // The contract always gives an import: one missing is a bug, not a check still running.
      requireBody(answer)
      return answer
    },
    enabled: enabled && importId !== undefined,
    staleTime: Infinity,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    throwOnError: isBug,
  })
}

/**
 * Whether an upload, a confirmation, a discard or a read of what became of the preview is on its
 * way: the screen then sends no upload, confirmation or discard, since the answer of one would
 * replace what the other's is about to show.
 */
export function useImportCallPending(): boolean {
  const calls = useIsMutating({ mutationKey: IMPORT_CALL_KEY })
  const reads = useIsFetching({ queryKey: ORDER_IMPORTS_KEY })
  return calls + reads > 0
}

/** Whether a confirmation is on its way, which is the import's last step. */
export function useConfirmationPending(): boolean {
  return useIsMutating({ mutationKey: CONFIRM_CALL_KEY }) > 0
}

/**
 * Tells, as a button is pressed, whether an import's call is on its way already. A press that comes
 * before the screen is drawn again still finds the button enabled, and would send a second one, whose
 * answer would replace the first's.
 */
export function useImportCallSent(): () => boolean {
  const queryClient = useQueryClient()
  return () =>
    queryClient.isMutating({ mutationKey: IMPORT_CALL_KEY }) +
      queryClient.isFetching({ queryKey: ORDER_IMPORTS_KEY }) >
    0
}

/** Which preview a confirmation or a discard acts on, at the version the screen read it. */
export interface PreviewAtVersion {
  readonly importId: string
  /** The preview's `ETag`, as the upload or `getOrderImport` answered it, sent as `If-Match`. */
  readonly etag: string
}

/**
 * What the screen confirms a preview with. It is kept after the screen is left, so it holds no file
 * name.
 */
export interface SentConfirmation extends PreviewAtVersion {
  /** When the preview's hour ends, on the browser's own clock, in milliseconds; never sent. */
  readonly endsAtMs: number
}

/**
 * Confirms a preview (FR-204, FR-399, ADR-172): `mutate({ importId, etag, endsAtMs })` sends
 * `confirmOrderImport` with `If-Match` (BR-76), and resolves with what it imported and the rows it
 * left out, which may differ from the preview's, since every row is checked again. The Alpha reads
 * UTF-8 only, so it never accepts a Windows-1255 file (FR-313 is later work). A failed call, a
 * refusal included, rejects with a `RequestError`, for the screen; an answer with no body is a bug,
 * for the error page.
 *
 * Nothing is sent twice on its own: an import confirmed twice would be refused, and the user decides.
 * The call and its answer stay in memory after the screen is left, however long, until
 * `forgetSeenConfirmations` drops them.
 */
export function useConfirmOrderImport() {
  return useMutation<OrderImportOutcome, Error, SentConfirmation>({
    mutationKey: CONFIRM_CALL_KEY,
    mutationFn: async ({ importId, etag }) =>
      requireBody(
        requireAnswer(
          await coreClient.POST('/order-imports/{importId}/confirm', {
            params: { path: { importId }, header: preconditionHeaders(etag) },
            body: { encodingConfirmed: false },
          }),
        ),
      ),
    throwOnError: isBug,
    retry: false,
    networkMode: 'always',
    // The dispatcher may be away for longer than any wait, and must still find its end (ADR-230).
    gcTime: Infinity,
  })
}

/**
 * Discards a preview, whose rows the core deletes at once (FR-399, NFR-31): `mutate({ importId,
 * etag })` sends `discardOrderImport` with `If-Match` (BR-76), and resolves once it answers 204. The
 * caller drops the preview from the cache. A failed call, a refusal included, rejects with a
 * `RequestError`, for the screen.
 */
export function useDiscardOrderImport() {
  return useMutation<void, Error, PreviewAtVersion>({
    mutationKey: IMPORT_CALL_KEY,
    mutationFn: async ({ importId, etag }) => {
      requireAnswer(
        await coreClient.POST('/order-imports/{importId}/discard', {
          params: { path: { importId }, header: preconditionHeaders(etag) },
        }),
      )
    },
    throwOnError: isBug,
    retry: false,
    networkMode: 'always',
  })
}

/** Whether a value is a row error as a `ROW_REFUSED` carries it: a code and its `params`. */
function isReason(value: unknown): value is RejectedImportRow['errors'][number] {
  if (typeof value !== 'object' || value === null) {
    return false
  }
  const { code, params } = value as Record<string, unknown>
  return typeof code === 'string' && typeof params === 'object' && params !== null
}

/**
 * The rows a {@link NOTHING_TO_IMPORT} refusal rejects, each by its number with every reason, in
 * row order: the refusal lists a `ROW_REFUSED` per error of every row, with its `row` and its
 * `reason`. An item of another shape is left out; the refusal's `rejectedRows` still counts it.
 *
 * @param problem the refusal, as `confirmOrderImport` answered it
 */
export function rejectedRowsOf(problem: Problem): RejectedImportRow[] {
  const byRow = new Map<number, RejectedImportRow['errors'][number][]>()
  for (const item of problem.errors ?? []) {
    const row = item.params?.row
    const reason = item.params?.reason
    if (item.code !== ROW_REFUSED || typeof row !== 'number' || !isReason(reason)) {
      continue
    }
    byRow.set(row, [...(byRow.get(row) ?? []), reason])
  }
  return [...byRow]
    .sort(([first], [second]) => first - second)
    .map(([row, errors]) => ({ row, errors }))
}

/**
 * A preview's rows with the reasons a confirmation, or its refusal, gave them: a row it left out
 * takes its reasons, and every other row none, whatever the preview's check said, since confirming
 * checks every row again (ADR-172 decision 2). The rows keep their fields and cells from the preview,
 * which the answer never repeats (NFR-31). A reason keeps the customers an `AMBIGUOUS_ADDRESS` of the
 * preview's listed for the same row, which the answer names by ID alone. A row the preview lacks
 * shows by its number and reasons only.
 *
 * @param previewRows the preview's rows, in row order
 * @param rejected the rows the answer left out, in row order
 */
export function rowsWithReasons(
  previewRows: readonly OrderImportRow[],
  rejected: readonly RejectedImportRow[],
): OrderImportRow[] {
  const reasons = new Map(rejected.map(({ row, errors }) => [row, errors]))
  const rows = previewRows.map((row): OrderImportRow => {
    const errors = reasons.get(row.row) ?? []
    return {
      ...row,
      errors: errors.map(({ code, params }) => ({
        code,
        params,
        matches: row.errors.find((error) => error.code === code)?.matches ?? [],
      })),
    }
  })
  const known = new Set(previewRows.map(({ row }) => row))
  const unknown = rejected
    .filter(({ row }) => !known.has(row))
    .map(({ row, errors }): OrderImportRow => ({
      row,
      cellTexts: {},
      errors: errors.map(({ code, params }) => ({ code, params, matches: [] })),
    }))
  return [...rows, ...unknown].sort((first, second) => first.row - second.row)
}

/**
 * Why a preview can no longer be confirmed or discarded, as the screen words it (FR-399):
 * confirmed or discarded already, expired, gone (`NOT_FOUND`, as a read answers once the preview is
 * discarded or its hour has passed), or `stale`, ended since this page read it, by an earlier
 * confirmation of its own, another tab or the sweep, which the version tells before any rule
 * (ADR-057).
 */
export type PreviewEnd = 'alreadyConfirmed' | 'discarded' | 'expired' | 'gone' | 'stale'

const ENDS: Readonly<Record<string, PreviewEnd>> = {
  IMPORT_ALREADY_CONFIRMED: 'alreadyConfirmed',
  IMPORT_DISCARDED: 'discarded',
  IMPORT_EXPIRED: 'expired',
  NOT_FOUND: 'gone',
}

/**
 * Whether a failed call says the preview has ended, and how; any other failure is the call's own,
 * for the screen to show as it shows any.
 *
 * @param failure how a confirmation, a discard or a read failed
 */
export function findPreviewEndReason(failure: RequestFailure): PreviewEnd | undefined {
  if (failure.kind === 'stale') {
    return 'stale'
  }
  return failure.kind === 'refused' ? ENDS[failure.problem.code] : undefined
}

/**
 * Whether a confirmation that failed so may have been stored, or be running still: no answer came,
 * it broke off or isn't the core's own, such as a proxy's page or a 503 with no problem, or the
 * core answered that it failed. The screen calls this a confirmation that got no answer.
 *
 * @param failure how the confirmation failed
 */
export function isUnanswered(failure: RequestFailure): boolean {
  return (
    failure.kind === 'network' ||
    failure.kind === 'unexpected' ||
    (failure.kind === 'busy' && failure.problem === undefined)
  )
}

/** The status of a confirmation a rule refused, which the core checks after the version (BR-76). */
const UNPROCESSABLE_CONTENT = 422

/**
 * What a confirmation that failed says of the import:
 *
 * - `ended`: the preview can be neither confirmed nor discarded, and `why`.
 * - `nothingToImport`: no row is valid now, with each row by its number and reasons; the preview
 *   stays (FR-413).
 * - `refused`: another rule refused it, and the preview stays. The core compares the version before
 *   any rule, so no earlier confirmation was stored either.
 * - `unanswered`: it may be stored, or be running still (see {@link isUnanswered}).
 * - `notDone`: it was not stored, and says nothing of an earlier one, such as when the core was busy.
 */
export type ConfirmationRefusal =
  | { readonly kind: 'ended'; readonly why: PreviewEnd }
  | { readonly kind: 'nothingToImport'; readonly rejected: RejectedImportRow[] }
  | { readonly kind: 'refused' | 'unanswered' | 'notDone' }

/**
 * Tells what a failed confirmation says of the import. An answer the app couldn't read, which is a
 * bug, counts as none: the core may have stored it.
 *
 * @param error how the confirmation failed
 */
export function explainFailedConfirmation(error: Error): ConfirmationRefusal {
  if (!(error instanceof RequestError)) {
    return { kind: 'unanswered' }
  }
  const { failure } = error
  const why = findPreviewEndReason(failure)
  if (why !== undefined) {
    return { kind: 'ended', why }
  }
  if (isUnanswered(failure)) {
    return { kind: 'unanswered' }
  }
  if (failure.kind !== 'refused') {
    return { kind: 'notDone' }
  }
  if (failure.problem.code === NOTHING_TO_IMPORT) {
    return { kind: 'nothingToImport', rejected: rejectedRowsOf(failure.problem) }
  }
  return { kind: failure.problem.status === UNPROCESSABLE_CONTENT ? 'refused' : 'notDone' }
}

/**
 * A failure as it shows where *Try again* is the only way on: `ProblemMessage` offers none after a
 * refusal, so one is told as an answer the app didn't expect, with its reference.
 *
 * @param failure how the confirmation or the read failed
 */
export function toFailureWithTryAgain(failure: RequestFailure): RequestFailure {
  return failure.kind === 'refused' ? { kind: 'unexpected', problem: failure.problem } : failure
}

/**
 * Warns that the import may be stored, beside a failure that leaves it unknown: a second upload could
 * add every order without a reference twice (ADR-172). It names *Try again* only where
 * `ProblemMessage` offers it, which is never after a refusal.
 *
 * @param t the `orders` texts
 * @param failure the failure the warning is shown with
 */
export function mayBeImportedText(t: TFunction<'orders'>, failure: RequestFailure): string {
  return failure.kind === 'refused'
    ? t('importScreen.ended.unknownNoRetry')
    : t('importScreen.ended.unknown')
}
