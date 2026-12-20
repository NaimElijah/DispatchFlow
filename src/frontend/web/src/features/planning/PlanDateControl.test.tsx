import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../lib/languageSetting.ts'
import { renderApp } from '../../test/renderApp.tsx'

// At renderApp's clock, tomorrow in Israel is 26 November 2026.
test('GivenTheDateControl_WhenTomorrowIsChosen_ThenThePlanningRouteOpensThatDate', async () => {
  const user = userEvent.setup()
  const { router } = renderApp({ path: '/plans/2026-11-20' })

  await user.click(await screen.findByRole('button', { name: 'Delivery date' }))
  // jsdom keeps the opening calendar out of the accessibility tree: its days go by their labels.
  await user.click(await screen.findByLabelText('26 November 2026'))

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Plan for 26/11/2026' }),
  ).toBeDefined()
  expect(router.state.location.pathname).toBe('/plans/2026-11-26')
  expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')

  router.history.back()

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Plan for 20/11/2026' }),
  ).toBeDefined()
})

test('GivenThePlanningLink_WhenOpened_ThenTheDateControlShowsTomorrowInIsrael', async () => {
  // 22:30 UTC on 25 November is 00:30 on 26 November in Israel, so tomorrow there is the 27th.
  renderApp({ path: '/plans', now: new Date('2026-11-25T22:30:00Z') })

  const control = await screen.findByRole('button', { name: 'Delivery date' })
  expect(control.textContent).toBe('27/11/2026')
})

test('GivenTheOpenDate_WhenItIsChosenAgain_ThenTheScreenStaysOnIt', async () => {
  const user = userEvent.setup()
  const { router } = renderApp({ path: '/plans/2026-11-26' })

  await user.click(await screen.findByRole('button', { name: 'Delivery date' }))
  await user.click(await screen.findByLabelText('26 November 2026'))

  expect(router.state.location.pathname).toBe('/plans/2026-11-26')
  expect(screen.getByRole('button', { name: 'Delivery date' }).textContent).toBe('26/11/2026')
})

test('GivenHebrew_WhenThePlanOpens_ThenTheDateControlIsNamedInHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  renderApp({ path: '/plans/2026-11-26' })

  expect(await screen.findByRole('button', { name: 'תאריך חלוקה' })).toBeDefined()
})
