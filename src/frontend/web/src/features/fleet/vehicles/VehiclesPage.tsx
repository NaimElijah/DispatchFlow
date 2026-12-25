import type { Language } from '@dispatchflow/i18n'
import { formatQuantity } from '@dispatchflow/formatters'
import { Alert, Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useVersionedFleetRegister, type FleetRegister } from '../../../lib/useFleetRegister.ts'
import { FormCard } from '../FormCard.tsx'
import { useOpenForm } from '../useOpenForm.ts'
import { NoDepotYet } from './NoDepotYet.tsx'
import { AddVehicleForm, ChangeVehicleForm } from './VehicleForm.tsx'
import type { Vehicle } from './vehicleQueries.ts'

/** The most vehicles that may be active at once (BR-36). The core refuses one more. */
const MOST_ACTIVE_VEHICLES = 15

/** The register's depots, before it is read. */
const NO_DEPOTS: FleetRegister['depots'] = []

const columnHelper = createDataTableColumns<Vehicle>()

function columnsFor(
  t: TFunction<'fleet'>,
  language: Language,
  depotNames: ReadonlyMap<string, string>,
  changeButtonId: (vehicleId: string) => string,
  /** Opens a vehicle's form, or nothing while a form is open. */
  onChange: ((vehicle: Vehicle) => void) | undefined,
) {
  return columnHelper.columns([
    columnHelper.accessor('name', { header: t('vehicles.columns.name') }),
    columnHelper.accessor('plate', { header: t('vehicles.columns.plate') }),
    columnHelper.accessor('capacityKg', {
      header: t('vehicles.columns.weight'),
      cell: ({ getValue }) => <bdi>{formatQuantity(getValue(), 'kg', language)}</bdi>,
    }),
    columnHelper.accessor('capacityLitres', {
      header: t('vehicles.columns.volume'),
      cell: ({ getValue }) => <bdi>{formatQuantity(getValue(), 'litres', language)}</bdi>,
    }),
    columnHelper.accessor(({ startDepotId }) => depotNames.get(startDepotId), {
      id: 'startDepot',
      header: t('vehicles.columns.startDepot'),
    }),
    columnHelper.accessor(({ endDepotId }) => depotNames.get(endDepotId), {
      id: 'endDepot',
      header: t('vehicles.columns.endDepot'),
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
      cell: ({ row: { original: vehicle } }) =>
        vehicle.active && (
          <Button
            id={changeButtonId(vehicle.vehicleId)}
            variant="default"
            size="xs"
            aria-label={t('list.changeNamed', { name: vehicle.name })}
            disabled={onChange === undefined}
            onClick={() => onChange?.(vehicle)}
          >
            {t('list.change')}
          </Button>
        ),
    }),
  ])
}

/**
 * The company's vehicles (FR-05): the list, with the form that adds one or changes one in a card
 * above it, and how many are active of the most there may be (BR-36). At that number none can be
 * added, and the page says why. A retired vehicle stays on the list, and can't be changed (FR-193).
 */
export function VehiclesPage() {
  const { t } = useTranslation('fleet')
  const { t: tShell } = useTranslation('shell')
  const language = useLanguage()
  const title = t('vehicles.title')
  usePageTitle(title)
  const read = useVersionedFleetRegister()
  const { open, setOpen, close, addButtonId, changeButtonId, noticeId } = useOpenForm<Vehicle>()

  const etag = read.data?.etag
  const depots = read.data?.register.depots ?? NO_DEPOTS
  const activeDepots = useMemo(() => depots.filter(({ active }) => active), [depots])
  const activeCount = read.data?.register.vehicles.filter(({ active }) => active).length ?? 0
  const isFull = activeCount >= MOST_ACTIVE_VEHICLES
  const isFormOpen = open !== undefined
  const columns = useMemo(() => {
    const depotNames = new Map(depots.map(({ depotId, name }) => [depotId, name]))
    // A register that holds a vehicle was stored, so it has a version.
    const onChange =
      isFormOpen || typeof etag !== 'string'
        ? undefined
        : (vehicle: Vehicle) =>
            setOpen({ kind: 'change', id: vehicle.vehicleId, record: vehicle, etag })
    return columnsFor(t, language, depotNames, changeButtonId, onChange)
  }, [t, language, depots, changeButtonId, setOpen, etag, isFormOpen])

  const formProps = {
    depots: activeDepots,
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
          disabled={isFormOpen || isFull || etag === undefined}
          onClick={() => {
            if (etag !== undefined) {
              setOpen({ kind: 'add', etag })
            }
          }}
        >
          {t('vehicles.add')}
        </Button>
      </PageHeader>
      {isFull && (
        <Alert id={noticeId} tabIndex={-1} color="yellow" role="status">
          {t('vehicles.full', { limit: MOST_ACTIVE_VEHICLES })}
        </Alert>
      )}
      {open?.kind === 'add' && (
        <FormCard heading={t('vehicleForm.addTitle')}>
          {activeDepots.length === 0 ? (
            <NoDepotYet onClose={close} />
          ) : (
            <AddVehicleForm etag={open.etag} {...formProps} />
          )}
        </FormCard>
      )}
      {open?.kind === 'change' && (
        <FormCard
          heading={
            <Trans
              t={t}
              i18nKey="vehicleForm.changeTitle"
              values={{ name: open.record.name }}
              components={{ name: <bdi /> }}
            />
          }
        >
          <ChangeVehicleForm vehicle={open.record} etag={open.etag} {...formProps} />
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
          {read.isPending && <Text>{t('vehicles.loading')}</Text>}
          {read.data !== undefined && (
            <>
              <Text size="sm">
                {t('vehicles.active', { active: activeCount, limit: MOST_ACTIVE_VEHICLES })}
              </Text>
              <DataTable
                caption={t('vehicles.caption')}
                columns={columns}
                rows={read.data.register.vehicles}
                getRowId={(vehicle) => vehicle.vehicleId}
                emptyText={t('vehicles.empty')}
              />
            </>
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
