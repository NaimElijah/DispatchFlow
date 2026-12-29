import { ProblemMessage, type ProblemMessageProps } from '../../components/ProblemMessage.tsx'
import { RequestError } from '../../lib/problems.ts'

/** A read of the planning screen that may have failed, and how to try it again. */
export interface ReadFailureProps extends Pick<ProblemMessageProps, 'headline' | 'words'> {
  readonly error: Error | null
  readonly onRetry: () => void
}

/** Why a read of the planning screen failed, or nothing while it hasn't. */
export function ReadFailure({ error, headline, words, onRetry }: ReadFailureProps) {
  return error instanceof RequestError ? (
    <ProblemMessage
      operation="read"
      failure={error.failure}
      headline={headline}
      words={words}
      onRetry={onRetry}
    />
  ) : null
}
