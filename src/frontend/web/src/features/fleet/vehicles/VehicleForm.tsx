import { vehicleSchema, type ParsedVehicle, type VehicleFormValues } from '@dispatchflow/schemas'
import { Group } from '@mantine/core'
import { useMemo, useState, type ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { SelectField } from '../../../components/form/fields/SelectField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import type { FieldFor } from '../../../components/form/decideWhereProblemShows.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import type { FormSave } from '../../../components/form/useFormSending.ts'
import { useSchemaForm, type SchemaFormApi } from '../../../components/form/useSchemaForm.ts'
import type { FleetRegister, VersionedFleetRegister } from '../../../lib/useFleetRegister.ts'
import { CancelButton } from '../CancelButton.tsx'
import { FleetRecordForm } from '../FleetRecordForm.tsx'
import { useSaveFleetRecord } from '../useSaveFleetRecord.ts'
import {
  useAddVehicle,
  useChangeVehicle,
  type Vehicle,
  type VehicleDetails,
} from './vehicleQueries.ts'

/** The decimals a weight or a volume takes (ADR-061). */
const AMOUNT_DECIMALS = 2

type Depot = FleetRegister['depots'][number]

/** A stored vehicle as the form holds it. */
function toFormValues(vehicle: Vehicle): VehicleFormValues {
  const { name, plate, capacityKg, capacityLitres, startDepotId, endDepotId } = vehicle
  return { name, plate, capacityKg, capacityLitres, startDepotId, endDepotId }
}

/**
 * Whether the values are the stored vehicle's own, so nothing needs saving unless a save failed.
 */
function isUnchanged(vehicle: Vehicle, values: ParsedVehicle): boolean {
  return (
    values.name === vehicle.name &&
    values.plate === vehicle.plate &&
    values.capacityKg === vehicle.capacityKg &&
    values.capacityLitres === vehicle.capacityLitres &&
    values.startDepotId === vehicle.startDepotId &&
    values.endDepotId === vehicle.endDepotId
  )
}

/** The field each measure of a refused capacity belongs to. */
const FIELD_OF_MEASURE = new Map<unknown, 'capacityKg' | 'capacityLitres'>([
  ['WEIGHT', 'capacityKg'],
  ['VOLUME', 'capacityLitres'],
])

/**
 * Returns what finds the field of a refusal the core names no field for. A name or plate that can't
 * be accepted as written names its own field (ADR-215), so it needs no entry here. A refusal of one
 * that another vehicle already has names none.
 *
 * @param sent the vehicle as the refused save sent it: a refused depot is told apart by its ID, and
 *   the form may have changed since
 */
function buildFieldFinder(sent: VehicleDetails | undefined): FieldFor<VehicleFormValues> {
  return (code, params) => {
    switch (code) {
      case 'DUPLICATE_VEHICLE_NAME':
        return 'name'
      case 'DUPLICATE_PLATE':
        return 'plate'
      case 'QUANTITY_OUT_OF_RANGE':
        return FIELD_OF_MEASURE.get(params.measure)
      case 'UNKNOWN_DEPOT':
        // The core checks the start depot first, so a refused depot that was chosen for both goes
        // on the start field.
        if (params.depot === sent?.startDepotId) {
          return 'startDepotId'
        }
        return params.depot === sent?.endDepotId ? 'endDepotId' : undefined
      default:
        return undefined
    }
  }
}

/** What the add form and the change form both take. */
interface VehicleFormProps {
  /** The depots a vehicle may start and end at: the active ones, as the register has them now. */
  readonly depots: readonly Depot[]
  /**
   * Reads the register again, and gives it, or nothing when the read failed. The page shows a failed
   * read itself.
   */
  readonly onReread: () => Promise<VersionedFleetRegister | undefined>
  /**
   * Called when the form is done with: the vehicle is saved, the dispatcher cancelled or saved no
   * change, or a Reload found the vehicle no longer in use.
   */
  readonly onClose: () => void
}

/** What the add form takes beside {@link VehicleFormProps}. */
export interface AddVehicleFormProps extends VehicleFormProps {
  /** The register's newest `ETag`. The form sends the one it opens with, until it is reloaded. */
  readonly etag: string | null
}

/**
 * The form that adds a vehicle (FR-05, FR-131). It sends the register's version as it was when the
 * form opened, so if a save was stored and only its answer was lost, saving again is refused as
 * stale (BR-76). As every form that creates a record, it doesn't offer to send again after a
 * failure that may have stored it (ADR-222). Reload takes the register's new version and keeps what
 * was typed. A save after it can't store the vehicle twice, since no two active vehicles share a
 * name or a plate (BR-48). When the company has one depot in use, the form starts with it as both
 * depots.
 */
export function AddVehicleForm({ depots, etag, onReread, onClose }: AddVehicleFormProps) {
  const { t } = useTranslation('fleet')
  const [version, setVersion] = useState(etag)
  const onlyDepotId = depots.length === 1 ? depots[0].depotId : ''
  const form = useSchemaForm(vehicleSchema, {
    // The capacities are left out: a number field shows no value as an empty box.
    defaultValues: { name: '', plate: '', startDepotId: onlyDepotId, endDepotId: onlyDepotId },
  })
  const save = useAddVehicle()
  const saveToRegister = useSaveFleetRecord(onClose)

  return (
    <VehicleFields
      title={t('vehicleForm.addTitle')}
      form={form}
      depots={depots}
      save={save}
      sent={save.variables?.body}
      operation="create"
      onSubmit={(vehicle) =>
        saveToRegister(t('vehicleForm.saved'), () =>
          save.mutateAsync({ body: vehicle, etag: version }),
        )
      }
      onReload={async () => {
        const reread = await onReread()
        if (reread === undefined) {
          return false
        }
        setVersion(reread.etag)
        return true
      }}
      onCancel={onClose}
    />
  )
}

/** What the change form takes beside {@link VehicleFormProps}. */
export interface ChangeVehicleFormProps extends VehicleFormProps {
  /** The vehicle as the form opens. */
  readonly vehicle: Vehicle
  /** The register's `ETag` the vehicle was read with. */
  readonly etag: string
}

/** The vehicle the form's values are compared with, and the version a save of them sends. */
interface Basis {
  readonly vehicle: Vehicle
  readonly etag: string
}

/**
 * The form that changes a vehicle (FR-05, FR-131). It sends every detail at the version the form
 * opened with or was last reloaded at, so someone else's change in between is refused rather than
 * overwritten (BR-76). When nothing changed and no save failed, it sends nothing and closes.
 *
 * A read of the register in the background changes neither the values it compares with nor its
 * version. Reload does: it shows the vehicle as it is now, for the dispatcher to change again, and
 * closes the form when the vehicle is no longer in use.
 */
export function ChangeVehicleForm({
  depots,
  vehicle,
  etag,
  onReread,
  onClose,
}: ChangeVehicleFormProps) {
  const { t } = useTranslation('fleet')
  const [basis, setBasis] = useState<Basis>({ vehicle, etag })
  const form = useSchemaForm(vehicleSchema, { defaultValues: toFormValues(vehicle) })
  const save = useChangeVehicle()
  const saveToRegister = useSaveFleetRecord(onClose)
  const { vehicleId } = vehicle

  return (
    <VehicleFields
      title={
        <Trans
          t={t}
          i18nKey="vehicleForm.changeTitle"
          values={{ name: basis.vehicle.name }}
          components={{ name: <bdi /> }}
        />
      }
      form={form}
      depots={depots}
      save={save}
      sent={save.variables?.body.details}
      operation="write"
      onSubmit={async (details) => {
        // After a save that failed, the vehicle may no longer be what the form compares with, since
        // the save's answer may be all that was lost. Values that match what the form compares with
        // are sent all the same, so the core refuses them as stale if the register has moved on.
        if (save.error === null && isUnchanged(basis.vehicle, details)) {
          onClose()
          return
        }
        await saveToRegister(t('vehicleForm.saved'), () =>
          save.mutateAsync({ body: { vehicleId, details }, etag: basis.etag }),
        )
      }}
      onReload={async () => {
        const reread = await onReread()
        if (reread === undefined) {
          return false
        }
        const current = reread.register.vehicles.find((each) => each.vehicleId === vehicleId)
        if (current?.active !== true || reread.etag === null) {
          onClose()
          return true
        }
        setBasis({ vehicle: current, etag: reread.etag })
        form.reset(toFormValues(current))
        return true
      }}
      onCancel={onClose}
    />
  )
}

/** The card of either form: its heading, a vehicle's fields, and the save and cancel buttons. */
function VehicleFields({
  title,
  form,
  depots,
  save,
  sent,
  operation,
  onSubmit,
  onReload,
  onCancel,
}: {
  /** The card's heading: a change form's names the vehicle as the form holds it. */
  readonly title: ReactNode
  readonly form: SchemaFormApi<typeof vehicleSchema>
  readonly depots: readonly Depot[]
  readonly save: FormSave
  /** The vehicle as the last save sent it, when one was sent. */
  readonly sent: VehicleDetails | undefined
  readonly operation: 'create' | 'write'
  readonly onSubmit: (vehicle: ParsedVehicle) => Promise<void>
  /**
   * Reads the register again, and takes from it what the next save needs or closes the form. Says
   * whether it could read.
   */
  readonly onReload: () => Promise<boolean>
  readonly onCancel: () => void
}) {
  const { t } = useTranslation('fleet')
  const { control } = form
  const fieldFor = useMemo(() => buildFieldFinder(sent), [sent])
  const depotOptions = useMemo(
    () => depots.map(({ depotId, name }) => ({ value: depotId, label: name })),
    [depots],
  )

  return (
    <FleetRecordForm
      heading={title}
      firstField="name"
      reloadTexts={{ reading: t('vehicles.loading'), failed: t('vehicleForm.reloadFailed') }}
      form={form}
      schema={vehicleSchema}
      save={save}
      fieldFor={fieldFor}
      operation={operation}
      onSubmit={onSubmit}
      onReload={onReload}
    >
      <TextField control={control} name="name" label={t('vehicleForm.name')} required />
      <TextField
        control={control}
        name="plate"
        dir="ltr"
        label={t('vehicleForm.plate')}
        description={t('vehicleForm.plateHint')}
        required
      />
      <NumberField
        control={control}
        name="capacityKg"
        label={t('vehicleForm.weight')}
        unit="kg"
        decimals={AMOUNT_DECIMALS}
        required
      />
      <NumberField
        control={control}
        name="capacityLitres"
        label={t('vehicleForm.volume')}
        unit="litres"
        decimals={AMOUNT_DECIMALS}
        required
      />
      <SelectField
        control={control}
        name="startDepotId"
        label={t('vehicleForm.startDepot')}
        options={depotOptions}
        required
      />
      <SelectField
        control={control}
        name="endDepotId"
        label={t('vehicleForm.endDepot')}
        options={depotOptions}
        required
      />
      <Group gap="sm">
        <SaveButton>{t('vehicleForm.save')}</SaveButton>
        <CancelButton onCancel={onCancel} />
      </Group>
    </FleetRecordForm>
  )
}
