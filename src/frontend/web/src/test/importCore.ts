import type { components } from '@dispatchflow/api-client'
import type { UserEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { onTestFinished, vi } from 'vitest'
import { problem } from './fleetCore.ts'
import { server } from './server.ts'

type Schemas = components['schemas']
type Preview = Schemas['OrderImportPreview']
type Row = Schemas['OrderImportRow']
type Outcome = Schemas['OrderImportOutcome']
type Rejected = Schemas['RejectedImportRow']

/** The ID the fake core gives a preview unless a test gives another. */
export const IMPORT_ID = '0190a5e2-0000-7000-8000-0000000000a1'

/** Another preview's ID, for a second upload, which the core stores as a new import. */
export const SECOND_IMPORT_ID = '0190a5e2-0000-7000-8000-0000000000a2'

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
    cellTexts: {},
    errors: [],
  }
}

/** A row the check rejected for the given errors, with the fields the core could read. */
export function rejectedRow(row: number, ...errors: Row['errors']): Row {
  return { ...cleanRow(row), errors }
}

/** A preview of the given rows, its `rejectedRows` counted from them. */
export function previewOf(rows: readonly Row[], importId = IMPORT_ID): Preview {
  return {
    kind: 'PREVIEWED',
    importId,
    encoding: 'UTF_8',
    expiresAt: '2026-11-25T11:00:00Z',
    rejectedRows: rows.filter((row) => row.errors.length > 0).length,
    rows: [...rows],
  }
}

/**
 * A preview modelled on the demo's file (ARD §5.2: about 60 orders, one row made invalid): 60 rows,
 * numbered 2 to 61. Row 17's window ends before it starts, so 59 should import (ADR-172). Row 17 is
 * as the running core sends it: a field it refuses leaves the row without `fields` but with its
 * cells' text as the file has it (FR-420), and it names the window by its start.
 */
export function demoPreview(importId = IMPORT_ID): Preview {
  return previewOf(
    Array.from({ length: 60 }, (_, index): Row => {
      const row = index + 2
      if (row !== 17) {
        return cleanRow(row)
      }
      return {
        row,
        cellTexts: {
          CUSTOMER_NAME: 'Liat Levi',
          ADDRESS: "Ha-Shalom 81, Be'er Sheva",
          PHONE: '050-123-4567',
          DATE: '26/11/2026',
          WINDOW_START: '10:00',
          WINDOW_END: '09:00',
          WEIGHT_KG: '25',
          VOLUME_L: '40',
          PRIORITY: '3',
          LEAVE_AT_DOOR: 'no',
        },
        errors: [
          {
            code: 'FIELD_REFUSED',
            params: { column: 'WINDOW_START', refusal: 'INVALID_TIME_WINDOW' },
            matches: [],
          },
        ],
      }
    }),
    importId,
  )
}

/** What an upload sent: its parts' names, and the file name and text of its `file` part. */
export interface ReceivedUpload {
  readonly parts: readonly string[]
  readonly fileName: string | undefined
  readonly text: string | undefined
}

/**
 * A fake core over `previewOrderImport`, as the contract has it: it records each upload, and
 * answers with the preview it was given, its `ETag` and its `Location`, or with `answer` when a test
 * gives one, such as a refusal. Given `previews`, it answers each upload with the next of them, and
 * the last one after that. `getOrderImport` answers the same preview, as the core does until it is
 * confirmed, discarded or an hour old; {@link answerImportReads} makes it answer otherwise.
 */
export function startImportCore({
  preview = demoPreview(),
  previews = [preview],
  answer,
}: {
  readonly preview?: Preview
  readonly previews?: readonly Preview[]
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
      const preview = previews[Math.min(uploads.length, previews.length) - 1]
      return HttpResponse.json(preview, {
        status: 201,
        headers: {
          ETag: IMPORT_ETAG,
          Location: `/api/v1/order-imports/${preview.importId}`,
        },
      })
    }),
    http.get('/api/v1/order-imports/:importId', ({ params }) => {
      const kept = previews.find(({ importId }) => importId === params.importId)
      return kept === undefined
        ? noSuchImport()
        : HttpResponse.json(kept, { headers: { ETag: IMPORT_ETAG } })
    }),
  )
  return { uploads }
}

/** A made-up ID for one kind of record, such as a new order, told apart by `index`, from 0. */
const idOf = (kind: number, index: number) =>
  `0190a5e2-0000-7000-8${kind}00-${String(index + 1).padStart(12, '0')}`

/**
 * What `confirmOrderImport` answers: as many new orders and new customers as given, by made-up IDs,
 * and the rows it left out.
 */
export function outcomeOf({
  orders,
  newCustomers = 0,
  rejected = [],
}: {
  readonly orders: number
  readonly newCustomers?: number
  readonly rejected?: readonly Rejected[]
}): Outcome {
  return {
    orders: Array.from({ length: orders }, (_, index) => idOf(1, index)),
    newCustomers: Array.from({ length: newCustomers }, (_, index) => idOf(2, index)),
    rejected: [...rejected],
  }
}

/**
 * A row the confirmation left out for its window, by its number, such as `demoPreview`'s row 17:
 * the core repeats an unreadable row's own error, since it cannot check such a row again.
 */
export const leftOutForItsWindow = (row: number): Rejected => ({
  row,
  errors: [
    { code: 'FIELD_REFUSED', params: { column: 'WINDOW_START', refusal: 'INVALID_TIME_WINDOW' } },
  ],
})

/** A row the confirmation left out, by its number, for a date that has passed. */
export const leftOutForPastDate = (row: number): Rejected => ({
  row,
  errors: [{ code: 'DATE_IN_PAST', params: { date: '2026-11-19' } }],
})

/** A confirmation or a discard as the fake core received it. */
export interface ReceivedDecision {
  readonly call: 'confirm' | 'discard'
  readonly importId: string
  readonly ifMatch: string | null
  readonly body: unknown
}

/**
 * A fake core over `confirmOrderImport` and `discardOrderImport`, as the contract has them: it
 * records each call, and answers a confirmation with `confirm`, the demo's 59 orders by default, and
 * a discard with `discard`, a 204 by default.
 */
export function startDecisionCore({
  confirm = () => HttpResponse.json(outcomeOf({ orders: 59, rejected: [leftOutForItsWindow(17)] })),
  discard = () => new HttpResponse(null, { status: 204 }),
}: {
  readonly confirm?: () => Response
  readonly discard?: () => Response
} = {}) {
  const decisions: ReceivedDecision[] = []
  server.use(
    http.post('/api/v1/order-imports/:importId/confirm', async ({ request, params }) => {
      decisions.push({
        call: 'confirm',
        importId: String(params.importId),
        ifMatch: request.headers.get('If-Match'),
        body: await request.json(),
      })
      return confirm()
    }),
    http.post('/api/v1/order-imports/:importId/discard', ({ request, params }) => {
      decisions.push({
        call: 'discard',
        importId: String(params.importId),
        ifMatch: request.headers.get('If-Match'),
        body: undefined,
      })
      return discard()
    }),
  )
  return { decisions }
}

/** `getOrderImport` answers with `read`, such as an import another tab confirmed, or a 404. */
export function answerImportReads(read: () => Response) {
  server.use(http.get('/api/v1/order-imports/:importId', read))
}

/** A confirmed import, as `getOrderImport` reads it, with no row's contents (FR-414, NFR-31). */
export const confirmedImport = (): Schemas['ConfirmedOrderImport'] => ({
  kind: 'CONFIRMED',
  importId: IMPORT_ID,
  confirmedAt: '2026-11-25T10:00:30Z',
  rejected: [],
})

/** `getOrderImport`'s refusal of a discarded or an expired preview. */
export const noSuchImport = () => problem(404, 'NOT_FOUND', { kind: 'ImportBatch' })

/**
 * `confirmOrderImport`'s refusal when no row is valid now (FR-413): a `ROW_REFUSED` for each
 * error of each row, with its `row` and `reason`.
 */
export const nothingToImport =
  (...rejected: readonly Rejected[]) =>
  () =>
    problem(
      422,
      'NOTHING_TO_IMPORT',
      { rejectedRows: rejected.length },
      rejected.flatMap(({ row, errors }) =>
        errors.map((reason) => ({ code: 'ROW_REFUSED', params: { row, reason } })),
      ),
    )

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

/**
 * Chooses a file in the screen's file box, as a dispatcher does through its dialog. The box's label
 * names its button, which opens the dialog, so the input behind it is found by its type: the first
 * on the screen, or the one at `index`.
 *
 * @param user the test's user
 * @param file the file to choose
 * @param index which box, in the order they appear, when the screen has two
 */
export async function chooseFile(user: UserEvent, file: File, index = 0): Promise<void> {
  const inputs = document.querySelectorAll<HTMLInputElement>('input[type="file"]')
  const input = inputs.item(index) as HTMLInputElement | null
  if (input === null) {
    throw new Error(`No file box ${index} is on the screen`)
  }
  await user.upload(input, file)
}
