import { formatNumber, formatTimeRange } from '@dispatchflow/formatters'
import { Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { SelectField } from '../../../components/form/fields/SelectField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { VehicleName } from '../VehicleName.tsx'
import { driverName } from './driverName.ts'
import type { RosterEditing } from './rosterEditing.ts'
import classes from './RosterOnDate.module.css'
import type { RosterEntry } from './rosterQueries.ts'
import { RosterRow } from './row/RosterRow.tsx'
import { joinVehiclesWithDepots, type RosteredDriver, type RosterVehicle } from './rosterRows.ts'
import { useRosterRow } from './row/rosterRowState.ts'
import { RowFormElement } from './row/RowForm.tsx'

const columnHelper = createDataTableColumns<RosteredDriver>()

/**
 * A vehicle's name, shown as a warning when the vehicle is retired. A vehicle that the fleet
 * register lacks shows a warning that says so instead.
 */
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

/**
 * The vehicle a driver takes. A fill may still give a `NOT_SET` driver their default vehicle, and
 * never a `NO_VEHICLE` one. It is a list to choose from while it can be changed.
 */
function VehicleCell() {
  const { t } = useTranslation('fleet')
  const { name, canChangeVehicle, stored, vehicle, vehicleOptions, control } = useRosterRow()
  if (canChangeVehicle) {
    return (
      <>
        <SelectField
          control={control}
          name="vehicleId"
          label={t('roster.vehicleOf', { name })}
          options={vehicleOptions}
          placeholder={t('roster.vehicleNotSet')}
          isInCell
        />
        {vehicle?.vehicle.active === false && (
          <StatusBadge tone="warning">{t('list.retired')}</StatusBadge>
        )}
      </>
    )
  }
  if (stored.vehicle.kind === 'NOT_SET') {
    return <StatusBadge tone="warning">{t('roster.vehicleNotSet')}</StatusBadge>
  }
  if (stored.vehicle.kind === 'NO_VEHICLE') {
    return t('roster.noVehicle')
  }
  return (
    <>
      <RosterVehicleName vehicle={vehicle?.vehicle} />
      {vehicle && (
        <>
          {' · '}
          <bdi>{vehicle.vehicle.plate}</bdi>
        </>
      )}
    </>
  )
}

/** A driver's hours on the date, as fields while they can be changed. */
function ShiftCell() {
  const { t } = useTranslation('fleet')
  const { name, canChangeShift, stored, control } = useRosterRow()
  if (canChangeShift) {
    return (
      <TimeWindowField
        control={control}
        name="shift"
        legend={t('roster.shiftOf', { name })}
        required
        isInCell
      />
    )
  }
  return (
    <bdi className={classes.oneLine}>{formatTimeRange(stored.shift.start, stored.shift.end)}</bdi>
  )
}

/**
 * How much the row's vehicle carries. While the vehicle can be changed, it is the one chosen in the
 * row, so its figures show before the choice is saved.
 */
function CapacityCell({ of }: { readonly of: 'capacityKg' | 'capacityLitres' }) {
  const language = useLanguage()
  const { vehicle } = useRosterRow()
  return vehicle && <bdi>{formatNumber(vehicle.vehicle[of], language)}</bdi>
}

/**
 * The row's save button, while something in the row can be changed, and whether what the row holds
 * is saved, for a screen reader too.
 */
function SaveCell() {
  const { t } = useTranslation('fleet')
  const { t: tCommon } = useTranslation('common')
  const { name, canChangeShift, canChangeVehicle, formId, sending, outcome } = useRosterRow()
  return (
    <>
      {(canChangeShift || canChangeVehicle) && (
        <RowFormElement formId={formId} sending={sending}>
          <SaveButton isMainAction={false} label={t('roster.saveOf', { name })}>
            {tCommon('save')}
          </SaveButton>
        </RowFormElement>
      )}
      {/* Always there, so a screen reader announces what is said in it. */}
      <Text size="xs" aria-live="polite" className={classes.saveOutcome}>
        {outcome}
      </Text>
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
function DepotsCell() {
  const { t } = useTranslation('fleet')
  const { vehicle } = useRosterRow()
  if (vehicle === undefined) {
    return null
  }
  const { startDepot, endDepot } = vehicle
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

/** Whether a driver's record and account let them be planned, and if not, why (ADR-062, FR-193). */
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

function columnsFor(t: TFunction<'fleet'>, isPast: boolean) {
  const shown = columnHelper.columns([
    columnHelper.accessor('driver', {
      header: t('roster.columns.driver'),
      cell: ({ getValue }) => <bdi>{driverName(t, getValue())}</bdi>,
    }),
    columnHelper.display({
      id: 'vehicle',
      header: t('roster.columns.vehicle'),
      cell: () => <VehicleCell />,
    }),
    columnHelper.display({
      id: 'capacityKg',
      header: t('roster.columns.weight'),
      cell: () => <CapacityCell of="capacityKg" />,
    }),
    columnHelper.display({
      id: 'capacityLitres',
      header: t('roster.columns.volume'),
      cell: () => <CapacityCell of="capacityLitres" />,
    }),
    columnHelper.display({
      id: 'depots',
      header: t('roster.columns.depots'),
      cell: () => <DepotsCell />,
    }),
    columnHelper.display({
      id: 'shift',
      header: t('roster.columns.shift'),
      cell: () => <ShiftCell />,
    }),
    columnHelper.accessor(({ entry }) => entry.status, {
      id: 'status',
      header: t('list.status'),
      cell: ({ getValue }) => <DriverStatus status={getValue()} />,
    }),
  ])
  if (isPast) {
    return shown
  }
  return [
    ...shown,
    columnHelper.display({ id: 'actions', header: t('list.actions'), cell: () => <SaveCell /> }),
  ]
}

/** What the table of the drivers on the date takes. */
export interface RosterTableProps {
  readonly rows: readonly RosteredDriver[]
  readonly editing: RosterEditing
  /**
   * The account ID of the driver added last while the focus was still in their row: the focus goes
   * to their vehicle.
   */
  readonly added: string | undefined
  /** Called when a save took away the fields that had the focus. */
  readonly onNothingLeft: () => void
}

/**
 * The drivers on a date's roster, one row each, whatever their status: a driver whose record or
 * account keeps them out of plans stays, and their status says why (ADR-062). Until the date
 * passes, a row changes its driver's shift and vehicle, and saves them with its own button. For a
 * driver who can't be planned, it can only take their vehicle off.
 */
export function RosterTable({ rows, editing, added, onNothingLeft }: RosterTableProps) {
  const { t } = useTranslation('fleet')
  const { isPast, register } = editing
  const columns = useMemo(() => columnsFor(t, isPast), [t, isPast])
  const vehiclesById = useMemo(() => joinVehiclesWithDepots(register), [register])
  return (
    <DataTable
      caption={t('roster.caption')}
      columns={columns}
      rows={rows}
      getRowId={({ entry }) => entry.accountId}
      emptyText={isPast ? t('roster.pastEmpty') : t('roster.empty')}
      aroundRow={(rostered, tableRow, columnCount) => (
        <RosterRow
          rostered={rostered}
          editing={editing}
          vehiclesById={vehiclesById}
          takesFocus={rostered.entry.accountId === added}
          onNothingLeft={onNothingLeft}
          columnCount={columnCount}
        >
          {tableRow}
        </RosterRow>
      )}
    />
  )
}
