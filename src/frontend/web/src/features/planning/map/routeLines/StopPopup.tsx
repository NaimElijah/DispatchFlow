import { formatInstantTimeOn } from '@dispatchflow/formatters'
import { Popup } from 'react-map-gl/maplibre'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import type { RouteStop } from './routeLinesSource.ts'

/**
 * The popup of a stop on the map: its sequence number and its planned arrival, in Israel's time on a
 * 24-hour clock, with the date when the arrival falls past the delivery date (ADR-088, ADR-112). The
 * stop table writes the time the same way, through the same formatter.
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
  const { latitude, longitude } = stop.location
  return (
    <Popup
      latitude={latitude}
      longitude={longitude}
      closeOnClick={false}
      offset={14}
      onClose={onClose}
    >
      <strong>{t('stops.select', { number: stop.sequence })}</strong>
      <div>
        {t('stops.columns.arrival')} <ArrivalTime at={stop.plannedArrival} date={date} />
      </div>
    </Popup>
  )
}

function ArrivalTime({
  at,
  date,
}: {
  readonly at: string | undefined
  readonly date: DeliveryDate
}) {
  const { t } = useTranslation('planning')
  if (at === undefined) {
    return <span>{t('stops.notTimed')}</span>
  }
  const arrival = formatInstantTimeOn(new Date(at), date)
  return (
    <time dateTime={at}>
      {arrival.date === undefined
        ? arrival.time
        : t('timeOnDate', { time: arrival.time, date: arrival.date })}
    </time>
  )
}
