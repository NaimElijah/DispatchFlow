import { Stack } from '@mantine/core'
import { useEffect, useMemo, useRef, type BaseSyntheticEvent, type ReactNode } from 'react'
import { useFormState, type FieldValues, type UseFormReturn } from 'react-hook-form'
import type { z } from 'zod'
import { RequestError, type RequestFailure } from '../../lib/problems.ts'
import { ProblemMessage } from '../ProblemMessage.tsx'
import { refusalAsText } from '../../lib/problemText.ts'
import { planProblem, type FieldFor } from './planProblem.ts'
import type { FormResets } from './formResets.ts'
import { SchemaFormStateContext } from './schemaFormState.ts'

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

/** What a form is made of. */
export interface SchemaFormProps<TValues extends FieldValues, TParsed> {
  /** The form, from `useSchemaForm`, whose resets the form's fields are told of. */
  readonly form: UseFormReturn<TValues, unknown, TParsed> & { readonly resets: FormResets }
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
  /**
   * What the save does: a `write`, the default, changes a record at the version it was read at; a
   * `create` makes a new one, which nothing stops from being stored twice, so a failure that may
   * have stored it offers no way to send it again.
   */
  readonly operation?: 'write' | 'create'
  /** Maps a rule's code to its field, for the refusals the core names no field for. */
  readonly fieldFor?: FieldFor<TValues>
  /**
   * Reloads the record the form changes, offered when someone else changed it first or the core
   * failed on a `write`. The form drops the failure's message first.
   */
  readonly onReload?: () => void
  /** The form's fields and its save button. */
  readonly children: ReactNode
}

/**
 * A form over a schema, whose refusals show the way every form's do (NFR-69). The schema's own
 * refusals sit on their fields as the user submits, and focus moves to the first refused control in
 * reading order, a window's own refusal included. The core's go onto the fields they name, and
 * what names no field goes into the error summary at the top, which then takes focus so a keyboard
 * or screen-reader user meets it first. The user's input stays in the form whatever the failure.
 * Try again, offered when the core was busy, or out of reach on a `write`, sends the same values
 * again.
 *
 * A submission while the save is on its way is ignored, so a double press sends one write, even
 * two presses closer together than TanStack Query reports the first as pending. Nor can a field be
 * changed meanwhile: the values were read as Save was pressed, so an edit made after it would show
 * on screen, miss the save and be lost. The fields are read-only and not disabled, which would drop
 * a keyboard user's focus to the page, and they open again once the save ends.
 *
 * The form asks the browser not to remember what it holds: its values are records the server sent,
 * which must not outlive the session (ADR-076). It asks for no spell check and no text prediction
 * either: a browser may send what is typed to its maker's cloud for them, and these values must stay
 * in Israel (NFR-209).
 */
export function SchemaForm<TValues extends FieldValues, TParsed>({
  form,
  schema,
  onSubmit,
  save,
  operation = 'write',
  fieldFor,
  onReload,
  children,
}: SchemaFormProps<TValues, TParsed>) {
  // A bug is no failure the user can act on: it shows nothing here, and fails loudly elsewhere.
  const failure: RequestFailure | undefined =
    save.error instanceof RequestError ? save.error.failure : undefined
  const plan = useMemo(
    () =>
      failure?.kind === 'refused' ? planProblem(failure.problem, schema, fieldFor) : undefined,
    [failure, schema, fieldFor],
  )
  const formElement = useRef<HTMLFormElement>(null)
  const summary = useRef<HTMLDivElement>(null)
  const applied = useRef<RequestFailure | undefined>(undefined)
  const sending = useRef(false)

  useEffect(() => {
    // Once per failure: a plan rebuilt for a new `fieldFor` must not set the errors again.
    if (failure === undefined || applied.current === failure) {
      return
    }
    applied.current = failure
    for (const { path, code, params } of plan?.onFields ?? []) {
      form.setError(path, { type: 'server', message: refusalAsText(code, params) })
    }
    summary.current?.focus()
  }, [failure, plan, form])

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
    formElement.current?.querySelector<HTMLElement>(REFUSED_CONTROL)?.focus()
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
        // The save's failure is already the save's state, which the summary shows; anything else
        // is a bug, and fails loudly.
        if (!(error instanceof RequestError)) {
          throw error
        }
      } finally {
        sending.current = false
      }
    })(event)
  }

  return (
    <SchemaFormStateContext value={{ pending, resets: form.resets }}>
      <form
        ref={formElement}
        noValidate
        autoComplete="off"
        spellCheck={false}
        writingsuggestions="false"
        onSubmit={(event) => void submit(event)}
      >
        <Stack gap="md">
          {failure !== undefined && (
            <ProblemMessage
              ref={summary}
              operation={operation}
              failure={failure}
              items={plan?.items}
              onField={plan?.onField}
              onReload={
                onReload === undefined
                  ? undefined
                  : () => {
                      save.reset()
                      onReload()
                    }
              }
              onRetry={() => void submit()}
            />
          )}
          {children}
        </Stack>
      </form>
    </SchemaFormStateContext>
  )
}
