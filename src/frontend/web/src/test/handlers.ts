import type { AnyHandler } from 'msw'
import { http, HttpResponse } from 'msw/http'

/**
 * The API answers every test starts with, one happy path for each operation listed here; a test
 * answers any other with `server.use()`. The ticket that builds a screen adds the handlers its
 * operations need.
 */
export const handlers: readonly AnyHandler[] = [
  // A register with no depot yet, which has no version, and so no `ETag`.
  http.get('/api/v1/fleet/register', () => HttpResponse.json({ depots: [], vehicles: [] })),
  http.get('/api/v1/fleet/drivers', () => HttpResponse.json({ drivers: [] })),
  http.get('/api/v1/fleet/unlinked-driver-accounts', () => HttpResponse.json({ accounts: [] })),
  // A date nobody rostered, which has no version either.
  http.get('/api/v1/fleet/rosters/:date', ({ params }) =>
    HttpResponse.json({ date: params.date, entries: [], unavailableVehicleIds: [] }),
  ),
  http.get('/api/v1/customers', () => HttpResponse.json({ customers: [], more: false })),
  http.post('/api/v1/orders/search', () => HttpResponse.json({ orders: [], more: false })),
  http.post('/api/v1/customers/likely-duplicates', () => HttpResponse.json({ duplicates: [] })),
  http.get('/api/v1/customers/flagged', () => HttpResponse.json({ customers: [] })),
  http.get('/api/v1/customers/geocoding-backlog', () =>
    HttpResponse.json({ waiting: 0, capReached: false }),
  ),
  // The app opens on tomorrow's plan, so most tests of the shell send this read: a date with no plan.
  http.get('/api/v1/plans', ({ request }) =>
    HttpResponse.json({ date: new URL(request.url).searchParams.get('date'), plans: [] }),
  ),
]
