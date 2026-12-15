import { formatLocalDate } from '@dispatchflow/formatters'
import { Title } from '@mantine/core'
import { getRouteApi } from '@tanstack/react-router'
import type { ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { BaseMap } from '../../components/map/BaseMap.tsx'
import { usePageTitle } from '../../components/usePageTitle.ts'
import type { PlanDate } from './planDate.ts'
import classes from './PlanPage.module.css'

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
 * One delivery date's plan. Its heading names the date; below it, the map fills the rest of the
 * screen, and later shares it with the planning screen (#225).
 */
export function PlanPage() {
  const { date } = planRouteApi.useParams()
  const { t } = useTranslation('planning')
  const shown = formatLocalDate(date)
  usePageTitle(t('title', { date: shown }))

  return (
    <div className={classes.page}>
      <Title order={1}>
        <Trans
          t={t}
          i18nKey="heading"
          values={{ date: shown }}
          components={{ date: <PlanDateText date={date} /> }}
        />
      </Title>
      <div className={classes.mapArea}>
        <BaseMap />
      </div>
    </div>
  )
}
