import type { ReactNode } from 'react'
import classes from './NumberTiles.module.css'

/** One figure of a row of tiles. */
export interface NumberTileProps {
  /** What the figure counts, already translated, such as "Dropped". */
  readonly label: string
  /** The figure, written through `@dispatchflow/formatters` when it has a unit. */
  readonly value: ReactNode
  /** A second line under it, such as the figure it is compared with. */
  readonly note?: ReactNode
}

/** A figure with its name above it. It goes inside {@link NumberTiles}. */
export function NumberTile({ label, value, note }: NumberTileProps) {
  return (
    <div className={classes.tile}>
      <dt className={classes.label}>{label}</dt>
      <dd className={classes.value}>
        <bdi>{value}</bdi>
      </dd>
      {note !== undefined && <dd className={classes.note}>{note}</dd>}
    </div>
  )
}

/**
 * A row of figures that sum a screen up, such as a plan's orders, vehicles and kilometres, as a
 * list of names and values that a screen reader pairs (ADR-216). As many tiles share a line as fit.
 */
export function NumberTiles({ children }: { readonly children: ReactNode }) {
  return <dl className={classes.tiles}>{children}</dl>
}
