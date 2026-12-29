import { expect, onTestFinished, test } from 'vitest'
import { themeColour } from './themeColour.ts'

test('GivenAColourTheThemeSets_WhenRead_ThenItIsItsValue', () => {
  document.documentElement.style.setProperty('--app-color-refused', ' #b3263a ')
  onTestFinished(() => void document.documentElement.style.removeProperty('--app-color-refused'))

  expect(themeColour('--app-color-refused')).toBe('#b3263a')
})

// MapLibre only logs a colour it can't read, and draws nothing.
test('GivenANameTheThemeDoesNotSet_WhenRead_ThenItFailsNamingIt', () => {
  expect(() => themeColour('--app-color-rejected')).toThrow(
    'theme.css sets no --app-color-rejected',
  )
})
