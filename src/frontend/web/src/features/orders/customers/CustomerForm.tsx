import {
  MINUTES_IN_A_DAY,
  registerCustomerSchema,
  type RegisterCustomerFormValues,
} from '@dispatchflow/schemas'
import { notifications } from '@mantine/notifications'
import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { PhoneField } from '../../../components/form/fields/PhoneField.tsx'
import { TextAreaField } from '../../../components/form/fields/TextAreaField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import type { FieldFor } from '../../../components/form/decideWhereProblemShows.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import type { FormSave } from '../../../components/form/useFormSending.ts'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { useNotifySaved } from '../../../components/useNotifySaved.ts'
import { useLikelyDuplicateCheck } from './likelyDuplicates.ts'
import { LikelyDuplicatesWarning } from './LikelyDuplicatesWarning.tsx'
import { mayBeRegistered, useRegisterCustomer } from './registerCustomer.ts'
import classes from './CustomerForm.module.css'

/** The form as it opens, and as it starts again for the next customer once one is saved. */
const EMPTY: RegisterCustomerFormValues = {
  name: '',
  phone: '',
  address: '',
  note: '',
  defaults: { window: { start: '', end: '' }, serviceTimeMinutes: null },
}

/**
 * Returns the field a refusal belongs on when the core names none: the default window for
 * `INVALID_DAILY_WINDOW`, and no field for any other code. A refused text or phone names its own
 * field (ADR-215), so the name, phone, address and note need no entry.
 */
const findFieldForRefusal: FieldFor<RegisterCustomerFormValues> = (code) =>
  code === 'INVALID_DAILY_WINDOW' ? 'defaults.window' : undefined

/**
 * The customer form (FR-08, FR-59, FR-125): a customer's name, phone, address, notes for drivers,
 * and a default window with an optional service time, saved through `registerCustomer`. A refusal,
 * the schema's or the core's, shows on its field, and one that belongs to no field in the summary
 * at the top, in the interface language with its next step (ADR-043, NFR-69).
 *
 * Once a customer is saved, the form starts empty again with focus on the name, ready for the next
 * one: a second press of Save would otherwise register the same customer twice, since a new
 * customer has no version to guard it. A short notice says the customer is saved, naming no one.
 * For the same reason, a failure that may have stored the customer says so, and offers no Try
 * again (ADR-222). A busy core stored nothing, so it keeps Try again.
 * The customer's location is placed by geocoding after the save, and a doubtful one is fixed from
 * the flagged addresses, so the form shows none of it.
 *
 * Before it registers, Save asks the core for the active customers with the same phone or address
 * (FR-212). If there are any, it saves nothing and shows them in a warning, and Save reads *Save
 * anyway*, which registers the customer as typed. The warning stays only while the phone and the
 * address are the ones it was found for: a change to either takes it away, and the next Save checks
 * again. A failed check saved nothing, so it shows as a read's failure does: with Try again, unless
 * the core refused the check. After a Save anyway that may have stored the customer, the next Save
 * checks again too, and would find it.
 *
 * If the dispatcher leaves the form while the check runs, nothing is registered, since they never saw
 * what it found, and a notice that names no one says so.
 */
export function CustomerForm() {
  const { t } = useTranslation('orders')
  const { t: tCommon } = useTranslation('common')
  const notifySaved = useNotifySaved()
  const form = useSchemaForm(registerCustomerSchema, { defaultValues: EMPTY })
  const save = useRegisterCustomer()
  const check = useLikelyDuplicateCheck()
  const { control } = form
  // The check keeps its answer only while the phone and the address are the ones it was asked about.
  const likelyDuplicates = check.data ?? []
  const isWarned = likelyDuplicates.length > 0
  const resetCheck = check.reset
  useEffect(() => {
    const { unsubscribe } = form.watch((_values, { name }) => {
      if (name === 'phone' || name === 'address') {
        // The customers found are personal data: they go with the warning they show in.
        resetCheck()
      }
    })
    return unsubscribe
  }, [form, resetCheck])
  const isOpen = useRef(false)
  useEffect(() => {
    isOpen.current = true
    return () => {
      isOpen.current = false
    }
  }, [])
  // The form shows one failure and one pending state: the check's, then the registration's.
  const sending: FormSave = {
    isPending: check.isPending || save.isPending,
    error: check.error ?? save.error,
    reset: () => {
      check.reset()
      save.reset()
    },
  }
  const notifyNotSaved = () => {
    notifications.show({
      message: t('customerForm.notSavedAfterLeaving'),
      color: 'red',
      autoClose: false,
      closeButtonProps: { 'aria-label': tCommon('close') },
    })
  }
  const [saves, setSaves] = useState(0)
  useEffect(() => {
    // After the reset has rendered: a reset drops the fields' refs until they register again.
    if (saves > 0) {
      form.setFocus('name')
    }
  }, [saves, form])

  return (
    <div className={classes.form}>
      <SchemaForm
        form={form}
        schema={registerCustomerSchema}
        save={sending}
        fieldFor={findFieldForRefusal}
        operation={check.error === null ? 'create' : 'read'}
        onSubmit={async (body) => {
          // Compared with what is sent: an edit takes the warning away a moment later, and a quick press
          // of Save comes first.
          const isWarnedOfThese =
            isWarned &&
            check.variables?.phone === body.phone &&
            check.variables.address === body.address
          if (!isWarnedOfThese) {
            // The check comes first now, so the last save's failure would show again beside it.
            save.reset()
            const duplicates = await check
              .mutateAsync({ phone: body.phone, address: body.address })
              .finally(() => {
                if (!isOpen.current) {
                  notifyNotSaved()
                }
              })
            if (!isOpen.current || duplicates.length > 0) {
              return
            }
          }
          await save.mutateAsync(body, {
            onError: (error) => {
              if (mayBeRegistered(error)) {
                check.reset()
              }
            },
          })
          form.reset(EMPTY)
          // The saved customer is personal data: the mutations forget it once the form has.
          save.reset()
          check.reset()
          setSaves((count) => count + 1)
          notifySaved({ text: t('customerForm.saved') })
        }}
      >
        <TextField control={control} name="name" label={t('customerForm.name')} required />
        <PhoneField control={control} name="phone" label={t('customerForm.phone')} required />
        <TextField control={control} name="address" label={t('customerForm.address')} required />
        <TextAreaField
          control={control}
          name="note"
          label={t('customerForm.note')}
          description={t('customerForm.noteHint')}
        />
        <TimeWindowField
          control={control}
          name="defaults.window"
          legend={t('customerForm.window')}
          description={t('customerForm.windowHint')}
        />
        <NumberField
          control={control}
          name="defaults.serviceTimeMinutes"
          label={t('customerForm.serviceTime')}
          description={t('customerForm.serviceTimeHint')}
          unit="minutes"
          min={1}
          max={MINUTES_IN_A_DAY}
          rechecks="defaults.window"
        />
        {isWarned && <LikelyDuplicatesWarning duplicates={likelyDuplicates} />}
        <SaveButton>{isWarned ? t('customerForm.saveAnyway') : t('customerForm.save')}</SaveButton>
      </SchemaForm>
    </div>
  )
}
