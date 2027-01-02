import { driverSchemaFor, type DriverFormValues, type ParsedDriver } from '@dispatchflow/schemas'
import { Group } from '@mantine/core'
import { useMemo, useState, type ReactNode } from 'react'
import { useWatch } from 'react-hook-form'
import { Trans, useTranslation } from 'react-i18next'
import { PhoneField } from '../../../components/form/fields/PhoneField.tsx'
import { SelectField } from '../../../components/form/fields/SelectField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import type { FieldFor } from '../../../components/form/decideWhereProblemShows.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import type { FormSave } from '../../../components/form/useFormSending.ts'
import { useSchemaForm, type SchemaFormApi } from '../../../components/form/useSchemaForm.ts'
import { driversQueryKey, type Drivers } from '../../../lib/useDrivers.ts'
import { fleetRegisterQueryKey, type FleetRegister } from '../../../lib/useFleetRegister.ts'
import { CancelButton } from '../CancelButton.tsx'
import { FleetRecordForm } from '../FleetRecordForm.tsx'
import { useSaveFleetRecord } from '../useSaveFleetRecord.ts'
import {
  driverAccountsQueryKey,
  useChangeDriver,
  useRegisterDriver,
  type Driver,
  type DriverAccount,
} from './driverQueries.ts'

type Vehicle = FleetRegister['vehicles'][number]

type DriverSchema = ReturnType<typeof driverSchemaFor>

/**
 * The driver form's schema, which refuses a default vehicle that is not in use, such as one that
 * goes out of use while the form is open.
 */
function useDriverSchema(vehicles: readonly Vehicle[]): DriverSchema {
  return useMemo(
    () => driverSchemaFor(new Set(vehicles.map(({ vehicleId }) => vehicleId))),
    [vehicles],
  )
}

/** What the form for a new driver holds as it opens. */
const EMPTY: DriverFormValues = {
  accountId: '',
  name: '',
  phone: '',
  defaultShift: { start: '', end: '' },
  defaultVehicleId: '',
}

/**
 * What is read again after a change: the drivers, and the register, which no driver's save changes
 * but which has the vehicle that someone else may have added for a driver just read.
 */
const REREAD_AFTER_A_CHANGE = [driversQueryKey, fleetRegisterQueryKey]

/** After a registration, the accounts that are still free too. */
const REREAD_AFTER_A_REGISTRATION = [...REREAD_AFTER_A_CHANGE, driverAccountsQueryKey]

/** Whether a driver's default vehicle is one of the vehicles in use. */
function hasVehicleInUse({ defaultVehicleId }: Driver, vehicles: readonly Vehicle[]): boolean {
  return vehicles.some(({ vehicleId }) => vehicleId === defaultVehicleId)
}

/**
 * A stored driver as the form holds them. A default vehicle that is not in use is left empty, for
 * the dispatcher to choose another: the core stores any vehicle, and a date's fill then skips the
 * driver (FR-189).
 */
function toFormValues(driver: Driver, vehicles: readonly Vehicle[]): DriverFormValues {
  const { accountId, name, phone, defaultShift, defaultVehicleId } = driver
  return {
    accountId,
    // Only an anonymized driver has no name or phone, and none of those is changed (BR-98).
    name: name ?? '',
    phone: phone ?? '',
    defaultShift: { start: defaultShift.start, end: defaultShift.end },
    defaultVehicleId: hasVehicleInUse(driver, vehicles) ? defaultVehicleId : '',
  }
}

/**
 * Whether the values are the stored driver's own, so nothing needs saving unless a save failed.
 */
function isUnchanged(driver: Driver, values: ParsedDriver): boolean {
  return (
    values.name === driver.name &&
    values.phone === driver.phone &&
    values.defaultShift.start === driver.defaultShift.start &&
    values.defaultShift.end === driver.defaultShift.end &&
    values.defaultVehicleId === driver.defaultVehicleId
  )
}

/**
 * Puts a refused shift on its field, since the core names no field for it. A refused name or phone
 * names its own (ADR-215), so it needs no entry.
 */
const findFieldForChangeRefusal: FieldFor<DriverFormValues> = (code) =>
  code === 'INVALID_SHIFT' ? 'defaultShift' : undefined

/** As {@link findFieldForChangeRefusal}, with the refusals of the account, which only a registration chooses. */
const findFieldForRegistrationRefusal: FieldFor<DriverFormValues> = (code, params) => {
  switch (code) {
    // An account that is not found is the one sent: a registration looks up nothing else.
    case 'NOT_FOUND':
    case 'DRIVER_ALREADY_REGISTERED':
    case 'NOT_AN_ACTIVE_DRIVER':
      return 'accountId'
    default:
      return findFieldForChangeRefusal(code, params)
  }
}

/** What the add form and the change form both take. */
interface DriverFormProps {
  /** The vehicles a driver may have by default: the active ones, as the register has them now. */
  readonly vehicles: readonly Vehicle[]
  /**
   * Called when the form is done with: the driver is saved, or the dispatcher cancels. The change
   * form also calls it when there is nothing to save, and when Reload finds the driver no longer
   * active.
   */
  readonly onClose: () => void
}

/** What the add form takes beside {@link DriverFormProps}. */
export interface AddDriverFormProps extends DriverFormProps {
  /** The driver accounts with no driver record, as they are now. */
  readonly accounts: readonly DriverAccount[]
}

/**
 * The form that registers a driver for an account (FR-06, FR-132, FR-189). A new driver has no
 * version, so none is sent. As every form that creates a record, it doesn't offer to send again
 * after a failure that may have stored it (ADR-222). A second save all the same is refused on the
 * account, which keys the record.
 */
export function AddDriverForm({ accounts, vehicles, onClose }: AddDriverFormProps) {
  const { t } = useTranslation('fleet')
  const schema = useDriverSchema(vehicles)
  const form = useSchemaForm(schema, { defaultValues: EMPTY })
  const save = useRegisterDriver()
  const saveDriver = useSaveFleetRecord(onClose, REREAD_AFTER_A_REGISTRATION)

  return (
    <DriverFields
      title={t('driverForm.addTitle')}
      form={form}
      schema={schema}
      vehicles={vehicles}
      save={save}
      fieldFor={findFieldForRegistrationRefusal}
      operation="create"
      firstField="accountId"
      onSubmit={(driver) => saveDriver(t('driverForm.saved'), () => save.mutateAsync(driver))}
      onCancel={onClose}
    >
      <SelectField
        control={form.control}
        name="accountId"
        label={t('driverForm.account')}
        description={t('driverForm.accountHint')}
        options={accounts.map(({ accountId, address }) => ({ value: accountId, label: address }))}
        required
      />
    </DriverFields>
  )
}

/** The change form's heading, which names the driver. */
export function ChangeDriverTitle({ driver }: { readonly driver: Driver }) {
  const { t } = useTranslation('fleet')
  return (
    <Trans
      t={t}
      i18nKey="driverForm.changeTitle"
      values={{ name: driver.name }}
      components={{ name: <bdi /> }}
    />
  )
}

/** What a reload reads: the drivers, with the vehicles in use as they are at the same time. */
export interface RereadDrivers {
  readonly drivers: Drivers['drivers']
  readonly vehicles: readonly Vehicle[]
}

/** What the change form takes beside {@link DriverFormProps}. */
export interface ChangeDriverFormProps extends DriverFormProps {
  /** The driver as the form opens, with their own `etag`. */
  readonly driver: Driver
  /**
   * Reads the drivers and the vehicles in use again, and gives both, or nothing when a read failed.
   * The page shows a failed read itself.
   */
  readonly onReread: () => Promise<RereadDrivers | undefined>
}

/**
 * The form that changes a driver (FR-06, FR-56, FR-132, FR-189). It sends every detail, at the
 * driver's own version as the form opened with it, so someone else's change in between is refused
 * rather than overwritten (BR-76, ADR-227). It sends nothing when no value changed and no save has
 * failed. A read of the drivers in the background changes neither the driver the form compares with
 * nor that version. Reload does: it shows the driver as they are now, for the dispatcher to change
 * again, and closes the form when they are no longer active. The account never changes, so the form
 * has no field for it.
 */
export function ChangeDriverForm({ vehicles, driver, onReread, onClose }: ChangeDriverFormProps) {
  const { t } = useTranslation('fleet')
  // The driver the form's values are compared with, whose version a save of them sends.
  const [basis, setBasis] = useState(driver)
  const schema = useDriverSchema(vehicles)
  const form = useSchemaForm(schema, { defaultValues: toFormValues(driver, vehicles) })
  const chosenVehicleId = useWatch({ control: form.control, name: 'defaultVehicleId' })
  // Only while no other vehicle is chosen: after that the hint would speak of the wrong one.
  const isVehicleNotInUse =
    !hasVehicleInUse(basis, vehicles) &&
    (chosenVehicleId === '' || chosenVehicleId === basis.defaultVehicleId)
  const save = useChangeDriver()
  const saveDriver = useSaveFleetRecord(onClose, REREAD_AFTER_A_CHANGE)

  return (
    <DriverFields
      title={<ChangeDriverTitle driver={basis} />}
      form={form}
      schema={schema}
      vehicles={vehicles}
      vehicleHint={isVehicleNotInUse ? t('driverForm.vehicleNotInUse') : undefined}
      save={save}
      fieldFor={findFieldForChangeRefusal}
      operation="write"
      firstField="name"
      onSubmit={async (values) => {
        // After a save that failed, the driver may no longer be what the form compares with: its
        // answer may be all that was lost. Values that match are sent all the same, so the core
        // refuses them as stale if the driver has changed since.
        if (save.error === null && isUnchanged(basis, values)) {
          onClose()
          return
        }
        const { accountId, ...details } = values
        await saveDriver(t('driverForm.saved'), () =>
          save.mutateAsync({ body: { accountId, details }, etag: basis.etag }),
        )
      }}
      onReload={async () => {
        const reread = await onReread()
        if (reread === undefined) {
          return false
        }
        const current = reread.drivers.find(({ accountId }) => accountId === basis.accountId)
        if (current?.active !== true) {
          onClose()
          return true
        }
        setBasis(current)
        form.reset(toFormValues(current, reread.vehicles))
        return true
      }}
      onCancel={onClose}
    />
  )
}

/** The card of either form: its heading, a driver's fields, and the save and cancel buttons. */
function DriverFields({
  title,
  form,
  schema,
  vehicles,
  vehicleHint,
  save,
  fieldFor,
  operation,
  firstField,
  onSubmit,
  onReload,
  onCancel,
  children,
}: {
  /** The card's heading: a change form's names the driver as the form holds them. */
  readonly title: ReactNode
  readonly form: SchemaFormApi<DriverSchema>
  readonly schema: DriverSchema
  readonly vehicles: readonly Vehicle[]
  /** What the vehicle's field says under its label, translated. */
  readonly vehicleHint?: string
  readonly save: FormSave
  readonly fieldFor: FieldFor<DriverFormValues>
  readonly operation: 'create' | 'write'
  readonly firstField: 'accountId' | 'name'
  readonly onSubmit: (driver: ParsedDriver) => Promise<void>
  /**
   * Reads the driver again, and takes from the answer what the next save needs or closes the form.
   * Says whether it could read.
   */
  readonly onReload?: () => Promise<boolean>
  readonly onCancel: () => void
  /** The fields that come before a driver's own details. */
  readonly children?: ReactNode
}) {
  const { t } = useTranslation('fleet')
  const { control } = form
  const vehicleOptions = useMemo(
    () => vehicles.map(({ vehicleId, name }) => ({ value: vehicleId, label: name })),
    [vehicles],
  )

  return (
    <FleetRecordForm
      heading={title}
      firstField={firstField}
      reloadTexts={{ reading: t('drivers.loading'), failed: t('driverForm.reloadFailed') }}
      form={form}
      schema={schema}
      save={save}
      fieldFor={fieldFor}
      operation={operation}
      onSubmit={onSubmit}
      onReload={onReload}
    >
      {children}
      <TextField control={control} name="name" label={t('driverForm.name')} required />
      <PhoneField control={control} name="phone" label={t('driverForm.phone')} required />
      <TimeWindowField
        control={control}
        name="defaultShift"
        legend={t('driverForm.shift')}
        description={t('driverForm.shiftHint')}
        required
      />
      <SelectField
        control={control}
        name="defaultVehicleId"
        label={t('driverForm.vehicle')}
        description={vehicleHint}
        options={vehicleOptions}
        required
      />
      <Group gap="sm">
        <SaveButton>{t('driverForm.save')}</SaveButton>
        <CancelButton onCancel={onCancel} />
      </Group>
    </FleetRecordForm>
  )
}
