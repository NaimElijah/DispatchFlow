import { Stack, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { CustomerForm } from './CustomerForm.tsx'

/**
 * The page where a dispatcher registers a new customer (FR-08), reached from the menu through
 * Customers, then New customer.
 */
export function NewCustomerPage() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  usePageTitle(t('customerForm.title'))

  return (
    <Stack gap="md">
      <PageHeader
        title={t('customerForm.title')}
        path={[tShell('navigation.customers'), tShell('navigation.newCustomer')]}
      />
      <Card>
        <Stack gap="md">
          <Text size="sm" c="dimmed">
            {t('customerForm.intro')}
          </Text>
          <CustomerForm />
        </Stack>
      </Card>
    </Stack>
  )
}
