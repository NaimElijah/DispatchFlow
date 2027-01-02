import type { Problem } from '@dispatchflow/api-client'
import { http, HttpResponse } from 'msw/http'
import { onTestFinished } from 'vitest'
import type { FlaggedCustomer } from '../features/orders/flagged/flaggedQueries.ts'
import theme from '../styles/theme.css?raw'
import { server } from './server.ts'

/**
 * The customers that tests place on the location page, and the core's answers to its two calls: the
 * read of the flagged list and the placing of a location.
 */

/** The read of the flagged list, for a test that answers it in a way `answerFlaggedListReads` doesn't. */
export const FLAGGED_PATH = '/api/v1/customers/flagged'

/** The theme's own colours, which the moved location's line reads and no stylesheet gives in a test. */
const THEME = new Map(
  [...theme.matchAll(/^\s*(--app-color-[\w-]+):\s*(#\w+);/gm)].map(([, name, colour]) => [
    name,
    colour,
  ]),
)

/** Gives the page the theme's colours until the test ends, as the stylesheet does in a browser. */
export function giveThemeColours(): void {
  const { style } = document.documentElement
  for (const [name, colour] of THEME) {
    style.setProperty(name, colour)
  }
  onTestFinished(() => {
    for (const name of THEME.keys()) {
      style.removeProperty(name)
    }
  })
}

/** Where geocoding placed the demo's doubtful address, roughly. */
export const ROUGH_POINT = { latitude: 31.2433, longitude: 34.7965 }

/** Be'er Sheva's centre, where the marker starts for a customer with no location. */
export const CITY_CENTRE = { latitude: 31.2518, longitude: 34.7913 }

/** A customer geocoding placed only roughly: the demo's doubtful address. */
export const ROUGH: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  address: 'Herzl 5, Be’er Sheva',
  location: ROUGH_POINT,
  flags: ['PARTIAL_MATCH'],
  etag: '"1"',
}

/** A customer geocoding found nothing for, so it has no location yet. */
export const NO_MATCH: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'Avi Cohen',
  address: 'Rager 99, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

/** Where the dispatcher drops the marker: the delivery entrance, inside the service area. */
export const ENTRANCE = { latitude: 31.2441, longitude: 34.7952 }

/** The address of the page that places a customer's location. */
export function locationPath(customer: FlaggedCustomer): string {
  return `/customers/${customer.customerId}/location`
}

/** A read of the flagged list that never reaches the core, as a lost connection fails. */
export const UNREACHABLE = 'unreachable'

/** A read that fails for good: the read and the three times the app tries it again (`shouldRetryRead`). */
export const FAILED_READ = [UNREACHABLE, UNREACHABLE, UNREACHABLE, UNREACHABLE] as const

/**
 * Answers each read of the flagged list in turn with these customers, the last for every later read,
 * or fails a read where the list is `UNREACHABLE`; and counts each read.
 */
export function answerFlaggedListReads(
  ...lists: (readonly FlaggedCustomer[] | typeof UNREACHABLE)[]
): {
  countReads: () => number
} {
  let reads = 0
  server.use(
    http.get(FLAGGED_PATH, () => {
      const customers = lists[Math.min(reads, lists.length - 1)]
      reads += 1
      return customers === UNREACHABLE ? HttpResponse.error() : HttpResponse.json({ customers })
    }),
  )
  return { countReads: () => reads }
}

/** A problem the core answers with, as `application/problem+json`. */
export function problem(status: number, code: string, params: Problem['params'] = {}): Response {
  const body: Problem = {
    type: 'about:blank',
    title: code,
    status,
    code,
    params,
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
  }
  return HttpResponse.json(body, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })
}

/** One placing as the core received it. */
export interface SentPlacing {
  readonly customerId: string | readonly string[] | undefined
  readonly ifMatch: string | null
  readonly body: unknown
}

/** Answers each placing in turn with these answers, the last for every later one, and records each. */
export function answerPlacings(...answers: (() => Response | Promise<Response>)[]): SentPlacing[] {
  const sent: SentPlacing[] = []
  server.use(
    http.put('/api/v1/customers/:customerId/location', async ({ request, params }) => {
      sent.push({
        customerId: params.customerId,
        ifMatch: request.headers.get('If-Match'),
        body: await request.json(),
      })
      const answer = answers[Math.min(sent.length - 1, answers.length - 1)]
      return answer()
    }),
  )
  return sent
}

/** The core's answer once a location is stored: nothing to read, and the customer's new version. */
export function locationStored(etag: string): () => Response {
  return () => new HttpResponse(null, { status: 204, headers: { ETag: etag } })
}

/** An answer the core holds back until the test lets it go, so the test sees the save running. */
export function heldAnswer(answer: () => Response): {
  answer: () => Promise<Response>
  release: () => void
} {
  // A promise runs what builds it at once, so `releaseAnswer` is set before this returns.
  let releaseAnswer: (response: Response) => void = () => undefined
  const answered = new Promise<Response>((resolve) => {
    releaseAnswer = resolve
  })
  return { answer: () => answered, release: () => releaseAnswer(answer()) }
}
