import { fireEvent, screen, within } from '@testing-library/react'
import { expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../lib/languageSetting.ts'
import { renderApp } from '../test/renderApp.tsx'

/** Presses a language's button in the top bar, by its own name. */
async function chooseLanguage(name: 'English' | 'עברית'): Promise<void> {
  fireEvent.click(await screen.findByRole('button', { name }))
}

test('GivenTheTopBar_WhenHebrewIsChosen_ThenTheAppTurnsRightToLeftAndKeepsTheChoice', async () => {
  const first = renderApp({ path: '/fleet/depots' })
  expect(await screen.findByRole('heading', { level: 1, name: 'Depots' })).toBeDefined()

  await chooseLanguage('עברית')

  expect(await screen.findByRole('heading', { level: 1, name: 'מרכזי הפצה' })).toBeDefined()
  expect(document.documentElement.lang).toBe('he')
  expect(document.documentElement.dir).toBe('rtl')
  expect(document.title).toBe('מרכזי הפצה · DispatchFlow')

  first.unmount()
  renderApp({ path: '/orders/import' })

  expect(await screen.findByRole('heading', { level: 1, name: 'ייבוא הזמנות' })).toBeDefined()
  expect(document.documentElement.dir).toBe('rtl')
})

test('GivenALanguageChosen_WhenStorageIsRead_ThenTheLanguageIsTheOnlyThingKept', async () => {
  renderApp({ path: '/fleet/depots' })

  await chooseLanguage('עברית')
  await screen.findByRole('heading', { level: 1, name: 'מרכזי הפצה' })

  // ADR-076 and ADR-143: nothing else the app does reaches browser storage.
  expect(Object.keys(localStorage)).toEqual([LANGUAGE_STORAGE_KEY])
  expect(Object.keys(sessionStorage)).toEqual([])
})

test('GivenHebrew_WhenEnglishIsChosen_ThenTheAppIsLeftToRightAndInEnglish', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  renderApp({ path: '/fleet/depots' })
  await screen.findByRole('heading', { level: 1, name: 'מרכזי הפצה' })

  await chooseLanguage('English')

  expect(await screen.findByRole('heading', { level: 1, name: 'Depots' })).toBeDefined()
  expect(document.documentElement.lang).toBe('en')
  expect(document.documentElement.dir).toBe('ltr')
})

test('GivenEitherLanguage_WhenTheSwitchIsRead_ThenEachLanguageIsNamedInItselfAndTheOpenOneIsPressed', async () => {
  for (const [language, group, pressed] of [
    ['en', 'Interface language', 'English'],
    ['he', 'שפת הממשק', 'עברית'],
  ]) {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
    const { unmount } = renderApp({ path: '/fleet/depots' })
    const languageSwitch = within(await screen.findByRole('group', { name: group }))
    const shown = languageSwitch.getAllByRole('button').map(({ textContent }) => textContent)

    expect(shown, language).toEqual(['EN', 'עב'])

    expect(languageSwitch.getByRole('button', { name: 'English' }).lang, language).toBe('en')
    expect(languageSwitch.getByRole('button', { name: 'עברית' }).lang, language).toBe('he')
    expect(languageSwitch.getByRole('button', { pressed: true }), language).toBe(
      languageSwitch.getByRole('button', { name: pressed }),
    )
    unmount()
  }
})
