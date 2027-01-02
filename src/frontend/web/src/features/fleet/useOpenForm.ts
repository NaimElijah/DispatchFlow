import { useCallback, useEffect, useId, useState } from 'react'

/**
 * The form that is open, with the version its save sends, as it opened: `null` for an add that has
 * none to send.
 */
export type OpenForm<TRecord> =
  | { readonly kind: 'add'; readonly etag: string | null }
  | {
      readonly kind: 'change'
      readonly id: string
      readonly record: TRecord
      readonly etag: string
    }

/** An element that focus can go to: there, and no button that is disabled. */
function findFocusableElement(id: string): HTMLElement | undefined {
  const element = document.getElementById(id)
  return element === null || element.matches(':disabled') ? undefined : element
}

/**
 * Which form of a page over the fleet's records is open: the one that adds a record, or the one that
 * changes one. One is open at a time, so nothing typed is lost to a press on another record.
 *
 * When it closes, focus goes back to the button that opened it. When that can't be pressed any more,
 * such as a retired record's, focus goes to the add button, and when that can't either, to the
 * element with `noticeId`, where the page says why. The page gives its buttons their IDs, and the
 * notice its own when it can show one. The depots' page can always add once the form has closed, so it
 * has none. The drivers' page has none either, though it can add only once its accounts were read.
 */
export function useOpenForm<TRecord>() {
  const [open, setOpen] = useState<OpenForm<TRecord>>()
  const id = useId()
  const addButtonId = `${id}-add`
  const noticeId = `${id}-notice`
  const changeButtonId = useCallback((recordId: string) => `${id}-${recordId}`, [id])
  const close = useCallback(() => setOpen(undefined), [])

  useEffect(() => {
    if (open === undefined) {
      return
    }
    const openerId = open.kind === 'add' ? addButtonId : changeButtonId(open.id)
    // Runs once the form has closed, when the page's buttons can be pressed again.
    return () => {
      const target =
        findFocusableElement(openerId) ??
        findFocusableElement(addButtonId) ??
        findFocusableElement(noticeId)
      target?.focus()
    }
  }, [open, addButtonId, changeButtonId, noticeId])

  return { open, setOpen, close, addButtonId, changeButtonId, noticeId }
}
