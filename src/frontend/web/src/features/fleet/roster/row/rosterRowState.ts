import type { RosterRowFormValues } from '@dispatchflow/schemas'
import { createContext, useContext } from 'react'
import type { Control } from 'react-hook-form'
import type { SelectOption } from '../../../../components/form/fields/SelectField.tsx'
import type { FormSending } from '../../../../components/form/useFormSending.ts'
import type { RowChoices } from './rosterChanges.ts'
import type { RosteredDriver, RosterVehicle } from '../rosterRows.ts'

/** What the cells of one driver's row show and change. */
export interface RosterRowState {
  readonly rostered: RosteredDriver
  /** The driver's name, or why there is none, translated. */
  readonly name: string
  readonly canChangeShift: boolean
  readonly canChangeVehicle: boolean
  /** What is stored for the driver, for a cell that only shows it. */
  readonly stored: RowChoices
  /** The vehicle the row holds, saved or not; `undefined` for none or one the register lacks. */
  readonly vehicle: RosterVehicle | undefined
  readonly vehicleOptions: readonly SelectOption[]
  readonly control: Control<RosterRowFormValues, unknown, RosterRowFormValues>
  readonly formId: string
  readonly sending: FormSending<RosterRowFormValues>
  /** What the row says of its changes, such as saved or not saved yet, translated, or empty. */
  readonly outcome: string
}

/** The state `RosterRow` gives the cells of its row. */
export const RosterRowContext = createContext<RosterRowState | undefined>(undefined)

/**
 * The state of the row a cell stands in.
 *
 * @throws Error when the cell is drawn outside a `RosterRow`
 */
export function useRosterRow(): RosterRowState {
  const state = useContext(RosterRowContext)
  if (state === undefined) {
    throw new Error('A cell of the roster was drawn outside a RosterRow')
  }
  return state
}
