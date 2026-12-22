import { luminance } from '@mantine/core'
import { expect, test } from 'vitest'
import theme from './theme.css?raw'

/** A design colour's value, as theme.css sets it. */
function valueOf(name: string): string {
  const value = new RegExp(`--app-color-${name}: (#[0-9a-f]{6});`).exec(theme)?.[1]
  if (value === undefined) {
    throw new Error(`theme.css sets no colour --app-color-${name}`)
  }
  return value
}

/** The contrast of two design colours, from 1 to 21, as WCAG 2.2 defines it. */
function contrast(one: string, other: string): number {
  const [darker, lighter] = [luminance(valueOf(one)), luminance(valueOf(other))].sort(
    (a, b) => a - b,
  )
  return (lighter + 0.05) / (darker + 0.05)
}

/** Each text colour, with every background it is written on. */
const TEXT_ON = {
  text: [
    'page',
    'card',
    'table-head',
    'accent',
    'brand-tint',
    'good-tint',
    'warning-tint',
    'refused-tint',
    'refused-badge',
  ],
  'text-secondary': [
    'page',
    'card',
    'table-head',
    'plain-badge',
    'brand-tint',
    'good-tint',
    'warning-tint',
    'refused-tint',
  ],
  brand: ['page', 'card', 'brand-tint', 'brand-tint-hover'],
  card: ['brand', 'brand-hover', 'good', 'warning', 'refused'],
  good: ['card', 'good-tint', 'good-badge'],
  warning: ['card', 'warning-tint', 'warning-badge'],
  refused: ['card', 'page', 'refused-tint', 'refused-badge'],
}

test('GivenTheThemesTextColours_WhenComparedWithTheirBackgrounds_ThenEachReaches4Point5To1', () => {
  for (const [text, backgrounds] of Object.entries(TEXT_ON)) {
    for (const background of backgrounds) {
      expect(contrast(text, background), `${text} on ${background}`).toBeGreaterThanOrEqual(4.5)
    }
  }
})

test('GivenAFieldsEdge_WhenComparedWithTheCardItSitsOn_ThenItReaches3To1', () => {
  expect(contrast('field-line', 'card')).toBeGreaterThanOrEqual(3)
})
