import { Combobox, Stack, Text, TextInput, useCombobox, VisuallyHidden } from '@mantine/core'
import { useDebouncedValue } from '@mantine/hooks'
import { useEffectEvent, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { useController, type FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { FieldProps } from '../../../components/form/fields/fieldProps.ts'
import { useFieldErrorText } from '../../../components/form/fields/useFieldErrorText.ts'
import { formatPhoneNumber } from '../../../components/form/fields/formatPhoneNumber.ts'
import { useSchemaFormState } from '../../../components/form/schemaFormState.ts'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { RequestError } from '../../../lib/problems.ts'
import { parseRefusalJson } from '../../../lib/problemText.ts'
import { SEARCH_DELAY_MS, toSearchText } from '../searchText.ts'
import { useCustomerSearch, type CustomerSummary } from './searchCustomers.ts'
import classes from './CustomerPicker.module.css'

/**
 * One customer as the list shows it: name, phone and address, each isolated (NFR-136), and that it
 * is retired, when it is.
 */
function CustomerOption({ customer }: { readonly customer: CustomerSummary }) {
  const { t } = useTranslation('orders')
  return (
    <div className={classes.customer}>
      <Text size="sm" fw={500}>
        <bdi>{customer.name}</bdi>
      </Text>
      <Text size="xs" className={classes.details}>
        <bdi dir="ltr">{formatPhoneNumber(customer.phone)}</bdi> · <bdi>{customer.address}</bdi>
      </Text>
      {customer.retired && (
        <Text size="xs" fs="italic">
          {t('customerPicker.retired')}
        </Text>
      )}
    </div>
  )
}

/** What stands under the box in the list's place: that a search found nobody, or why it failed. */
function UnderTheBox({
  children,
  onFocusLost,
}: {
  readonly children: ReactNode
  /** Called as this goes away with the focus in it, which the browser would leave on nothing. */
  readonly onFocusLost: () => void
}) {
  const part = useRef<HTMLDivElement>(null)
  const loseFocus = useEffectEvent(onFocusLost)
  useLayoutEffect(() => {
    const shown = part.current
    return () => {
      // React cleans up before it removes the element, so the focus is still where the user left it.
      if (shown?.contains(document.activeElement)) {
        loseFocus()
      }
    }
  }, [])
  return <div ref={part}>{children}</div>
}

/** What the picker takes beyond every field's props. */
export interface CustomerPickerProps<
  TValues extends FieldValues,
  TParsed = TValues,
> extends FieldProps<TValues, string, TParsed> {
  /**
   * What to offer once a search found nobody, such as a link to the customer form. It stands under
   * the box, below the words that say so.
   */
  readonly noMatch?: ReactNode
}

/** The code of the refusal that a required field left empty gets. */
const REQUIRED = 'REQUIRED'

/**
 * The order's customer, found by name, phone or address through `searchCustomers` as the dispatcher
 * types (FR-134), and chosen from the list with the mouse or the arrow keys and Enter. The form holds
 * the chosen customer's ID, or an empty text until one is chosen; typing again drops the choice.
 *
 * Each customer shows its name, phone and address, each in `<bdi>`, since they mix Hebrew with
 * digits (NFR-136). A retired customer shows as retired and can't be chosen: it gets no new order
 * (FR-193), which the server refuses as `CUSTOMER_RETIRED` all the same. When more matched than the
 * list holds, it says so, so the dispatcher types more.
 *
 * Enter chooses the highlighted customer and nobody else, and never sends the form while the box
 * holds a text to search for with no customer chosen.
 *
 * A search that failed or found nobody shows under the box, with the list closed, together with
 * what it offers: `noMatch`, or a failure's *Try again*. Neither could stand in the list, which
 * closes as the box is left, so the mouse and the keyboard couldn't reach it there. An open list
 * would also cover what stands under the box.
 *
 * A search is read again as the dispatcher comes back to the tab, such as from adding the customer
 * in another one. When `noMatch` or a failure's *Try again* goes away then with the focus in it,
 * the focus returns to the box (NFR-46), and the list opens if the search found customers, with
 * nobody highlighted. A failed search that had no earlier answer goes as it is read again, so its
 * list opens at once, says that it is searching, and closes if it finds nobody or fails. Focus
 * anywhere else stays there, with the list closed.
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
  noMatch,
}: CustomerPickerProps<TValues, TParsed>) {
  const { t } = useTranslation('orders')
  const id = useId()
  const { field, fieldState } = useController({ control, name })
  const { ref, onChange, onBlur } = field
  const { pending } = useSchemaFormState()
  const [typed, setTyped] = useState('')
  const [chosen, setChosen] = useState<CustomerSummary | undefined>(undefined)
  const value: string = field.value ?? ''
  const choice = chosen !== undefined && chosen.customerId === value ? chosen : undefined

  // Once a customer is chosen, its name stands in the box, and nothing more is searched for.
  const text = choice === undefined ? toSearchText(typed) : ''
  const [debounced] = useDebouncedValue(text, SEARCH_DELAY_MS)
  // Until the user pauses, the text is not asked for yet: an earlier one's answer isn't its answer.
  const search = useCustomerSearch(debounced === text ? text : '')
  const listed = search.data
  const failure = search.error instanceof RequestError ? search.error.failure : undefined
  const isNobodyFound = failure === undefined && listed?.customers.length === 0

  // `text` is empty after a choice too, when the box holds the chosen customer's name.
  const isListHidden = pending || text === '' || failure !== undefined || isNobodyFound
  const [isOpen, setIsOpen] = useState(false)
  // Hidden is closed to Mantine too, so the box never tells a screen reader of a list nobody sees.
  const combobox = useCombobox({ opened: isOpen && !isListHidden, onOpenedChange: setIsOpen })
  const { dropdownOpened, resetSelectedOption } = combobox
  useLayoutEffect(() => {
    // Mantine keeps the highlight as a place in the list, where another customer may stand now.
    resetSelectedOption()
  }, [listed, resetSelectedOption])
  useLayoutEffect(() => {
    if (!dropdownOpened) {
      resetSelectedOption()
    }
  }, [dropdownOpened, resetSelectedOption])

  const refusalText = useFieldErrorText(fieldState.error)
  const isTextRefusedAsMissing =
    text !== '' &&
    fieldState.error?.message !== undefined &&
    parseRefusalJson(fieldState.error.message).code === REQUIRED

  const choose = (customerId: string) => {
    const customer = listed?.customers.find((each) => each.customerId === customerId)
    if (customer === undefined || customer.retired) {
      return
    }
    setChosen(customer)
    setTyped(customer.name)
    onChange(customer.customerId)
    setIsOpen(false)
  }

  const returnToBox = () => {
    setIsOpen(true)
    combobox.focusTarget()
  }

  const customers = listed?.customers ?? []
  const cutText =
    listed?.more === true ? t('customerPicker.cut', { count: customers.length }) : undefined
  const searchingText = listed === undefined ? t('customerPicker.searching') : undefined
  const statusText = (() => {
    if (isOpen && isNobodyFound) {
      return t('customerPicker.none')
    }
    return dropdownOpened
      ? (searchingText ?? cutText ?? t('customerPicker.found', { count: customers.length }))
      : ''
  })()

  return (
    <Stack gap="xs">
      <Combobox store={combobox} onOptionSubmit={choose} readOnly={isListHidden}>
        <Combobox.Target withExpandedAttribute>
          <TextInput
            id={id}
            ref={ref}
            name={field.name}
            value={typed}
            onChange={(event) => {
              setTyped(event.currentTarget.value)
              if (value !== '') {
                onChange('')
              }
              setIsOpen(true)
            }}
            onClick={() => setIsOpen(true)}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && text !== '') {
                event.preventDefault()
              }
            }}
            onBlur={() => {
              setIsOpen(false)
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
                  <bdi dir="ltr">{formatPhoneNumber(choice.phone)}</bdi> ·{' '}
                  <bdi>{choice.address}</bdi>
                </>
              )
            }
            required={required}
            error={isTextRefusedAsMissing ? t('customerPicker.notChosen') : refusalText}
          />
        </Combobox.Target>
        <Combobox.Dropdown>
          <Combobox.Options labelledBy={`${id}-label`} className={classes.options}>
            {searchingText === undefined ? (
              customers.map((customer) => (
                <Combobox.Option
                  key={customer.customerId}
                  value={customer.customerId}
                  disabled={customer.retired}
                  className={classes.option}
                >
                  <CustomerOption customer={customer} />
                </Combobox.Option>
              ))
            ) : (
              <Combobox.Empty>{searchingText}</Combobox.Empty>
            )}
          </Combobox.Options>
          {cutText !== undefined && (
            <Combobox.Footer>
              <Text size="xs">{cutText}</Text>
            </Combobox.Footer>
          )}
        </Combobox.Dropdown>
      </Combobox>
      <VisuallyHidden role="status">{statusText}</VisuallyHidden>
      {isNobodyFound && (
        <UnderTheBox onFocusLost={returnToBox}>
          <Text size="sm" c="dimmed">
            {t('customerPicker.none')}
          </Text>
          {noMatch}
        </UnderTheBox>
      )}
      {failure !== undefined && (
        // A refusal has no Try again, so it gets a new part: the old one goes, and focus that was
        // on its button returns to the box.
        <UnderTheBox
          key={failure.kind === 'refused' ? 'refused' : 'retryable'}
          onFocusLost={returnToBox}
        >
          <ProblemMessage
            operation="read"
            failure={failure}
            onRetry={() => {
              void search.refetch()
              // The message can stay until the answer, so focus returns to the box at once.
              returnToBox()
            }}
          />
        </UnderTheBox>
      )}
    </Stack>
  )
}
