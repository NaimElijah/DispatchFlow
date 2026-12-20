import { resources } from '@dispatchflow/i18n'
import type { TFunction } from 'i18next'
import type { ProblemText } from '../../../lib/problemText.ts'

/** A reason with its own text in `@dispatchflow/i18n`'s `planning` namespace. */
type SolveFailureReason = keyof (typeof resources)['en']['planning']['solveFailures']

const REASONS: ReadonlySet<string> = new Set(Object.keys(resources.en.planning.solveFailures))

function isSolveFailureReason(reason: string): reason is SolveFailureReason {
  return REASONS.has(reason)
}

/**
 * Why a solve failed and what the dispatcher can do next, in the interface language (FR-65, NFR-69).
 * The contract's list of reasons may grow (ADR-155), so one this release doesn't know gets a
 * general text, and never shows itself.
 *
 * @param t the `planning` namespace's translator
 * @param reason the job's `failureReason`
 */
export function solveFailureText(t: TFunction<'planning'>, reason: string): ProblemText {
  if (!isSolveFailureReason(reason)) {
    return { text: t('unknownSolveFailure.text'), nextStep: t('unknownSolveFailure.nextStep') }
  }
  return {
    text: t(`solveFailures.${reason}.text`),
    nextStep: t(`solveFailures.${reason}.nextStep`),
  }
}
