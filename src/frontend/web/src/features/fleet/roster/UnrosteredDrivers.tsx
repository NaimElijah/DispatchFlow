import { formatTimeRange } from '@dispatchflow/formatters'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { VehicleName } from '../VehicleName.tsx'
import type { UnrosteredDriver } from './rosterRows.ts'

const columnHelper = createDataTableColumns<UnrosteredDriver>()

function columnsFor(t: TFunction<'fleet'>) {
  return columnHelper.columns([
    columnHelper.accessor(({ driver }) => driver.name, {
      id: 'name',
      header: t('drivers.columns.name'),
    }),
    columnHelper.accessor(
      ({ driver: { defaultShift } }) => formatTimeRange(defaultShift.start, defaultShift.end),
      { id: 'shift', header: t('drivers.columns.shift') },
    ),
    columnHelper.accessor('vehicle', {
      header: t('drivers.columns.vehicle'),
      cell: ({ getValue }) => {
        const vehicle = getValue()
        return vehicle === undefined ? (
          t('drivers.unknownVehicle')
        ) : (
          <VehicleName vehicle={vehicle} />
        )
      },
    }),
  ])
}

/** The active drivers who aren't on the date yet, with the defaults a fill would give them. */
export function UnrosteredDrivers({
  unrostered,
}: {
  readonly unrostered: readonly UnrosteredDriver[]
}) {
  const { t } = useTranslation('fleet')
  const columns = useMemo(() => columnsFor(t), [t])
  return (
    <DataTable
      caption={t('roster.unrostered')}
      columns={columns}
      rows={unrostered}
      getRowId={({ driver }) => driver.accountId}
      emptyText=""
    />
  )
}
