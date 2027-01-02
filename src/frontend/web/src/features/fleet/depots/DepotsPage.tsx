import { Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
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
import { useOpenForm } from '../useOpenForm.ts'
import { AddDepotForm, ChangeDepotForm } from './DepotForm.tsx'
import type { Depot } from './depotQueries.ts'

/** A depot of the list, with the register's version it was read with. */
interface DepotRow {
  readonly depot: Depot
  /** Never `null` here: a register that holds a depot was stored, so it has a version. */
  readonly etag: string | null
}

const columnHelper = createDataTableColumns<DepotRow>()

function columnsFor(
  t: TFunction<'fleet'>,
  changeButtonId: (depotId: string) => string,
  /** Opens a depot's form, or nothing while a form is open. */
  onOpen: ((row: DepotRow) => void) | undefined,
) {
  return columnHelper.columns([
    columnHelper.accessor(({ depot }) => depot.name, {
      id: 'name',
      header: t('depots.columns.name'),
    }),
    columnHelper.accessor(({ depot }) => depot.location, {
      id: 'location',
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
    columnHelper.accessor(({ depot }) => depot.hours, {
      id: 'hours',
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
    columnHelper.accessor(({ depot }) => depot.active, {
      id: 'active',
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
      cell: ({ row: { original: row } }) =>
        row.depot.active && (
          <Button
            id={changeButtonId(row.depot.depotId)}
            variant="default"
            size="xs"
            aria-label={t('list.changeNamed', { name: row.depot.name })}
            disabled={onOpen === undefined}
            onClick={() => onOpen?.(row)}
          >
            {t('list.change')}
          </Button>
        ),
    }),
  ])
}

/**
 * The company's depots, where routes start and end (FR-04, BR-40): the list, with the form that
 * adds one or changes one in a card above it. It is the page the menu's *Fleet* opens. A depot with
 * no location says so, because a solve leaves its vehicles out (FR-197); a retired one stays on the
 * list (BR-43), and can't be changed: the core changes only an active depot.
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
  // The version comes with the row, not through the columns: new columns make every button anew, and
  // a read in the background would drop the focus that is on one.
  const columns = useMemo(() => {
    const openChangeForm = ({ depot, etag: readWith }: DepotRow) => {
      if (readWith !== null) {
        setOpen({ kind: 'change', id: depot.depotId, record: depot, etag: readWith })
      }
    }
    return columnsFor(t, changeButtonId, isFormOpen ? undefined : openChangeForm)
  }, [t, changeButtonId, setOpen, isFormOpen])
  const rows = useMemo(
    () => read.data?.register.depots.map((depot) => ({ depot, etag: read.data.etag })),
    [read.data],
  )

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
      {open?.kind === 'add' && <AddDepotForm etag={open.etag} {...formProps} />}
      {open?.kind === 'change' && (
        <ChangeDepotForm depot={open.record} etag={open.etag} {...formProps} />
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
          {rows !== undefined && (
            <DataTable
              caption={t('depots.caption')}
              columns={columns}
              rows={rows}
              getRowId={({ depot }) => depot.depotId}
              emptyText={t('depots.empty')}
            />
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
