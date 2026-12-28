import { formatInstantTimeOn } from '@dispatchflow/formatters'
import { CloseButton } from '@mantine/core'
import { Popup } from 'react-map-gl/maplibre'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import type { RouteStop } from './routeLinesSource.ts'
import classes from './StopPopup.module.css'

/** Keeps the popup clear of the map's zoom buttons, at its right edge in both directions. */
const PADDING = { top: 0, right: 50, bottom: 0, left: 0 }

/**
 * The popup of a stop on the map: its sequence number and its planned arrival, in Israel's time on a
 * 24-hour clock, with the date when the arrival falls past the delivery date (ADR-088, ADR-112). The
 * stop table writes the time the same way, through the same formatter.
 *
 * It stays until its caller takes it away: `onClose` only says the user asked. MapLibre's own button
 * would close it for good while React still holds it, and its removal of a map would call that too.
 */
export function StopPopup({
  stop,
  date,
  onClose,
}: {
  readonly stop: RouteStop
  /** The plan's delivery date, which the arrival is compared with. */
  readonly date: DeliveryDate
  readonly onClose: () => void
}) {
  const { t } = useTranslation('planning')
  const { t: tCommon } = useTranslation('common')
  const { latitude, longitude } = stop.location
  return (
    <Popup
      latitude={latitude}
      longitude={longitude}
      className={classes.popup}
      closeButton={false}
      closeOnClick={false}
      // The stop may have been chosen in the table, whose row the keyboard must stay on.
      focusAfterOpen={false}
      offset={14}
      padding={PADDING}
    >
      <div className={classes.content}>
        <div>
          <strong>{t('stops.select', { number: stop.sequence })}</strong>
          <PlannedArrival at={stop.plannedArrival} date={date} />
        </div>
        <CloseButton
          className={classes.close}
          aria-label={tCommon('map.closePopup')}
          onClick={onClose}
        />
      </div>
    </Popup>
  )
}

function PlannedArrival({
  at,
  date,
}: {
  readonly at: string | undefined
  readonly date: DeliveryDate
}) {
  const { t } = useTranslation('planning')
  if (at === undefined) {
    return <div>{t('stops.notTimed')}</div>
  }
  const arrival = formatInstantTimeOn(new Date(at), date)
  return (
    <div>
      {t('stops.columns.arrival')}{' '}
      <time dateTime={at}>
        {arrival.date === undefined
          ? arrival.time
          : t('timeOnDate', { time: arrival.time, date: arrival.date })}
      </time>
    </div>
  )
}
