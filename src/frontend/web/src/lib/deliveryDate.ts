import { isLocalDate, israelDateOf } from '@dispatchflow/formatters'
import { addDays, formatISO, parseISO } from 'date-fns'

declare const deliveryDateBrand: unique symbol

/**
 * A delivery date as URLs and the API carry it, `YYYY-MM-DD`, known to be a real calendar date.
 * Only {@link isDeliveryDate}, {@link deliveryDateAfter} and {@link tomorrowInIsrael} make one.
 */
export type DeliveryDate = string & { readonly [deliveryDateBrand]: true }

/**
 * Tells whether a text is a delivery date: `YYYY-MM-DD`, and a day the calendar has, so `2026-02-30`
 * and `2027-02-29` are not.
 */
export function isDeliveryDate(text: string): text is DeliveryDate {
  return isLocalDate(text)
}

/**
 * The delivery date a number of days after another. A calendar date has no time and no zone, so the
 * answer is the same in every browser's zone, on a day its clocks change included.
 *
 * @param days how many days later; negative for earlier
 */
export function deliveryDateAfter(date: DeliveryDate, days: number): DeliveryDate {
  // Made without isDeliveryDate, since a day counted from a real date is always real.
  return formatISO(addDays(parseISO(date), days), { representation: 'date' }) as DeliveryDate
}

/**
 * The day after an instant's date in Israel: the date a dispatcher plans. At 00:30 on 26 November
 * in Israel, which is 22:30 UTC on the 25th, it is 27 November.
 */
export function tomorrowInIsrael(now: Date): DeliveryDate {
  // Intl gives a real date in this form, so it needs no isDeliveryDate.
  return deliveryDateAfter(israelDateOf(now) as DeliveryDate, 1)
}
