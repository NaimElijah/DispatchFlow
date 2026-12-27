import { Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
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
 * reached it says that they wait for tomorrow (NFR-135). A count that can't be read says so in the
 * line's place, and the list below still shows.
 */
export function GeocodingBacklogLine({ backlog }: GeocodingBacklogLineProps) {
  const { t } = useTranslation('orders')

  if (backlog.error instanceof RequestError) {
    return (
      <Stack gap="xs">
        <Text>{t('flagged.backlog.unread')}</Text>
        <ProblemMessage
          operation="read"
          failure={backlog.error.failure}
          onRetry={() => void backlog.refetch()}
        />
      </Stack>
    )
  }
  // The count changes by itself, so a screen reader is told of it politely.
  return <Text role="status">{backlog.data !== undefined && backlogText(t, backlog.data)}</Text>
}

function backlogText(t: TFunction<'orders'>, { waiting, capReached }: GeocodingBacklog): string {
  if (waiting === 0) {
    return t('flagged.backlog.none')
  }
  return capReached
    ? t('flagged.backlog.untilTomorrow', { count: waiting })
    : t('flagged.backlog.waiting', { count: waiting })
}
