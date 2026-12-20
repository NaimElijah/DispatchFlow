import { Alert, Loader, Text } from '@mantine/core'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { OpenPlan } from '../OpenPlan.tsx'
import type { PlanDate } from '../planDate.ts'
import { hasEnded, usePlan, useSolveProgress } from '../planQueries.ts'
import { ReadFailure } from '../ReadFailure.tsx'
import { RunningSolve } from './RunningSolve.tsx'
import { SolveForm } from './SolveForm.tsx'
import { SolveOutcome } from './SolveOutcome.tsx'

/** The plan whose solves the controls request and follow. */
export interface SolveControlsProps {
  readonly planId: string
  readonly date: PlanDate
  /** Called when a step takes away the control the user just pressed, for the panel to take focus. */
  readonly onMoved: () => void
}

/**
 * A plan's state and its solve: the form that requests one while the plan is draft or ready, its
 * progress while it runs, and how the last one ended (FR-16, FR-65, FR-142, FR-222, FR-225).
 *
 * The plan's own state, as the core last gave it, decides what shows. The screen also remembers the
 * last solve it followed, because the plan doesn't keep why its last solve failed: that reason shows
 * until the next solve, or until the page is left.
 */
export function SolveControls({ planId, date, onMoved }: SolveControlsProps) {
  const { t } = useTranslation('planning')
  const [followedJobId, setFollowedJobId] = useState<string>()
  const [planChanged, setPlanChanged] = useState(false)
  const progress = useSolveProgress(followedJobId)
  const endedJobId = progress.data && hasEnded(progress.data) ? progress.data.jobId : undefined
  const read = usePlan(planId, endedJobId)
  const status = read.data?.plan.status

  // A solve this screen didn't request: it was running when the page opened, or another dispatcher
  // requested it since.
  if (status?.kind === 'SOLVING' && status.jobId !== followedJobId) {
    setFollowedJobId(status.jobId)
  }

  const solving = status?.kind === 'SOLVING'
  const canBeSolved = status?.kind === 'DRAFT' || status?.kind === 'READY'
  return (
    <>
      <ReadFailure
        error={read.error ?? progress.error}
        onRetry={() => void (read.error === null ? progress : read).refetch()}
      />
      {planChanged && (
        <Alert color="yellow" title={t('solve.planChanged.text')}>
          {t('solve.planChanged.nextStep')}
        </Alert>
      )}
      {canBeSolved && progress.data !== undefined && <SolveOutcome phase={progress.data.phase} />}
      {read.isPending && <Loader size="sm" aria-label={t('loading')} />}
      {/* One live region that is always there, so each change of state or phase is announced. */}
      <div role="status">
        {status !== undefined && (
          <Text fw={500}>{t('planStatus', { status: t(`status.${status.kind}`) })}</Text>
        )}
        {solving && progress.data !== undefined && (
          <Text size="sm">{t(`solve.phase.${progress.data.phase.kind}`)}</Text>
        )}
      </div>
      {solving && progress.data !== undefined && (
        <RunningSolve progress={progress.data} answeredAtMs={progress.dataUpdatedAt} />
      )}
      {read.data !== undefined && canBeSolved && (
        <SolveForm
          planId={planId}
          etag={read.data.etag}
          onSubmitted={() => setPlanChanged(false)}
          onRequested={(jobId) => {
            setFollowedJobId(jobId)
            onMoved()
          }}
          onPlanChanged={() => {
            setPlanChanged(true)
            onMoved()
          }}
          onPlanOutdated={() => void read.refetch()}
        />
      )}
      {status?.kind === 'CANCELLED' && <OpenPlan date={date} onOpened={onMoved} />}
    </>
  )
}
