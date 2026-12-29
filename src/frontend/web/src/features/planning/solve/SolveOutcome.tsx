import { Alert } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import type { SolveProgress } from '../planQueries.ts'
import { solveFailureText } from './solveFailureText.ts'

/**
 * How the last solve the screen followed ended (FR-222): that the plan is ready, or why it failed
 * and what to do next (FR-65). Nothing while the solve hasn't ended. Each is announced as it shows.
 */
export function SolveOutcome({ phase }: { readonly phase: SolveProgress['phase'] }) {
  const { t } = useTranslation('planning')

  if (phase.kind === 'SUCCEEDED') {
    return (
      <Alert color="green" title={t('solve.succeeded.text')}>
        {t('solve.succeeded.nextStep')}
      </Alert>
    )
  }
  if (phase.kind === 'FAILED') {
    const { text, nextStep } = solveFailureText(t, phase.failureReason)
    return (
      <Alert color="red" title={text}>
        {nextStep}
      </Alert>
    )
  }
  return null
}
