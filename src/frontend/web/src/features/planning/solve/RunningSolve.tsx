import { formatInstantTime, formatQuantity } from '@dispatchflow/formatters'
import { Progress, Stack, Text } from '@mantine/core'
import { useEffect, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { SolveProgress } from '../planQueries.ts'
import { searchTimeOf, type SearchProgress } from './searchTime.ts'

/** How often the shown search time moves on between two answers. */
const TICK_MS = 1000

/**
 * The solve job of a plan that still reads as solving, as the server last described it. The job may
 * have ended a moment before the plan takes its result.
 */
export interface RunningSolveProps {
  readonly progress: SolveProgress
  /** When that answer came in, in milliseconds by the browser's clock. */
  readonly answeredAtMs: number
}

/**
 * How far a solve is (FR-142): when it was requested and, while it searches, how long the search
 * has run against its limit, or how far past the limit it is. The heading's live region says the
 * phase; the seconds stay out of it, or a screen reader would read every one.
 */
export function RunningSolve({ progress, answeredAtMs }: RunningSolveProps) {
  const { t } = useTranslation('planning')
  const { phase, limitSeconds, asOf, requestedAt } = progress

  return (
    <Stack gap="xs">
      <Text size="sm" c="dimmed">
        <Trans
          t={t}
          i18nKey="solve.requestedAt"
          values={{ time: formatInstantTime(new Date(requestedAt)) }}
          components={{ time: <time dateTime={requestedAt} /> }}
        />
      </Text>
      {phase.kind === 'RUNNING' && (
        <SearchTimeBar
          search={{ limitSeconds, asOf, searchStartedAt: phase.searchStartedAt }}
          answeredAtMs={answeredAtMs}
        />
      )}
    </Stack>
  )
}

/** The running search's time as a bar that fills to its limit, with the same words beside it. */
function SearchTimeBar({
  search,
  answeredAtMs,
}: {
  readonly search: SearchProgress
  readonly answeredAtMs: number
}) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const { elapsedSeconds, overrunSeconds } = searchTimeOf(search, useTimeSince(answeredAtMs))
  const { limitSeconds } = search
  const overruns = overrunSeconds > 0
  const limit = formatQuantity(limitSeconds, 'seconds', language)
  const words = overruns
    ? t('solve.overrun', { limit, overrun: formatQuantity(overrunSeconds, 'seconds', language) })
    : t('solve.elapsed', { limit, elapsed: formatQuantity(elapsedSeconds, 'seconds', language) })
  const filledSeconds = Math.min(elapsedSeconds, limitSeconds)

  return (
    <>
      {/* Mantine's own bar says only a percentage, so the bar's role and its words are set here. */}
      <Progress.Root
        role="progressbar"
        aria-label={t('solve.searchTime')}
        aria-valuemin={0}
        aria-valuemax={limitSeconds}
        aria-valuenow={filledSeconds}
        aria-valuetext={words}
      >
        <Progress.Section
          withAria={false}
          value={(filledSeconds / limitSeconds) * 100}
          color={overruns ? 'yellow' : 'brand'}
        />
      </Progress.Root>
      <Text size="sm">
        <bdi>{words}</bdi>
      </Text>
    </>
  )
}

/**
 * The milliseconds since an instant, moving on every {@link TICK_MS}. Both ends are read from the
 * browser's clock, so a clock that is wrong gives the right time between them.
 */
function useTimeSince(instantMs: number): number {
  const [nowMs, setNowMs] = useState(() => Date.now())

  useEffect(() => {
    const timer = setInterval(() => setNowMs(Date.now()), TICK_MS)
    return () => clearInterval(timer)
  }, [])

  // An instant just recorded is later than the last tick.
  return Math.max(0, nowMs - instantMs)
}
