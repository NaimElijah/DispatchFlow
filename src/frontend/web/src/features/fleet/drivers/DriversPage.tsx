import { formatTimeRange } from '@dispatchflow/formatters'
import { Button, Stack, Text } from '@mantine/core'
import type { TFunction } from 'i18next'
import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { formatPhoneNumber } from '../../../components/form/fields/formatPhoneNumber.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useDrivers } from '../../../lib/useDrivers.ts'
import { useFleetRegister, type FleetRegister } from '../../../lib/useFleetRegister.ts'
import { useOpenForm } from '../useOpenForm.ts'
import { VehicleName } from '../VehicleName.tsx'
import { useDriverAccounts, type Driver } from './driverQueries.ts'
import { AddDriver, ChangeDriver } from './OpenDriverForm.tsx'

/** The register's vehicles, before it is read. */
const NO_VEHICLES: FleetRegister['vehicles'] = []

const listVehiclesInUse = (vehicles: FleetRegister['vehicles']) =>
  vehicles.filter(({ active }) => active)

/** A driver of the list, with their default vehicle when the fleet register has it. */
interface DriverRow {
  readonly driver: Driver
  readonly vehicle: FleetRegister['vehicles'][number] | undefined
}

const columnHelper = createDataTableColumns<DriverRow>()

function columnsFor(
  t: TFunction<'fleet'>,
  changeButtonId: (accountId: string) => string,
  /** Opens a driver's form, or nothing while a form is open or the vehicles can't be read. */
  onOpen: ((driver: Driver) => void) | undefined,
) {
  return columnHelper.columns([
    columnHelper.accessor(({ driver }) => driver.name, {
      id: 'name',
      header: t('drivers.columns.name'),
      // Only an anonymized driver has no name (BR-98).
      cell: ({ getValue }) => <bdi>{getValue() ?? t('drivers.anonymized')}</bdi>,
    }),
    columnHelper.accessor(({ driver: { phone } }) => phone && formatPhoneNumber(phone), {
      id: 'phone',
      header: t('drivers.columns.phone'),
    }),
    columnHelper.accessor(
      ({ driver: { defaultShift } }) => formatTimeRange(defaultShift.start, defaultShift.end),
      { id: 'shift', header: t('drivers.columns.shift') },
    ),
    columnHelper.accessor('vehicle', {
      header: t('drivers.columns.vehicle'),
      cell: ({ getValue }) => {
        const vehicle = getValue()
        if (vehicle === undefined) {
          return <StatusBadge tone="warning">{t('drivers.unknownVehicle')}</StatusBadge>
        }
        return <VehicleName vehicle={vehicle} />
      },
    }),
    columnHelper.accessor(({ driver }) => driver.active, {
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
      cell: ({
        row: {
          original: { driver },
        },
      }) =>
        driver.active && (
          <Button
            id={changeButtonId(driver.accountId)}
            variant="default"
            size="xs"
            aria-label={t('list.changeNamed', { name: driver.name })}
            disabled={onOpen === undefined}
            onClick={() => onOpen?.(driver)}
          >
            {t('list.change')}
          </Button>
        ),
    }),
  ])
}

/**
 * The company's drivers (FR-06): the list, with their phone and defaults, and the form that adds one
 * or changes one in a card above it. A retired or anonymized driver stays on the list (BR-43,
 * BR-98), and can't be changed: the core changes only an active driver. The names and phones are
 * personal data: they stay in TanStack Query's memory (NFR-230), and no title or address holds one
 * (ADR-076).
 */
export function DriversPage() {
  const { t } = useTranslation('fleet')
  const { t: tShell } = useTranslation('shell')
  const title = t('drivers.title')
  usePageTitle(title)
  const drivers = useDrivers()
  const register = useFleetRegister()
  const accounts = useDriverAccounts()
  const { open, setOpen, close, addButtonId, changeButtonId } = useOpenForm<Driver>()

  const vehicles = register.data?.vehicles ?? NO_VEHICLES
  const activeVehicles = useMemo(() => listVehiclesInUse(vehicles), [vehicles])
  const isFormOpen = open !== undefined
  // A change made from vehicles that couldn't be read again would offer the old ones.
  const isRegisterBehind = register.isError || register.failureCount > 0
  // The vehicle comes with the row, not through the columns: new columns make every button anew, and
  // a read in the background would drop the focus that is on one.
  const columns = useMemo(() => {
    const openChangeForm = (driver: Driver) =>
      setOpen({ kind: 'change', id: driver.accountId, record: driver, etag: driver.etag })
    return columnsFor(
      t,
      changeButtonId,
      isFormOpen || isRegisterBehind ? undefined : openChangeForm,
    )
  }, [t, changeButtonId, setOpen, isFormOpen, isRegisterBehind])
  // A list whose vehicles aren't read yet would say that none is in the fleet.
  const rows = useMemo(() => {
    if (register.data === undefined) {
      return undefined
    }
    const vehiclesById = new Map(register.data.vehicles.map((each) => [each.vehicleId, each]))
    return drivers.data?.drivers.map((driver) => ({
      driver,
      vehicle: vehiclesById.get(driver.defaultVehicleId),
    }))
  }, [drivers.data, register.data])

  const reads = [drivers, register, accounts]
  const error = reads.find((read) => read.error !== null)?.error

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.fleet'), title]}>
        <Button
          id={addButtonId}
          disabled={isFormOpen || rows === undefined || accounts.data === undefined}
          // A new driver has no version, so the form has none to send.
          onClick={() => setOpen({ kind: 'add', etag: null })}
        >
          {t('drivers.add')}
        </Button>
      </PageHeader>
      {open?.kind === 'add' && accounts.data !== undefined && (
        <AddDriver accounts={accounts.data.accounts} vehicles={activeVehicles} onClose={close} />
      )}
      {open?.kind === 'change' && (
        <ChangeDriver
          driver={open.record}
          vehicles={activeVehicles}
          onReread={async () => {
            // The vehicles too: the driver may have one that was added since they were read.
            const [driversRead, registerRead] = await Promise.all([
              drivers.refetch(),
              register.refetch(),
            ])
            return driversRead.isSuccess && registerRead.isSuccess
              ? {
                  drivers: driversRead.data.drivers,
                  vehicles: listVehiclesInUse(registerRead.data.vehicles),
                }
              : undefined
          }}
          onClose={close}
        />
      )}
      <Card>
        <Stack>
          {error instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={error.failure}
              onRetry={() => {
                // All three: a driver may have a vehicle added since the others were read.
                for (const read of reads) {
                  void read.refetch()
                }
              }}
            />
          )}
          {(drivers.isPending || register.isPending) && <Text>{t('drivers.loading')}</Text>}
          {rows !== undefined && (
            <DataTable
              caption={t('drivers.caption')}
              columns={columns}
              rows={rows}
              getRowId={({ driver }) => driver.accountId}
              emptyText={t('drivers.empty')}
            />
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
