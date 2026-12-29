import type { AddShiftFormValues } from '@dispatchflow/schemas'
import { createContext } from 'react'
import type { Control } from 'react-hook-form'
import type { FormSending } from '../../../../components/form/useFormSending.ts'

/** What the cells of a driver's row need while their shift is being added. */
export interface AddShiftState {
  readonly name: string
  readonly control: Control<AddShiftFormValues, unknown, AddShiftFormValues>
  readonly formId: string
  readonly sending: FormSending<AddShiftFormValues>
  readonly onCancel: () => void
}

/** The state `AddShiftRow` gives its cells, or nothing in the row of a driver nobody is adding. */
export const AddShiftContext = createContext<AddShiftState | undefined>(undefined)
