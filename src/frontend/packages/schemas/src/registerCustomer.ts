import { z } from './zod.ts'
import {
  optionalNumber,
  optionalText,
  optionalWindow,
  phoneNumber,
  requiredText,
  serviceTimeMinutes,
} from './fields.ts'
import { refusal } from './refusals.ts'

/** The longest name a customer can have: the shared kernel's limit for a name (ADR-106). */
const NAME_LENGTH = 100

/** The longest address as typed: the shared kernel's limit for an address (ADR-106). */
const ADDRESS_LENGTH = 200

/** The longest standing note for drivers: the shared kernel's limit for a note (ADR-106). */
const NOTE_LENGTH = 500

/**
 * A customer's default window and service time as the form holds them. A service time needs a
 * window, because the customer's defaults carry one (`OrderDefaults`): alone, it has nowhere to go,
 * so it is refused on the window, which is what the dispatcher fills in next. With no window the
 * defaults are left out, and the customer takes the company's (FR-125, ADR-104).
 */
const customerDefaults = z
  .object({
    window: optionalWindow('INVALID_DAILY_WINDOW'),
    serviceTimeMinutes: optionalNumber(serviceTimeMinutes),
  })
  .refine(
    ({ window, serviceTimeMinutes: minutes }) => minutes === undefined || window !== undefined,
    { ...refusal('SERVICE_TIME_NEEDS_WINDOW'), path: ['window'] },
  )
  .transform(({ window, serviceTimeMinutes: minutes }) =>
    window === undefined ? undefined : { window, serviceTimeMinutes: minutes },
  )

/**
 * The customer form, which registers a customer (FR-08, FR-59, FR-125): `registerCustomer`'s body.
 * Its keys are the request's, so the field a refusal names, by a 400's pointer or a rule's `field`,
 * is the form's field of that name (ADR-215). It checks only what helps before sending: what is
 * required, the lengths, the phone, the window's two ends and their order, and a service time only
 * with a window. The server is the authority on every value.
 */
export const registerCustomerSchema = z.object({
  name: requiredText(NAME_LENGTH),
  phone: phoneNumber,
  address: requiredText(ADDRESS_LENGTH),
  note: optionalText(NOTE_LENGTH),
  defaults: customerDefaults,
})

/** What the customer form holds while it is filled in. */
export type RegisterCustomerFormValues = z.input<typeof registerCustomerSchema>
