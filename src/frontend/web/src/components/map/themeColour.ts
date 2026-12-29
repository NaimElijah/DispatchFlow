/** A colour of the design, by the name `src/styles/theme.css` gives its variable (ADR-216). */
export type ThemeColour = `--app-color-${string}`

/**
 * Reads one of the theme's colours, for a map layer: MapLibre paints on a canvas and can't read a CSS
 * variable. Everything else on the screen names the variable in its CSS.
 *
 * @param name the variable's name
 * @throws Error when the theme sets no such colour, which MapLibre would only log
 */
export function themeColour(name: ThemeColour): string {
  const colour = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  if (colour === '') {
    throw new Error(`theme.css sets no ${name}`)
  }
  return colour
}
