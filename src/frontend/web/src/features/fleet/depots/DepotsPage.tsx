import { Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { formatTimeRange } from '@dispatchflow/formatters'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useVersionedFleetRegister } from '../../../lib/useFleetRegister.ts'
import { FormCard } from '../FormCard.tsx'
import { useOpenForm } from '../useOpenForm.ts'
import { AddDepotForm, ChangeDepotForm } from './DepotForm.tsx'
import type { Depot } from './depotQueries.ts'

const columnHelper = createDataTableColumns<Depot>()

function columnsFor(
  t: TFunction<'fleet'>,
  changeButtonId: (depotId: string) => string,
  /** Opens a depot's form, or nothing while a form is open. */
  onChange: ((depot: Depot) => void) | undefined,
) {
  return columnHelper.columns([
    columnHelper.accessor('name', { header: t('depots.columns.name') }),
    columnHelper.accessor('location', {
      header: t('depots.columns.location'),
      cell: ({ getValue }) => {
        const location = getValue()
        return location === undefined ? (
          <StatusBadge tone="warning">{t('depots.noLocation')}</StatusBadge>
        ) : (
          <bdi>{`${location.latitude}, ${location.longitude}`}</bdi>
        )
      },
    }),
    columnHelper.accessor('hours', {
      header: t('depots.columns.hours'),
      cell: ({ getValue }) => {
        const hours = getValue()
        return hours === undefined ? (
          t('depots.noHours')
        ) : (
          <bdi>{formatTimeRange(hours.opens, hours.closes)}</bdi>
        )
      },
    }),
    columnHelper.accessor('active', {
      header: t('list.status'),
      cell: ({ getValue }) =>
        getValue() ? (
          <StatusBadge tone="good">{t('list.active')}</StatusBadge>
        ) : (
          <StatusBadge>{t('list.retired')}</StatusBadge>
        ),
    }),
    columnHelper.display({
      id: 'actions',
      header: t('list.actions'),
      cell: ({ row: { original: depot } }) =>
        depot.active && (
          <Button
            id={changeButtonId(depot.depotId)}
            variant="default"
            size="xs"
            aria-label={t('list.changeNamed', { name: depot.name })}
            disabled={onChange === undefined}
            onClick={() => onChange?.(depot)}
          >
            {t('list.change')}
          </Button>
        ),
    }),
  ])
}

/**
 * The company's depots, where routes start and end (FR-04): the list, with the form that adds one or
 * changes one in a card above it. It is the menu's *Fleet* page. A depot with no location says so,
 * because a solve leaves its vehicles out (FR-197); a retired one stays on the list, and can't be
 * changed (FR-193).
 */
export function DepotsPage() {
  const { t } = useTranslation('fleet')
  const { t: tShell } = useTranslation('shell')
  const title = t('depots.title')
  usePageTitle(title)
  const read = useVersionedFleetRegister()
  const { open, setOpen, close, addButtonId, changeButtonId } = useOpenForm<Depot>()

  const etag = read.data?.etag
  const isFormOpen = open !== undefined
  const columns = useMemo(() => {
    // A register that holds a depot was stored, so it has a version.
    const onChange =
      isFormOpen || typeof etag !== 'string'
        ? undefined
        : (depot: Depot) => setOpen({ kind: 'change', id: depot.depotId, record: depot, etag })
    return columnsFor(t, changeButtonId, onChange)
  }, [t, changeButtonId, setOpen, etag, isFormOpen])

  const formProps = {
    onReread: async () => {
      const { data, isSuccess } = await read.refetch()
      return isSuccess ? data : undefined
    },
    onClose: close,
  }

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.fleet'), title]}>
        <Button
          id={addButtonId}
          disabled={isFormOpen || etag === undefined}
          onClick={() => {
            if (etag !== undefined) {
              setOpen({ kind: 'add', etag })
            }
          }}
        >
          {t('depots.add')}
        </Button>
      </PageHeader>
      {open?.kind === 'add' && (
        <FormCard heading={t('depotForm.addTitle')}>
          <AddDepotForm etag={open.etag} {...formProps} />
        </FormCard>
      )}
      {open?.kind === 'change' && (
        <FormCard
          heading={
            <Trans
              t={t}
              i18nKey="depotForm.changeTitle"
              values={{ name: open.record.name }}
              components={{ name: <bdi /> }}
            />
          }
        >
          <ChangeDepotForm depot={open.record} etag={open.etag} {...formProps} />
        </FormCard>
      )}
      <Card>
        <Stack>
          {read.error instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={read.error.failure}
              onRetry={() => void read.refetch()}
            />
          )}
          {read.isPending && <Text>{t('depots.loading')}</Text>}
          {read.data !== undefined && (
            <DataTable
              caption={t('depots.caption')}
              columns={columns}
              rows={read.data.register.depots}
              getRowId={(depot) => depot.depotId}
              emptyText={t('depots.empty')}
            />
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
