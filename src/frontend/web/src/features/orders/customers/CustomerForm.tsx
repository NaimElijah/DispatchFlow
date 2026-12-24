import {
  MINUTES_IN_A_DAY,
  registerCustomerSchema,
  type RegisterCustomerFormValues,
} from '@dispatchflow/schemas'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { PhoneField } from '../../../components/form/fields/PhoneField.tsx'
import { TextAreaField } from '../../../components/form/fields/TextAreaField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import type { FieldFor } from '../../../components/form/planProblem.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { useNotifySaved } from '../../../components/useNotifySaved.ts'
import { useRegisterCustomer } from './registerCustomer.ts'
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
 * The refusals the core names no field for, which belong on one all the same. A refused text or
 * phone names its own field (ADR-215), so the name, phone, address and note need no entry.
 */
const fieldFor: FieldFor<RegisterCustomerFormValues> = (code) =>
  code === 'INVALID_DAILY_WINDOW' ? 'defaults.window' : undefined

/**
 * The customer form (FR-08, FR-59, FR-125): a customer's name, phone, address, notes for drivers,
 * and a default window with an optional service time, saved through `registerCustomer`. A refusal,
 * the schema's or the core's, shows on its field, and one that names no field in the summary at
 * the top, in the interface language with its next step (ADR-043, NFR-69).
 *
 * Once a customer is saved, the form starts empty again with focus on the name, ready for the next
 * one: a second press of Save would otherwise register the same customer twice, since a new
 * customer has no version to guard it. A short notice says the customer is saved, naming no one.
 * For the same reason, a failure that may have stored the customer says so, and offers no way to
 * send it again (ADR-222). A busy core stored nothing, so it keeps Try again.
 * The customer's location is placed by geocoding after the save, and a doubtful one is fixed from
 * the flagged addresses, so the form shows none of it.
 */
export function CustomerForm() {
  const { t } = useTranslation('orders')
  const notifySaved = useNotifySaved()
  const form = useSchemaForm(registerCustomerSchema, { defaultValues: EMPTY })
  const save = useRegisterCustomer()
  const { control } = form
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
        save={save}
        fieldFor={fieldFor}
        operation="create"
        onSubmit={async (body) => {
          await save.mutateAsync(body)
          form.reset(EMPTY)
          // The saved customer is personal data: the mutation forgets it once the form has.
          save.reset()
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
        <SaveButton>{t('customerForm.save')}</SaveButton>
      </SchemaForm>
    </div>
  )
}
