import { formatLocalDate } from '@dispatchflow/formatters'
import { getRouteApi } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RosterOnDate } from './RosterOnDate.tsx'

// Reached by its ID rather than by importing rosterRoute, which imports this file.
const rosterRouteApi = getRouteApi('/_shell/fleet/roster/$date')

/** One delivery date's roster: who works, when, and with which vehicle (FR-54). */
export function RosterPage() {
  const { date } = rosterRouteApi.useParams()
  const { t } = useTranslation('fleet')
  usePageTitle(t('roster.title', { date: formatLocalDate(date) }))

  // A new component for each date, so what one date's fill did never shows on another's.
  return <RosterOnDate key={date} date={date} />
}
