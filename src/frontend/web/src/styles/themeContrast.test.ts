import { mapBackgroundColours } from '@dispatchflow/map-style'
import { luminance } from '@mantine/core'
import mantineStyles from '@mantine/core/styles.css?raw'
import { expect, test } from 'vitest'
import theme from './theme.css?raw'

/** Every colour variable theme.css sets, with the value it gives. */
const SET = new Map(
  [
    ...theme.matchAll(
      /^\s*(--(?:app|mantine)-color-[\w-]+|--mantine-primary-color-[\w-]+):\s*([^;]+);/gm,
    ),
  ].map(([, name, value]) => [name, value]),
)

/** How the Mantine variables of our own colour begin: AppProviders.tsx adds the colour `brand`. */
const OUR_COLOUR = '--mantine-color-brand-'

/** A variable's colour, followed through the variables it points at. */
function colourOf(name: string): string {
  const value = SET.get(name)
  if (value === undefined) {
    throw new Error(`theme.css sets no ${name}`)
  }
  const pointsAt = /^var\((--[\w-]+)\)$/.exec(value)?.[1]
  return pointsAt === undefined ? value : colourOf(pointsAt)
}

/** The contrast of two colours, from 1 to 21, as WCAG 2.2 defines it. */
function contrastOfColours(one: string, other: string): number {
  const [darker, lighter] = [luminance(one), luminance(other)].sort((a, b) => a - b)
  return (lighter + 0.05) / (darker + 0.05)
}

/** The contrast of two of the theme's variables, from 1 to 21. */
function contrast(one: string, other: string): number {
  return contrastOfColours(colourOf(one), colourOf(other))
}

/** Each text colour of the design, with every background it is written on. */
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
  brand: ['page', 'card', 'brand-tint', 'brand-tint-hover', 'warning-tint'],
  card: [
    'brand',
    'brand-hover',
    'good',
    'good-hover',
    'warning',
    'warning-hover',
    'refused',
    'refused-hover',
  ],
  good: ['card', 'good-tint', 'good-badge'],
  warning: ['card', 'warning-tint', 'warning-badge'],
  refused: ['card', 'page', 'refused-tint', 'refused-badge'],
}

test('GivenTheThemesTextColours_WhenComparedWithTheirBackgrounds_ThenEachReaches4Point5To1', () => {
  for (const [text, backgrounds] of Object.entries(TEXT_ON)) {
    for (const background of backgrounds) {
      expect(
        contrast(`--app-color-${text}`, `--app-color-${background}`),
        `${text} on ${background}`,
      ).toBeGreaterThanOrEqual(4.5)
    }
  }
})

test('GivenTheColoursMantinesComponentsWriteIn_WhenComparedWithTheirBackgrounds_ThenEachReaches4Point5To1', () => {
  // On the card, the page and each tint a component may stand on.
  const plain = ['text', 'default-color', 'dimmed', 'placeholder', 'anchor', 'error', 'red-6']
  for (const text of plain) {
    for (const background of ['card', 'page']) {
      expect(
        contrast(`--mantine-color-${text}`, `--app-color-${background}`),
        `${text} on ${background}`,
      ).toBeGreaterThanOrEqual(4.5)
    }
  }
  for (const colour of ['brand', 'green', 'yellow', 'red']) {
    const mantineVariable = (part: string) => `--mantine-color-${colour}-${part}`
    for (const [text, background] of [
      [mantineVariable('light-color'), mantineVariable('light')],
      [mantineVariable('light-color'), mantineVariable('light-hover')],
      [mantineVariable('text'), '--app-color-card'],
      ['--app-color-card', mantineVariable('filled')],
      ['--app-color-card', mantineVariable('filled-hover')],
    ]) {
      expect(contrast(text, background), `${text} on ${background}`).toBeGreaterThanOrEqual(4.5)
    }
  }
  expect(
    contrast('--mantine-primary-color-light-color', '--mantine-primary-color-light'),
  ).toBeGreaterThanOrEqual(4.5)
  expect(contrast('--app-color-card', '--mantine-primary-color-filled')).toBeGreaterThanOrEqual(4.5)
})

test('GivenAFieldsEdge_WhenComparedWithWhatAFieldSitsOn_ThenItReaches3To1', () => {
  for (const edge of ['--mantine-color-default-border', '--mantine-color-gray-4']) {
    for (const background of ['card', 'page', 'good-tint', 'warning-tint', 'refused-tint']) {
      expect(
        contrast(edge, `--app-color-${background}`),
        `${edge} on ${background}`,
      ).toBeGreaterThanOrEqual(3)
    }
  }
})

test('GivenTheMantineVariablesTheThemeSets_WhenLookedUpInMantine_ThenItStillHasEach', () => {
  const names = [...theme.matchAll(/^\s*(--mantine-[\w-]+):/gm)].map(([, name]) => name)

  expect(names.length).toBeGreaterThan(0)
  for (const name of names) {
    if (!name.startsWith(OUR_COLOUR)) {
      expect(mantineStyles.includes(`${name}:`), name).toBe(true)
    }
  }
})

test('GivenTheMovedLocationsLine_WhenComparedWithTheMapsBackgrounds_ThenItReaches3To1', () => {
  // The location screen draws it in the brand colour, through themeColour.
  for (const [name, colour] of mapBackgroundColours()) {
    expect(contrastOfColours(colourOf('--app-color-brand'), colour), name).toBeGreaterThanOrEqual(3)
  }
})
