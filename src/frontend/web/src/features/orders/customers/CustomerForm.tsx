import { registerCustomerSchema } from '@dispatchflow/schemas'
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

/** The form as it opens, and as it starts again for the next customer once one is saved. */
const EMPTY = {
  name: '',
  phone: '',
  address: '',
  note: '',
  defaults: { window: { start: '', end: '' }, serviceTimeMinutes: null },
}

/** The longest service time the box steps to with the arrow keys: a day, in minutes (BR-140). */
const MINUTES_IN_A_DAY = 1440

/**
 * The refusals the core names no field for, which belong on one all the same. A refused text or
 * phone names its own field (ADR-215), so the name, phone, address and note need no entry.
 */
const fieldFor: FieldFor<typeof EMPTY> = (code) =>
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
    <SchemaForm
      form={form}
      schema={registerCustomerSchema}
      save={save}
      fieldFor={fieldFor}
      onSubmit={async (body) => {
        await save.mutateAsync(body)
        form.reset(EMPTY)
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
      />
      <SaveButton>{t('customerForm.save')}</SaveButton>
    </SchemaForm>
  )
}
