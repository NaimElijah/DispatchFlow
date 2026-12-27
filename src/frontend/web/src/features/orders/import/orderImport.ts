import type { components } from '@dispatchflow/api-client'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { answerOf, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'

type Schemas = components['schemas']

/** A preview, as the upload answers it: every row, with its fields and its errors (FR-203). */
export type OrderImportPreview = Schemas['OrderImportPreview']

/** One row of a preview. */
export type OrderImportRow = Schemas['OrderImportRow']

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

/** Where the query cache keeps an import, with its `ETag`, for confirming or discarding it (#231). */
export const orderImportKey = (importId: string) => ['orderImport', importId] as const

/**
 * Uploads an orders file and previews it (FR-10, FR-203): `mutateAsync(file)` sends it to
 * `previewOrderImport` as `multipart/form-data`, in a `file` part, and keeps the answer, with its
 * `ETag`, in the query cache under {@link orderImportKey} (NFR-269), which {@link useOrderImport}
 * reads. A refusal rejects with a `RequestError`, which the upload step shows.
 *
 * Nothing is sent twice on its own: each upload stores a new preview. The rows are personal data,
 * kept in memory only and never logged (NFR-19, NFR-230).
 */
export function useUploadOrderFile() {
  const queryClient = useQueryClient()
  return useMutation<Answer<OrderImportPreview>, Error, File>({
    mutationFn: async (file) =>
      answerOf(
        await coreClient.POST('/order-imports', {
          body: { file },
          // openapi-fetch drops `Content-Type` for a `FormData`, so the browser sets the boundary.
          bodySerializer: ({ file: part }) => {
            const form = new FormData()
            form.append('file', part, file.name)
            return form
          },
        }),
      ),
    onSuccess: (answer) => {
      if (answer.data !== undefined) {
        queryClient.setQueryData<Answer<OrderImport>>(orderImportKey(answer.data.importId), answer)
      }
    },
    retry: false,
    networkMode: 'always',
    // The file and its rows are personal data: the cache entry above is the one copy kept.
    gcTime: 0,
  })
}

/**
 * The import an upload stored, with its `ETag`, from the query cache, where the upload put it. It
 * reads `getOrderImport` only once the cache has dropped it: the preview never changes by itself
 * but at its expiry, so nothing reads it again in the background.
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
  })
}
