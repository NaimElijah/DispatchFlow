import { useEffect, useRef, type FocusEvent } from 'react'

/**
 * Keeps keyboard focus in a part of the page whose steps take away the control the user just used,
 * such as a button that gives way to what it opened. The browser would leave the focus on nothing,
 * so a keyboard or screen-reader user would start again from the top of the page (WCAG 2.4.3,
 * NFR-46); the part itself takes the focus instead. It never takes focus the user moved elsewhere.
 *
 * Spread what it returns on the part's element, which needs a `tabIndex` of -1 and a name.
 */
export function useKeptFocus<TElement extends HTMLElement>() {
  const ref = useRef<TElement>(null)
  const holdsFocus = useRef(false)

  useEffect(() => {
    const part = ref.current
    if (part === null) {
      return
    }
    const observer = new MutationObserver(() => {
      if (holdsFocus.current && document.activeElement === document.body) {
        part.focus()
      }
    })
    observer.observe(part, { childList: true, subtree: true })
    return () => observer.disconnect()
  }, [])

  return {
    ref,
    onFocus: () => {
      holdsFocus.current = true
    },
    // React reports no blur for an element it removes, so this one is the user's own move, or the
    // window losing focus, where the element stays the page's focused one.
    onBlur: ({ target }: FocusEvent) => {
      holdsFocus.current = document.activeElement === target
    },
  }
}
