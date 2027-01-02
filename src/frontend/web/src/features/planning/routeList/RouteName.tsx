import { routeColour } from '@dispatchflow/map-style'
import { VisuallyHidden } from '@mantine/core'
import type { CSSProperties } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import type { Route } from '../planQueries.ts'
import type { PlanDetails } from '../usePlanDetails.ts'
import classes from './RouteName.module.css'

/** The route to name, and where its vehicle's name comes from. */
export interface RouteNameProps {
  readonly route: Route
  readonly details: PlanDetails
}

/**
 * A route as its card, the map's legend and the bar above the map name it: its label, the number of
 * its index, on its colour, and then its vehicle's name (FR-148). The label is written on the
 * colour, so the colour never tells a route alone (FR-240, NFR-46). Its driver's name is on its
 * card alone: the label and the vehicle already say which route it is, and the map's legend has to
 * stay narrow.
 */
export function RouteName({ route: { index, vehicleId }, details }: RouteNameProps) {
  const { t } = useTranslation('planning')
  const vehicleName = details.vehicles.get(vehicleId)?.name
  return (
    <span className={classes.name}>
      <span
        className={classes.label}
        // A custom property set on the element, which the Content Security Policy allows (ADR-143).
        style={{ '--route-colour': routeColour(index) } as CSSProperties}
      >
        <Trans
          t={t}
          i18nKey="routes.number"
          values={{ index }}
          components={{ word: <VisuallyHidden component="span" /> }}
        />
      </span>{' '}
      {/* The label says which route it is, so a vehicle nobody knows takes few words. */}
      <bdi>
        {vehicleName ?? (details.registerIsRead ? t('routes.vehicleNotKnown') : t('loadingName'))}
      </bdi>
    </span>
  )
}
