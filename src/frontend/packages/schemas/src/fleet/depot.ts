import { z } from '../zod.ts'
import { optionalNumber, optionalWindow, requiredText } from '../fields.ts'
import { refusal } from '../refusals.ts'

/** The longest name a depot can have: the shared kernel's limit for a name (ADR-106). */
const NAME_LENGTH = 100

/** The ends of the WGS 84 ranges, in degrees either side of zero: the contract's `DepotLocation`. */
const COORDINATE_LIMITS = { latitude: 90, longitude: 180 } as const

/** Degrees from `-limit` to `limit`, both included. A value above it is refused with the limit. */
function degrees(limit: number) {
  return z
    .number()
    .refine((value) => value >= -limit, { ...refusal('TOO_SMALL', { min: -limit }), abort: true })
    .refine((value) => value <= limit, refusal('COORDINATE_TOO_LARGE', { limit }))
}

/**
 * A depot's location: both coordinates or neither, where neither means none and leaves it out of
 * the request body. With only one filled in, the empty one is what the dispatcher fills in next, so
 * the refusal sits there.
 */
const depotLocation = z
  .object({
    latitude: optionalNumber(degrees(COORDINATE_LIMITS.latitude)),
    longitude: optionalNumber(degrees(COORDINATE_LIMITS.longitude)),
  })
  .refine(({ latitude, longitude }) => latitude !== undefined || longitude === undefined, {
    ...refusal('INCOMPLETE_LOCATION'),
    path: ['latitude'],
  })
  .refine(({ latitude, longitude }) => longitude !== undefined || latitude === undefined, {
    ...refusal('INCOMPLETE_LOCATION'),
    path: ['longitude'],
  })
  .transform(({ latitude, longitude }) =>
    latitude === undefined || longitude === undefined ? undefined : { latitude, longitude },
  )

/** Opening hours, held as a time window's two ends and sent as the request names them (FR-129). */
const depotHours = optionalWindow('INVALID_DEPOT_HOURS').transform((window) =>
  window === undefined ? undefined : { opens: window.start, closes: window.end },
)

/**
 * The depot form, which adds a depot and changes one (FR-04, FR-129, FR-130): `addDepot`'s body,
 * and the parts of it that `changeDepot` and `changeDepotHours` take. Its keys are the requests',
 * so the field a refusal names is the form's field of that name (ADR-215). It checks only what
 * helps before sending; the server is the authority on every value.
 */
export const depotSchema = z.object({
  name: requiredText(NAME_LENGTH),
  location: depotLocation,
  hours: depotHours,
})

/** What the depot form holds while it is filled in. */
export type DepotFormValues = z.input<typeof depotSchema>

/** What the depot form submits: the depot as the requests take it. */
export type ParsedDepot = z.output<typeof depotSchema>
