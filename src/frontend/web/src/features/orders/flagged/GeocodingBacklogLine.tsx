import { Alert, Stack, Text, VisuallyHidden } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { isRefused } from '../../../lib/coreCalls.ts'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import type { GeocodingBacklog, useGeocodingBacklog } from './flaggedQueries.ts'

/** The backlog's read, which the page owns. */
type BacklogRead = ReturnType<typeof useGeocodingBacklog>

/** What the line shows. */
export interface GeocodingBacklogLineProps {
  readonly backlog: BacklogRead
}

/**
 * How many geocoding lookups still wait, above the flagged addresses: an address whose lookup waits
 * may yet be flagged, so the list is complete only once none does (FR-64). Once lookups wait at
 * today's limit, a yellow notice in the line's place says that they wait for tomorrow (NFR-135),
 * since a wait that long may call for a change to the day's plan. Until the first answer, the line
 * says that it is checking. When that first read fails, or the core refuses any read, why shows in
 * the line's place. A later read that fails otherwise is tried again by itself, so the line only
 * says so, and the table below stays shown.
 *
 * A screen reader hears of a change from `GeocodingBacklogAnnouncement`, so nothing here but the
 * message of a failed read announces itself.
 */
export function GeocodingBacklogLine({ backlog }: GeocodingBacklogLineProps) {
  const { t } = useTranslation('orders')
  const { data, error } = backlog
  const failure = findLastingReadFailure(backlog)

  if (failure !== undefined) {
    return (
      <Stack gap="xs">
        <Text>{t('flagged.backlog.unread')}</Text>
        <ProblemMessage operation="read" failure={failure} onRetry={() => void backlog.refetch()} />
      </Stack>
    )
  }
  const text = lineText(t, data, error !== null)
  // Mantine's alert would announce itself by its own role, beside the announcement.
  return data !== undefined && error === null && isHeldBack(data) ? (
    <Alert color="yellow" role="note">
      {text}
    </Alert>
  ) : (
    <Text>{text}</Text>
  )
}

/** What the announcement tells of. */
export interface GeocodingBacklogAnnouncementProps {
  readonly backlog: BacklogRead
  /** Whether the page shows the line, which it does while the list's last read succeeded. */
  readonly isLineShown: boolean
}

/**
 * Tells a screen reader of the backlog's state, unseen, in words that hold no count: while the line
 * shows, it speaks whenever the state changes, and again once a failed read recovers, and stays
 * silent while the number alone changes, which the line shows.
 *
 * Keep it in the page from the first render, whatever else shows: a screen reader may miss a region
 * that arrives together with its text.
 */
export function GeocodingBacklogAnnouncement({
  backlog,
  isLineShown,
}: GeocodingBacklogAnnouncementProps) {
  const { t } = useTranslation('orders')
  return (
    <VisuallyHidden role="status">{isLineShown ? announcedText(t, backlog) : ''}</VisuallyHidden>
  )
}

function announcedText(t: TFunction<'orders'>, backlog: BacklogRead): string {
  const { data, error, errorUpdateCount } = backlog
  if (findLastingReadFailure(backlog) !== undefined) {
    return t('flagged.backlog.unread')
  }
  if (data === undefined) {
    // The page's first count is soon there to announce. One read again after a failure may have
    // been asked for with *Try again*, whose button is gone, so silence would sound as if nothing
    // happened.
    return errorUpdateCount === 0 ? '' : t('flagged.backlog.checking')
  }
  if (error !== null) {
    return t('flagged.backlog.tryingAgain')
  }
  if (data.waiting === 0) {
    return t('flagged.backlog.none')
  }
  return isHeldBack(data)
    ? t('flagged.backlog.announced.untilTomorrow')
    : t('flagged.backlog.announced.waiting')
}

/** Why there is no count to show and no timer will read it again, if that is so. */
function findLastingReadFailure({ data, error }: BacklogRead): RequestFailure | undefined {
  return error instanceof RequestError && (data === undefined || isRefused(error))
    ? error.failure
    : undefined
}

/** Whether lookups wait that today's limit holds back until tomorrow. */
function isHeldBack({ waiting, capReached }: GeocodingBacklog): boolean {
  return waiting > 0 && capReached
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

function backlogText(t: TFunction<'orders'>, backlog: GeocodingBacklog): string {
  if (backlog.waiting === 0) {
    return t('flagged.backlog.none')
  }
  return isHeldBack(backlog)
    ? t('flagged.backlog.untilTomorrow', { count: backlog.waiting })
    : t('flagged.backlog.waiting', { count: backlog.waiting })
}
