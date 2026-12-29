import { Button, Stack, Text, TextInput } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import type { TFunction } from 'i18next'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { writtenPhone } from '../../../components/form/fields/writtenPhone.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useCustomerPages } from './listCustomers.ts'
import {
  CUSTOMER_SEARCH_DELAY_MS,
  CUSTOMER_SEARCH_LIMIT,
  searchTextOf,
  useCustomerSearch,
  type CustomerSummary,
} from './searchCustomers.ts'

const columnHelper = createDataTableColumns<CustomerSummary>()

/** The table's columns. Names, phones and addresses mix Hebrew with Latin, so each sits in `<bdi>`. */
function columnsFor(t: TFunction<'orders'>) {
  return columnHelper.columns([
    columnHelper.accessor('name', {
      header: t('customerList.columns.name'),
      cell: ({ getValue }) => <bdi>{getValue()}</bdi>,
    }),
    columnHelper.accessor('phone', {
      header: t('customerList.columns.phone'),
      cell: ({ getValue }) => <bdi dir="ltr">{writtenPhone(getValue())}</bdi>,
    }),
    columnHelper.accessor('address', {
      header: t('customerList.columns.address'),
      cell: ({ getValue }) => <bdi>{getValue()}</bdi>,
    }),
    columnHelper.accessor('retired', {
      header: t('customerList.columns.status'),
      cell: ({ getValue }) =>
        getValue() ? (
          <StatusBadge>{t('customerList.retired')}</StatusBadge>
        ) : (
          <StatusBadge tone="good">{t('customerList.active')}</StatusBadge>
        ),
    }),
  ])
}

/**
 * Every customer of the company (FR-56): their name, phone, address and whether they are retired, by
 * name, retired ones included. It is the page the menu's *Customers* opens. With nothing typed, the
 * list comes a page at a time through `listCustomers`, and *Show more* adds the next; a typed name,
 * phone or address finds customers through `searchCustomers` instead (FR-134), once the dispatcher
 * pauses.
 *
 * The customers are personal data: they stay in TanStack Query's memory only while the page shows
 * them (NFR-230), and no title or address holds one (ADR-076).
 */
export function CustomersPage() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('customerList.title')
  usePageTitle(title)
  const [typed, setTyped] = useState('')
  const text = searchTextOf(typed)
  const [debounced] = useDebouncedValue(text, CUSTOMER_SEARCH_DELAY_MS)
  // Until the user pauses, the text is not asked for yet: an earlier one's answer isn't its answer.
  const search = useCustomerSearch(debounced === text ? text : '')
  const pages = useCustomerPages()
  const columns = useMemo(() => columnsFor(t), [t])

  const isSearching = text !== ''
  const read = isSearching ? search : pages
  const rows = isSearching
    ? search.data?.customers
    : pages.data?.pages.flatMap((page) => page.customers)

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.customers'), title]} />
      <Card>
        <Stack>
          <Text size="sm" c="dimmed">
            {t('customerList.intro')}
          </Text>
          <TextInput
            label={t('customerList.search')}
            description={t('customerList.searchHint')}
            value={typed}
            onChange={(event) => setTyped(event.currentTarget.value)}
            autoComplete="off"
            spellCheck={false}
          />
          {read.error instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={read.error.failure}
              onRetry={() => void read.refetch()}
            />
          )}
          <Text role="status" size="sm">
            {isSearching && search.data !== undefined
              ? t('customerList.found', { count: search.data.customers.length })
              : ''}
          </Text>
          {read.isPending && read.error === null && (
            <Text>{t(isSearching ? 'customerList.searching' : 'customerList.loading')}</Text>
          )}
          {rows !== undefined && (
            <DataTable
              caption={t('customerList.caption')}
              columns={columns}
              rows={rows}
              getRowId={(customer) => customer.customerId}
              emptyText={t(isSearching ? 'customerList.none' : 'customerList.empty')}
            />
          )}
          {isSearching && search.data?.more === true && (
            <Text size="sm">{t('customerList.cut', { count: CUSTOMER_SEARCH_LIMIT })}</Text>
          )}
          {!isSearching && pages.hasNextPage && (
            <Button
              variant="default"
              loading={pages.isFetchingNextPage}
              onClick={() => void pages.fetchNextPage()}
            >
              {t('customerList.showMore')}
            </Button>
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
