import type { Language } from '@dispatchflow/i18n'

/**
 * The units that {@link formatQuantity} and {@link unitSymbol} take: kilograms for weights and
 * litres for volumes (NFR-68, BR-50), and minutes or seconds for durations.
 */
export type Unit = 'kg' | 'litres' | 'minutes' | 'seconds'

/** Each unit's name in `Intl.NumberFormat`'s sanctioned list. */
const INTL_UNITS = {
  kg: 'kilogram',
  litres: 'liter',
  minutes: 'minute',
  seconds: 'second',
} as const satisfies Record<Unit, string>

/** Weights and volumes carry at most two decimals (DL §3.3), and nothing shown carries more. */
const MAX_FRACTION_DIGITS = 2

const METRES_IN_A_KILOMETRE = 1000

/** The shortest distance one decimal of a kilometre can show. */
const SHORTEST_SHOWN_METRES = 100

/** A space that no line breaks at. */
const NO_BREAK_SPACE = '\u00a0'

/** From this distance on a tenth of a kilometre says nothing a reader needs. */
const WHOLE_KILOMETRES_FROM_METRES = 100_000

const SECONDS_IN_A_MINUTE = 60
const MINUTES_IN_AN_HOUR = 60

const formats = new Map<string, Intl.NumberFormat>()

/** The number format of a language and its options, made once: making one is slow. */
function cachedFormat(language: Language, options: Intl.NumberFormatOptions): Intl.NumberFormat {
  const key = `${language}:${JSON.stringify(options)}`
  let format = formats.get(key)
  if (format === undefined) {
    format = new Intl.NumberFormat(language, options)
    formats.set(key, format)
  }
  return format
}

function unitNumberFormat(unit: Unit, language: Language): Intl.NumberFormat {
  return cachedFormat(language, {
    style: 'unit',
    unit: INTL_UNITS[unit],
    unitDisplay: 'short',
    maximumFractionDigits: MAX_FRACTION_DIGITS,
  })
}

/** @throws RangeError when the value is not a finite number */
function requireFinite(value: number): void {
  if (!Number.isFinite(value)) {
    throw new RangeError(`${value} is not a quantity that can be shown`)
  }
}

/**
 * Writes a quantity with its unit's short symbol in the interface language, rounded to at most two
 * decimals: `1,234.5 kg`, `1,234.5 ק״ג`.
 *
 * @throws RangeError when the value is not a finite number
 */
export function formatQuantity(value: number, unit: Unit, language: Language): string {
  requireFinite(value)
  return unitNumberFormat(unit, language).format(value)
}

/**
 * Writes a quantity's digits alone, rounded as {@link formatQuantity} rounds: for a column or a pair
 * of figures whose unit is written once, in its heading or after the second.
 *
 * @throws RangeError when the value is not a finite number
 */
export function formatNumber(value: number, language: Language): string {
  requireFinite(value)
  return cachedFormat(language, { maximumFractionDigits: MAX_FRACTION_DIGITS }).format(value)
}

/**
 * Writes a distance the API gives in metres in kilometres (NFR-68), to one decimal, and from 100 km
 * on in whole ones: `49.3 km`, `49.3 ק״מ`, `199 km`. One too short for a decimal reads as the
 * shortest shown, `0.1 km`, never as none.
 *
 * @throws RangeError when the distance is not a finite number
 */
export function formatDistance(metres: number, language: Language): string {
  requireFinite(metres)
  const shown = metres > 0 ? Math.max(metres, SHORTEST_SHOWN_METRES) : metres
  return cachedFormat(language, {
    style: 'unit',
    unit: 'kilometer',
    unitDisplay: 'short',
    maximumFractionDigits: metres >= WHOLE_KILOMETRES_FROM_METRES ? 0 : 1,
  }).format(shown / METRES_IN_A_KILOMETRE)
}

/**
 * Writes a duration the API gives in seconds in hours and minutes, to the nearest minute: `10h 8m`,
 * `10 שע׳ 8 דק׳`. A part that is zero is left out, but a duration that rounds to nothing reads
 * `0m`. A line breaks between the parts, never between a number and its unit.
 *
 * @throws RangeError when the duration is negative or not a finite number
 */
export function formatDuration(seconds: number, language: Language): string {
  if (!Number.isFinite(seconds) || seconds < 0) {
    throw new RangeError(`${seconds} is not a duration that can be shown`)
  }
  // Rounded before it is split, so 59 minutes and 45 seconds is an hour and not "60m".
  const allMinutes = Math.round(seconds / SECONDS_IN_A_MINUTE)
  const hours = Math.floor(allMinutes / MINUTES_IN_AN_HOUR)
  const minutes = allMinutes % MINUTES_IN_AN_HOUR
  const formatPart = (value: number, unit: 'hour' | 'minute') =>
    cachedFormat(language, { style: 'unit', unit, unitDisplay: 'narrow' })
      .format(value)
      .replaceAll(' ', NO_BREAK_SPACE)
  return [
    ...(hours > 0 ? [formatPart(hours, 'hour')] : []),
    ...(minutes > 0 || hours === 0 ? [formatPart(minutes, 'minute')] : []),
  ].join(' ')
}

/**
 * The unit's short symbol in the interface language, as {@link formatQuantity} writes it beside a
 * value: for a field that shows the unit beside the number the user types.
 *
 * @throws Error when `Intl` gives the unit no symbol in the language, which no supported runtime does
 */
export function unitSymbol(unit: Unit, language: Language): string {
  const symbol = unitNumberFormat(unit, language)
    .formatToParts(1)
    .filter((part) => part.type === 'unit')
    .map((part) => part.value)
    .join('')
  if (symbol === '') {
    throw new Error(`Intl gave no symbol for the unit ${unit} in ${language}`)
  }
  return symbol
}
