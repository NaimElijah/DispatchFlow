import { Alert, Loader } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { OpenPlan } from './OpenPlan.tsx'
import classes from './PlanningScreen.module.css'
import { usePlanOnDate } from './planQueries.ts'
import { PlanResult } from './PlanResult.tsx'
import { ReadFailure } from './ReadFailure.tsx'
import { ChosenRoute } from './routeList/ChosenRoute.tsx'
import { RequestSolve } from './solve/RequestSolve.tsx'
import { RunningSolve } from './solve/RunningSolve.tsx'
import { SolveOutcome } from './solve/SolveOutcome.tsx'
import { useFollowedSolve } from './solve/useFollowedSolve.ts'
import { holdsAResult } from './solvedPlan.ts'
import { PlanHeading } from './summary/PlanHeading.tsx'
import { useKeptFocus } from './useKeptFocus.ts'

/**
 * The parts of the planning screen that act on a date's plan, as three areas of its grid: the
 * heading, the bar above the map with the chosen route's name and the solve button, and the panel
 * beside the map. The date's one plan that isn't cancelled (BR-34) decides what they hold:
 *
 * - no plan: the offer to open one (FR-15);
 * - draft or ready: the button that requests a solve (FR-15);
 * - solving: how far the solve is, in place of the plan's figures (FR-142, FR-222);
 * - once solved: what the solve gave;
 * - after a solve the screen followed ends: that the plan is ready, or why it failed (FR-65).
 */
export function PlanOnDate({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('planning')
  const { plans, plan: listed } = usePlanOnDate(date)
  const {
    planRead,
    progress,
    lastEnd,
    planChanged,
    follow,
    hidePlanChangedNotice,
    readChangedPlan,
  } = useFollowedSolve(listed?.planId)
  const barFocus = useKeptFocus<HTMLElement>()
  const panelFocus = useKeptFocus<HTMLElement>()

  const { plan, etag } = planRead.data ?? {}
  const status = plan?.status.kind
  const running = status === 'SOLVING' ? progress.data : undefined
  const canBeSolved = status === 'DRAFT' || status === 'READY'
  const hasNoPlan = (plans.isSuccess && listed === undefined) || status === 'CANCELLED'

  return (
    <>
      <div className={classes.heading}>
        <PlanHeading date={date} status={status} solvePhase={running?.phase.kind} />
      </div>
      <div className={classes.bar}>
        <ChosenRoute date={date} />
        <section
          {...barFocus}
          tabIndex={-1}
          aria-label={t('solve.title')}
          className={classes.solve}
        >
          {plan !== undefined && etag !== undefined && canBeSolved && (
            <RequestSolve
              key={plan.planId}
              planId={plan.planId}
              etag={etag}
              isSolved={holdsAResult(plan)}
              onSubmitted={hidePlanChangedNotice}
              onRequested={follow}
              onPlanChanged={readChangedPlan}
              onPlanOutdated={() => void planRead.refetch()}
            />
          )}
        </section>
      </div>
      <section {...panelFocus} tabIndex={-1} aria-label={t('details')} className={classes.panel}>
        <div className={classes.panelContent}>
          {(plans.isPending || (listed !== undefined && planRead.isPending)) && (
            <Loader size="sm" aria-label={t('loading')} />
          )}
          {listed === undefined && (
            <ReadFailure error={plans.error} onRetry={() => void plans.refetch()} />
          )}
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
          {hasNoPlan && <OpenPlan date={date} />}
          {running !== undefined && (
            <RunningSolve progress={running} answeredAtMs={progress.dataUpdatedAt} />
          )}
          {plan !== undefined && etag !== undefined && holdsAResult(plan) && (
            // A new one for each version of the plan, so the orders are read again with it: a solve
            // may take in one that was placed since they were last read.
            <PlanResult key={etag} plan={plan} planVersion={etag} date={date} />
          )}
        </div>
      </section>
    </>
  )
}
