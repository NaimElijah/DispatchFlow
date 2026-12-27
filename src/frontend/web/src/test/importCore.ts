import type { components } from '@dispatchflow/api-client'
import { http, HttpResponse } from 'msw/http'
import { onTestFinished, vi } from 'vitest'
import { problem } from './fleetCore.ts'
import { server } from './server.ts'

type Schemas = components['schemas']
type Preview = Schemas['OrderImportPreview']
type Row = Schemas['OrderImportRow']

/** The ID the fake core gives every preview. */
export const IMPORT_ID = '0190a5e2-0000-7000-8000-0000000000a1'

/** The `ETag` the fake core answers a preview with. */
export const IMPORT_ETAG = '"0"'

/** A row that passed the check, numbered as a spreadsheet numbers it: the first order is row 2. */
export function cleanRow(row: number, fields: Partial<Schemas['OrderImportFields']> = {}): Row {
  return {
    row,
    fields: {
      customerName: `Customer ${row}`,
      address: `Herzl ${row}, Be'er Sheva`,
      date: '2026-11-26',
      window: { start: '08:00', end: '10:00' },
      weight: 10,
      volume: 20,
      priority: 3,
      leaveAtDoor: false,
      ...fields,
    },
    errors: [],
  }
}

/** A preview of the given rows, its `rejectedRows` counted from them. */
export function previewOf(rows: readonly Row[]): Preview {
  return {
    kind: 'PREVIEWED',
    importId: IMPORT_ID,
    encoding: 'UTF_8',
    expiresAt: '2026-11-25T11:00:00Z',
    rejectedRows: rows.filter((row) => row.errors.length > 0).length,
    rows: [...rows],
  }
}

/**
 * The demo's file (ARD §5.2): 60 rows, rows 2 to 61, whose row 17 has a window that ends before it
 * starts, so 59 should import.
 */
export function demoPreview(): Preview {
  return previewOf(
    Array.from({ length: 60 }, (_, index) => {
      const row = index + 2
      if (row !== 17) {
        return cleanRow(row)
      }
      return {
        ...cleanRow(row, { customerName: 'Liat Levi', address: "Ha-Shalom 81, Be'er Sheva" }),
        errors: [
          {
            code: 'FIELD_REFUSED',
            params: { column: 'WINDOW_END', refusal: 'INVALID_TIME_WINDOW' },
            matches: [],
          },
        ],
      }
    }),
  )
}

/** What an upload sent: the parts of its form, and each part's file name. */
export interface ReceivedUpload {
  readonly parts: readonly string[]
  readonly fileName: string | undefined
  readonly text: string | undefined
}

/**
 * A fake core over `previewOrderImport`, as the contract has it: it records each upload, and
 * answers with the preview it was given, its `ETag` and its `Location`, or with `answer` when a test
 * gives one, such as a refusal.
 */
export function startImportCore({
  preview = demoPreview(),
  answer,
}: {
  readonly preview?: Preview
  readonly answer?: () => Response
} = {}) {
  const uploads: ReceivedUpload[] = []
  server.use(
    http.post('/api/v1/order-imports', async ({ request }) => {
      const form = await request.formData()
      const file = form.get('file')
      uploads.push({
        parts: [...form.keys()],
        fileName: typeof file === 'string' || file === null ? undefined : file.name,
        text: typeof file === 'string' || file === null ? undefined : await file.text(),
      })
      if (answer !== undefined) {
        return answer()
      }
      return HttpResponse.json(preview, {
        status: 201,
        headers: {
          ETag: IMPORT_ETAG,
          Location: `/api/v1/order-imports/${preview.importId}`,
        },
      })
    }),
  )
  return { uploads }
}

/** A refusal of the whole file, as `previewOrderImport` answers one. */
export const refusedFile =
  (code: string, params: Record<string, unknown> = {}) =>
  () =>
    problem(422, code, params)

/** The one part of Node's `process` the tests reach, which the app's types don't know. */
interface NodeProcess {
  getBuiltinModule(id: 'node:buffer'): { File: typeof File; Blob: typeof Blob }
}

/**
 * A CSV file to choose, of the given text, which the app can upload: a file of Node's. Until the
 * test ends, Node's `File`, `Blob` and `FormData` stand in jsdom's place, as a browser has one of
 * each, so the app sends it as a browser does.
 *
 * jsdom's would fail every upload. Vitest 5.1.2 hands a jsdom `FormData`'s file to the test fetch
 * by reading jsdom's internal bytes, which it can't find in jsdom 31.3 ("Vitest cannot read the
 * bytes of a jsdom Blob"). Node's `FormData` copies each file into a new global `File`, so the
 * three are swapped together, or the copy is jsdom's and its bytes are lost. Revisit when Vitest
 * reads jsdom 31's bytes.
 */
export async function csvFile(text = 'address,date\n', name = 'orders.csv'): Promise<File> {
  const { process } = globalThis as unknown as { process: NodeProcess }
  const buffer = process.getBuiltinModule('node:buffer')
  // The test fetch's `Response` is Node's, so the form it reads is Node's too.
  const nodeForm = await new Response(new URLSearchParams()).formData()
  vi.stubGlobal('File', buffer.File)
  vi.stubGlobal('Blob', buffer.Blob)
  vi.stubGlobal('FormData', nodeForm.constructor)
  onTestFinished(() => {
    vi.unstubAllGlobals()
  })
  return new buffer.File([text], name, { type: 'text/csv' })
}
