import { createContext, useContext } from 'react'
import type { FormResets } from './formResets.ts'

/** What a form's own pieces need to know of the form around them. */
export interface SchemaFormState {
  /**
   * Whether the form's save is on its way, from the press until it ends: the save button shows it
   * and waits, and every field is read-only, so no edit misses the save.
   */
  readonly pending: boolean
  /** The form's resets, for a field whose input keeps state of its own, such as a time field. */
  readonly resets: FormResets
  /**
   * The `<form>`'s ID, when the fields stand outside it, as a table row's do (ADR-233): a control that
   * names it sends the form on Enter. Only `SelectField` and `TimeField` do, so Enter in any other
   * field there sends nothing.
   */
  readonly formId?: string
}

/** The state a form, `SchemaForm` or a table row's, gives the pieces inside it. */
export const SchemaFormStateContext = createContext<SchemaFormState | undefined>(undefined)

/**
 * The state of the form around a piece: a `SchemaForm`, or a table row's.
 *
 * @throws Error when the piece is used outside a form, where it would save nothing
 */
export function useSchemaFormState(): SchemaFormState {
  const state = useContext(SchemaFormStateContext)
  if (state === undefined) {
    throw new Error('A form piece such as SaveButton was rendered outside a form')
  }
  return state
}
