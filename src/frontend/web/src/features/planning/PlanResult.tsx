import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { LeftOutOfPlan } from './dropped/LeftOutOfPlan.tsx'
import { RoutesNotDrawn } from './map/routeLines/RoutesNotDrawn.tsx'
import type { PlanWorkspace } from './planQueries.ts'
import { ReadFailure } from './ReadFailure.tsx'
import { RouteCards } from './routeList/RouteCards.tsx'
import { PlanNumbers } from './summary/PlanNumbers.tsx'
import { RuleCheckCard } from './summary/RuleCheckCard.tsx'
import { usePlanDetails } from './usePlanDetails.ts'

/** The plan whose solve's result is shown, with its version and date. */
export interface PlanResultProps {
  readonly plan: PlanWorkspace
  /** The `ETag` the plan was read with. */
  readonly planVersion: string
  readonly date: DeliveryDate
}

/**
 * What a solve gave, in the panel beside the map: what the validator says of it, its figures, its
 * routes, and what it leaves out. The orders, the fleet register and the drivers are read here once
 * for the parts that need them, so a read that fails says so once; the routes' shapes, which the
 * map draws, have a message of their own.
 */
export function PlanResult({ plan, planVersion, date }: PlanResultProps) {
  const { t } = useTranslation('planning')
  const details = usePlanDetails(plan, date)
  return (
    <>
      {plan.ruleCheck !== undefined && <RuleCheckCard ruleCheck={plan.ruleCheck} />}
      <PlanNumbers plan={plan} />
      <ReadFailure
        error={details.error}
        headline={details.ordersAreMissing ? t('map.noStopsShown') : undefined}
        onRetry={details.retryFailedReads}
      />
      <RoutesNotDrawn routes={plan.routes} planVersion={planVersion} />
      <RouteCards routes={plan.routes} date={date} details={details} />
      <LeftOutOfPlan plan={plan} date={date} details={details} />
    </>
  )
}
