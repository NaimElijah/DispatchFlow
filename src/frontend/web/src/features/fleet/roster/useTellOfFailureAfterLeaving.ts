import { formatLocalDate } from '@dispatchflow/formatters'
import { notifications } from '@mantine/notifications'
import { useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'

/**
 * Tells the dispatcher of a change to a date's roster that failed after they opened another page,
 * where the date's own message can't show. The notice names the date alone, never a driver, and
 * stays until it is closed.
 *
 * @returns what a change calls when it fails. It says nothing while the component that called this
 *   hook is still on the page.
 */
export function useTellOfFailureAfterLeaving(date: DeliveryDate): () => void {
  const { t } = useTranslation('fleet')
  const { t: tCommon } = useTranslation('common')
  const isOpen = useRef(false)
  useEffect(() => {
    isOpen.current = true
    return () => {
      isOpen.current = false
    }
  }, [])

  return () => {
    if (!isOpen.current) {
      notifications.show({
        message: t('roster.failedAfterLeaving', { date: formatLocalDate(date) }),
        color: 'red',
        autoClose: false,
        closeButtonProps: { 'aria-label': tCommon('close') },
      })
    }
  }
}
