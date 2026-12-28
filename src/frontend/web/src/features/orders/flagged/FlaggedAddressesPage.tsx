import { List, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { FlagFilterControl } from './FlagFilterControl.tsx'
import { isShownBy, OPENING_FILTER, type FlagFilter } from './flagFilter.ts'
import { useFlaggedCustomers, useGeocodingBacklog, type FlaggedCustomer } from './flaggedQueries.ts'
import { GeocodingBacklogAnnouncement, GeocodingBacklogLine } from './GeocodingBacklogLine.tsx'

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
    columnHelper.accessor('customerId', {
      header: t('flagged.columns.place'),
      cell: ({ getValue }) => (
        <TextLink
          to="/customers/$customerId/location"
          params={{ customerId: getValue() }}
          size="sm"
        >
          {t('flagged.placeLink')}
        </TextLink>
      ),
    }),
  ])
}

/**
 * The list of flagged addresses (FR-63, FR-149): the active customers whose address is flagged,
 * each with its reasons in words, for the dispatcher to check before a solve. A flag never blocks
 * the solve (FR-216). The list opens without the customers flagged only for an import, so after an
 * import it shows the doubtful addresses alone; one click shows every flagged customer, and the
 * filter narrows the list to one flag. Above it, a line says how many geocoding lookups still wait,
 * each of which may yet flag an address (FR-64); once lookups wait at the day's limit, it is a notice
 * (NFR-135). A screen reader hears the backlog's state from a region nobody sees. Each customer's
 * *Place location* opens the screen where the dispatcher drags its location into place (#220).
 */
export function FlaggedAddressesPage() {
  const { t } = useTranslation('orders')
  usePageTitle(t('flagged.title'))
  const backlog = useGeocodingBacklog()
  const flagged = useFlaggedCustomers()
  const [filter, setFilter] = useState<FlagFilter>(OPENING_FILTER)
  const columns = useMemo(() => columnsFor(t), [t])
  const announcement = (
    <GeocodingBacklogAnnouncement backlog={backlog} isLineShown={flagged.isSuccess} />
  )

  if (flagged.isPending) {
    return (
      <PageFrame title={t('flagged.title')} announcement={announcement}>
        <Text>{t('flagged.loading')}</Text>
      </PageFrame>
    )
  }
  if (flagged.error !== null && !(flagged.error instanceof RequestError)) {
    // Only a call's failure is shown here; anything else is a bug, for the error page.
    throw flagged.error
  }
  const failedRead = flagged.error !== null && (
    <ProblemMessage
      operation="read"
      failure={flagged.error.failure}
      onRetry={() => void flagged.refetch()}
    />
  )
  if (flagged.data === undefined) {
    return (
      <PageFrame title={t('flagged.title')} announcement={announcement}>
        {failedRead}
      </PageFrame>
    )
  }

  const shown = flagged.data.filter((customer) => isShownBy(customer, filter))
  return (
    <PageFrame title={t('flagged.title')} announcement={announcement}>
      {/* A list that couldn't be read again may be older than the count, so no count shows by it. */}
      {failedRead || <GeocodingBacklogLine backlog={backlog} />}
      <FlagFilterControl value={filter} onChange={setFilter} />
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

/**
 * The page's heading above a card with what it shows. The announcement stands in the same place
 * whatever the card shows, so it stays in the page as the list loads, fails and is read again.
 */
function PageFrame({
  title,
  announcement,
  children,
}: {
  title: string
  announcement: ReactNode
  children: ReactNode
}) {
  const { t } = useTranslation('shell')
  return (
    <Stack>
      <PageHeader title={title} path={[t('navigation.customers'), title]} />
      {announcement}
      <Card>
        <Stack>{children}</Stack>
      </Card>
    </Stack>
  )
}
