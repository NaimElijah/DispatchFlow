import { z } from './zod.ts'
import { choice, phoneNumber, requiredText, requiredWindow } from './fields.ts'

/** The longest name a driver can have: the shared kernel's limit for a name (ADR-106). */
const NAME_LENGTH = 100

/**
 * The driver form, which registers a driver and changes one (FR-06, FR-132, FR-189): the body of
 * `registerDriver`. `changeDriverDetails` takes the same body without `accountId`, which its path
 * names: a driver's account never changes. The keys are the requests', so the field a refusal names
 * is the form's field of that name (ADR-215). It checks only what helps before sending. The server
 * is the authority on every value (FR-377), and alone knows which accounts may have a driver.
 */
export const driverSchema = z.object({
  accountId: choice,
  name: requiredText(NAME_LENGTH),
  phone: phoneNumber,
  defaultShift: requiredWindow('INVALID_SHIFT'),
  defaultVehicleId: choice,
})

/** What the driver form holds while it is filled in. */
export type DriverFormValues = z.input<typeof driverSchema>

/** What the driver form submits: the driver as `registerDriver` takes them. */
export type ParsedDriver = z.output<typeof driverSchema>
