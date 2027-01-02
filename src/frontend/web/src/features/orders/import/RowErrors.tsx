import { List } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import type { OrderImportRowError } from './orderImport.ts'
import classes from './RowErrors.module.css'
import { rowErrorText } from './rowErrorText.ts'

/** The row errors to word. */
export interface RowErrorsProps {
  readonly errors: readonly OrderImportRowError[]
}

/**
 * A row's errors in words, each in its own item with what to fix (NFR-144), in the order the core
 * found them (FR-203). An `AMBIGUOUS_ADDRESS` lists each customer the row matched, but one
 * anonymized since, by name and address in `<bdi>`, because FR-312 asks that the row list them, and
 * a count is not a list (NFR-136). A confirmation names them by ID alone, so once the preview's
 * rows are gone there is none to list, and its words are whole without them.
 */
export function RowErrors({ errors }: RowErrorsProps) {
  const { t } = useTranslation('orders')
  return (
    <List size="sm" spacing={2} className={classes.reasons}>
      {errors.map((error, index) => {
        const { text, nextStep } = rowErrorText(t, error)
        return (
          // A row's errors have no identity of their own; their order is the core's and never changes.
          <List.Item key={index}>
            {text}
            {error.matches.length > 0 && (
              <List size="sm" withPadding>
                {error.matches.map((match) => (
                  <List.Item key={match.customerId}>
                    <bdi>{match.name}</bdi>, <bdi>{match.address}</bdi>
                  </List.Item>
                ))}
              </List>
            )}
            {` ${nextStep}`}
          </List.Item>
        )
      })}
    </List>
  )
}
