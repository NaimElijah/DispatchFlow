import { isLocalDate, isLocalTime } from '@dispatchflow/formatters'
import { isValidPhoneNumber } from 'libphonenumber-js/min'
import { z } from './zod.ts'
import { refusal, type SchemaCode } from './refusals.ts'

// A check that would refuse again what an earlier one refused, such as a format check after an
// empty value, sits behind an `abort`, so a field shows one refusal at a time.

/** Phones are entered as Israeli numbers: a local number reads with Israel's country code. */
const PHONE_REGION = 'IL'

/** Weights and volumes carry at most two decimals (DL §3.3). */
const HUNDREDTHS = 100

/** The longest service time, in minutes: 24 hours (BR-140), the most a service time field takes. */
export const MINUTES_IN_A_DAY = 1440

const isFilled = (text: string) => text !== ''

/**
 * What the server's `PlainText` trims from a text's ends: all that shows as nothing, such as the
 * direction mark a text copied from a Hebrew page may carry. The two symbols named by number show
 * as blank, though no Unicode property says so.
 */
const INVISIBLE =
  // eslint-disable-next-line no-control-regex -- Java counts these four as whitespace, and `\s` doesn't
  /[\s\u001c-\u001f\p{Z}\p{Cf}\p{Default_Ignorable_Code_Point}\u2800\u{1d159}]/u

/** Changes how the character before it is drawn, as U+FE0F makes U+2764 an emoji. */
const VARIATION_SELECTOR = /\p{Variation_Selector}/u

/**
 * A text without the invisible characters at its ends, as the server trims it. Variation selectors
 * right after the last visible character stay: which of them the server keeps depends on that
 * character and on the field.
 *
 * It looks at each character once. One regular expression for the end would try again from every
 * blank inside the text, which takes very long on a pasted run of them.
 */
function trimInvisible(text: string): string {
  const characters = [...text]
  const isVisible = (character: string) => !INVISIBLE.test(character)
  const start = characters.findIndex(isVisible)
  let end = characters.findLastIndex(isVisible) + 1
  while (end > 0 && end < characters.length && VARIATION_SELECTOR.test(characters[end])) {
    end += 1
  }
  return characters.slice(Math.max(start, 0), end).join('')
}

/**
 * A trimmed text's length as the server counts it: in code points, after NFC (ADR-106). So U+1F600,
 * which `length` counts as 2, counts once, as the server's `PlainText` counts it. Variation
 * selectors at the end are left out, since the server may trim them (see {@link trimInvisible}). So
 * the app never refuses what the server takes; a text that is too long only with a selector the
 * server keeps is the server's to refuse.
 */
const countCharacters = (text: string) =>
  [...text.normalize('NFC')].findLastIndex((character) => !VARIATION_SELECTOR.test(character)) + 1

/** An empty text means none: the request body leaves the field out. */
const noneWhenEmpty = (text: string) => (isFilled(text) ? text : undefined)

/**
 * A required text, trimmed of the invisible characters at its ends but for a variation selector
 * after the last visible one (see {@link trimInvisible}), of at most `maxLength` characters after
 * that. A text of invisible characters alone is empty.
 *
 * @param maxLength the most characters the server takes for this value, such as 100 for a name
 */
export function requiredText(maxLength: number) {
  return z
    .string()
    .overwrite(trimInvisible)
    .refine(isFilled, { ...refusal('REQUIRED'), abort: true })
    .refine((text) => countCharacters(text) <= maxLength, refusal('TEXT_TOO_LONG', { maxLength }))
}

/**
 * An optional text, trimmed of the invisible characters at its ends but for a variation selector
 * after the last visible one (see {@link trimInvisible}), of at most `maxLength` characters after
 * that. Empty means none, and leaves the field out of the request body.
 *
 * @param maxLength the most characters the server takes for this value, such as 500 for a note
 */
export function optionalText(maxLength: number) {
  return z
    .string()
    .overwrite(trimInvisible)
    .refine((text) => countCharacters(text) <= maxLength, refusal('TEXT_TOO_LONG', { maxLength }))
    .transform(noneWhenEmpty)
}

const DIRECTION_MARKS = /[\u061c\u200e\u200f\u202a-\u202e\u2066-\u2069]/g

/**
 * A text without the invisible direction marks that one copied from a right-to-left page may carry,
 * for a value that has no use for them, such as a phone or a plate: they fail its check, and nobody
 * could see them to correct it.
 */
export const withoutDirectionMarks = (text: string) => text.replaceAll(DIRECTION_MARKS, '')

/** A required choice from a select field: the chosen option's value. */
export const choice = z.string().refine(isFilled, refusal('REQUIRED'))

/** A calendar date, `YYYY-MM-DD`, as the date field gives it and the API takes it. */
export const localDate = z
  .string()
  .refine(isFilled, { ...refusal('REQUIRED'), abort: true })
  .refine(isLocalDate, refusal('WRONG_FORMAT'))

/**
 * A time of day on a 24-hour clock: `HH:mm` as the time field gives it, or `HH:mm:ss` as a record
 * read from the API may hold it until the user changes it.
 */
export const timeOfDay = z
  .string()
  .refine(isFilled, { ...refusal('REQUIRED'), abort: true })
  .refine(isLocalTime, refusal('WRONG_FORMAT'))

/** A time window's two ends, each `HH:mm` or `HH:mm:ss`. */
interface WindowEnds {
  readonly start: string
  readonly end: string
}

const SECONDS_PER_HOUR = 3600
const SECONDS_PER_MINUTE = 60

/** A checked time of day's seconds since midnight, with or without its seconds written. */
function secondsSinceMidnight(time: string): number {
  const [hours, minutes, seconds = '0'] = time.split(':')
  return Number(hours) * SECONDS_PER_HOUR + Number(minutes) * SECONDS_PER_MINUTE + Number(seconds)
}

// Compared as times, never as texts: `09:30:00` sorts after `09:30`, though it is the same time.
const endsAfterStart = ({ start, end }: WindowEnds) =>
  secondsSinceMidnight(end) > secondsSinceMidnight(start)

/**
 * A required time window: both ends, and the end after the start. When the end isn't after the
 * start, the refusal sits on the window itself, so the field shows it once for the pair.
 *
 * @param endsTooEarly the refusal of a window that doesn't end after it starts: the server's own code
 *   for this kind of window, so its text says what the two times are
 */
export function requiredWindow(endsTooEarly: SchemaCode) {
  return z.object({ start: timeOfDay, end: timeOfDay }).refine(
    // An end that is no time has its own refusal, and no order to check.
    (ends) => !isLocalTime(ends.start) || !isLocalTime(ends.end) || endsAfterStart(ends),
    refusal(endsTooEarly),
  )
}

/** A required delivery window (BR-35): see {@link requiredWindow}. */
export const timeWindow = requiredWindow('INVALID_TIME_WINDOW')

/**
 * An optional time window: both ends or neither, where neither is two empty texts and means none,
 * such as an order's "the customer's default", and leaves the window out of the request body.
 *
 * @param endsTooEarly the refusal of a window that doesn't end after it starts: the server's own code
 *   for this kind of window, so its text says what the two times are
 */
export function optionalWindow(endsTooEarly: SchemaCode) {
  return z
    .object({ start: z.string(), end: z.string() })
    .refine(({ start, end }) => isFilled(start) === isFilled(end), {
      ...refusal('INCOMPLETE_TIME_WINDOW'),
      abort: true,
    })
    .refine(({ start, end }) => !isFilled(start) || (isLocalTime(start) && isLocalTime(end)), {
      ...refusal('WRONG_FORMAT'),
      abort: true,
    })
    .refine((window) => !isFilled(window.start) || endsAfterStart(window), refusal(endsTooEarly))
    .transform((window) => (isFilled(window.start) ? window : undefined))
}

/**
 * An optional delivery window (BR-35), such as an order's: see {@link optionalWindow}. A customer's
 * default window has a code of its own (`registerCustomer.ts`).
 */
export const optionalTimeWindow = optionalWindow('INVALID_TIME_WINDOW')

/**
 * Rounds to two decimals and compares, because a float's hundredths may land beside a whole number,
 * by more the larger the value is: 131,115.48 times 100 is not 13,111,548.
 */
function hasAtMostTwoDecimals(value: number): boolean {
  return Math.round(value * HUNDREDTHS) / HUNDREDTHS === value
}

/** The most a weight in kilograms can be: six digits before the decimals (ADR-061). */
const MOST_KG = 999_999.99

/** The most a volume in litres can be: seven digits before the decimals (ADR-061). */
const MOST_LITRES = 9_999_999.99

/** A weight or volume: a positive number up to `most`, with at most two decimals (BR-50). */
function quantity(most: number) {
  return z
    .number()
    .refine((value) => value > 0, { ...refusal('NON_POSITIVE_QUANTITY'), abort: true })
    .refine((value) => value <= most, { ...refusal('QUANTITY_OUT_OF_RANGE'), abort: true })
    .refine(hasAtMostTwoDecimals, refusal('WRONG_FORMAT'))
}

/** A weight in kilograms. */
export const weightKg = quantity(MOST_KG)

/** A volume in litres. */
export const volumeLitres = quantity(MOST_LITRES)

/**
 * A whole number from `min` to `max`, both included, such as an order's priority, 1 to 5.
 *
 * @param min the smallest value allowed
 * @param max the largest value allowed
 */
export function wholeNumber(min: number, max: number) {
  return z
    .number()
    .refine(Number.isInteger, { ...refusal('NOT_A_WHOLE_NUMBER'), abort: true })
    .refine((value) => value >= min, { ...refusal('TOO_SMALL', { min }), abort: true })
    .refine((value) => value <= max, refusal('TOO_LARGE', { max }))
}

/**
 * A stop's service time in whole minutes: more than zero, and at most a day (BR-140). Its own code
 * says the limit, which the contract's general `TOO_LARGE` can't.
 */
export const serviceTimeMinutes = z
  .number()
  .refine(Number.isInteger, { ...refusal('NOT_A_WHOLE_NUMBER'), abort: true })
  .refine((value) => value > 0, refusal('TOO_SMALL', { min: 1 }))
  .refine((value) => value <= MINUTES_IN_A_DAY, refusal('SERVICE_TIME_TOO_LONG'))

/**
 * An optional number made from one of the blocks above, such as `optionalNumber(serviceTimeMinutes)`
 * for a service time the customer's default may stand in for. Empty means none, and leaves the
 * field out of the request body: the number field holds `null` once its box is emptied, and
 * `undefined` before anyone typed in it. A filled-in number goes through the block's own checks.
 *
 * @param block the number block whose checks a filled-in value must pass
 */
export function optionalNumber<TBlock extends z.ZodType<number, number>>(block: TBlock) {
  return block.nullish().transform((value) => value ?? undefined)
}

const isPhoneNumber = (text: string) => isValidPhoneNumber(text, PHONE_REGION)

/**
 * A required phone number, a local Israeli one or an international one, without invisible direction
 * marks anywhere (see {@link withoutDirectionMarks}), then trimmed by {@link trimInvisible}. A
 * number with a variation selector after its last digit, which that trimming keeps, is refused. The
 * server parses the number again and stores it as E.164 (FR-377).
 */
export const phoneNumber = z
  .string()
  .overwrite(withoutDirectionMarks)
  .overwrite(trimInvisible)
  .refine(isFilled, { ...refusal('REQUIRED'), abort: true })
  .refine(isPhoneNumber, refusal('INVALID_PHONE_NUMBER'))

/**
 * An optional phone number, trimmed as {@link phoneNumber} is. Empty means none, and leaves the
 * field out of the request body.
 */
export const optionalPhoneNumber = z
  .string()
  .overwrite(withoutDirectionMarks)
  .overwrite(trimInvisible)
  .refine((text) => !isFilled(text) || isPhoneNumber(text), refusal('INVALID_PHONE_NUMBER'))
  .transform(noneWhenEmpty)
