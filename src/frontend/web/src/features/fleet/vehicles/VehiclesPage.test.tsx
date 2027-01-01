import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { depotIdOf, problem, startFleetCore, vehicleIdOf } from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const NORTH = { depotId: depotIdOf(1), name: 'North depot', active: true }
const SOUTH = { depotId: depotIdOf(2), name: 'South depot', active: true }

/** A vehicle the register holds, told apart by its number. */
const vehicle = (number: number, active = true) => ({
  vehicleId: vehicleIdOf(number),
  name: `V${String(number).padStart(2, '0')}`,
  plate: `10000${String(number).padStart(2, '0')}`,
  capacityKg: 1234.5,
  capacityLitres: 390,
  startDepotId: NORTH.depotId,
  endDepotId: SOUTH.depotId,
  active,
})

/** This many active vehicles, and one that is retired. */
const activeVehiclesAndRetiredOne = (count: number) => [
  ...Array.from({ length: count }, (_, index) => vehicle(index + 1)),
  vehicle(count + 1, false),
]

const FULL = /The fleet has the most active vehicles it can: 15\./

/** The texts of a vehicle's row, cell by cell. */
async function cellsOf(name: string): Promise<(string | null)[]> {
  const row = await screen.findByRole('row', { name: new RegExp(name) })
  return within(row)
    .getAllByRole('cell')
    .map(({ textContent }) => textContent)
}

describe('the vehicles page', () => {
  test('GivenTheMenu_WhenFleetThenVehiclesIsFollowed_ThenTheVehiclesOpen', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: activeVehiclesAndRetiredOne(1) })
    renderApp({ path: '/plans/2026-11-26' })

    const main = await screen.findByRole('navigation', { name: 'Main' })
    await user.click(within(main).getByRole('link', { name: 'Fleet' }))
    const pages = await screen.findByRole('navigation', { name: 'Pages of Fleet' })
    await user.click(within(pages).getByRole('link', { name: 'Vehicles' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'Vehicles' })).toBeDefined()
    expect(screen.getByText('Fleet › Vehicles')).toBeDefined()
    expect(document.title).toBe('Vehicles · DispatchFlow')
  })

  test('GivenAListOnItsWay_WhenThePageOpens_ThenItSaysSoUntilTheListIsThere', async () => {
    const core = startFleetCore({
      depots: [NORTH, SOUTH],
      vehicles: activeVehiclesAndRetiredOne(1),
    })
    const answerReads = core.holdReads()
    renderApp({ path: '/fleet/vehicles' })

    expect(await screen.findByText('Loading the vehicles…')).toBeDefined()
    answerReads()

    expect(await screen.findByRole('row', { name: /V01/ })).toBeDefined()
    expect(screen.queryByText('Loading the vehicles…')).toBeNull()
  })

  test('GivenARetiredVehicleOfARetiredDepot_WhenTheListLoads_ThenTheDepotIsStillNamed', async () => {
    startFleetCore({
      depots: [NORTH, { ...SOUTH, active: false }],
      vehicles: [vehicle(1, false)],
    })
    renderApp({ path: '/fleet/vehicles' })

    expect(await cellsOf('V01')).toContain('South depot')
  })

  test('GivenVehicles_WhenTheListLoads_ThenEachShowsItsDetailsAndTheActiveOnesAreCounted', async () => {
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: activeVehiclesAndRetiredOne(1) })
    renderApp({ path: '/fleet/vehicles' })

    expect(await cellsOf('V01')).toEqual([
      'V01',
      '1000001',
      '1,234.5 kg',
      '390 L',
      'North depot',
      'South depot',
      'Active',
      'Change',
    ])
    // A retired vehicle can be read, and not changed (FR-193), and doesn't count (FR-307).
    expect((await cellsOf('V02')).slice(-2)).toEqual(['Retired', ''])
    expect(screen.getByText('Active vehicles: 1 of 15')).toBeDefined()
    expect(screen.queryByText(FULL)).toBeNull()
  })

  test('GivenAnOpenForm_WhenItIsCancelled_ThenNothingIsSentAndFocusIsBackOnItsButton', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      depots: [NORTH, SOUTH],
      vehicles: activeVehiclesAndRetiredOne(1),
    })
    renderApp({ path: '/fleet/vehicles' })

    for (const name of ['Change V01', 'Add vehicle']) {
      await waitFor(() =>
        expect(screen.getByRole('button', { name })).toHaveProperty('disabled', false),
      )
      await user.click(screen.getByRole('button', { name }))
      await user.type(await screen.findByRole('textbox', { name: 'Vehicle name' }), 'X')
      // One form at a time, so nothing typed is lost to another vehicle's.
      expect(screen.getByRole('button', { name: 'Add vehicle' })).toHaveProperty('disabled', true)
      expect(screen.getByRole('button', { name: 'Change V01' })).toHaveProperty('disabled', true)

      await user.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(screen.queryByRole('textbox', { name: 'Vehicle name' })).toBeNull()
      expect(document.activeElement).toBe(screen.getByRole('button', { name }))
    }
    expect(core.writes).toEqual([])
  })

  test('GivenNoDepotInUse_WhenTheMessageIsCancelled_ThenItClosesAndFocusIsBackOnAdd', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [{ ...NORTH, active: false }] })
    renderApp({ path: '/fleet/vehicles' })
    await screen.findByText('No vehicle has been added yet.')
    await user.click(screen.getByRole('button', { name: 'Add vehicle' }))
    expect(await screen.findByText(/Add a depot first\./)).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByText(/Add a depot first\./)).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add vehicle' }))
  })

  test('GivenFocusOnAVehiclesButton_WhenAReadInTheBackgroundFindsChanges_ThenFocusStays', async () => {
    const core = startFleetCore({
      depots: [NORTH, SOUTH],
      vehicles: activeVehiclesAndRetiredOne(1),
    })
    renderApp({ path: '/fleet/vehicles' })
    const change = await screen.findByRole('button', { name: 'Change V01' })
    change.focus()
    core.changeDepotsElsewhere(([north, south]) => [{ ...north, name: 'Main depot' }, south])
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(3)])

    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })

    expect(await screen.findByRole('row', { name: /V03/ })).toBeDefined()
    expect(await cellsOf('V01')).toContain('Main depot')
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Change V01' }))
  })

  test('GivenNoVehicle_WhenTheListLoads_ThenItSaysSo', async () => {
    renderApp({ path: '/fleet/vehicles' })

    expect(await screen.findByText('No vehicle has been added yet.')).toBeDefined()
  })

  test('GivenFifteenActiveVehicles_WhenTheListLoads_ThenAddingIsDisabledAndTheLimitShows', async () => {
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: activeVehiclesAndRetiredOne(15) })
    renderApp({ path: '/fleet/vehicles' })

    expect(await screen.findByText(FULL)).toBeDefined()
    expect(screen.getByText('Active vehicles: 15 of 15')).toBeDefined()
    expect(screen.getByRole('button', { name: 'Add vehicle' })).toHaveProperty('disabled', true)
    expect(screen.getByRole('button', { name: 'Change V15' })).toHaveProperty('disabled', false)
  })

  test('GivenFourteenActiveVehicles_WhenOneMoreIsAdded_ThenFocusGoesToTheLimitNotice', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH], vehicles: activeVehiclesAndRetiredOne(14) })
    renderApp({ path: '/fleet/vehicles' })
    await screen.findByText('Active vehicles: 14 of 15')

    await user.click(screen.getByRole('button', { name: 'Add vehicle' }))
    await user.keyboard('V99{Tab}12-345-67{Tab}180{Tab}390{Enter}')

    const notice = await screen.findByText(FULL)
    await waitFor(() => expect(document.activeElement?.contains(notice)).toBe(true))
    expect(document.activeElement).not.toBe(document.body)
    expect(document.activeElement?.getAttribute('role')).toBe('status')
  })

  test('GivenARegisterThatCannotBeRead_WhenTryAgainIsPressed_ThenTheVehiclesShow', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: activeVehiclesAndRetiredOne(1) })
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )
    renderApp({ path: '/fleet/vehicles' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(screen.getByRole('button', { name: 'Add vehicle' })).toHaveProperty('disabled', true)

    await user.click(tryAgain)

    expect(await screen.findByRole('row', { name: /V01/ })).toBeDefined()
  })

  test('GivenOnlyTheKeyboard_WhenAVehicleIsAddedWithItsDepots_ThenItIsListedAndFocusIsBackOnTheButton', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH, SOUTH] })
    renderApp({ path: '/fleet/vehicles' })
    await screen.findByText('No vehicle has been added yet.')
    screen.getByRole('button', { name: 'Add vehicle' }).focus()

    await user.keyboard('{Enter}')
    await screen.findByRole('heading', { level: 2, name: 'Add a vehicle' })
    await user.keyboard('V01{Tab}12-345-67{Tab}180.5{Tab}390{Tab}')
    await user.keyboard('North{ArrowDown}{Enter}{Tab}South{ArrowDown}{Enter}{Tab}{Enter}')

    expect(await cellsOf('V01')).toEqual([
      'V01',
      '1234567',
      '180.5 kg',
      '390 L',
      'North depot',
      'South depot',
      'Active',
      'Change',
    ])
    await waitFor(() =>
      expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add vehicle' })),
    )
  })

  test('GivenHebrew_WhenTheFormOpens_ThenItIsInHebrewRightToLeftWithItsUnits', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: activeVehiclesAndRetiredOne(1) })
    renderApp({ path: '/fleet/vehicles' })

    await user.click(await screen.findByRole('button', { name: 'שינוי V01' }))

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('heading', { level: 1, name: 'רכבים' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'שינוי V01' })).toBeDefined()
    expect(screen.getByRole('textbox', { name: 'קיבולת משקל (ק״ג)' })).toHaveProperty(
      'value',
      '1,234.5',
    )
    expect(screen.getByText('רכבים פעילים: 1 מתוך 15')).toBeDefined()
  })
})
