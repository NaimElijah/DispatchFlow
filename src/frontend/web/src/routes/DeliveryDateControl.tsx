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
 * The address's search goes: what it chose on one date, such as a route, isn't on another.
 */
export function DeliveryDateControl({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('shell')
  const navigate = useNavigate()

  function openDate(chosen: string) {
    // A cleared calendar gives an empty text, and the day after the last of the year 9999 no date.
    if (isDeliveryDate(chosen)) {
      void navigate({ to: '.', params: (params) => ({ ...params, date: chosen }) })
    }
  }

  return (
    <div className={classes.control}>
      <ActionIcon
        variant="subtle"
        aria-label={t('deliveryDate.previous')}
        onClick={() => openDate(deliveryDateAfter(date, -1))}
      >
        <span aria-hidden className={classes.previous} />
      </ActionIcon>
      <CalendarDateInput
        aria-label={t('deliveryDate.shown', { date: formatLocalDate(date) })}
        value={date}
        onChange={openDate}
        variant="unstyled"
        size="sm"
        buttonClassName={classes.date}
      />
      <ActionIcon
        variant="subtle"
        aria-label={t('deliveryDate.next')}
        onClick={() => openDate(deliveryDateAfter(date, 1))}
      >
        <span aria-hidden className={classes.next} />
      </ActionIcon>
    </div>
  )
}
