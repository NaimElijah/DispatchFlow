import { resources } from '@dispatchflow/i18n'
import type { TFunction } from 'i18next'

/** A cause with its own text in `@dispatchflow/i18n`'s `planning` namespace. */
type ExclusionCause = keyof (typeof resources)['en']['planning']['excluded']['causes']

const CAUSES: ReadonlySet<string> = new Set(Object.keys(resources.en.planning.excluded.causes))

function isExclusionCause(cause: string): cause is ExclusionCause {
  return CAUSES.has(cause)
}

/**
 * Why a solve left a vehicle out, in the interface language (FR-197). The contract's list of causes
 * may grow (ADR-155), so one this release doesn't know gets a general text, and never shows itself.
 *
 * @param t the `planning` namespace's translator
 * @param cause the excluded vehicle's `cause`
 */
export function exclusionCauseText(t: TFunction<'planning'>, cause: string): string {
  return isExclusionCause(cause) ? t(`excluded.causes.${cause}`) : t('excluded.unknownCause')
}
