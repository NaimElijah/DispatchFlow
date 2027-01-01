import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  type BaseSyntheticEvent,
  type RefObject,
} from 'react'
import { useFormState, type FieldValues, type UseFormReturn } from 'react-hook-form'
import type { z } from 'zod'
import { RequestError, type RequestFailure } from '../../lib/problems.ts'
import { toRefusalJson } from '../../lib/problemText.ts'
import {
  decideWhereProblemShows,
  type FieldFor,
  type WhereProblemShows,
} from './decideWhereProblemShows.ts'

/**
 * A control the schema refused, as a field marks it: the inputs and buttons a keyboard can reach,
 * never a hidden input that only carries a value, nor the wrapper Mantine also marks.
 */
const REFUSED_CONTROL = [
  'input[aria-invalid="true"]:not([type="hidden"])',
  'textarea[aria-invalid="true"]',
  'select[aria-invalid="true"]',
  'button[aria-invalid="true"]',
].join(', ')

/** A save as the form watches it: a TanStack Query mutation, such as `useVersionedSave`'s. */
export interface FormSave {
  readonly isPending: boolean
  /** The save's last failure: a `RequestError` for a failed call, any other error for a bug. */
  readonly error: Error | null
  /** Forgets the save's last failure, so its message goes once the screen reloads the record. */
  readonly reset: () => void
}

/** What a form sends, and how. */
export interface FormSendingOptions<TValues extends FieldValues, TParsed> {
  /** The form, from `useSchemaForm`. */
  readonly form: UseFormReturn<TValues, unknown, TParsed>
  /** The schema the form was made with, whose keys say which of a 400's pointers are its fields. */
  readonly schema: z.ZodType
  /**
   * Sends the values the schema parsed and returns the save's promise, such as
   * `save.mutateAsync({ body: values, etag })`, so the form holds a second press until it settles.
   * A save's own failure shows through `save.error`, so the form settles it quietly.
   */
  readonly onSubmit: (values: TParsed) => Promise<unknown>
  /** The save the form sends: the form shows its pending state and its failure. */
  readonly save: FormSave
  /** Maps a rule's code to its field, for the refusals the core names no field for. */
  readonly fieldFor?: FieldFor<TValues>
}

/** What draws the form around {@link useFormSending}. */
export interface FormSending<TValues extends FieldValues> {
  /** The `<form>`'s ref: the focus goes to the first refused control that belongs to it. */
  readonly formElement: RefObject<HTMLFormElement | null>
  /** The ref of the message that shows the failure, which takes the focus as one arrives. */
  readonly summary: RefObject<HTMLDivElement | null>
  /** How the last save failed, or nothing. */
  readonly failure: RequestFailure | undefined
  /** Which parts of a refusal sit on fields, and which are left for the message. */
  readonly whereProblemShows: WhereProblemShows<TValues> | undefined
  /** Whether the save is on its way, from the press until it ends. */
  readonly pending: boolean
  /** Checks the values and sends them: the `<form>`'s `onSubmit`, and Try again. */
  readonly submit: (event?: BaseSyntheticEvent) => Promise<void>
  /**
   * Whether the focus is on something outside this form's row of a table and the message under it, so
   * the form must leave it there. It never is for a form that stands in no table.
   */
  readonly isFocusElsewhere: () => boolean
}

/**
 * How a form over a schema is sent, whatever is drawn around it: `SchemaForm` is a form of its own,
 * and a table's row is one whose fields stand in the row's cells. It puts a refusal's parts on the
 * fields they name, moves the focus to what was refused, and sends one write for a double press.
 */
export function useFormSending<TValues extends FieldValues, TParsed>({
  form,
  schema,
  onSubmit,
  save,
  fieldFor,
}: FormSendingOptions<TValues, TParsed>): FormSending<TValues> {
  // A bug is no failure the user can act on: it shows nothing here, and fails loudly elsewhere.
  const failure: RequestFailure | undefined =
    save.error instanceof RequestError ? save.error.failure : undefined
  const whereProblemShows = useMemo(
    () =>
      failure?.kind === 'refused'
        ? decideWhereProblemShows(failure.problem, schema, fieldFor)
        : undefined,
    [failure, schema, fieldFor],
  )
  const formElement = useRef<HTMLFormElement>(null)
  const summary = useRef<HTMLDivElement>(null)
  const applied = useRef<RequestFailure | undefined>(undefined)
  const sending = useRef(false)
  // A table's rows are forms side by side, so what ends in one leaves the focus with the one worked on.
  const isFocusElsewhere = useCallback(() => {
    // `null` for a form in no table, and `undefined` once the form is gone from its row.
    const row = formElement.current?.closest('tr')
    const focused = document.activeElement
    return (
      row !== null &&
      focused !== document.body &&
      !row?.contains(focused) &&
      !summary.current?.contains(focused)
    )
  }, [])

  useEffect(() => {
    // Once per failure: an answer worked out again for a new `fieldFor` must not set the errors again.
    if (failure === undefined || applied.current === failure) {
      return
    }
    applied.current = failure
    for (const { path, code, params } of whereProblemShows?.onFields ?? []) {
      form.setError(path, { type: 'server', message: toRefusalJson(code, params) })
    }
    if (!isFocusElsewhere()) {
      summary.current?.focus()
    }
  }, [failure, whereProblemShows, form, isFocusElsewhere])

  const { submitCount, isSubmitSuccessful, isSubmitting } = useFormState({ control: form.control })
  // React Hook Form says so within the press itself. TanStack Query reports the save a moment later,
  // when a quick key could already have changed a field whose value was sent.
  const pending = isSubmitting || save.isPending
  useEffect(() => {
    // React Hook Form would focus in the order fields registered, which skips a refusal of a group
    // such as a window; the first refused control in reading order is the one a user meets first.
    if (submitCount === 0 || isSubmitSuccessful) {
      return
    }
    // The form's own controls, in reading order, the ones that name it by ID from outside included.
    const refused = [...(formElement.current?.elements ?? [])].find((control) =>
      control.matches(REFUSED_CONTROL),
    )
    if (refused instanceof HTMLElement) {
      refused.focus()
    }
  }, [submitCount, isSubmitSuccessful])

  // Its handler is built on each press rather than while rendering, since it reads the `sending`
  // flag, which only an event may touch.
  const submit = async (event?: BaseSyntheticEvent) => {
    if (sending.current || save.isPending) {
      // React Hook Form never hears of this press: it would report the form as done, and open the
      // fields, as soon as the press was ignored.
      event?.preventDefault()
      return
    }
    await form.handleSubmit(async (values) => {
      // Two presses with no pause between them both get here: the second comes while the schema still
      // checks the first.
      if (sending.current) {
        return
      }
      sending.current = true
      try {
        await onSubmit(values)
      } catch (error) {
        // The save's failure is already the save's state, which the message shows; anything else
        // is a bug, and fails loudly.
        if (!(error instanceof RequestError)) {
          throw error
        }
      } finally {
        sending.current = false
      }
    })(event)
  }

  return { formElement, summary, failure, whereProblemShows, pending, submit, isFocusElsewhere }
}
