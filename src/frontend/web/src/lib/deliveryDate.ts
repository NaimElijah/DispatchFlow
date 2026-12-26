import { isLocalDate, israelDateOf } from '@dispatchflow/formatters'
import { addDays, addYears, formatISO, parseISO } from 'date-fns'

declare const deliveryDateBrand: unique symbol

/**
 * A delivery date as URLs and the API carry it, `YYYY-MM-DD`, known to be a real calendar date.
 * Only {@link isDeliveryDate}, {@link todayInIsrael} and {@link tomorrowInIsrael} make one.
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
 * The calendar date a number of days after a delivery date. A calendar date has no time and no zone,
 * so the answer is the same in every browser's zone, on a day its clocks change included.
 *
 * @param days how many days later; negative for earlier
 * @returns the date as `YYYY-MM-DD`, which past the year 9999 has five digits for its year, so check
 *   it with {@link isDeliveryDate} before it is used as one
 */
export function deliveryDateAfter(date: DeliveryDate, days: number): string {
  return formatISO(addDays(parseISO(date), days), { representation: 'date' })
}

/**
 * An instant's date in Israel: the first date a new order can be placed on (BR-116).
 */
export function todayInIsrael(now: Date): DeliveryDate {
  // Made without isDeliveryDate: Intl gives today as a real date.
  return israelDateOf(now) as DeliveryDate
}

/**
 * The same date one year later, or 28 February after a 29 February, as the core counts it: the
 * last date an order placed today can be for (BR-141).
 *
 * @returns the date as `YYYY-MM-DD`, which past the year 9999 has five digits for its year
 */
export function yearAfter(date: DeliveryDate): string {
  return formatISO(addYears(parseISO(date), 1), { representation: 'date' })
}

/**
 * The day after an instant's date in Israel: the date a dispatcher plans. At 00:30 on 26 November
 * in Israel, which is 22:30 UTC on the 25th, it is 27 November.
 */
export function tomorrowInIsrael(now: Date): DeliveryDate {
  // Made without isDeliveryDate: Intl gives today as a real date, and tomorrow is thousands of years
  // from the last one.
  return deliveryDateAfter(todayInIsrael(now), 1) as DeliveryDate
}
