import { ProblemMessage } from '../../components/ProblemMessage.tsx'
import { RequestError } from '../../lib/problems.ts'

/** A read of the planning screen that may have failed, and how to try it again. */
export interface ReadFailureProps {
  readonly error: Error | null
  readonly onRetry: () => void
}

/** Why a read of the planning screen failed, or nothing while it hasn't. */
export function ReadFailure({ error, onRetry }: ReadFailureProps) {
  return error instanceof RequestError ? (
    <ProblemMessage operation="read" failure={error.failure} onRetry={onRetry} />
  ) : null
}
