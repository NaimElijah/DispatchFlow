import { wholeNumber } from './fields.ts'
import { z } from './zod.ts'

/**
 * How long a solve's search may run, in whole seconds: the range the contract's
 * `RequestSolveRequest` takes (NFR-06), and the limit a form opens with (FR-19).
 */
export const SOLVE_LIMIT_SECONDS = { min: 5, max: 60, default: 45 } as const

/** The form that requests a plan's solve. */
export const requestSolveSchema = z.object({
  limitSeconds: wholeNumber(SOLVE_LIMIT_SECONDS.min, SOLVE_LIMIT_SECONDS.max),
})
