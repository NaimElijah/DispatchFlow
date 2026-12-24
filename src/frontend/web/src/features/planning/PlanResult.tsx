import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { LeftOutOfPlan } from './dropped/LeftOutOfPlan.tsx'
import type { PlanWorkspace } from './planQueries.ts'
import { ReadFailure } from './ReadFailure.tsx'
import { RouteCards } from './routeList/RouteCards.tsx'
import { PlanNumbers } from './summary/PlanNumbers.tsx'
import { RuleCheckCard } from './summary/RuleCheckCard.tsx'
import { usePlanDetails } from './usePlanDetails.ts'

/** A plan that holds a solve's result. */
export interface PlanResultProps {
  readonly plan: PlanWorkspace
  readonly date: DeliveryDate
}

/**
 * What a solve gave, in the panel beside the map: what the validator says of it, its figures, its
 * routes, and what it leaves out. The orders, the fleet register and the drivers are read here once
 * for all of them, so a read that fails says so once.
 */
export function PlanResult({ plan, date }: PlanResultProps) {
  const details = usePlanDetails(plan, date)
  return (
    <>
      {plan.ruleCheck !== undefined && <RuleCheckCard ruleCheck={plan.ruleCheck} />}
      <PlanNumbers plan={plan} />
      <ReadFailure error={details.error} onRetry={details.retry} />
      <RouteCards routes={plan.routes} date={date} details={details} />
      <LeftOutOfPlan plan={plan} date={date} details={details} />
    </>
  )
}
