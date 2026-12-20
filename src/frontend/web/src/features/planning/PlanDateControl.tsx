import { useNavigate } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { CalendarDateInput } from '../../components/CalendarDateInput.tsx'
import { isPlanDate, type PlanDate } from './planDate.ts'

/**
 * Chooses the delivery date the planning screen shows, by opening that date's own address, so Back
 * returns to the date before. Any date can be chosen: a past one shows the plan it had.
 */
export function PlanDateControl({ date }: { readonly date: PlanDate }) {
  const { t } = useTranslation('planning')
  const navigate = useNavigate()

  return (
    <CalendarDateInput
      label={t('deliveryDate')}
      value={date}
      onChange={(chosen) => {
        if (isPlanDate(chosen)) {
          void navigate({ to: '/plans/$date', params: { date: chosen } })
        }
      }}
    />
  )
}
