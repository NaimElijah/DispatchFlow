import { z } from '../zod.ts'
import { choice, phoneNumber, requiredText, requiredWindow } from '../fields.ts'
import { refusal } from '../refusals.ts'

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

/**
 * {@link driverSchema}, which also refuses a default vehicle that isn't in use. The core stores any
 * vehicle, and a date's fill would then skip the driver (FR-189), so the form is what says so.
 *
 * @param vehiclesInUse the IDs of the vehicles in use, as the form offers them now
 */
export function driverSchemaFor(vehiclesInUse: ReadonlySet<string>) {
  return driverSchema.extend({
    defaultVehicleId: choice.refine(
      // An empty choice has its own refusal.
      (vehicleId) => vehicleId === '' || vehiclesInUse.has(vehicleId),
      refusal('VEHICLE_NOT_ACTIVE'),
    ),
  })
}

/** What the driver form holds while it is filled in. */
export type DriverFormValues = z.input<typeof driverSchema>

/** What the driver form submits: the driver as `registerDriver` takes them. */
export type ParsedDriver = z.output<typeof driverSchema>
