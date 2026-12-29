import { differenceInMilliseconds } from 'date-fns'
import { useEffect, useRef, useState } from 'react'

const MINUTE_MS = 60_000

/**
 * The whole minutes left until an instant, rounded up, so the last minute shows as one: a preview's
 * time to be confirmed (FR-399). It is redrawn as each minute ends, counted with date-fns (TS §10),
 * and calls `onExpired` at most once, when the instant has come or later, from an effect, never
 * while rendering. It reads the clock when first rendered, so give the component that calls it a
 * `key` of the instant's owner, such as the import's ID, to count a new instant from now.
 *
 * @param endsAtMs the instant on the browser's own clock, never one the core wrote: a clock that is
 *   wrong still gives the right time between two of its own readings
 * @param onExpired called at most once, when the instant has come or later: while it is
 *   `undefined`, the call is held until a function is given
 * @returns the minutes left, 0 once the instant has come
 */
export function useMinutesLeft(endsAtMs: number, onExpired: (() => void) | undefined): number {
  const [nowMs, setNowMs] = useState(() => Date.now())
  const msLeft = differenceInMilliseconds(endsAtMs, nowMs)
  const hasExpired = useRef(false)

  useEffect(() => {
    if (msLeft <= 0 && onExpired !== undefined && !hasExpired.current) {
      hasExpired.current = true
      onExpired()
    }
  }, [msLeft, onExpired])

  useEffect(() => {
    if (msLeft <= 0) {
      return undefined
    }
    // To the end of the current minute, so the count drops as the minute ends, not up to one late.
    const timer = setTimeout(() => setNowMs(Date.now()), msLeft % MINUTE_MS || MINUTE_MS)
    return () => clearTimeout(timer)
  }, [msLeft])

  return Math.max(0, Math.ceil(msLeft / MINUTE_MS))
}
