import { QueryClient } from '@tanstack/react-query'
import { retryRead } from './coreCalls.ts'

/** What a test changes in the app's query cache. */
export interface QueryClientOptions {
  /**
   * The wait between a read's tries, in milliseconds. Tests wait none, since they wait for no
   * clock; the app keeps TanStack Query's own backoff, of one, two and four seconds.
   */
  readonly retryDelay?: number
}

/**
 * The app's one server-state cache, in memory only and never persisted (NFR-269, ADR-076), made
 * the same way by `main.tsx` and by the tests' helpers, so the two cannot drift apart. A read is
 * tried again only as `retryRead` allows; a write is never tried again.
 *
 * A read runs whether or not the browser thinks it is online, as a versioned save does, so a lost
 * connection shows on the screen. TanStack Query would otherwise hold it back and report nothing: a
 * solve would look as if it still ran, and a page would load for ever. What was read is read again
 * once the connection is back.
 *
 * @param options what a test changes, such as no wait between a read's tries
 */
export function createQueryClient({ retryDelay }: QueryClientOptions = {}): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        networkMode: 'always',
        // Off by default once reads always run.
        refetchOnReconnect: true,
        retry: retryRead,
        ...(retryDelay === undefined ? {} : { retryDelay }),
      },
    },
  })
}
