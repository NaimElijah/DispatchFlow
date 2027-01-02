import { Stack } from '@mantine/core'
import type { ReactNode } from 'react'
import type { FieldValues } from 'react-hook-form'
import { ProblemMessage } from '../ProblemMessage.tsx'
import type { FormResets } from './formResets.ts'
import { SchemaFormStateContext } from './schemaFormState.ts'
import { useFormSending, type FormSendingOptions } from './useFormSending.ts'

/** What a form is made of. */
export interface SchemaFormProps<TValues extends FieldValues, TParsed> extends FormSendingOptions<
  TValues,
  TParsed
> {
  /** The form, from `useSchemaForm`, whose resets the form's fields are told of. */
  readonly form: FormSendingOptions<TValues, TParsed>['form'] & { readonly resets: FormResets }
  /**
   * What the save does: a `write`, the default, changes a record at the version it was read at; a
   * `create` makes a new one, which nothing stops from being stored twice, so a failure that may
   * have stored it offers no Try again. A `read` is for the failure of a check the save runs
   * first, such as the customer form's for likely duplicates: it stored nothing, so a check that
   * got no answer, or that the core failed on, offers Try again. A refused one doesn't.
   */
  readonly operation?: 'read' | 'write' | 'create'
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
 * reading order, a window's own refusal included. A save that fails shows in the error summary at
 * the top, which takes focus so a keyboard or screen-reader user meets it first. The core's refusal
 * of a field also goes onto that field, and the summary lists what no field shows. The user's input
 * stays in the form whatever the failure.
 * Try again sends what the form then holds. It is offered when the core was busy, when a `write` or
 * a `read` got no answer, and when the core failed on a `read`.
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
  const { formElement, summary, failure, whereProblemShows, pending, submit } = useFormSending({
    form,
    schema,
    onSubmit,
    save,
    fieldFor,
  })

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
              items={whereProblemShows?.items}
              onField={whereProblemShows?.onField}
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
