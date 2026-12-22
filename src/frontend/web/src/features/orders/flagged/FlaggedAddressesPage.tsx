import { Button, Group, List, NativeSelect, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useFlaggedCustomers, type AddressFlag, type FlaggedCustomer } from './flaggedQueries.ts'

/** Every address flag, in the order the filter offers them. */
const ADDRESS_FLAGS = [
  'NO_MATCH',
  'PARTIAL_MATCH',
  'AMBIGUOUS_MATCH',
  'OUTSIDE_SERVICE_AREA',
  'FAR_FROM_ROAD',
  'CREATED_BY_IMPORT',
] as const satisfies readonly AddressFlag[]

/**
 * Which flagged customers the list shows: those flagged for any reason but an import, the list's
 * opening choice, those flagged for any reason, or those with one flag.
 */
type FlagFilter = 'withoutImport' | 'any' | AddressFlag

/** The flag every customer an import creates carries until its location is placed (FR-311). */
const IMPORT_FLAG = 'CREATED_BY_IMPORT' satisfies AddressFlag

function isFlagFilter(value: string): value is FlagFilter {
  return (
    value === 'withoutImport' || value === 'any' || ADDRESS_FLAGS.some((flag) => flag === value)
  )
}

/** Whether the filter shows a customer. */
function isShownBy(customer: FlaggedCustomer, filter: FlagFilter): boolean {
  if (filter === 'any') {
    return true
  }
  if (filter === 'withoutImport') {
    return customer.flags.some((flag) => flag !== IMPORT_FLAG)
  }
  return customer.flags.includes(filter)
}

const columnHelper = createDataTableColumns<FlaggedCustomer>()

function columnsFor(t: TFunction<'orders'>) {
  return columnHelper.columns([
    columnHelper.accessor('name', { header: t('flagged.columns.name') }),
    columnHelper.accessor('address', { header: t('flagged.columns.address') }),
    columnHelper.accessor('flags', {
      header: t('flagged.columns.flags'),
      // Each reason in words, never by colour alone (NFR-46).
      cell: ({ getValue }) => (
        <List size="sm">
          {getValue().map((flag) => (
            <List.Item key={flag}>{t(`addressFlags.${flag}`)}</List.Item>
          ))}
        </List>
      ),
    }),
  ])
}

/**
 * The list of flagged addresses (FR-63, FR-149): the active customers whose address is flagged,
 * each with its reasons in words, for the dispatcher to check before a solve. A flag never blocks
 * the solve (FR-216). The list opens without the customers flagged only for an import, so after an
 * import it shows the doubtful addresses alone; one click shows every flagged customer, and the
 * filter narrows the list to one flag.
 */
export function FlaggedAddressesPage() {
  const { t } = useTranslation('orders')
  usePageTitle(t('flagged.title'))
  const flagged = useFlaggedCustomers()
  const [filter, setFilter] = useState<FlagFilter>('withoutImport')
  const columns = useMemo(() => columnsFor(t), [t])

  if (flagged.isPending) {
    return (
      <PageFrame title={t('flagged.title')}>
        <Text>{t('flagged.loading')}</Text>
      </PageFrame>
    )
  }
  if (flagged.isError) {
    // Only a call's failure is shown here; anything else is a bug, for the error page.
    if (!(flagged.error instanceof RequestError)) {
      throw flagged.error
    }
    return (
      <PageFrame title={t('flagged.title')}>
        <ProblemMessage
          operation="read"
          failure={flagged.error.failure}
          onRetry={() => void flagged.refetch()}
        />
      </PageFrame>
    )
  }

  const shown = flagged.data.filter((customer) => isShownBy(customer, filter))
  return (
    <PageFrame title={t('flagged.title')}>
      <Group align="end">
        <NativeSelect
          label={t('flagged.filter.label')}
          value={filter}
          onChange={(event) => {
            const chosen = event.currentTarget.value
            if (isFlagFilter(chosen)) {
              setFilter(chosen)
            }
          }}
          data={[
            { value: 'withoutImport', label: t('flagged.filter.withoutImport') },
            { value: 'any', label: t('flagged.filter.any') },
            ...ADDRESS_FLAGS.map((flag) => ({ value: flag, label: t(`addressFlags.${flag}`) })),
          ]}
        />
        {filter === 'any' ? null : (
          <Button variant="default" onClick={() => setFilter('any')}>
            {t('flagged.showEvery')}
          </Button>
        )}
      </Group>
      <DataTable
        caption={t('flagged.caption')}
        columns={columns}
        rows={shown}
        getRowId={(customer) => customer.customerId}
        emptyText={flagged.data.length === 0 ? t('flagged.empty') : t('flagged.noneMatch')}
      />
    </PageFrame>
  )
}

/** The page's heading above a card with what it shows. */
function PageFrame({ title, children }: { title: string; children: ReactNode }) {
  const { t } = useTranslation('shell')
  return (
    <Stack>
      <PageHeader title={title} path={[t('navigation.customers'), title]} />
      <Card>
        <Stack>{children}</Stack>
      </Card>
    </Stack>
  )
}
