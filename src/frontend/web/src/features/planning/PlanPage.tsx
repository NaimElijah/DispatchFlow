import { formatLocalDate } from '@dispatchflow/formatters'
import { Group, Title } from '@mantine/core'
import { getRouteApi } from '@tanstack/react-router'
import type { ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { BaseMap } from '../../components/map/BaseMap.tsx'
import { usePageTitle } from '../../components/usePageTitle.ts'
import type { PlanDate } from './planDate.ts'
import { PlanDateControl } from './PlanDateControl.tsx'
import classes from './PlanPage.module.css'
import { PlanPanel } from './PlanPanel.tsx'

// Reached by its ID rather than by importing planRoute, which imports this file.
const planRouteApi = getRouteApi('/_shell/plans/$date')

/** The date's own element in the heading: a machine-readable `<time>`, isolated for direction. */
function PlanDateText({ date, children }: { date: PlanDate; children?: ReactNode }) {
  return (
    <bdi>
      <time dateTime={date}>{children}</time>
    </bdi>
  )
}

/**
 * One delivery date's plan: the planning screen. Its heading names the date, beside the control that
 * opens another; below them come the plan's solve and then the map, which fills the rest. #235 lays
 * them out side by side.
 */
export function PlanPage() {
  const { date } = planRouteApi.useParams()
  const { t } = useTranslation('planning')
  const shown = formatLocalDate(date)
  usePageTitle(t('title', { date: shown }))

  return (
    <div className={classes.page}>
      <Group justify="space-between" align="flex-end">
        <Title order={1}>
          <Trans
            t={t}
            i18nKey="heading"
            values={{ date: shown }}
            components={{ date: <PlanDateText date={date} /> }}
          />
        </Title>
        <PlanDateControl date={date} />
      </Group>
      {/* A new panel for each date, so nothing of one date's plan shows on another's. */}
      <PlanPanel key={date} date={date} />
      <div className={classes.mapArea}>
        <BaseMap />
      </div>
    </div>
  )
}
