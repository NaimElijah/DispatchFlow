import { Stack, Text } from '@mantine/core'
import { useRouteContext } from '@tanstack/react-router'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { todayInIsrael } from '../../../lib/deliveryDate.ts'
import { OrderForm } from './OrderForm.tsx'

/**
 * The page where a dispatcher places an order (FR-09), reached from the menu: Orders, then New
 * order in the row of pages under the bar. Today is read once, as the page opens, from the router's
 * clock. When a search finds nobody, the form offers a link to the customer form, to add the
 * customer first: in a new tab, so what the order's form already holds stays.
 */
export function NewOrderPage() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const { now } = useRouteContext({ from: '__root__' })
  const [today] = useState(() => todayInIsrael(now()))
  usePageTitle(t('orderForm.title'))

  return (
    <Stack gap="md">
      <PageHeader
        title={t('orderForm.title')}
        path={[tShell('navigation.orders'), tShell('navigation.newOrder')]}
      />
      <Card>
        <Stack gap="md">
          <Text size="sm" c="dimmed">
            {t('orderForm.intro')}
          </Text>
          <OrderForm
            today={today}
            addCustomer={
              <TextLink to="/customers/new" target="_blank" size="sm">
                {t('customerPicker.addCustomer')}
              </TextLink>
            }
          />
        </Stack>
      </Card>
    </Stack>
  )
}
