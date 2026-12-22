import type { ComponentPropsWithRef, CSSProperties } from 'react'
import classes from './Card.module.css'
import type { Tone } from './tone.ts'

/** A `<section>`'s own props, without the look, which is the card's. */
export interface CardProps extends Omit<ComponentPropsWithRef<'section'>, 'className' | 'style'> {
  /** What the card's colour says, `plain` when left out. */
  readonly tone?: Tone
  /**
   * Outlines the card as the chosen one of its kind, in this colour: a route's own, from
   * `routeColour`, or one of the theme's, such as `var(--app-color-brand)`. Say it to a screen reader
   * too, with `aria-current` or the pressed state of the button inside.
   */
  readonly outlineColour?: string
}

/**
 * The box every screen groups its content in: white on the page's grey, or tinted by its tone
 * (ADR-216). Give it an `aria-labelledby` when it is a part of the page worth jumping to; a section
 * with no name is no landmark.
 */
export function Card({ tone = 'plain', outlineColour, ...props }: CardProps) {
  return (
    <section
      {...props}
      data-tone={tone}
      data-outlined={outlineColour !== undefined || undefined}
      className={classes.card}
      // A custom property set on the element, which the Content Security Policy allows (ADR-143).
      style={{ '--card-outline-colour': outlineColour } as CSSProperties}
    />
  )
}
