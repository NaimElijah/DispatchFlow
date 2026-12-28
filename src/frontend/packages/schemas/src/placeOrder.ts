import { z } from './zod.ts'
import {
  choice,
  localDate,
  optionalNumber,
  optionalPhoneNumber,
  optionalText,
  optionalTimeWindow,
  serviceTimeMinutes,
  volumeLitres,
  weightKg,
  wholeNumber,
} from './fields.ts'

/**
 * The longest reference, recipient's name, floor, apartment or entrance code: the shared kernel's
 * limit for a short text, which the core holds each of them to (ADR-106).
 */
const SHORT_TEXT_LENGTH = 100

/** The longest delivery note for the driver: the shared kernel's limit for a note (ADR-106). */
const NOTE_LENGTH = 500

/** An order's priority runs from the most important, 1, to the least, 5 (BR-53). */
export const PRIORITY = { min: 1, max: 5, byDefault: 3 } as const

/**
 * The order form, which places an order (FR-09): `placeOrder`'s body. Its keys are the request's, so
 * the field a refusal names, by a 400's pointer or a rule's `field`, is the form's field of that name
 * (ADR-215).
 *
 * It checks only what helps before sending: a customer chosen, a date, the window's two ends or
 * neither and their order, a positive weight and volume with at most two decimals and no larger than
 * the server keeps (ADR-061), a service time of 1 minute to a day, a priority of 1 to 5, the texts'
 * lengths and the recipient's phone. A window or service time left empty takes the customer's default
 * (BR-49, BR-124). The server is the authority on the rest: a date in the past or more than a year
 * ahead, a full date, a reference already used that day, an hour the clock skips, and a customer with
 * no service time to stand in.
 */
export const placeOrderSchema = z.object({
  customerId: choice,
  date: localDate,
  window: optionalTimeWindow,
  weight: weightKg,
  volume: volumeLitres,
  serviceTimeMinutes: optionalNumber(serviceTimeMinutes),
  priority: wholeNumber(PRIORITY.min, PRIORITY.max),
  reference: optionalText(SHORT_TEXT_LENGTH),
  note: optionalText(NOTE_LENGTH),
  recipientName: optionalText(SHORT_TEXT_LENGTH),
  recipientPhone: optionalPhoneNumber,
  floor: optionalText(SHORT_TEXT_LENGTH),
  apartment: optionalText(SHORT_TEXT_LENGTH),
  entranceCode: optionalText(SHORT_TEXT_LENGTH),
})

/** What the order form holds while it is filled in. */
export type PlaceOrderFormValues = z.input<typeof placeOrderSchema>
