import {
  MINUTES_IN_A_DAY,
  placeOrderSchema,
  PRIORITY,
  type PlaceOrderFormValues,
} from '@dispatchflow/schemas'
import { Fieldset, Stack, Text } from '@mantine/core'
import { useCallback, useEffect, useId, useRef, useState, type ReactNode } from 'react'
import type { DefaultValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { DateField } from '../../../components/form/fields/DateField.tsx'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { PhoneField } from '../../../components/form/fields/PhoneField.tsx'
import { TextAreaField } from '../../../components/form/fields/TextAreaField.tsx'
import { TextField } from '../../../components/form/fields/TextField.tsx'
import { TimeWindowField } from '../../../components/form/fields/TimeWindowField.tsx'
import type { FieldFor } from '../../../components/form/decideWhereProblemShows.ts'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { useNotifySaved } from '../../../components/useNotifySaved.ts'
import { deliveryDateAfter, yearAfter, type DeliveryDate } from '../../../lib/deliveryDate.ts'
import { CustomerPicker } from '../customers/CustomerPicker.tsx'
import { usePlaceOrder } from './placeOrder.ts'
import classes from './OrderForm.module.css'

/**
 * Returns what the form starts with for an order of this customer on this date: everything else
 * empty, and the priority at its default, 3 (BR-53). The weight and volume are left out, so their
 * boxes start empty.
 */
function emptyOrder(customerId: string, date: string): DefaultValues<PlaceOrderFormValues> {
  return {
    customerId,
    date,
    window: { start: '', end: '' },
    serviceTimeMinutes: null,
    priority: PRIORITY.byDefault,
    reference: '',
    note: '',
    recipientName: '',
    recipientPhone: '',
    floor: '',
    apartment: '',
    entranceCode: '',
  }
}

/** The refusals of the date itself, which the core names no field for. */
const DATE_CODES: ReadonlySet<string> = new Set([
  'DATE_IN_PAST',
  'DATE_TOO_FAR_AHEAD',
  'DATE_OUT_OF_RANGE',
])

/** The refusals of the customer, which gets no new order: the dispatcher chooses another. */
const CUSTOMER_CODES: ReadonlySet<string> = new Set(['CUSTOMER_RETIRED', 'CUSTOMER_ANONYMIZED'])

/** What the order form takes. */
export interface OrderFormProps {
  /** Today's date in Israel: the first date the calendar offers (BR-116). */
  readonly today: DeliveryDate
  /**
   * A link to the customer form, which the picker offers once a search found nobody: the page that
   * holds the form gives it, so the form itself needs no router.
   */
  readonly addCustomer?: ReactNode
}

/**
 * The order form (FR-09): a customer found by search, a delivery date from today to a year after
 * it, a window or the customer's, the weight and volume, a service time or the customer's, a
 * priority from 1, the most important, to 5, and the optional delivery details, saved through
 * `placeOrder`. A refusal, the schema's or the core's, shows on its field, and one that belongs to
 * no field, such as a full date, in the summary at the top, in the interface language with its next
 * step (ADR-043, NFR-69).
 *
 * The date starts at tomorrow, the day a dispatcher plans. Once an order is saved, the customer and
 * the date stay and the rest starts over, empty but for the priority, 3, with the customer in view
 * and focus on the weight, ready for the customer's next order: a second press of Save would
 * otherwise place the same order twice, since a new order has no version to guard it. For the same
 * reason, a failure that may have stored the order says so, and offers no Try again (ADR-222).
 */
export function OrderForm({ today, addCustomer }: OrderFormProps) {
  const { t } = useTranslation('orders')
  const notifySaved = useNotifySaved()
  const [defaultValues] = useState(() => emptyOrder('', deliveryDateAfter(today, 1)))
  const form = useSchemaForm(placeOrderSchema, { defaultValues })
  const save = usePlaceOrder()
  const { control } = form
  const [saves, setSaves] = useState(0)
  const customerField = useRef<HTMLDivElement>(null)
  const recipientHint = useId()
  useEffect(() => {
    // After the reset has rendered: a reset drops the fields' refs until they register again.
    if (saves > 0) {
      // Before the focus, which scrolls again where the window is too low to hold both.
      customerField.current?.scrollIntoView({ block: 'nearest' })
      form.setFocus('weight')
    }
  }, [saves, form])

  // The core names a field only for a refused text or phone (ADR-215); these belong on one too.
  // A skipped hour goes on the window even when it is the customer's default window's: entering a
  // window of the order's own is how the dispatcher puts it right.
  const findFieldForRefusal = useCallback<FieldFor<PlaceOrderFormValues>>((code, params) => {
    if (DATE_CODES.has(code)) {
      return 'date'
    }
    if (CUSTOMER_CODES.has(code)) {
      return 'customerId'
    }
    switch (code) {
      case 'INVALID_TIME_WINDOW':
      case 'NONEXISTENT_LOCAL_TIME':
        return 'window'
      case 'QUANTITY_OUT_OF_RANGE':
        return params.measure === 'VOLUME' ? 'volume' : 'weight'
      case 'NO_SERVICE_TIME':
        return 'serviceTimeMinutes'
      case 'DUPLICATE_ORDER_REFERENCE':
        return 'reference'
      default:
        return undefined
    }
  }, [])

  return (
    <div className={classes.form}>
      <SchemaForm
        form={form}
        schema={placeOrderSchema}
        save={save}
        fieldFor={findFieldForRefusal}
        operation="create"
        onSubmit={async (body) => {
          await save.mutateAsync(body)
          form.reset(emptyOrder(body.customerId, body.date))
          // The saved order holds personal data: the mutation forgets it once the form has.
          save.reset()
          setSaves((count) => count + 1)
          notifySaved({ text: t('orderForm.saved') })
        }}
      >
        <div ref={customerField}>
          <CustomerPicker
            control={control}
            name="customerId"
            label={t('customerPicker.label')}
            description={t('customerPicker.hint')}
            noMatch={addCustomer}
            required
          />
        </div>
        <DateField
          control={control}
          name="date"
          label={t('orderForm.date')}
          minDate={today}
          maxDate={yearAfter(today)}
          required
        />
        <TimeWindowField
          control={control}
          name="window"
          legend={t('orderForm.window')}
          description={t('orderForm.windowHint')}
        />
        <div className={classes.row}>
          <NumberField
            control={control}
            name="weight"
            label={t('orderForm.weight')}
            unit="kg"
            decimals={2}
            required
          />
          <NumberField
            control={control}
            name="volume"
            label={t('orderForm.volume')}
            unit="litres"
            decimals={2}
            required
          />
        </div>
        <NumberField
          control={control}
          name="serviceTimeMinutes"
          label={t('orderForm.serviceTime')}
          description={t('orderForm.serviceTimeHint')}
          unit="minutes"
          min={1}
          max={MINUTES_IN_A_DAY}
        />
        <NumberField
          control={control}
          name="priority"
          label={t('orderForm.priority')}
          description={t('orderForm.priorityHint')}
          min={PRIORITY.min}
          max={PRIORITY.max}
          required
        />
        <Fieldset legend={t('orderForm.details')} variant="unstyled" mx={0}>
          <Stack gap="md">
            <TextField
              control={control}
              name="reference"
              dir="auto"
              label={t('orderForm.reference')}
              description={t('orderForm.referenceHint')}
            />
            <TextAreaField control={control} name="note" label={t('orderForm.note')} />
            <Fieldset legend={t('orderForm.recipient')} aria-describedby={recipientHint}>
              <Stack gap="xs">
                <Text id={recipientHint} size="xs" c="dimmed">
                  {t('orderForm.recipientHint')}
                </Text>
                <div className={classes.row}>
                  <TextField
                    control={control}
                    name="recipientName"
                    label={t('orderForm.recipientName')}
                  />
                  <PhoneField
                    control={control}
                    name="recipientPhone"
                    label={t('orderForm.recipientPhone')}
                  />
                </div>
              </Stack>
            </Fieldset>
            <div className={classes.row}>
              <TextField control={control} name="floor" dir="auto" label={t('orderForm.floor')} />
              <TextField
                control={control}
                name="apartment"
                dir="auto"
                label={t('orderForm.apartment')}
              />
              <TextField
                control={control}
                name="entranceCode"
                dir="auto"
                label={t('orderForm.entranceCode')}
              />
            </div>
          </Stack>
        </Fieldset>
        <SaveButton>{t('orderForm.save')}</SaveButton>
      </SchemaForm>
    </div>
  )
}
