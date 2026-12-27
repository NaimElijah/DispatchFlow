import type { components } from '@dispatchflow/api-client'
import { useMutation, useQuery, type QueryClient } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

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

/**
 * The largest file the core reads, 5 MiB, as Spring's `max-file-size=5MB` counts it (NFR-37). A
 * larger file is refused before it is sent, with the same text the core's 413 gets.
 */
export const MAX_FILE_BYTES = 5 * 1024 * 1024

/** The code the core refuses a file over {@link MAX_FILE_BYTES} with, before reading it. */
export const BODY_TOO_LARGE = 'BODY_TOO_LARGE'

/** Every import the screen keeps, for removing them all once it is left (NFR-269). */
export const ORDER_IMPORTS_KEY = ['orderImport'] as const

/** Where the query cache keeps an import, with its `ETag`, for confirming or discarding it (#231). */
export const orderImportKey = (importId: string) => [...ORDER_IMPORTS_KEY, importId] as const

/**
 * Uploads an orders file and previews it (FR-10, FR-203): `mutate(file)` sends it to
 * `previewOrderImport` as `multipart/form-data`, in a `file` part, and resolves with the answer and
 * its `ETag`. The caller keeps it with {@link keepOrderImport} from the call's own `onSuccess`,
 * which TanStack Query skips once the step is gone, so an answer that arrives after the screen was
 * left, or after a sign-out cleared the cache, is never written back (NFR-269). A refusal rejects
 * with a `RequestError`, which the step shows; an answer with no body, or one that can't be read, is
 * a bug and goes to the error page.
 *
 * Nothing is sent twice on its own: each upload stores a new preview. The rows are personal data,
 * kept in memory only and never logged (NFR-19, NFR-230).
 */
export function useUploadOrderFile() {
  return useMutation<Answer<OrderImportPreview>, Error, File>({
    mutationFn: async (file) => {
      const answer = answerOf(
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
      bodyOf(answer)
      return answer
    },
    throwOnError: isBug,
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
  const { importId } = bodyOf(answer)
  queryClient.setQueryData<Answer<OrderImport>>(orderImportKey(importId), answer)
  return importId
}

/**
 * The import an upload stored, with its `ETag`, from the query cache, where the upload put it. It
 * reads `getOrderImport` only once the cache has dropped it: the preview never changes by itself
 * but at its expiry, so nothing reads it again in the background. A refusal is the screen's to
 * show; any other error is a bug, for the error page.
 *
 * @param importId the import's ID, or `undefined` before any upload, which reads nothing
 */
export function useOrderImport(importId: string | undefined) {
  return useQuery({
    queryKey: orderImportKey(importId ?? ''),
    queryFn: async () =>
      answerOf(
        await coreClient.GET('/order-imports/{importId}', {
          params: { path: { importId: importId ?? '' } },
        }),
      ),
    enabled: importId !== undefined,
    staleTime: Infinity,
    throwOnError: isBug,
  })
}
