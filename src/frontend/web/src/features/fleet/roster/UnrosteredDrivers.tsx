import { formatTimeRange } from '@dispatchflow/formatters'
import { Button, Group } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useContext, useEffect, useId, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { AddShiftRow, type OpenShift } from './row/AddShiftRow.tsx'
import { AddShiftContext } from './row/addShiftState.ts'
import { driverName } from './driverName.ts'
import classes from './RosterOnDate.module.css'
import type { RosterEditing } from './rosterEditing.ts'
import type { UnrosteredDriver } from './rosterRows.ts'
import { RosterVehicleName } from './RosterTable.tsx'
import { RowFormElement } from './row/RowForm.tsx'

const columnHelper = createDataTableColumns<OpenShift>()

/**
 * A driver's default shift, or the fields for a shift while the driver is being added to the date.
 */
function ShiftCell({ driver: { defaultShift } }: UnrosteredDriver) {
  const { t } = useTranslation('fleet')
  const adding = useContext(AddShiftContext)
  if (adding === undefined) {
    return (
      <bdi className={classes.oneLine}>{formatTimeRange(defaultShift.start, defaultShift.end)}</bdi>
    )
  }
  return (
    <TimeWindowField
      control={adding.control}
      name="shift"
      legend={t('roster.shiftOf', { name: adding.name })}
      required
      isInCell
    />
  )
}

/** The button that opens a driver's shift, or the ones that save and cancel it. */
function ActionsCell({
  driver,
  buttonId,
  onOpen,
}: {
  readonly driver: OpenShift
  readonly buttonId: string
  readonly onOpen: (driver: OpenShift) => void
}) {
  const { t } = useTranslation('fleet')
  const { t: tCommon } = useTranslation('common')
  const adding = useContext(AddShiftContext)
  if (adding === undefined) {
    return (
      <Button
        id={buttonId}
        variant="default"
        size="xs"
        aria-label={t('roster.addShiftFor', { name: driverName(t, driver.driver) })}
        onClick={() => onOpen(driver)}
      >
        {t('roster.addShift')}
      </Button>
    )
  }
  const { name, formId, sending, onCancel } = adding
  return (
    <RowFormElement formId={formId} sending={sending}>
      <Group gap="xs" wrap="nowrap">
        <SaveButton isMainAction={false} label={t('roster.saveOf', { name })}>
          {tCommon('save')}
        </SaveButton>
        <Button
          variant="default"
          size="xs"
          aria-label={t('roster.cancelOf', { name })}
          disabled={sending.pending}
          onClick={onCancel}
        >
          {t('cancel')}
        </Button>
      </Group>
    </RowFormElement>
  )
}

function columnsFor(
  t: TFunction<'fleet'>,
  buttonIdOf: (accountId: string) => string,
  onOpen: (driver: OpenShift) => void,
) {
  return columnHelper.columns([
    columnHelper.accessor(({ driver }) => driver.name, {
      id: 'name',
      header: t('drivers.columns.name'),
    }),
    columnHelper.display({
      id: 'shift',
      header: t('drivers.columns.shift'),
      cell: ({ row }) => <ShiftCell {...row.original} />,
    }),
    columnHelper.accessor('vehicle', {
      header: t('drivers.columns.vehicle'),
      cell: ({ getValue }) => <RosterVehicleName vehicle={getValue()} />,
    }),
    columnHelper.display({
      id: 'actions',
      header: t('list.actions'),
      cell: ({ row: { original } }) => (
        <ActionsCell
          driver={original}
          buttonId={buttonIdOf(original.driver.accountId)}
          onOpen={onOpen}
        />
      ),
    }),
  ])
}

/** What the list of the drivers who aren't on the date takes. */
export interface UnrosteredDriversProps {
  readonly unrostered: readonly UnrosteredDriver[]
  readonly editing: RosterEditing
  /** Called once a driver is on the date, with their account ID, if the focus is to go to their row. */
  readonly onRostered: (accountId: string) => void
}

/**
 * The drivers whose record is active and who aren't on the date yet, each with their default shift
 * and vehicle and a button that adds them with a shift of their own. One whose account is no longer
 * an active driver is listed too, and adding them is refused (ADR-062). A driver whose shift is
 * open stays on the list when a fill or someone else adds them meanwhile, so what was typed isn't
 * lost.
 */
export function UnrosteredDrivers({ unrostered, editing, onRostered }: UnrosteredDriversProps) {
  const { t } = useTranslation('fleet')
  const id = useId()
  const [open, setOpen] = useState<readonly OpenShift[]>([])
  // An object for each cancel, so a second cancel of the same driver moves the focus too.
  const [cancelled, setCancelled] = useState<{ readonly accountId: string }>()
  useEffect(() => {
    if (cancelled !== undefined) {
      document.getElementById(`${id}-${cancelled.accountId}`)?.focus()
    }
  }, [cancelled, id])

  const { etag } = editing.read
  // Never built anew for a new version: new columns make every cell anew, and that would drop the
  // focus, the click or the digits that are in one.
  const columns = useMemo(
    () =>
      columnsFor(
        t,
        (accountId) => `${id}-${accountId}`,
        (driver) => setOpen((shifts) => [...shifts, driver]),
      ),
    [t, id],
  )
  const rows = useMemo(() => {
    const isListed = ({ driver }: OpenShift) =>
      unrostered.some((each) => each.driver.accountId === driver.accountId)
    return [
      ...unrostered.map((each) => ({ ...each, etag })),
      ...open.filter((shift) => !isListed(shift)),
    ]
  }, [unrostered, open, etag])
  const closeShiftRow = (accountId: string) =>
    setOpen((shifts) => shifts.filter(({ driver }) => driver.accountId !== accountId))

  return (
    <DataTable
      caption={t('roster.unrostered')}
      columns={columns}
      rows={rows}
      getRowId={({ driver }) => driver.accountId}
      emptyText={t('roster.everyoneRostered')}
      aroundRow={({ driver: { accountId } }, tableRow, columnCount) => {
        const shift = open.find(({ driver }) => driver.accountId === accountId)
        return shift === undefined ? (
          tableRow
        ) : (
          <AddShiftRow
            open={shift}
            editing={editing}
            onCancel={() => {
              closeShiftRow(accountId)
              setCancelled({ accountId })
            }}
            onRostered={(hadFocus) => {
              closeShiftRow(accountId)
              if (hadFocus) {
                onRostered(accountId)
              }
            }}
            columnCount={columnCount}
          >
            {tableRow}
          </AddShiftRow>
        )
      }}
    />
  )
}
