import type { FieldError } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { fieldErrorText, readRefusal } from '../../../lib/problemText.ts'

/**
 * The refusal a field shows under its input, worded as it renders, so a change of language with the
 * form open words it anew (ADR-216). The form keeps only the refusal's code and values, which
 * `refusalAsText` wrote into the error's message.
 *
 * @returns the text and its next step, or `undefined` while the field isn't refused
 */
export function useFieldErrorText(error: FieldError | undefined): string | undefined {
  const { t } = useTranslation('problems')
  if (error?.message === undefined) {
    return undefined
  }
  const { code, params } = readRefusal(error.message)
  return fieldErrorText(t, code, params)
}
