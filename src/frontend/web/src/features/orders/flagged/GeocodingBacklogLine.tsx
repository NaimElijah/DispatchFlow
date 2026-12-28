import { Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { isRefused } from '../../../lib/coreCalls.ts'
import { RequestError } from '../../../lib/problems.ts'
import type { GeocodingBacklog, useGeocodingBacklog } from './flaggedQueries.ts'

/** What the line shows. */
export interface GeocodingBacklogLineProps {
  /** The backlog's read, which the page owns. */
  readonly backlog: ReturnType<typeof useGeocodingBacklog>
}

/**
 * How many geocoding lookups still wait, above the flagged addresses: an address whose lookup waits
 * may yet be flagged, so the list is complete only once none does (FR-64). Once today's limit is
 * reached it says that they wait for tomorrow (NFR-135). A count that was never read, or that the
 * core refuses, shows why in the line's place. A later read that fails is tried again by itself, so
 * the line only says so, and the table below stays where it is.
 */
export function GeocodingBacklogLine({ backlog }: GeocodingBacklogLineProps) {
  const { t } = useTranslation('orders')
  const { data, error } = backlog

  if (error instanceof RequestError && (data === undefined || isRefused(error))) {
    return (
      <Stack gap="xs">
        <Text>{t('flagged.backlog.unread')}</Text>
        <ProblemMessage
          operation="read"
          failure={error.failure}
          onRetry={() => void backlog.refetch()}
        />
      </Stack>
    )
  }
  // The count changes by itself, so a screen reader is told of it politely.
  return <Text role="status">{lineText(t, data, error !== null)}</Text>
}

function lineText(
  t: TFunction<'orders'>,
  backlog: GeocodingBacklog | undefined,
  isLastReadFailed: boolean,
): string {
  if (backlog === undefined) {
    return t('flagged.backlog.checking')
  }
  return isLastReadFailed ? t('flagged.backlog.tryingAgain') : backlogText(t, backlog)
}

function backlogText(t: TFunction<'orders'>, { waiting, capReached }: GeocodingBacklog): string {
  if (waiting === 0) {
    return t('flagged.backlog.none')
  }
  return capReached
    ? t('flagged.backlog.untilTomorrow', { count: waiting })
    : t('flagged.backlog.waiting', { count: waiting })
}
