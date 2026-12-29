import { formatLocalDate } from '@dispatchflow/formatters'
import { getRouteApi } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { usePageTitle } from '../../components/usePageTitle.ts'
import { PlanRouteLines } from './map/routeLines/PlanRouteLines.tsx'
import { PlanningScreen } from './PlanningScreen.tsx'

// Reached by its ID rather than by importing planRoute, which imports this file.
const planRouteApi = getRouteApi('/_shell/plans/$date')

/** One delivery date's plan: the planning screen, for the date in the address, with its routes drawn. */
export function PlanPage() {
  const { date } = planRouteApi.useParams()
  const { t } = useTranslation('planning')
  usePageTitle(t('title', { date: formatLocalDate(date) }))

  return <PlanningScreen date={date} routeLines={<PlanRouteLines date={date} />} />
}
