import { routeColour } from '@dispatchflow/map-style'
import { VisuallyHidden } from '@mantine/core'
import type { CSSProperties } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import type { Route } from '../planQueries.ts'
import type { PlanDetails } from '../usePlanDetails.ts'
import { VehicleName } from '../VehicleName.tsx'
import classes from './RouteName.module.css'

/** The route to name, and where its vehicle's name comes from. */
export interface RouteNameProps {
  readonly route: Route
  readonly details: PlanDetails
}

/**
 * A route as every part of the planning screen names it: its label, the number of its index, on its
 * colour, and then its vehicle's name (FR-148). The label is written on the colour, so the colour
 * never tells a route alone (FR-240, NFR-46). The driver's name joins it once drivers can be read
 * (#201).
 */
export function RouteName({ route: { index, vehicleId }, details }: RouteNameProps) {
  const { t } = useTranslation('planning')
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
      <VehicleName name={details.vehicles.get(vehicleId)?.name} isRead={details.registerIsRead} />
    </span>
  )
}
