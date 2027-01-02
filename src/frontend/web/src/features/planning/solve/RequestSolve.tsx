import { Button, Loader } from '@mantine/core'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError } from '../../../lib/problems.ts'
import { useRequestSolve } from '../planQueries.ts'

/** The plan to solve, and what the screen does as its solve is requested. */
export interface RequestSolveProps {
  readonly planId: string
  /** The version the plan was read at, which the request sends as its `If-Match`. */
  readonly etag: string
  /** Whether the plan holds a solve's result, which another solve replaces. */
  readonly isSolved: boolean
  /** Called as a request is sent: what the screen says of the last one is then out of date. */
  readonly onSubmitted: () => void
  /** Called with the solve job's ID once the solve is queued. */
  readonly onRequested: (jobId: string) => void
  /** Called when the request was refused because the plan had changed, for the screen to read it. */
  readonly onPlanChanged: () => void
  /** Called when the plan may not be as it was read, for the screen to read it again. */
  readonly onPlanOutdated: () => void
}

/**
 * The button that requests a solve of a draft or ready plan (FR-15). It sends no limit, so the
 * search takes the planning settings' default (FR-19). The core decides whether the plan can be
 * solved now. A request that fails shows why here, and that message takes the focus.
 *
 * One failure shows no message here. A plan that changed since it was read (412) is read again by
 * itself, for the dispatcher to decide again (ADR-057). So that refusal offers no reload, as a
 * form's would: there is nothing of the user's to lose.
 */
export function RequestSolve({
  planId,
  etag,
  isSolved,
  onSubmitted,
  onRequested,
  onPlanChanged,
  onPlanOutdated,
}: RequestSolveProps) {
  const { t } = useTranslation('planning')
  const solve = useRequestSolve(planId, onRequested)
  const failure = solve.error instanceof RequestError ? solve.error.failure : undefined
  const message = useRef<HTMLDivElement>(null)
  const isSending = useRef(false)

  useEffect(() => {
    if (failure !== undefined) {
      message.current?.focus()
    }
  }, [failure])

  const requestSolve = async () => {
    // TanStack Query reports the first press as pending a moment later, so a second one with no
    // pause between them would be sent too, and refused.
    if (isSending.current) {
      return
    }
    isSending.current = true
    onSubmitted()
    try {
      // Awaited, not `mutate`'s callbacks: those are dropped once this button is gone, as when the
      // plan is read as solving before the answer comes.
      await solve.mutateAsync({ body: {}, etag })
    } catch (error) {
      if (error instanceof RequestError && error.failure.kind === 'stale') {
        solve.reset()
        onPlanChanged()
      } else {
        // A refusal can mean the plan moved on, and a lost answer that the solve is stored.
        onPlanOutdated()
      }
      // The message shows a failed call; anything else is a bug, and fails loudly.
      if (!(error instanceof RequestError)) {
        throw error
      }
    } finally {
      isSending.current = false
    }
  }

  return (
    <>
      {failure !== undefined && (
        <ProblemMessage
          ref={message}
          operation="write"
          failure={failure}
          items={failure.kind === 'refused' ? failure.problem.errors : undefined}
          onRetry={() => void requestSolve()}
          onReload={() => {
            solve.reset()
            onPlanOutdated()
          }}
        />
      )}
      <Button
        variant={isSolved ? 'default' : 'filled'}
        onClick={() => void requestSolve()}
        aria-busy={solve.isPending}
        leftSection={
          solve.isPending ? <Loader size="xs" color={isSolved ? 'brand' : 'white'} /> : undefined
        }
      >
        {isSolved ? t('solve.submitAgain') : t('solve.submit')}
      </Button>
    </>
  )
}
