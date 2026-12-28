import { z } from './zod.ts'
import { choice, DIRECTION_MARKS, requiredText, volumeLitres, weightKg } from './fields.ts'
import { refusal } from './refusals.ts'

/** The longest name a vehicle can have: the shared kernel's limit for a name (ADR-106). */
const NAME_LENGTH = 100

/** What a plate leaves out when it is compared: `12-345-67` and `1234567` are one plate (ADR-103). */
const SEPARATORS = /[ -]/g

const PLATE = /^[A-Za-z0-9]{1,10}$/

/**
 * A licence plate as typed, trimmed: 1 to 10 Latin letters or digits, spaces and hyphens aside
 * (ADR-103). It keeps them, for the field to show the plate as typed; the server drops them. It
 * leaves out the invisible direction marks a plate copied from a Hebrew document may carry, which
 * the server refuses and nobody could see to correct.
 */
const plate = z
  .string()
  .overwrite((text) => text.replaceAll(DIRECTION_MARKS, ''))
  .trim()
  .refine((text) => text !== '', { ...refusal('REQUIRED'), abort: true })
  .refine((text) => PLATE.test(text.replaceAll(SEPARATORS, '')), refusal('INVALID_PLATE'))

/**
 * The vehicle form, which adds a vehicle and changes one (FR-05, FR-131): the body of `addVehicle`
 * and of `changeVehicle`. Its keys are the requests', so the field a refusal names is the form's
 * field of that name (ADR-215). It checks only what helps before sending. The server is the
 * authority on every value, and alone knows a name or plate another vehicle has, the vehicle limit
 * and which depots are in use.
 */
export const vehicleSchema = z.object({
  name: requiredText(NAME_LENGTH),
  plate,
  capacityKg: weightKg,
  capacityLitres: volumeLitres,
  startDepotId: choice,
  endDepotId: choice,
})

/** What the vehicle form holds while it is filled in. */
export type VehicleFormValues = z.input<typeof vehicleSchema>

/** What the vehicle form submits: the vehicle as the requests take it. */
export type ParsedVehicle = z.output<typeof vehicleSchema>
