import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { depotIdOf, problem, startFleetCore } from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const NORTH = {
  depotId: depotIdOf(1),
  name: 'North depot',
  location: { latitude: 31.2586832, longitude: 34.7976453 },
  hours: { opens: '06:00', closes: '20:00' },
  active: true,
}

/** The texts of a depot's row, cell by cell. */
async function cellsOf(name: string): Promise<(string | null)[]> {
  const row = await screen.findByRole('row', { name: new RegExp(name) })
  return within(row)
    .getAllByRole('cell')
    .map(({ textContent }) => textContent)
}

describe('the depots page', () => {
  test('GivenTheMenu_WhenFleetIsFollowed_ThenTheDepotsOpen', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    renderApp({ path: '/plans/2026-11-26' })

    await user.click(
      within(await screen.findByRole('navigation', { name: 'Main' })).getByRole('link', {
        name: 'Fleet',
      }),
    )

    expect(await screen.findByRole('heading', { level: 1, name: 'Depots' })).toBeDefined()
    expect(screen.getByText('Fleet › Depots')).toBeDefined()
    expect(document.title).toBe('Depots · DispatchFlow')
  })

  test('GivenAListOnItsWay_WhenThePageOpens_ThenItSaysSoUntilTheListIsThere', async () => {
    const core = startFleetCore({ depots: [NORTH] })
    const answerReads = core.holdReads()
    renderApp({ path: '/fleet/depots' })

    expect(await screen.findByText('Loading the depots…')).toBeDefined()
    answerReads()

    expect(await screen.findByRole('row', { name: /North depot/ })).toBeDefined()
    expect(screen.queryByText('Loading the depots…')).toBeNull()
  })

  test('GivenDepots_WhenTheListLoads_ThenEachShowsItsLocationHoursAndStatusInWords', async () => {
    startFleetCore({
      depots: [
        NORTH,
        { depotId: depotIdOf(2), name: 'South depot', active: true },
        { ...NORTH, depotId: depotIdOf(3), name: 'Old depot', active: false },
      ],
    })
    renderApp({ path: '/fleet/depots' })

    expect(await cellsOf('North depot')).toEqual([
      'North depot',
      '31.2586832, 34.7976453',
      '06:00–20:00',
      'Active',
      'Change',
    ])
    expect(await cellsOf('South depot')).toEqual([
      'South depot',
      'No location',
      'Not set',
      'Active',
      'Change',
    ])
    // A retired depot stays on the list, and can't be changed: the core changes only an active one.
    expect(await cellsOf('Old depot')).toEqual([
      'Old depot',
      '31.2586832, 34.7976453',
      '06:00–20:00',
      'Retired',
      '',
    ])
  })

  test('GivenNoDepot_WhenTheListLoads_ThenItSaysSo', async () => {
    renderApp({ path: '/fleet/depots' })

    expect(await screen.findByText('No depot has been added yet.')).toBeDefined()
  })

  test('GivenARegisterThatCannotBeRead_WhenTryAgainIsPressed_ThenTheDepotsShow', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )
    renderApp({ path: '/fleet/depots' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    // Without the register's version nothing can be added.
    expect(screen.getByRole('button', { name: 'Add depot' })).toHaveProperty('disabled', true)

    await user.click(tryAgain)

    expect(await screen.findByRole('row', { name: /North depot/ })).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenAnOpenForm_WhenItIsCancelled_ThenNothingIsSentAndFocusIsBackOnItsButton', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    renderApp({ path: '/fleet/depots' })

    for (const name of ['Change North depot', 'Add depot']) {
      await waitFor(() =>
        expect(screen.getByRole('button', { name })).toHaveProperty('disabled', false),
      )
      await user.click(screen.getByRole('button', { name }))
      expect(document.activeElement).toBe(
        await screen.findByRole('textbox', { name: 'Depot name' }),
      )
      // One form at a time, so nothing typed is lost to another depot's.
      expect(screen.getByRole('button', { name: 'Add depot' })).toHaveProperty('disabled', true)
      expect(screen.getByRole('button', { name: 'Change North depot' })).toHaveProperty(
        'disabled',
        true,
      )

      await user.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(screen.queryByRole('textbox', { name: 'Depot name' })).toBeNull()
      expect(document.activeElement).toBe(screen.getByRole('button', { name }))
    }
    expect(core.writes).toEqual([])
  })

  test('GivenFocusOnADepotsButton_WhenAReadInTheBackgroundFindsANewVersion_ThenFocusStays', async () => {
    const core = startFleetCore({ depots: [NORTH] })
    renderApp({ path: '/fleet/depots' })
    const change = await screen.findByRole('button', { name: 'Change North depot' })
    change.focus()
    core.changeDepotsElsewhere((depots) => [
      ...depots,
      { depotId: depotIdOf(2), name: 'South depot', active: true },
    ])

    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })

    expect(await screen.findByRole('row', { name: /South depot/ })).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Change North depot' }))
  })

  test('GivenOnlyTheKeyboard_WhenADepotIsAdded_ThenItIsListedAndFocusIsBackOnTheButton', async () => {
    const user = userEvent.setup()
    startFleetCore()
    renderApp({ path: '/fleet/depots' })
    await screen.findByText('No depot has been added yet.')
    screen.getByRole('button', { name: 'Add depot' }).focus()

    await user.keyboard('{Enter}')
    await screen.findByRole('heading', { level: 2, name: 'Add a depot' })
    await user.keyboard('North depot{Tab}31.2586832{Tab}34.7976453{Tab}0600{Tab}2000{Enter}')

    expect(await cellsOf('North depot')).toEqual([
      'North depot',
      '31.2586832, 34.7976453',
      '06:00–20:00',
      'Active',
      'Change',
    ])
    await waitFor(() =>
      expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add depot' })),
    )
  })

  test('GivenHebrew_WhenTheFormOpens_ThenItIsInHebrewRightToLeft', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    startFleetCore({ depots: [NORTH] })
    renderApp({ path: '/fleet/depots' })

    await user.click(await screen.findByRole('button', { name: 'שינוי North depot' }))

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('heading', { level: 1, name: 'מרכזי הפצה' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'שינוי North depot' })).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'שם מרכז ההפצה' })).toHaveProperty(
      'value',
      'North depot',
    )
  })
})
