import { differenceInMilliseconds } from 'date-fns'
import { useEffect, useRef, useState } from 'react'

const MINUTE_MS = 60_000

/**
 * The whole minutes left until an instant, rounded up, so the last minute shows as one: a preview's
 * time to be confirmed (FR-399). It is redrawn as each minute ends, counted with date-fns (TS §10)
 * on the browser's clock, and calls `onExpired` once the instant has come, from a timer, never while
 * rendering. It reads the clock when first rendered, so give the component that calls it a `key` of
 * the instant's owner, such as the import's ID, to count a new instant from now.
 *
 * @param until the instant, as the API writes one
 * @param onExpired called once the instant has come, or at once if it has passed already
 * @returns the minutes left, 0 once the instant has come
 */
export function useMinutesLeft(until: string, onExpired: () => void): number {
  const [nowMs, setNowMs] = useState(() => Date.now())
  const msLeft = differenceInMilliseconds(until, nowMs)
  const expired = useRef(onExpired)

  useEffect(() => {
    expired.current = onExpired
  })

  useEffect(() => {
    if (msLeft <= 0) {
      expired.current()
      return undefined
    }
    // To the end of the current minute, so the count drops as the minute ends, not up to one late.
    const timer = setTimeout(() => setNowMs(Date.now()), msLeft % MINUTE_MS || MINUTE_MS)
    return () => clearTimeout(timer)
  }, [msLeft])

  return Math.max(0, Math.ceil(msLeft / MINUTE_MS))
}
