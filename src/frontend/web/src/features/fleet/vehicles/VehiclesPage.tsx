import type { Language } from '@dispatchflow/i18n'
import { formatQuantity } from '@dispatchflow/formatters'
import { Alert, Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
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
import { NothingToChoose } from '../NothingToChoose.tsx'
import { useOpenForm } from '../useOpenForm.ts'
import { AddVehicleForm, ChangeVehicleForm } from './VehicleForm.tsx'
import type { Vehicle } from './vehicleQueries.ts'

/** The most vehicles that may be active at once (BR-36). The core refuses one more. */
const MOST_ACTIVE_VEHICLES = 15

/** The register's depots, before it is read. */
const NO_DEPOTS: FleetRegister['depots'] = []

/** A vehicle of the list, with what the register it was read with says of it. */
interface VehicleRow {
  readonly vehicle: Vehicle
  readonly startDepot: string | undefined
  readonly endDepot: string | undefined
  /** Never `null` here: a register that holds a vehicle was stored, so it has a version. */
  readonly etag: string | null
}

const columnHelper = createDataTableColumns<VehicleRow>()

function columnsFor(
  t: TFunction<'fleet'>,
  language: Language,
  changeButtonId: (vehicleId: string) => string,
  /** Opens a vehicle's form, or nothing while a form is open. */
  onChange: ((row: VehicleRow) => void) | undefined,
) {
  return columnHelper.columns([
    columnHelper.accessor(({ vehicle }) => vehicle.name, {
      id: 'name',
      header: t('vehicles.columns.name'),
    }),
    columnHelper.accessor(({ vehicle }) => vehicle.plate, {
      id: 'plate',
      header: t('vehicles.columns.plate'),
    }),
    columnHelper.accessor(({ vehicle }) => vehicle.capacityKg, {
      id: 'capacityKg',
      header: t('vehicles.columns.weight'),
      cell: ({ getValue }) => <bdi>{formatQuantity(getValue(), 'kg', language)}</bdi>,
    }),
    columnHelper.accessor(({ vehicle }) => vehicle.capacityLitres, {
      id: 'capacityLitres',
      header: t('vehicles.columns.volume'),
      cell: ({ getValue }) => <bdi>{formatQuantity(getValue(), 'litres', language)}</bdi>,
    }),
    columnHelper.accessor('startDepot', {
      header: t('vehicles.columns.startDepot'),
    }),
    columnHelper.accessor('endDepot', {
      header: t('vehicles.columns.endDepot'),
    }),
    columnHelper.accessor(({ vehicle }) => vehicle.active, {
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
        row.vehicle.active && (
          <Button
            id={changeButtonId(row.vehicle.vehicleId)}
            variant="default"
            size="xs"
            aria-label={t('list.changeNamed', { name: row.vehicle.name })}
            disabled={onChange === undefined}
            onClick={() => onChange?.(row)}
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
  // The version and the depots' names come with the row, not through the columns: new columns make
  // every button anew, and a read in the background would drop the focus that is on one.
  const columns = useMemo(() => {
    const openChangeForm = ({ vehicle, etag: readWith }: VehicleRow) => {
      if (readWith !== null) {
        setOpen({ kind: 'change', id: vehicle.vehicleId, record: vehicle, etag: readWith })
      }
    }
    return columnsFor(t, language, changeButtonId, isFormOpen ? undefined : openChangeForm)
  }, [t, language, changeButtonId, setOpen, isFormOpen])
  const rows = useMemo(() => {
    const depotNames = new Map(depots.map(({ depotId, name }) => [depotId, name]))
    return read.data?.register.vehicles.map((vehicle) => ({
      vehicle,
      startDepot: depotNames.get(vehicle.startDepotId),
      endDepot: depotNames.get(vehicle.endDepotId),
      etag: read.data.etag,
    }))
  }, [read.data, depots])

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
      {open?.kind === 'add' &&
        (activeDepots.length === 0 ? (
          <FormCard heading={t('vehicleForm.addTitle')}>
            <NothingToChoose
              text={t('vehicleForm.noDepot')}
              link={{ to: '/fleet/depots', label: t('vehicleForm.toDepots') }}
              onClose={close}
            />
          </FormCard>
        ) : (
          // The newest version, not the one the button was pressed at: the form may take the message's
          // place later, once a depot is added elsewhere. It keeps the version it opens with.
          <AddVehicleForm etag={etag ?? open.etag} {...formProps} />
        ))}
      {open?.kind === 'change' && (
        <ChangeVehicleForm vehicle={open.record} etag={open.etag} {...formProps} />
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
          {rows !== undefined && (
            <>
              <Text size="sm">
                {t('vehicles.active', { active: activeCount, limit: MOST_ACTIVE_VEHICLES })}
              </Text>
              <DataTable
                caption={t('vehicles.caption')}
                columns={columns}
                rows={rows}
                getRowId={({ vehicle }) => vehicle.vehicleId}
                emptyText={t('vehicles.empty')}
              />
            </>
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
