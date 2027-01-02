import type { TFunction } from 'i18next'
import { RequestError, type RequestFailure } from '../../../../lib/problems.ts'
import type { ProblemText } from '../../../../lib/problemText.ts'

/**
 * Whether a save that failed with this error may be stored all the same: it got no answer, or an
 * unexpected one. A stale, refused or busy save is taken to have stored nothing.
 */
export const mayBeStored = (error: unknown) =>
  error instanceof RequestError && ['network', 'unexpected'].includes(error.failure.kind)

/**
 * A roster row's own words for a failure, where the general ones don't fit: they blame someone else
 * for the dispatcher's own fill, send the dispatcher to a choice a row doesn't have, or ask for the
 * whole page to be loaded again, which would lose what the other rows hold.
 *
 * @param t the `fleet` namespace's translator
 * @param failure how the row's save failed, or nothing
 * @param hasLostAnswer whether an earlier save of the row may be stored, and so be what changed
 * @param unplannableNextStep what this row can still do for a driver who can't be planned, translated
 * @param staleNextStep what to do in this row once the roster changed, translated, or the general one
 */
export function rowFailureWords(
  t: TFunction<'fleet'>,
  failure: RequestFailure | undefined,
  hasLostAnswer: boolean,
  unplannableNextStep: string,
  staleNextStep?: string,
): Partial<ProblemText> | undefined {
  switch (failure?.kind) {
    case 'stale':
      return {
        text: hasLostAnswer ? t('roster.changedOrSaved') : t('roster.changedMeanwhile'),
        ...(staleNextStep !== undefined && { nextStep: staleNextStep }),
      }
    case 'unexpected':
      return { nextStep: t('roster.reloadToCheck') }
    case 'refused':
      return failure.problem.code === 'NOT_AN_ACTIVE_DRIVER'
        ? { text: t('roster.unplannable'), nextStep: unplannableNextStep }
        : undefined
    case 'busy':
    case 'network':
    case undefined:
      return undefined
  }
}
