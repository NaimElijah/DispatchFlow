import { NO_VEHICLE, rosterRowSchemaFor, type RosterRowFormValues } from '@dispatchflow/schemas'
import { Alert } from '@mantine/core'
import type { TFunction } from 'i18next'
import {
  useEffect,
  useEffectEvent,
  useId,
  useLayoutEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { SelectOption } from '../../../../components/form/fields/SelectField.tsx'
import type { FieldFor } from '../../../../components/form/decideWhereProblemShows.ts'
import { useFormSending } from '../../../../components/form/useFormSending.ts'
import { useSchemaForm } from '../../../../components/form/useSchemaForm.ts'
import { requireBody, isRefusedWith, type Answer } from '../../../../lib/coreCalls.ts'
import type { RequestFailure } from '../../../../lib/problems.ts'
import type { FleetRegister } from '../../../../lib/useFleetRegister.ts'
import { useFormReload } from '../../useFormReload.ts'
import { driverName } from '../driverName.ts'
import {
  applyChange,
  findChanges,
  toFormValues,
  vehicleIdOf,
  type RosterChange,
  type RowChoices,
} from './rosterChanges.ts'
import type { RosterEditing } from '../rosterEditing.ts'
import { useSaveRosterRow, type DayRoster, type RosterEntry } from '../rosterQueries.ts'
import type { RosteredDriver, RosterVehicle } from '../rosterRows.ts'
import { RosterRowContext } from './rosterRowState.ts'
import { mayBeStored, rowFailureWords } from './rowFailureWords.ts'
import { RowForm } from './RowForm.tsx'

/** What a row's values are compared with, and the version a save of them sends. */
interface Basis extends RowChoices {
  readonly etag: string | null
  /**
   * The read of the roster it comes from. After a save, the latest read as the change was stored,
   * which may not have the change yet.
   */
  readonly read: Answer<DayRoster> | undefined
  /** Whether the values come from a read, so the fields must take them; a save's are in already. */
  readonly isRead: boolean
}

const buildBasis = ({ shift, vehicle }: RosterEntry, read: Answer<DayRoster>): Basis => ({
  shift,
  vehicle,
  etag: read.etag,
  read,
  isRead: true,
})

/** The fields of the refusals the core names no field for. */
const findFieldForRefusal: FieldFor<RosterRowFormValues> = (code) => {
  switch (code) {
    case 'INVALID_SHIFT':
    case 'NONEXISTENT_LOCAL_TIME':
      return 'shift'
    case 'VEHICLE_ALREADY_ASSIGNED':
    case 'VEHICLE_NOT_ACTIVE':
      return 'vehicleId'
    default:
      return undefined
  }
}

/**
 * What a row's vehicle can be: none, the driver's own, or one in use that nobody else has. A driver
 * who can't be planned gets only the first two.
 */
function vehicleOptionsOf(
  t: TFunction<'fleet'>,
  { vehicles }: FleetRegister,
  own: string | undefined,
  isFree: (vehicle: FleetRegister['vehicles'][number]) => boolean,
): readonly SelectOption[] {
  const offered = vehicles
    .filter((vehicle) => vehicle.vehicleId === own || isFree(vehicle))
    .map(({ vehicleId, name, plate }) => ({ value: vehicleId, label: `${name} · ${plate}` }))
  const isOwnUnknown = own !== undefined && !vehicles.some(({ vehicleId }) => vehicleId === own)
  return [
    { value: NO_VEHICLE, label: t('roster.noVehicle') },
    ...(isOwnUnknown ? [{ value: own, label: t('drivers.unknownVehicle') }] : []),
    ...offered,
  ]
}

/**
 * What a save stored before it failed, translated, or nothing when it stored nothing.
 *
 * @param isUnsure whether what failed may be stored all the same
 */
function partlySavedWarning(
  t: TFunction<'fleet'>,
  stored: readonly RosterChange['kind'][],
  failure: RequestFailure | undefined,
  isUnsure: boolean,
): string | undefined {
  if (failure === undefined) {
    return undefined
  }
  // "Only" is true when the rest was surely refused and the vehicle is as it was.
  const isOnlyShift = !isUnsure && !stored.includes('TAKE_VEHICLE_OFF')
  const texts = [
    stored.includes('SHIFT') && (isOnlyShift ? t('roster.onlyShiftSaved') : t('roster.shiftSaved')),
    stored.includes('TAKE_VEHICLE_OFF') &&
      (isUnsure ? t('roster.newVehicleUnsure') : t('roster.leftWithoutVehicle')),
  ].filter((text) => text !== false)
  return texts.length === 0 ? undefined : texts.join(' ')
}

/** What one driver's row takes. */
export interface RosterRowProps {
  readonly rostered: RosteredDriver
  readonly editing: RosterEditing
  /** The register's vehicles with their depots, by the vehicle's ID. */
  readonly vehiclesById: ReadonlyMap<string, RosterVehicle>
  /** Whether its driver was added last with the focus still in their row: the vehicle takes it. */
  readonly takesFocus: boolean
  /**
   * Called when a save left the row nothing to change, so its fields and their focus are gone,
   * unless the focus had moved elsewhere by then.
   */
  readonly onNothingLeft: () => void
  readonly columnCount: number
  /** The table's row, whose cells read this one's state with `useRosterRow`. */
  readonly children: ReactNode
}

/**
 * One driver's row of a date's roster: a form over their shift and their vehicle (FR-54, FR-190).
 *
 * One save sends what changed, one request after the other, each at the version the last one
 * answered. When a later one fails the row says what was stored: a vehicle that was taken off is off.
 *
 * A row follows each read of the roster that the page shows, values and version together, while it
 * holds no edit, no save or Reload of it is on its way and its last save didn't fail. Otherwise it
 * keeps both (ADR-227), so nobody's change is overwritten unseen. A driver who can't be planned
 * (ADR-062) can only be freed of their vehicle, and a past date's row shows what is stored
 * (BR-142).
 */
export function RosterRow({
  rostered,
  editing,
  vehiclesById,
  takesFocus,
  onNothingLeft,
  columnCount,
  children,
}: RosterRowProps) {
  const { t } = useTranslation('fleet')
  const formId = useId()
  const { isPast, read, register, reread, onDatePassed } = editing
  const { entry, driver } = rostered
  const { accountId } = entry
  const isPlannable = entry.status === 'ACTIVE'

  const [basis, setBasis] = useState(() => buildBasis(entry, read))
  const own = vehicleIdOf(basis)
  const takenByOthers = useMemo(
    () =>
      new Set(
        requireBody(read)
          .entries.filter((other) => other.accountId !== accountId)
          .map(vehicleIdOf)
          .filter((vehicleId) => vehicleId !== undefined),
      ),
    [read, accountId],
  )
  const schema = useMemo(
    () =>
      rosterRowSchemaFor({
        own,
        takenByOthers,
        inUse: new Set(
          register.vehicles.filter(({ active }) => active).map(({ vehicleId }) => vehicleId),
        ),
      }),
    [own, takenByOthers, register],
  )
  const form = useSchemaForm(schema, { defaultValues: toFormValues(basis) })
  const [shift, vehicleId] = useWatch({ control: form.control, name: ['shift', 'vehicleId'] })

  const save = useSaveRosterRow(editing)
  const [storedKinds, setStoredKinds] = useState<readonly RosterChange['kind'][]>([])
  const [lastSave, setLastSave] = useState<'stored' | 'nothingToSend'>()
  // Whether a save since the last known values may be stored, though no answer said so.
  const [hasLostAnswer, setHasLostAnswer] = useState(false)
  const reloading = useFormReload(save, async () => {
    const fresh = await reread()
    if (fresh === undefined) {
      return false
    }
    const current = requireBody(fresh).entries.find((each) => each.accountId === accountId)
    // No operation takes a driver off a date, so a roster that was read again still has them.
    if (current !== undefined) {
      setBasis(buildBasis(current, fresh))
      // Here, and not once the row is drawn: a field that is reset then can't take the focus yet.
      form.reset(toFormValues(current))
      setStoredKinds([])
      // What an earlier save did is not what became of the one that failed.
      setLastSave(undefined)
      setHasLostAnswer(false)
    }
    return true
  })

  const isEdited = findChanges({ shift, vehicleId }, basis).length > 0
  const isHeld = isEdited || reloading.save.isPending || save.error !== null
  if (!isHeld && basis.read !== read) {
    setBasis(buildBasis(entry, read))
    if (findChanges(toFormValues(entry), basis).length > 0) {
      // A fill or someone else changed the values, so what the row said of its last save is over.
      setLastSave(undefined)
    }
  }
  // Before the row is painted, or it would say for a moment that what was just read isn't saved yet.
  useLayoutEffect(() => {
    if (basis.isRead && findChanges(form.getValues(), basis).length > 0) {
      form.reset(toFormValues(basis))
    }
  }, [basis, form])
  useEffect(() => {
    // Their shift is locked and shows what is stored, so an edit of it can be neither seen nor undone.
    if (!isPlannable) {
      form.setValue('shift', toFormValues(basis).shift)
    }
  }, [isPlannable, basis, form])

  const sending = useFormSending({
    form,
    schema,
    save: reloading.save,
    fieldFor: findFieldForRefusal,
    onSubmit: async (values) => {
      reloading.forgetFailure()
      let changes = findChanges(values, basis)
      if (changes.length === 0) {
        if (save.error === null) {
          setLastSave('nothingToSend')
          return
        }
        if (!isPlannable) {
          await reloading.reload()
          return
        }
        // After a save that failed, what is stored for the driver may no longer be what the row
        // compares with, since the save's answer may be all that was lost. The shift is sent all
        // the same, so the core refuses it as stale if the roster has moved on.
        changes = [{ kind: 'SHIFT', shift: values.shift }]
      }
      // A vehicle that an earlier try took off is still off, but the row no longer says that the
      // earlier try stored the shift.
      setStoredKinds((kinds) => kinds.filter((kind) => kind === 'TAKE_VEHICLE_OFF'))
      try {
        await save.mutateAsync({
          accountId,
          changes,
          etag: basis.etag,
          onStored: (change, etag, latestRead) => {
            setStoredKinds((kinds) => [...kinds, change.kind])
            // Stored at the version the row knew, so no save whose answer was lost had been stored.
            setHasLostAnswer(false)
            setBasis((before) => ({
              ...applyChange(before, change),
              etag,
              read: latestRead,
              isRead: false,
            }))
          },
        })
      } catch (error) {
        if (error instanceof Error && isRefusedWith(error, 'DATE_IN_PAST')) {
          onDatePassed()
        }
        if (mayBeStored(error)) {
          setHasLostAnswer(true)
        }
        throw error
      }
      setStoredKinds([])
      setLastSave('stored')
      // The next edit is a fresh one, whose fields aren't refused while they are being typed.
      form.reset(values)
      if (!isPlannable && !sending.isFocusElsewhere()) {
        onNothingLeft()
      }
    },
  })

  const canChangeShift = !isPast && isPlannable
  const canChangeVehicle = !isPast && (isPlannable || own !== undefined)
  const firstField = canChangeShift ? 'shift.start' : 'vehicleId'
  const { setFocus } = form
  const focusFirstField = useEffectEvent(() => {
    if (!sending.isFocusElsewhere()) {
      setFocus(firstField)
    }
  })
  useEffect(() => {
    // The button that was pressed goes with the refusal.
    if (reloading.count > 0) {
      focusFirstField()
    }
  }, [reloading.count])
  useEffect(() => {
    if (takesFocus) {
      setFocus('vehicleId')
    }
  }, [takesFocus, setFocus])

  const isUnsure = hasLostAnswer && sending.failure?.kind !== 'refused'
  const saveOutcomeText = () => {
    if (sending.pending) {
      return ''
    }
    if (save.error !== null) {
      if (storedKinds.length > 0) {
        return t('roster.saveFailed')
      }
      return isUnsure ? t('roster.saveUnsure') : t('roster.notSaved')
    }
    if (isEdited) {
      return t('roster.notSavedYet')
    }
    if (lastSave === undefined) {
      return ''
    }
    return lastSave === 'stored' ? t('roster.saved') : t('roster.nothingToSave')
  }
  const warning = partlySavedWarning(t, storedKinds, sending.failure, isUnsure)
  // That the old vehicle was taken off matters more than why the new one wasn't saved.
  const isVehicleOff = storedKinds.includes('TAKE_VEHICLE_OFF')
  // The page says that the date has passed, so only what the save stored before it failed is left
  // to say.
  const pastNotice = warning !== undefined && (
    <Alert color="yellow" role="status">
      {warning}
    </Alert>
  )
  const stored = isPast ? entry : basis

  return (
    <RosterRowContext
      value={{
        rostered,
        name: driverName(t, driver),
        canChangeShift,
        canChangeVehicle,
        stored,
        vehicle: vehiclesById.get(
          canChangeVehicle ? vehicleId : (vehicleIdOf(stored) ?? NO_VEHICLE),
        ),
        vehicleOptions: vehicleOptionsOf(
          t,
          register,
          own,
          (vehicle) => isPlannable && vehicle.active && !takenByOthers.has(vehicle.vehicleId),
        ),
        control: form.control,
        formId,
        sending,
        outcome: saveOutcomeText(),
      }}
    >
      <RowForm
        formId={formId}
        sending={sending}
        resets={form.resets}
        reloading={reloading}
        words={rowFailureWords(
          t,
          sending.failure,
          hasLostAnswer,
          own === undefined ? t('roster.askAdministrator') : t('roster.canTakeVehicleOff'),
        )}
        headline={isVehicleOff ? warning : undefined}
        warning={isVehicleOff ? undefined : warning}
        notice={isPast ? pastNotice : undefined}
        columnCount={columnCount}
      >
        {children}
      </RowForm>
    </RosterRowContext>
  )
}
