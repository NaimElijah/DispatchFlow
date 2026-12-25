import { Combobox, Text, TextInput, useCombobox } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { useState } from 'react'
import { useController, type FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { FieldProps } from '../../../components/form/fields/fieldProps.ts'
import { useFieldErrorText } from '../../../components/form/fields/useFieldErrorText.ts'
import { writtenPhone } from '../../../components/form/fields/writtenPhone.ts'
import { useSchemaFormState } from '../../../components/form/schemaFormState.ts'
import { useCustomerSearch, type CustomerSummary } from './searchCustomers.ts'
import classes from './CustomerPicker.module.css'

/** How long the picker waits after the last key before it searches, so a word costs one call. */
const SEARCH_DELAY_MS = 300

/** One customer as the list shows it: name, phone and address, each isolated (NFR-136). */
function CustomerOption({ customer }: { readonly customer: CustomerSummary }) {
  const { t } = useTranslation('orders')
  return (
    <div className={classes.option}>
      <Text size="sm" fw={500}>
        <bdi>{customer.name}</bdi>
      </Text>
      <Text size="xs" c="dimmed">
        <bdi dir="ltr">{writtenPhone(customer.phone)}</bdi> · <bdi>{customer.address}</bdi>
      </Text>
      {customer.retired && (
        <Text size="xs" c="dimmed" fs="italic">
          {t('customerPicker.retired')}
        </Text>
      )}
    </div>
  )
}

/**
 * The order's customer, found by name, phone or address through `searchCustomers` as the dispatcher
 * types (FR-134), and chosen from the list with the mouse or the arrow keys and Enter. The form holds
 * the chosen customer's ID, or an empty text until one is chosen; typing again drops the choice.
 *
 * Each customer shows its name, phone and address, each in `<bdi>`, since they mix Hebrew with
 * digits (NFR-136). A retired customer shows as retired and can't be chosen: it gets no new order
 * (BR-43, FR-193), which the server refuses as `CUSTOMER_RETIRED` all the same. When more matched
 * than the list holds, it says so, so the dispatcher types more.
 *
 * Like every field, it is read-only while the form's save is on its way: it neither takes a key nor
 * opens its list.
 */
export function CustomerPicker<TValues extends FieldValues, TParsed = TValues>({
  control,
  name,
  label,
  description,
  required,
}: FieldProps<TValues, string, TParsed>) {
  const { t } = useTranslation('orders')
  const { field, fieldState } = useController({ control, name })
  const { ref, onChange, onBlur } = field
  const { pending } = useSchemaFormState()
  const combobox = useCombobox({ onDropdownClose: () => combobox.resetSelectedOption() })
  const [typed, setTyped] = useState('')
  const [chosen, setChosen] = useState<CustomerSummary | undefined>(undefined)
  const value: string = field.value ?? ''
  const choice = chosen !== undefined && chosen.customerId === value ? chosen : undefined
  // Once a customer is chosen, its name stands in the box, and nothing more is searched for.
  const [debounced] = useDebouncedValue(choice === undefined ? typed : '', SEARCH_DELAY_MS)
  const search = useCustomerSearch(debounced)
  const errorText = useFieldErrorText(fieldState.error)

  const choose = (customerId: string) => {
    const customer = search.data?.customers.find((each) => each.customerId === customerId)
    if (pending || customer === undefined || customer.retired) {
      return
    }
    setChosen(customer)
    setTyped(customer.name)
    onChange(customer.customerId)
    combobox.closeDropdown()
  }

  const customers = search.data?.customers ?? []
  const status = (() => {
    if (search.isError) {
      return t('customerPicker.failed')
    }
    if (search.data === undefined) {
      return t('customerPicker.searching')
    }
    return customers.length === 0 ? t('customerPicker.none') : undefined
  })()

  return (
    <Combobox store={combobox} onOptionSubmit={choose}>
      <Combobox.Target>
        <TextInput
          ref={ref}
          name={field.name}
          value={typed}
          onChange={(event) => {
            setTyped(event.currentTarget.value)
            if (value !== '') {
              onChange('')
            }
            combobox.openDropdown()
            combobox.updateSelectedOptionIndex()
          }}
          onClick={() => {
            if (!pending && choice === undefined && typed.trim() !== '') {
              combobox.openDropdown()
            }
          }}
          onBlur={() => {
            combobox.closeDropdown()
            onBlur()
          }}
          readOnly={pending}
          autoComplete="off"
          label={label}
          description={
            choice === undefined ? (
              description
            ) : (
              <>
                <bdi dir="ltr">{writtenPhone(choice.phone)}</bdi> · <bdi>{choice.address}</bdi>
              </>
            )
          }
          required={required}
          error={errorText}
        />
      </Combobox.Target>
      <Combobox.Dropdown hidden={pending || choice !== undefined || debounced.trim() === ''}>
        <Combobox.Options>
          {status === undefined ? (
            customers.map((customer) => (
              <Combobox.Option
                key={customer.customerId}
                value={customer.customerId}
                disabled={customer.retired}
              >
                <CustomerOption customer={customer} />
              </Combobox.Option>
            ))
          ) : (
            <Combobox.Empty>{status}</Combobox.Empty>
          )}
        </Combobox.Options>
        {search.data?.more === true && (
          <Combobox.Footer>
            <Text size="xs">{t('customerPicker.cut', { count: customers.length })}</Text>
          </Combobox.Footer>
        )}
      </Combobox.Dropdown>
    </Combobox>
  )
}
