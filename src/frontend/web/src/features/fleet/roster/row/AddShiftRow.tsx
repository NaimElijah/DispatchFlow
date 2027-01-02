import { addShiftSchema, type AddShiftFormValues } from '@dispatchflow/schemas'
import { useEffect, useEffectEvent, useId, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { FieldFor } from '../../../../components/form/decideWhereProblemShows.ts'
import { useFormSending } from '../../../../components/form/useFormSending.ts'
import { useSchemaForm } from '../../../../components/form/useSchemaForm.ts'
import { requireBody, isRefusedWith } from '../../../../lib/coreCalls.ts'
import { useFormReload } from '../../useFormReload.ts'
import { AddShiftContext } from './addShiftState.ts'
import { driverName } from '../driverName.ts'
import type { RosterEditing } from '../rosterEditing.ts'
import { useSaveRosterRow } from '../rosterQueries.ts'
import type { UnrosteredDriver } from '../rosterRows.ts'
import { mayBeStored, rowFailureWords } from './rowFailureWords.ts'
import { RowForm } from './RowForm.tsx'

/** A driver whose shift is being added, with the roster's version as their form opened. */
export interface OpenShift extends UnrosteredDriver {
  readonly etag: string | null
}

const findFieldForRefusal: FieldFor<AddShiftFormValues> = (code) =>
  code === 'INVALID_SHIFT' || code === 'NONEXISTENT_LOCAL_TIME' ? 'shift' : undefined

/** What the row of a driver whose shift is being added takes. */
export interface AddShiftRowProps {
  readonly open: OpenShift
  readonly editing: RosterEditing
  /** Called when the dispatcher cancels. */
  readonly onCancel: () => void
  /**
   * Called once this row's save has put the driver on the date, or its Reload found them there
   * already. `hadFocus` says whether the focus was still here: the dispatcher may be typing in
   * another row by then.
   */
  readonly onRostered: (hadFocus: boolean) => void
  readonly columnCount: number
  readonly children: ReactNode
}

/**
 * The row that puts a driver on a date, with their shift alone: a vehicle can be given only to a
 * driver who has a shift (FR-54). It opens with the driver's default hours, and sends the version
 * it opened with, moved on by this screen's own saves. Its Reload takes the new version and keeps
 * what was typed (ADR-227). If it finds the driver on the date already, this row goes, and their
 * row on the roster shows their shift.
 */
export function AddShiftRow({
  open,
  editing,
  onCancel,
  onRostered,
  columnCount,
  children,
}: AddShiftRowProps) {
  const { t } = useTranslation('fleet')
  const formId = useId()
  const { driver } = open
  const { accountId, defaultShift } = driver
  const [etag, setEtag] = useState(open.etag)
  // Whether a save since that version may be stored, though no answer said so.
  const [hasLostAnswer, setHasLostAnswer] = useState(false)
  const form = useSchemaForm(addShiftSchema, {
    defaultValues: { shift: { start: defaultShift.start, end: defaultShift.end } },
  })
  // Whether a Reload found the driver on the date already.
  const [isRosteredElsewhere, setIsRosteredElsewhere] = useState(false)
  const save = useSaveRosterRow(editing)
  const reloading = useFormReload(save, async () => {
    const fresh = await editing.reread()
    if (fresh === undefined) {
      return false
    }
    if (requireBody(fresh).entries.some((entry) => entry.accountId === accountId)) {
      setIsRosteredElsewhere(true)
    } else {
      setEtag(fresh.etag)
      setHasLostAnswer(false)
    }
    return true
  })
  const sending = useFormSending({
    form,
    schema: addShiftSchema,
    save: reloading.save,
    fieldFor: findFieldForRefusal,
    onSubmit: async ({ shift }) => {
      reloading.forgetFailure()
      try {
        await save.mutateAsync({ accountId, changes: [{ kind: 'SHIFT', shift }], etag })
      } catch (error) {
        if (error instanceof Error && isRefusedWith(error, 'DATE_IN_PAST')) {
          editing.onDatePassed()
        }
        if (mayBeStored(error)) {
          setHasLostAnswer(true)
        }
        throw error
      }
      const row = document.getElementById(formId)?.closest('tr')
      onRostered(row?.contains(document.activeElement) ?? false)
    },
  })

  const { setFocus } = form
  const finishRowReload = useEffectEvent(() => {
    const isFocusHere = !sending.isFocusElsewhere()
    if (isRosteredElsewhere) {
      onRostered(isFocusHere)
    } else if (isFocusHere) {
      setFocus('shift.start')
    }
  })
  useEffect(() => {
    setFocus('shift.start')
  }, [setFocus])
  useEffect(() => {
    if (reloading.count > 0) {
      finishRowReload()
    }
  }, [reloading.count])

  return (
    <AddShiftContext
      value={{ name: driverName(t, driver), control: form.control, formId, sending, onCancel }}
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
          t('roster.cancelAndAddAnother'),
          t('roster.reloadThenAdd'),
        )}
        columnCount={columnCount}
      >
        {children}
      </RowForm>
    </AddShiftContext>
  )
}
