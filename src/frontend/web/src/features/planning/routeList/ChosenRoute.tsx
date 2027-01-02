import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { PlanWorkspace } from '../planQueries.ts'
import { selectionIn, usePlanSelection } from '../selectionStore.ts'
import { useSolvedPlan } from '../solvedPlan.ts'
import { usePlanDetails } from '../usePlanDetails.ts'
import classes from './ChosenRoute.module.css'
import { RouteName } from './RouteName.tsx'

/**
 * Names the chosen route above the map, or says that one can be chosen. Nothing while the plan
 * holds no result or has no route.
 */
export function ChosenRoute({ date }: { readonly date: DeliveryDate }) {
  const solved = useSolvedPlan(date)
  return solved !== undefined && solved.plan.routes.length > 0 ? (
    <NameOrHint plan={solved.plan} date={date} />
  ) : null
}

function NameOrHint({ plan, date }: { readonly plan: PlanWorkspace; readonly date: DeliveryDate }) {
  const { t } = useTranslation('planning')
  const details = usePlanDetails(plan, date)
  const { route } = selectionIn(plan.routes, usePlanSelection())
  return (
    <p className={classes.chosen}>
      {route === undefined ? (
        t('routes.choose')
      ) : (
        <>
          {t('routes.selected')} <RouteName route={route} details={details} />
        </>
      )}
    </p>
  )
}
