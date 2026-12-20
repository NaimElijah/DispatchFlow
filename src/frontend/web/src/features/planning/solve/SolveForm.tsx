import { requestSolveSchema, SOLVE_LIMIT_SECONDS } from '@dispatchflow/schemas'
import { Box } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { NumberField } from '../../../components/form/fields/NumberField.tsx'
import { SaveButton } from '../../../components/form/SaveButton.tsx'
import { SchemaForm } from '../../../components/form/SchemaForm.tsx'
import { useSchemaForm } from '../../../components/form/useSchemaForm.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useRequestSolve } from '../planQueries.ts'

/** The form's width: its one field holds two digits. */
const FORM_WIDTH = '16rem'

/** The plan to solve, and what the screen does as its solve is requested. */
export interface SolveFormProps {
  readonly planId: string
  /** The version the plan was read at, which the request sends as its `If-Match`. */
  readonly etag: string
  /** Called as a request is sent, with the last one's message out of date. */
  readonly onSubmitted: () => void
  /** Called with the solve job's ID once the solve is queued. */
  readonly onRequested: (jobId: string) => void
  /** Called when the plan had changed since it was read, so the request was refused. */
  readonly onPlanChanged: () => void
  /** Called when the plan may no longer be as it was read, for the screen to read it again. */
  readonly onPlanOutdated: () => void
}

/**
 * Requests a solve of a draft or ready plan, with a limit for its search (FR-15, FR-19). The core
 * decides whether the plan can be solved now, so its refusals show here.
 *
 * A plan that changed since it was read (412) is read again by itself, as ADR-057 asks, so the form
 * doesn't offer the reload other forms do: there is nothing of the user's to lose but the limit,
 * which stays.
 */
export function SolveForm({
  planId,
  etag,
  onSubmitted,
  onRequested,
  onPlanChanged,
  onPlanOutdated,
}: SolveFormProps) {
  const { t } = useTranslation('planning')
  const form = useSchemaForm(requestSolveSchema, {
    defaultValues: { limitSeconds: SOLVE_LIMIT_SECONDS.default },
  })
  const solve = useRequestSolve(planId, onRequested)

  return (
    <Box maw={FORM_WIDTH}>
      <SchemaForm
        form={form}
        schema={requestSolveSchema}
        save={solve}
        onReload={onPlanOutdated}
        onSubmit={async (body) => {
          onSubmitted()
          try {
            await solve.mutateAsync({ body, etag })
          } catch (error) {
            if (error instanceof RequestError) {
              const { kind } = error.failure
              if (kind === 'stale') {
                solve.reset()
                onPlanChanged()
              }
              // No answer, or a busy core, says nothing new of the plan; any other answer may.
              if (kind !== 'network' && kind !== 'busy') {
                onPlanOutdated()
              }
            }
            throw error
          }
        }}
      >
        <NumberField
          control={form.control}
          name="limitSeconds"
          label={t('solve.limit')}
          description={t('solve.limitHint', SOLVE_LIMIT_SECONDS)}
          unit="seconds"
          min={SOLVE_LIMIT_SECONDS.min}
          max={SOLVE_LIMIT_SECONDS.max}
          required
        />
        <SaveButton>{t('solve.submit')}</SaveButton>
      </SchemaForm>
    </Box>
  )
}
