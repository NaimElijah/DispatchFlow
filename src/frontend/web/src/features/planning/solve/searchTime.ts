import { differenceInMilliseconds } from 'date-fns'

const MS_PER_SECOND = 1000

/** What a running job's answer says of its search, as `getSolveProgress` gives it. */
export interface SearchProgress {
  readonly limitSeconds: number
  /** When the search began, which its limit counts from. */
  readonly searchStartedAt: string
  /** The server's time as it answered. */
  readonly asOf: string
}

/** How long a search has run, in whole seconds. */
export interface SearchTime {
  readonly elapsedSeconds: number
  /** How far past its limit the search is, or 0 while it is within it. */
  readonly overrunSeconds: number
}

/**
 * How long a search has run (FR-142): the server's own measure, plus the time since its answer came
 * in, so a wrong clock in the browser never skews it.
 *
 * The time added here stops at the limit. A search normally ends right at its limit, a moment before
 * the next answer says so, and counting on would call nearly every solve overrun. Only the server's
 * measure says a search is past its limit.
 *
 * @param progress the job's last answer
 * @param sinceAnswerMs the milliseconds since that answer came in, by the browser's clock
 */
export function searchTimeOf(
  { limitSeconds, searchStartedAt, asOf }: SearchProgress,
  sinceAnswerMs: number,
): SearchTime {
  const measuredMs = differenceInMilliseconds(asOf, searchStartedAt)
  const elapsedSeconds = Math.floor((measuredMs + sinceAnswerMs) / MS_PER_SECOND)
  if (Math.floor(measuredMs / MS_PER_SECOND) > limitSeconds) {
    return { elapsedSeconds, overrunSeconds: elapsedSeconds - limitSeconds }
  }
  return { elapsedSeconds: Math.min(elapsedSeconds, limitSeconds), overrunSeconds: 0 }
}
