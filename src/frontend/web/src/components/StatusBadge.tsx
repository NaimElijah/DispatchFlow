import type { ReactNode } from 'react'
import classes from './StatusBadge.module.css'
import type { Tone } from './tone.ts'

/** What a badge says, in words and in colour. */
export interface StatusBadgeProps {
  /** The state in words, already translated, such as "Ready", or how many cards a heading has. */
  readonly children: ReactNode
  /** What its colour says, `plain` when left out. */
  readonly tone?: Tone
}

/** A state in a small coloured pill, such as a plan's or a driver's (ADR-216). */
export function StatusBadge({ children, tone = 'plain' }: StatusBadgeProps) {
  return (
    <span data-tone={tone} className={classes.badge}>
      {children}
    </span>
  )
}
