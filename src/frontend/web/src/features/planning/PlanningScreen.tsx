import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { PlanMap } from './map/PlanMap.tsx'
import classes from './PlanningScreen.module.css'
import { PlanOnDate } from './PlanOnDate.tsx'
import { StopTable } from './routeList/StopTable.tsx'
import { useKeptFocus } from './useKeptFocus.ts'

/** The date to plan, and what draws its routes. */
export interface PlanningScreenProps {
  readonly date: DeliveryDate
  /**
   * What draws the plan's routes and stops, inside the map. It reads the plan and the selection for
   * itself, through `useSolvedPlan` and `usePlanSelection`. While it is left out the map shows none.
   */
  readonly routeLines?: ReactNode
}

/**
 * The planning screen (FR-24, FR-148 to FR-150): the plan's figures and lists in a panel at the start
 * side, the map in the main area, and the chosen route's stops under it. The parts share one selection.
 *
 * They are written in the order a keyboard goes through them: the heading and the solve button, the
 * routes and the dropped orders, the map, then the stop table. The grid only places them (WCAG 2.4.3).
 */
export function PlanningScreen({ date, routeLines }: PlanningScreenProps) {
  const { t } = useTranslation('planning')
  const stopsFocus = useKeptFocus<HTMLDivElement>()
  return (
    <div className={classes.screen}>
      {/* A new one for each date, so nothing of one date's plan shows on another's. */}
      <PlanOnDate key={date} date={date} />
      <div className={classes.map}>
        <PlanMap date={date} routeLines={routeLines} />
      </div>
      <div
        {...stopsFocus}
        role="group"
        tabIndex={-1}
        aria-label={t('stops.ofChosenRoute')}
        className={classes.stops}
      >
        <StopTable date={date} />
      </div>
    </div>
  )
}
