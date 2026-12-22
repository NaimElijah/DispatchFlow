import { Alert, Loader, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import type { Tone } from '../../../components/tone.ts'
import { OpenPlan } from '../OpenPlan.tsx'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { PlanStatusKind } from '../planQueries.ts'
import { ReadFailure } from '../ReadFailure.tsx'
import { RunningSolve } from './RunningSolve.tsx'
import { SolveForm } from './SolveForm.tsx'
import { SolveOutcome } from './SolveOutcome.tsx'
import { useFollowedSolve } from './useFollowedSolve.ts'

/** What each state's badge says by its colour. */
const STATUS_TONES = {
  DRAFT: 'plain',
  SOLVING: 'warning',
  READY: 'good',
  PUBLISHED: 'good',
  COMPLETED: 'good',
  CANCELLED: 'plain',
  ABANDONED: 'plain',
} as const satisfies Record<PlanStatusKind, Tone>

/** The plan whose solves the controls request and follow. */
export interface SolveControlsProps {
  readonly planId: string
  readonly date: DeliveryDate
}

/**
 * A plan's state and its solve: the form that requests one while the plan is draft or ready, its
 * progress while it runs, and how the last one ended (FR-16, FR-65, FR-142, FR-222, FR-225). The
 * plan's own state, as the core last gave it, decides what shows.
 */
export function SolveControls({ planId, date }: SolveControlsProps) {
  const { t } = useTranslation('planning')
  const { planRead, progress, lastEnd, planChanged, follow, forgetChange, readChangedPlan } =
    useFollowedSolve(planId)
  const status = planRead.data?.plan.status
  const solving = status?.kind === 'SOLVING'
  const canBeSolved = status?.kind === 'DRAFT' || status?.kind === 'READY'

  return (
    <>
      <ReadFailure
        error={planRead.error ?? progress.error}
        onRetry={() => {
          for (const failed of [planRead, progress].filter(({ error }) => error !== null)) {
            void failed.refetch()
          }
        }}
      />
      {planChanged && (
        <Alert color="yellow" title={t('solve.planChanged.text')}>
          {t('solve.planChanged.nextStep')}
        </Alert>
      )}
      {lastEnd !== undefined && <SolveOutcome phase={lastEnd} />}
      {planRead.isPending && <Loader size="sm" aria-label={t('loading')} />}
      {/* One live region that is always there, so each change of state or phase is announced. */}
      <div role="status">
        {status !== undefined && (
          <StatusBadge tone={STATUS_TONES[status.kind]}>
            {t('planStatus', { status: t(`status.${status.kind}`) })}
          </StatusBadge>
        )}
        {solving && progress.data !== undefined && (
          <Text size="sm">{t(`solve.phase.${progress.data.phase.kind}`)}</Text>
        )}
      </div>
      {solving && progress.data !== undefined && (
        <RunningSolve progress={progress.data} answeredAtMs={progress.dataUpdatedAt} />
      )}
      {planRead.data !== undefined && canBeSolved && (
        <SolveForm
          planId={planId}
          etag={planRead.data.etag}
          onSubmitted={forgetChange}
          onRequested={follow}
          onPlanChanged={readChangedPlan}
          onPlanOutdated={() => void planRead.refetch()}
        />
      )}
      {status?.kind === 'CANCELLED' && <OpenPlan date={date} />}
    </>
  )
}
