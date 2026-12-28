import { formatInstantTimeOn } from '@dispatchflow/formatters'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'

/**
 * When the vehicle reaches a stop, in Israel's time on a 24-hour clock, with the date when it is
 * past the plan's own (ADR-088, ADR-112); or "Not timed" when the plan has no time for it. The stop
 * table and the map's popup both write it, so the two always read the same.
 */
export function PlannedArrival({
  at,
  date,
  className,
  missingClassName,
}: {
  /** The arrival as an ISO instant, or none when the stop isn't timed. */
  readonly at: string | undefined
  /** The plan's delivery date, which the arrival is compared with. */
  readonly date: DeliveryDate
  readonly className?: string
  /** The class of the "Not timed" text. */
  readonly missingClassName?: string
}) {
  const { t } = useTranslation('planning')
  if (at === undefined) {
    return <span className={missingClassName}>{t('stops.notTimed')}</span>
  }
  const arrival = formatInstantTimeOn(new Date(at), date)
  return (
    <time dateTime={at} className={className}>
      {arrival.date === undefined
        ? arrival.time
        : t('timeOnDate', { time: arrival.time, date: arrival.date })}
    </time>
  )
}
