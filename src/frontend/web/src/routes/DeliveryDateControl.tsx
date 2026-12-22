import { formatLocalDate } from '@dispatchflow/formatters'
import { ActionIcon } from '@mantine/core'
import { useNavigate } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { CalendarDateInput } from '../components/CalendarDateInput.tsx'
import { deliveryDateAfter, isDeliveryDate, type DeliveryDate } from '../lib/deliveryDate.ts'
import classes from './DeliveryDateControl.module.css'

/**
 * Chooses the delivery date of the open page, for a page whose address holds one as `$date`: the
 * day before, the day after, or any day of the calendar. It opens the same page at that date's own
 * address, so Back returns to the date before, and it knows none of the pages it serves (ADR-216).
 */
export function DeliveryDateControl({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('shell')
  const navigate = useNavigate()

  function open(chosen: DeliveryDate) {
    void navigate({ to: '.', params: (params) => ({ ...params, date: chosen }) })
  }

  return (
    <div className={classes.control}>
      <ActionIcon
        variant="subtle"
        aria-label={t('deliveryDate.previous')}
        onClick={() => open(deliveryDateAfter(date, -1))}
      >
        <span aria-hidden className={classes.previous} />
      </ActionIcon>
      <CalendarDateInput
        aria-label={t('deliveryDate.shown', { date: formatLocalDate(date) })}
        value={date}
        onChange={(chosen) => {
          // A calendar can be cleared, which leaves an empty text and no date to open.
          if (isDeliveryDate(chosen)) {
            open(chosen)
          }
        }}
        variant="unstyled"
        size="sm"
        buttonClassName={classes.date}
      />
      <ActionIcon
        variant="subtle"
        aria-label={t('deliveryDate.next')}
        onClick={() => open(deliveryDateAfter(date, 1))}
      >
        <span aria-hidden className={classes.next} />
      </ActionIcon>
    </div>
  )
}
