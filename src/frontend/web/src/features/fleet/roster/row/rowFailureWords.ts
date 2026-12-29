import type { TFunction } from 'i18next'
import type { RequestFailure } from '../../../../lib/problems.ts'
import type { ProblemText } from '../../../../lib/problemText.ts'

/**
 * A roster row's own words for a failure, where the general ones don't fit: they blame someone else
 * for the dispatcher's own fill, send them to a choice a row doesn't have, or have them load the whole
 * page again, which would lose what the other rows hold.
 *
 * @param t the `fleet` namespace's translator
 * @param failure how the row's save failed, or nothing
 * @param unplannableNextStep what this row can still do for a driver who can't be planned, translated
 */
export function rowFailureWords(
  t: TFunction<'fleet'>,
  failure: RequestFailure | undefined,
  unplannableNextStep: string,
): Partial<ProblemText> | undefined {
  switch (failure?.kind) {
    case 'stale':
      return { text: t('roster.changedMeanwhile') }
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
