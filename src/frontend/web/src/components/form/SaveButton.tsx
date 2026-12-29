import { Button, Loader } from '@mantine/core'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useSchemaFormState } from './schemaFormState.ts'

/** The save button's words, when the form saves something more specific than "Save". */
export interface SaveButtonProps {
  readonly children?: ReactNode
  /** Whether it is the page's one main action, filled, as it is when left out (ADR-216). */
  readonly isMainAction?: boolean
  /**
   * What it saves, already translated, when several stand on one page, such as each row's of a table:
   * its accessible name, which starts with the button's own words. The button is then a small one.
   */
  readonly label?: string
}

/**
 * Submits the `SchemaForm` it sits in. While the save is on its way it shows a spinner and says it
 * is busy, and stays focusable: a disabled button would drop a keyboard user's focus to the page.
 * The form ignores a second press meanwhile, and its fields are read-only.
 */
export function SaveButton({ children, isMainAction = true, label }: SaveButtonProps) {
  const { t } = useTranslation('common')
  const { pending } = useSchemaFormState()

  return (
    <Button
      type="submit"
      size={label === undefined ? undefined : 'xs'}
      aria-label={label}
      w="fit-content"
      variant={isMainAction ? 'filled' : 'default'}
      aria-busy={pending}
      leftSection={
        pending ? <Loader size="xs" color={isMainAction ? 'white' : 'brand'} /> : undefined
      }
    >
      {children ?? t('save')}
    </Button>
  )
}
