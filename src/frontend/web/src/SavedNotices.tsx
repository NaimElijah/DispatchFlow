import { useDirection, useMantineTheme } from '@mantine/core'
import { useMediaQuery } from '@mantine/hooks'
import { Notifications } from '@mantine/notifications'
import classes from './SavedNotices.module.css'

/**
 * Shows the app's notices, those `useNotifySaved` raises and those that say a change failed after
 * its page was left, away from a form's save button, so that a record can be saved right after
 * another. A save button stands at its form's start side.
 *
 * On a wide window a notice is at the bottom of the end side: the right in English, the left in
 * Hebrew. It follows the page's direction, so a change of language moves it at once. Below Mantine's
 * `sm` breakpoint, where the top bar folds its menu, a notice can fill the window's width, so no side
 * is sure to be free. There it is at the top: the bottom holds the save button a form ends with, and
 * the phone's keyboard.
 */
export function SavedNotices() {
  const { dir } = useDirection()
  const { breakpoints } = useMantineTheme()
  const isNarrow = useMediaQuery(`(width < ${breakpoints.sm})`)
  // Mantine names the window's physical sides, and doesn't mirror them in Hebrew.
  const endSide = dir === 'rtl' ? 'bottom-left' : 'bottom-right'

  return isNarrow ? (
    <Notifications position="top-center" className={classes.atTop} />
  ) : (
    <Notifications position={endSide} />
  )
}
