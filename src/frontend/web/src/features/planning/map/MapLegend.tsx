import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { PlanWorkspace } from '../planQueries.ts'
import { RouteName } from '../routeList/RouteName.tsx'
import { usePlanDetails } from '../usePlanDetails.ts'
import { DepotIcon } from './DepotIcon.tsx'
import classes from './MapLegend.module.css'
import { depotsOf, placesOf } from './mapPoints.ts'

/** The solved plan the map shows. */
export interface MapLegendProps {
  readonly plan: PlanWorkspace
  readonly date: DeliveryDate
}

/**
 * What each sign on the map means: the routes that drive, the depots, and the dropped orders that have
 * a place to show at (FR-149, FR-240). It names the routes before anything draws their lines, in the
 * colours of their cards; of the depots and the dropped orders, only what the map shows.
 */
export function MapLegend({ plan, date }: MapLegendProps) {
  const { t } = useTranslation('planning')
  const details = usePlanDetails(plan, date)
  const driven = plan.routes.filter(({ stops }) => stops.length > 0)
  const hasDepots = depotsOf(plan, details).length > 0
  const hasDroppedOrders = placesOf(plan.dropped, details.orders).length > 0
  if (driven.length === 0 && !hasDepots && !hasDroppedOrders) {
    return null
  }
  return (
    <ul aria-label={t('map.legend')} className={classes.legend}>
      {driven.map((route) => (
        <li key={route.routeId}>
          <RouteName route={route} details={details} />
        </li>
      ))}
      {hasDepots && (
        <li className={classes.sign}>
          <DepotIcon />
          {t('map.depot')}
        </li>
      )}
      {hasDroppedOrders && (
        <li className={classes.sign}>
          <span aria-hidden className={classes.dropped}>
            ×
          </span>
          {t('map.dropped')}
        </li>
      )}
    </ul>
  )
}
