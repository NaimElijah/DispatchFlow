import { formatLocalDate } from '@dispatchflow/formatters'
import { getRouteApi } from '@tanstack/react-router'
import type { ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { BaseMap } from '../../components/map/BaseMap.tsx'
import { PageHeader } from '../../components/PageHeader.tsx'
import { usePageTitle } from '../../components/usePageTitle.ts'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import classes from './PlanPage.module.css'
import { PlanPanel } from './PlanPanel.tsx'

// Reached by its ID rather than by importing planRoute, which imports this file.
const planRouteApi = getRouteApi('/_shell/plans/$date')

/** The date's own element in the heading: a machine-readable `<time>`, isolated for direction. */
function DeliveryDateText({ date, children }: { date: DeliveryDate; children?: ReactNode }) {
  return (
    <bdi>
      <time dateTime={date}>{children}</time>
    </bdi>
  )
}

/**
 * One delivery date's plan: the planning screen. Its heading names the date, which the top bar
 * changes; below it come the plan's solve, what the plan leaves out, and then the map, which fills
 * the rest. #235 lays them out side by side.
 */
export function PlanPage() {
  const { date } = planRouteApi.useParams()
  const { t } = useTranslation('planning')
  const shown = formatLocalDate(date)
  usePageTitle(t('title', { date: shown }))

  return (
    <div className={classes.page}>
      <PageHeader
        title={
          <Trans
            t={t}
            i18nKey="heading"
            values={{ date: shown }}
            components={{ date: <DeliveryDateText date={date} /> }}
          />
        }
      />
      {/* A new panel for each date, so nothing of one date's plan shows on another's. */}
      <PlanPanel key={date} date={date} />
      <div className={classes.mapArea}>
        <BaseMap />
      </div>
    </div>
  )
}
