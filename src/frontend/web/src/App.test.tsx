import { fireEvent, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from './lib/languageSetting.ts'
import { renderApp } from './test/renderApp.tsx'

/** The shell's navigation, once the page has rendered. */
function navigation(name = 'Main'): Promise<HTMLElement> {
  return screen.findByRole('navigation', { name })
}

/** The names of the items the menu marks as current, whichever of its two marks they carry. */
function itemsMarkedCurrent(items: HTMLElement): (string | null)[] {
  return within(items)
    .getAllByRole('link')
    .filter((link) => link.hasAttribute('aria-current'))
    .map(({ textContent }) => textContent)
}

test('GivenNoLanguageSetting_WhenTheShellRenders_ThenTheDocumentIsLeftToRightAndInEnglish', async () => {
  renderApp({ path: '/fleet/depots' })

  expect(await screen.findByRole('heading', { level: 1, name: 'Depots' })).toBeDefined()
  expect(await navigation()).toBeDefined()
  expect(document.documentElement.lang).toBe('en')
  expect(document.documentElement.dir).toBe('ltr')
})

test('GivenHebrewKeptFromAnEarlierVisit_WhenTheShellRenders_ThenTheDocumentIsRightToLeftAndInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')

  renderApp({ path: '/fleet/depots' })

  expect(await screen.findByRole('heading', { level: 1, name: 'מרכזי הפצה' })).toBeDefined()
  expect(await navigation('ראשי')).toBeDefined()
  expect(document.documentElement.lang).toBe('he')
  expect(document.documentElement.dir).toBe('rtl')
})

test('GivenTheShell_WhenItsLogoIsFollowed_ThenThePlanningScreenOpens', async () => {
  renderApp({ path: '/fleet/depots' })
  await screen.findByRole('heading', { level: 1, name: 'Depots' })

  fireEvent.click(within(screen.getByRole('banner')).getByRole('link', { name: 'DispatchFlow' }))

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Plan for 26/11/2026' }),
  ).toBeDefined()
})

test('GivenTheShell_WhenRendered_ThenEveryLinkAndButtonHasAnAccessibleName', async () => {
  for (const language of ['en', 'he']) {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
    const { unmount } = renderApp({ path: '/plans/2026-11-26' })
    await screen.findByRole('heading', { level: 1 })

    for (const role of ['link', 'button'] as const) {
      const all = screen.getAllByRole(role)
      expect(all.length, `${language} ${role}`).toBeGreaterThan(0)
      expect(screen.getAllByRole(role, { name: /\S/ }), `${language} ${role}`).toHaveLength(
        all.length,
      )
    }
    unmount()
  }
})

test('GivenTheRootPath_WhenOpened_ThenTomorrowsPlanInIsraelOpensInPlaceOfIt', async () => {
  // 22:30 UTC on 25 November is 00:30 on 26 November in Israel, so tomorrow there is the 27th.
  const { router } = renderApp({ path: '/', now: new Date('2026-11-25T22:30:00Z') })

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Plan for 27/11/2026' }),
  ).toBeDefined()
  expect(router.state.location.pathname).toBe('/plans/2026-11-27')
  // Both redirects replace the entry, so Back leaves the app instead of redirecting again.
  expect(router.history.length).toBe(1)
})

test('GivenTheMenu_WhenAnAreaIsFollowed_ThenItsFirstPageShowsAndOnlyItsItemIsCurrent', async () => {
  renderApp({ path: '/orders/import' })
  const items = await navigation()

  for (const [link, heading] of [
    ['Orders', 'All orders'],
    ['Customers', 'All customers'],
    ['Fleet', 'Depots'],
    ['Plan', 'Plan for 26/11/2026'],
  ]) {
    fireEvent.click(within(items).getByRole('link', { name: link }))

    expect(await screen.findByRole('heading', { level: 1, name: heading }), link).toBeDefined()
    expect(itemsMarkedCurrent(items), link).toEqual([link])
  }
})

test('GivenAPlanForAnotherDate_WhenOpened_ThenThePlanItemIsCurrent', async () => {
  renderApp({ path: '/plans/2026-12-03' })

  const plan = within(await navigation()).getByRole('link', { name: 'Plan' })

  expect(plan.getAttribute('aria-current')).toBe('page')
})

test('GivenAnAreaWithSeveralPages_WhenOpened_ThenItsRowListsEachAndMarksTheCurrentOne', async () => {
  renderApp({ path: '/orders/all' })
  const row = await navigation('Pages of Orders')
  const areaItem = within(await navigation()).getByRole('link', { name: 'Orders' })

  expect(
    within(row)
      .getAllByRole('link')
      .map(({ textContent }) => textContent),
  ).toEqual(['All orders', 'New order', 'Import'])
  expect(within(row).getByRole('link', { current: 'page' }).textContent).toBe('All orders')
  expect(areaItem.getAttribute('aria-current')).toBe('page')

  fireEvent.click(within(row).getByRole('link', { name: 'Import' }))

  expect(await screen.findByRole('heading', { level: 1, name: 'Import orders' })).toBeDefined()
  expect(within(row).getByRole('link', { current: 'page' }).textContent).toBe('Import')
  expect(screen.getByText('Orders › Import')).toBeDefined()
  // The area is where the user is, though its own link opens another page.
  expect(areaItem.getAttribute('aria-current')).toBe('true')
  expect(itemsMarkedCurrent(await navigation())).toEqual(['Orders'])
})

test('GivenTheMenuOpenOnAPhone_WhenAPageIsFollowed_ThenItCloses', async () => {
  renderApp({ path: '/orders/new' })
  const areas = await navigation()
  const row = await navigation('Pages of Orders')

  for (const link of [
    within(row).getByRole('link', { name: 'Import' }),
    within(areas).getByRole('link', { name: 'Fleet' }),
  ]) {
    fireEvent.click(screen.getByRole('button', { name: 'Open the menu' }))
    expect(
      screen.getByRole('button', { name: 'Close the menu' }).getAttribute('aria-expanded'),
    ).toBe('true')
    expect(areas.dataset.open).toBe('true')

    fireEvent.click(link)

    const button = await screen.findByRole('button', { name: 'Open the menu' })
    expect(button.getAttribute('aria-expanded'), link.textContent ?? '').toBe('false')
    expect(areas.dataset.open, link.textContent ?? '').toBeUndefined()
  }
})

test('GivenAnAreaWithOnePage_WhenOpened_ThenThereIsNoRowOfPages', async () => {
  renderApp({ path: '/plans/2026-11-26' })
  await screen.findByRole('heading', { level: 1, name: 'Plan for 26/11/2026' })

  expect(screen.getAllByRole('navigation')).toEqual([await navigation()])
})

test('GivenOnlyTheKeyboard_WhenTabbing_ThenFocusRunsLogoMenuDateLanguageThenThePage', async () => {
  const user = userEvent.setup()
  renderApp({ path: '/plans/2026-11-26' })
  const openPlan = await screen.findByRole('button', { name: 'Open a plan' })
  // The menu button comes first, and shows on a phone alone: jsdom reads no media query.
  screen.getByRole('button', { name: 'Open the menu' }).focus()

  for (const [role, name] of [
    ['link', 'DispatchFlow'],
    ['link', 'Plan'],
    ['link', 'Orders'],
    ['link', 'Customers'],
    ['link', 'Fleet'],
    ['button', 'Previous day'],
    ['button', 'Delivery date: 26/11/2026'],
    ['button', 'Next day'],
    ['button', 'English'],
    ['button', 'עברית'],
  ]) {
    await user.tab()
    expect(screen.getByRole(role, { name }), name).toBe(document.activeElement)
  }
  await user.tab()

  expect(document.activeElement).toBe(openPlan)
})

test('GivenAnImpossiblePlanDate_WhenThePlanItemIsFollowed_ThenTomorrowsPlanOpens', async () => {
  renderApp({ path: '/plans/2026-02-30' })
  await screen.findByRole('heading', { level: 1, name: 'Page not found' })

  fireEvent.click(within(await navigation()).getByRole('link', { name: 'Plan' }))

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Plan for 26/11/2026' }),
  ).toBeDefined()
})

test('GivenAPage_WhenOpened_ThenTheBrowserTabNamesIt', async () => {
  renderApp({ path: '/orders/import' })
  await screen.findByRole('heading', { level: 1, name: 'Import orders' })

  expect(document.title).toBe('Import orders · DispatchFlow')
})
