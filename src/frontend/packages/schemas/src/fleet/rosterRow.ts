import { z } from '../zod.ts'
import { requiredWindow } from '../fields.ts'
import { refusal } from '../refusals.ts'

/** What a roster row's vehicle holds for "no vehicle", which no vehicle's ID can be. */
export const NO_VEHICLE = 'NO_VEHICLE'

/** The form that puts a driver on a date: their shift alone, since only a rostered driver gets a vehicle. */
export const addShiftSchema = z.object({ shift: requiredWindow('INVALID_SHIFT') })

/** What the form that puts a driver on a date holds while it is filled in. */
export type AddShiftFormValues = z.input<typeof addShiftSchema>

/** What decides which vehicles a roster row may take, by ID, from the screen's current lists. */
export interface RowVehicles {
  /** The one the driver has on the date, which the row may keep whatever became of it. */
  readonly own: string | undefined
  /** Those the date's other drivers have. */
  readonly takenByOthers: ReadonlySet<string>
  readonly inUse: ReadonlySet<string>
}

/**
 * One driver's row of a date's roster (FR-54, FR-190): their shift and their vehicle. The vehicle is
 * an ID, {@link NO_VEHICLE}, or an empty text while nobody has chosen yet, which is no refusal: a
 * fill may still choose. It refuses a vehicle that another driver took, or that went out of use,
 * since the row offered it. The server is the authority on both.
 *
 * Its keys are the row's, not one request's body: a row is saved in up to three requests.
 */
export function rosterRowSchemaFor({ own, takenByOthers, inUse }: RowVehicles) {
  const isAlwaysAllowed = (vehicleId: string) =>
    vehicleId === '' || vehicleId === NO_VEHICLE || vehicleId === own
  return addShiftSchema.extend({
    vehicleId: z
      .string()
      .refine((vehicleId) => isAlwaysAllowed(vehicleId) || !takenByOthers.has(vehicleId), {
        ...refusal('VEHICLE_ALREADY_ASSIGNED'),
        abort: true,
      })
      .refine(
        (vehicleId) => isAlwaysAllowed(vehicleId) || inUse.has(vehicleId),
        refusal('VEHICLE_NOT_ACTIVE'),
      ),
  })
}

/** What a roster row holds while it is edited. */
export type RosterRowFormValues = z.input<ReturnType<typeof rosterRowSchemaFor>>
