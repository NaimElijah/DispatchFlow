import classes from './DepotIcon.module.css'

/** A depot's sign, a house on a dark square, on the map and in its legend. Its name goes beside it. */
export function DepotIcon() {
  return (
    <span aria-hidden className={classes.icon}>
      <svg viewBox="0 0 16 16" width="12" height="12" focusable="false">
        <path d="M8 1.5 1.5 7v7.5h13V7z" fill="currentColor" />
      </svg>
    </span>
  )
}
