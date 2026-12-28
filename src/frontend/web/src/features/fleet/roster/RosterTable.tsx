import type { Language } from '@dispatchflow/i18n'
import { formatNumber, formatTimeRange } from '@dispatchflow/formatters'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { VehicleName } from '../VehicleName.tsx'
import classes from './RosterOnDate.module.css'
import type { RosterEntry } from './rosterQueries.ts'
import type { RosterRow, RosterVehicle } from './rosterRows.ts'

const columnHelper = createDataTableColumns<RosterRow>()

/** A vehicle's name, as a warning when no plan can use it: it is retired, or not in the fleet. */
export function RosterVehicleName({
  vehicle,
}: {
  readonly vehicle: RosterVehicle['vehicle'] | undefined
}) {
  const { t } = useTranslation('fleet')
  if (vehicle?.active === true) {
    return <VehicleName vehicle={vehicle} />
  }
  return (
    <StatusBadge tone="warning">
      {vehicle === undefined ? t('drivers.unknownVehicle') : <VehicleName vehicle={vehicle} />}
    </StatusBadge>
  )
}

/** The vehicle a driver takes: `NOT_SET` still takes the default from a fill, `NO_VEHICLE` doesn't. */
function VehicleCell({ entry, assigned }: RosterRow) {
  const { t } = useTranslation('fleet')
  if (entry.vehicle.kind === 'NOT_SET') {
    return <StatusBadge tone="warning">{t('roster.vehicleNotSet')}</StatusBadge>
  }
  if (entry.vehicle.kind === 'NO_VEHICLE') {
    return t('roster.noVehicle')
  }
  return (
    <>
      <RosterVehicleName vehicle={assigned?.vehicle} />
      {assigned && (
        <>
          {' · '}
          <bdi>{assigned.vehicle.plate}</bdi>
        </>
      )}
    </>
  )
}

/** A depot's name, with a warning when it has no location, since a solve leaves its vehicles out. */
function DepotName({ depot }: { readonly depot: RosterVehicle['startDepot'] }) {
  const { t } = useTranslation('fleet')
  return (
    <>
      <bdi>{depot?.name}</bdi>
      {depot !== undefined && depot.location === undefined && (
        <>
          {' '}
          <StatusBadge tone="warning">{t('depots.noLocation')}</StatusBadge>
        </>
      )}
    </>
  )
}

/** Where a vehicle leaves from and returns to: one name when they are the same depot. */
function DepotsCell({ startDepot, endDepot }: RosterVehicle) {
  const { t } = useTranslation('fleet')
  if (startDepot?.depotId === endDepot?.depotId) {
    return <DepotName depot={startDepot} />
  }
  return (
    <>
      <div>
        {t('vehicles.columns.startDepot')}: <DepotName depot={startDepot} />
      </div>
      <div>
        {t('vehicles.columns.endDepot')}: <DepotName depot={endDepot} />
      </div>
    </>
  )
}

/** Whether a driver may be planned, and if not, why (ADR-062, FR-193). */
function DriverStatus({ status }: { readonly status: RosterEntry['status'] }) {
  const { t } = useTranslation('fleet')
  switch (status) {
    case 'ACTIVE':
      return <StatusBadge tone="good">{t('roster.status.onShift')}</StatusBadge>
    case 'NOT_A_DRIVER':
      return <StatusBadge tone="warning">{t('roster.status.notADriver')}</StatusBadge>
    case 'RETIRED':
      return <StatusBadge tone="warning">{t('list.retired')}</StatusBadge>
    case 'ANONYMIZED':
      return <StatusBadge tone="warning">{t('drivers.anonymized')}</StatusBadge>
  }
}

function columnsFor(t: TFunction<'fleet'>, language: Language) {
  return columnHelper.columns([
    columnHelper.accessor('driver', {
      header: t('roster.columns.driver'),
      cell: ({ getValue }) => {
        const driver = getValue()
        return (
          <bdi>
            {driver === undefined
              ? t('roster.unknownDriver')
              : // Only an anonymized driver has no name (BR-98).
                (driver.name ?? t('drivers.anonymized'))}
          </bdi>
        )
      },
    }),
    columnHelper.display({
      id: 'vehicle',
      header: t('roster.columns.vehicle'),
      cell: ({ row }) => <VehicleCell {...row.original} />,
    }),
    columnHelper.accessor(({ assigned }) => assigned?.vehicle.capacityKg, {
      id: 'capacityKg',
      header: t('roster.columns.weight'),
      cell: ({ getValue }) => {
        const weight = getValue()
        return weight !== undefined && <bdi>{formatNumber(weight, language)}</bdi>
      },
    }),
    columnHelper.accessor(({ assigned }) => assigned?.vehicle.capacityLitres, {
      id: 'capacityLitres',
      header: t('roster.columns.volume'),
      cell: ({ getValue }) => {
        const volume = getValue()
        return volume !== undefined && <bdi>{formatNumber(volume, language)}</bdi>
      },
    }),
    columnHelper.accessor('assigned', {
      header: t('roster.columns.depots'),
      cell: ({ getValue }) => {
        const assigned = getValue()
        return assigned && <DepotsCell {...assigned} />
      },
    }),
    columnHelper.accessor(({ entry: { shift } }) => formatTimeRange(shift.start, shift.end), {
      id: 'shift',
      header: t('roster.columns.shift'),
      cell: ({ getValue }) => <bdi className={classes.oneLine}>{getValue()}</bdi>,
    }),
    columnHelper.accessor(({ entry }) => entry.status, {
      id: 'status',
      header: t('list.status'),
      cell: ({ getValue }) => <DriverStatus status={getValue()} />,
    }),
  ])
}

/**
 * The drivers on a date's roster, one row each, whatever their status: a driver who won't be planned
 * stays, and their status says why (ADR-062).
 */
export function RosterTable({
  rows,
  isPast,
}: {
  readonly rows: readonly RosterRow[]
  /** Whether the date has passed, so nobody can be added any more. */
  readonly isPast: boolean
}) {
  const { t } = useTranslation('fleet')
  const language = useLanguage()
  const columns = useMemo(() => columnsFor(t, language), [t, language])
  return (
    <DataTable
      caption={t('roster.caption')}
      columns={columns}
      rows={rows}
      getRowId={({ entry }) => entry.accountId}
      emptyText={isPast ? t('roster.pastEmpty') : t('roster.empty')}
    />
  )
}
