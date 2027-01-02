import { Button, Loader } from '@mantine/core'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { useSchemaFormState } from './schemaFormState.ts'

/** What a save button says and how it looks: with nothing set, a filled "Save". */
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
 * Submits the form it sits in, a `SchemaForm` or a table row's. While the save is on its way it
 * shows a spinner and says it is busy, and stays focusable: a disabled button would drop a keyboard
 * user's focus to the page. The form ignores a second press meanwhile, and its fields are
 * read-only. The second click of a double click never submits, even once the first one's save has
 * ended.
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
      onClick={(event) => {
        // The first click may already have changed what this button does, and scrolled it back under
        // the pointer: Save customer turns into Save anyway. A key's press has a `detail` of 0.
        if (event.detail > 1) {
          event.preventDefault()
        }
      }}
      leftSection={
        pending ? <Loader size="xs" color={isMainAction ? 'white' : 'brand'} /> : undefined
      }
    >
      {children ?? t('save')}
    </Button>
  )
}
