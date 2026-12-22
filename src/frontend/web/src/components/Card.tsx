import type { ComponentPropsWithRef } from 'react'
import classes from './Card.module.css'
import type { Tone } from './tone.ts'

/** A `<section>`'s own props, without the look, which is the card's. */
export interface CardProps extends Omit<ComponentPropsWithRef<'section'>, 'className' | 'style'> {
  /** What the card's colour says, `plain` when left out. */
  readonly tone?: Tone
}

/**
 * The box every screen groups its content in: white on the page's grey, or tinted by its tone
 * (ADR-216). Give it an `aria-labelledby` when it is a part of the page worth jumping to; a section
 * with no name is no landmark.
 */
export function Card({ tone = 'plain', ...props }: CardProps) {
  return <section {...props} data-tone={tone} className={classes.card} />
}
