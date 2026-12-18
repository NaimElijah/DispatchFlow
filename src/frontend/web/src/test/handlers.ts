import type { AnyHandler } from 'msw'
import { http, HttpResponse } from 'msw/http'

/**
 * The API answers every test starts with, one happy path per operation. The ticket that builds a
 * screen adds the handlers its operations need.
 */
export const handlers: readonly AnyHandler[] = [
  http.get('/api/v1/customers/flagged', () => HttpResponse.json({ customers: [] })),
]
