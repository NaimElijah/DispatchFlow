import type { AnyHandler } from 'msw'
import { http, HttpResponse } from 'msw/http'

/**
 * The API answers every test starts with, one happy path per operation. The ticket that builds a
 * screen adds the handlers its operations need.
 */
export const handlers: readonly AnyHandler[] = [
  http.get('/api/v1/customers/flagged', () => HttpResponse.json({ customers: [] })),
  // The app opens on tomorrow's plan, so most tests of the shell send this read: a date with no plan.
  http.get('/api/v1/plans', ({ request }) =>
    HttpResponse.json({ date: new URL(request.url).searchParams.get('date'), plans: [] }),
  ),
]
