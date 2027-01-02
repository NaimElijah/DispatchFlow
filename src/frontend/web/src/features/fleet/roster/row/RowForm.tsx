import { Stack, Table, Text } from '@mantine/core'
import type { ReactNode } from 'react'
import type { FieldValues } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import type { FormResets } from '../../../../components/form/formResets.ts'
import { SchemaFormStateContext } from '../../../../components/form/schemaFormState.ts'
import type { FormSending } from '../../../../components/form/useFormSending.ts'
import type { ProblemText } from '../../../../lib/problemText.ts'
import { ProblemMessage } from '../../../../components/ProblemMessage.tsx'
import type { FormReload } from '../../useFormReload.ts'

/** What a table's row that is a form is made of. */
export interface RowFormProps<TValues extends FieldValues> {
  /** The ID of the `<form>` in one of the row's cells: a {@link RowFormElement}'s. */
  readonly formId: string
  readonly sending: FormSending<TValues>
  readonly resets: FormResets
  readonly reloading: FormReload
  /** The row's own words for a failure, where the general ones don't fit a row. */
  readonly words?: Partial<ProblemText>
  /** What matters more than the failure itself, translated: the message's title. */
  readonly headline?: string
  /** What else the user must know of a failure, translated, such as what was stored before it. */
  readonly warning?: string
  /**
   * Said in place of the failure, when something else on the page already says why it failed;
   * `false` says nothing.
   */
  readonly notice?: ReactNode
  /** How many columns the failure's own row spans. */
  readonly columnCount: number
  /** The table's row, whose cells hold the fields. */
  readonly children: ReactNode
}

/**
 * A table's row whose cells hold a form's fields, for a form that saves one row of a list in its
 * place. HTML lets no `<form>` stand around a row, so the form is an element in one of its cells, and
 * each field names it. Why a save failed shows in a row of its own under it, across the table.
 */
export function RowForm<TValues extends FieldValues>({
  formId,
  sending: { summary, failure, whereProblemShows, pending, submit },
  resets,
  reloading,
  words,
  headline,
  warning,
  notice,
  columnCount,
  children,
}: RowFormProps<TValues>) {
  const { t } = useTranslation('fleet')
  const message =
    notice ??
    (failure !== undefined && (
      <Stack gap="xs">
        <ProblemMessage
          ref={summary}
          operation="write"
          failure={failure}
          words={words}
          headline={headline}
          warning={warning}
          items={whereProblemShows?.items}
          onField={whereProblemShows?.onField}
          onReload={() => void reloading.reload()}
          onRetry={() => void submit()}
        />
        {reloading.state !== 'no' && (
          <Text size="sm" role="status">
            {reloading.state === 'failed' ? t('roster.reloadFailed') : t('roster.loading')}
          </Text>
        )}
      </Stack>
    ))

  return (
    <SchemaFormStateContext value={{ pending, resets, formId }}>
      {children}
      {message !== false && (
        <Table.Tr>
          <Table.Td colSpan={columnCount}>{message}</Table.Td>
        </Table.Tr>
      )}
    </SchemaFormStateContext>
  )
}

/**
 * The `<form>` of a {@link RowForm}, in the cell that holds its buttons. As `SchemaForm` does, it asks
 * the browser not to remember what its fields hold.
 */
export function RowFormElement<TValues extends FieldValues>({
  formId,
  sending: { formElement, submit },
  children,
}: Pick<RowFormProps<TValues>, 'formId' | 'sending' | 'children'>) {
  return (
    <form
      id={formId}
      ref={formElement}
      noValidate
      autoComplete="off"
      onSubmit={(event) => void submit(event)}
    >
      {children}
    </form>
  )
}
