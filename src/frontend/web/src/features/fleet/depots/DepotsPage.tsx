import { Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useEffect, useId, useMemo, useState } from 'react'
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
import { AddDepotForm, ChangeDepotForm } from './DepotForm.tsx'
import type { Depot } from './depotQueries.ts'
import classes from './DepotForm.module.css'

/** The form that is open, with the register's version as it opened. */
type OpenForm =
  | { readonly kind: 'add'; readonly etag: string | null }
  | { readonly kind: 'change'; readonly depot: Depot; readonly etag: string }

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
      header: t('depots.columns.status'),
      cell: ({ getValue }) =>
        getValue() ? (
          <StatusBadge tone="good">{t('depots.active')}</StatusBadge>
        ) : (
          <StatusBadge>{t('depots.retired')}</StatusBadge>
        ),
    }),
    columnHelper.display({
      id: 'actions',
      header: t('depots.columns.actions'),
      cell: ({ row: { original: depot } }) =>
        depot.active && (
          <Button
            id={changeButtonId(depot.depotId)}
            variant="default"
            size="xs"
            aria-label={t('depots.changeNamed', { name: depot.name })}
            disabled={onChange === undefined}
            onClick={() => onChange?.(depot)}
          >
            {t('depots.change')}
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
 *
 * One form is open at a time, so nothing typed is lost to a press on another depot. When it closes,
 * focus goes back to the button that opened it.
 */
export function DepotsPage() {
  const { t } = useTranslation('fleet')
  const { t: tShell } = useTranslation('shell')
  const title = t('depots.title')
  usePageTitle(title)
  const read = useVersionedFleetRegister()
  const [open, setOpen] = useState<OpenForm>()
  const id = useId()
  const addButtonId = `${id}-add`

  useEffect(() => {
    if (open === undefined) {
      return
    }
    const openerId = open.kind === 'add' ? addButtonId : `${id}-${open.depot.depotId}`
    // Runs once the form has closed, when its buttons can be pressed again.
    return () => {
      // A reload may have found the depot retired, and its button gone.
      const opener = document.getElementById(openerId) ?? document.getElementById(addButtonId)
      opener?.focus()
    }
  }, [open, id, addButtonId])

  const etag = read.data?.etag
  const isFormOpen = open !== undefined
  const columns = useMemo(() => {
    const changeButtonId = (depotId: string) => `${id}-${depotId}`
    // A register that holds a depot was stored, so it has a version.
    const onChange =
      isFormOpen || typeof etag !== 'string'
        ? undefined
        : (depot: Depot) => setOpen({ kind: 'change', depot, etag })
    return columnsFor(t, changeButtonId, onChange)
  }, [t, id, etag, isFormOpen])

  const formProps = {
    onReread: async () => {
      const { data, isSuccess } = await read.refetch()
      return isSuccess ? data : undefined
    },
    onClose: () => setOpen(undefined),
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
      {open !== undefined && (
        <Card aria-labelledby={`${id}-form`}>
          <Stack gap="md">
            <h2 id={`${id}-form`} className={classes.heading}>
              {open.kind === 'add' ? (
                t('depotForm.addTitle')
              ) : (
                <Trans
                  t={t}
                  i18nKey="depotForm.changeTitle"
                  values={{ name: open.depot.name }}
                  components={{ name: <bdi /> }}
                />
              )}
            </h2>
            {open.kind === 'add' ? (
              <AddDepotForm etag={open.etag} {...formProps} />
            ) : (
              <ChangeDepotForm depot={open.depot} etag={open.etag} {...formProps} />
            )}
          </Stack>
        </Card>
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
