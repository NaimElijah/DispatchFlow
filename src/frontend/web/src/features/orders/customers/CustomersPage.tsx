import { Stack, Text, TextInput } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import type { TFunction } from 'i18next'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { formatPhoneNumber } from '../../../components/form/fields/formatPhoneNumber.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { PagedListEnd } from '../PagedListEnd.tsx'
import { useCustomerPages } from './listCustomers.ts'
import { SEARCH_DELAY_MS, toSearchText } from '../searchText.ts'
import { useCustomerSearch, type CustomerSummary } from './searchCustomers.ts'
import classes from './CustomersPage.module.css'

const columnHelper = createDataTableColumns<CustomerSummary>()

/** The table's columns. Names, phones and addresses mix Hebrew with Latin, so each sits in `<bdi>`. */
function columnsFor(t: TFunction<'orders'>) {
  return columnHelper.columns([
    columnHelper.accessor('name', {
      header: t('customerList.columns.name'),
      cell: ({ getValue }) => (
        <div className={classes.longText}>
          <bdi>{getValue()}</bdi>
        </div>
      ),
    }),
    columnHelper.accessor('phone', {
      header: t('customerList.columns.phone'),
      cell: ({ getValue }) => (
        <bdi dir="ltr" className={classes.oneLine}>
          {formatPhoneNumber(getValue())}
        </bdi>
      ),
    }),
    columnHelper.accessor('address', {
      header: t('customerList.columns.address'),
      cell: ({ getValue }) => (
        <div className={classes.longText}>
          <bdi>{getValue()}</bdi>
        </div>
      ),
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
 * name, retired ones included and anonymized ones never. It is the page the menu's *Customers*
 * opens. With nothing typed, the list comes a page at a time through `listCustomers`, and *Show
 * more* adds the next; a typed name, phone or address finds customers through `searchCustomers`
 * instead (FR-134), once the dispatcher pauses.
 *
 * The customers are personal data: they stay in TanStack Query's memory only while the page is open
 * (NFR-230), and no title or URL holds one (ADR-076).
 */
export function CustomersPage() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('customerList.title')
  usePageTitle(title)
  const [typed, setTyped] = useState('')
  const text = toSearchText(typed)
  const [debounced] = useDebouncedValue(text, SEARCH_DELAY_MS)
  // Until the user pauses, the text is not asked for yet: an earlier one's answer isn't its answer.
  const search = useCustomerSearch(debounced === text ? text : '')
  const pages = useCustomerPages()
  const columns = useMemo(() => columnsFor(t), [t])

  const isSearching = text !== ''
  const read = isSearching ? search : pages
  const rows = isSearching ? search.data?.customers : pages.data
  // A later page's failure shows at the list's end, beside the button that asked for it.
  const isNextPageFailed = !isSearching && pages.isFetchNextPageError
  const statusText = (() => {
    if (read.isPending && read.error === null) {
      return t(isSearching ? 'customerList.searching' : 'customerList.loading')
    }
    if (!isSearching || search.data === undefined) {
      return ''
    }
    const { customers, more } = search.data
    return t(more ? 'customerList.cut' : 'customerList.found', { count: customers.length })
  })()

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
          {!isNextPageFailed && read.error instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={read.error.failure}
              onRetry={() => void read.refetch()}
            />
          )}
          <Text role="status" size="sm">
            {statusText}
          </Text>
          {rows !== undefined && (
            <DataTable
              caption={t('customerList.caption')}
              columns={columns}
              rows={rows}
              getRowId={(customer) => customer.customerId}
              emptyText={t(isSearching ? 'customerList.none' : 'customerList.empty')}
            />
          )}
          {!isSearching && pages.data !== undefined && pages.data.length > 0 && (
            <PagedListEnd
              pages={pages}
              countText={t(
                pages.hasNextPage ? 'customerList.listedSoFar' : 'customerList.allListed',
                { count: pages.data.length },
              )}
            />
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
