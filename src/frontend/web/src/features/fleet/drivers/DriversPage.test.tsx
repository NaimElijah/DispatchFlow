import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import {
  accountIdOf,
  depotIdOf,
  problem,
  startFleetCore,
  vehicleIdOf,
} from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const NORTH = { depotId: depotIdOf(1), name: 'North depot', active: true }

const vehicle = (number: number, active: boolean) => ({
  vehicleId: vehicleIdOf(number),
  name: `V0${number}`,
  plate: `100000${number}`,
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: NORTH.depotId,
  endDepotId: NORTH.depotId,
  active,
})
const FLEET = { depots: [NORTH], vehicles: [vehicle(1, true), vehicle(2, false)] }

/** A driver whose default vehicle has this number. */
const driver = (digit: number, name: string, vehicleNumber = 1) => ({
  accountId: accountIdOf(digit),
  name,
  phone: `+97250000000${digit}`,
  defaultShift: { start: '07:00', end: '16:00' },
  defaultVehicleId: vehicleIdOf(vehicleNumber),
  active: true,
  etag: '"0"',
})

/** The texts of a driver's row, cell by cell. */
async function cellsOf(text: string): Promise<(string | null)[]> {
  const row = await screen.findByRole('row', { name: new RegExp(text) })
  return within(row)
    .getAllByRole('cell')
    .map(({ textContent }) => textContent)
}

describe('the drivers page', () => {
  test('GivenTheMenu_WhenFleetThenDriversIsFollowed_ThenTheDriversOpen', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    renderApp({ path: '/plans/2026-11-26' })

    const main = await screen.findByRole('navigation', { name: 'Main' })
    await user.click(within(main).getByRole('link', { name: 'Fleet' }))
    const pages = await screen.findByRole('navigation', { name: 'Pages of Fleet' })
    await user.click(within(pages).getByRole('link', { name: 'Drivers' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'Drivers' })).toBeDefined()
    expect(screen.getByText('Fleet › Drivers')).toBeDefined()
    expect(document.title).toBe('Drivers · DispatchFlow')
  })

  test('GivenDrivers_WhenTheListLoads_ThenEachShowsTheirDetailsAndDefaults', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [
        driver(1, 'Dana Levi'),
        driver(2, 'Omer Katz', 2),
        driver(3, 'Noa Bar', 9),
        { ...driver(4, 'Gil Paz'), active: false },
        { ...driver(5, ''), name: undefined, phone: undefined, active: false },
      ],
    })
    renderApp({ path: '/fleet/drivers' })

    expect(await cellsOf('Dana Levi')).toEqual([
      'Dana Levi',
      '050-000-0001',
      '07:00–16:00',
      'V01',
      'Active',
      'Change',
    ])
    expect((await cellsOf('Omer Katz'))[3]).toBe('V02 (retired)')
    expect((await cellsOf('Noa Bar'))[3]).toBe('Not in the fleet')
    // A retired driver stays on the list, but can't be changed: the core changes only active ones.
    expect((await cellsOf('Gil Paz')).slice(-2)).toEqual(['Retired', ''])
    expect((await cellsOf('Personal details removed')).slice(0, 2)).toEqual([
      'Personal details removed',
      '',
    ])
  })

  test('GivenFocusOnADriversButton_WhenAReadInTheBackgroundFindsChanges_ThenFocusStays', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    renderApp({ path: '/fleet/drivers' })
    const change = await screen.findByRole('button', { name: 'Change Dana Levi' })
    change.focus()
    core.changeDriversElsewhere((drivers) => [...drivers, driver(2, 'Omer Katz')])
    core.changeVehiclesElsewhere(([first, second]) => [{ ...first, name: 'V77' }, second])

    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })

    expect(await screen.findByRole('row', { name: /Omer Katz/ })).toBeDefined()
    await waitFor(async () => expect(await cellsOf('Dana Levi')).toContain('V77'))
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Change Dana Levi' }))
  })

  test('GivenTheListsOnTheirWay_WhenThePageOpens_ThenItSaysSoUntilTheyAreThere', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    const answerReads = core.holdReads()
    renderApp({ path: '/fleet/drivers' })

    expect(await screen.findByText('Loading the drivers…')).toBeDefined()
    answerReads()

    expect(await screen.findByRole('row', { name: /Dana Levi/ })).toBeDefined()
    expect(screen.queryByText('Loading the drivers…')).toBeNull()
  })

  test('GivenAnOpenForm_WhenItIsCancelled_ThenNothingIsSentAndFocusIsBackOnItsButton', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [driver(1, 'Dana Levi')],
      accounts: [{ accountId: accountIdOf(2), address: 'driver-2@dispatchflow.test' }],
    })
    renderApp({ path: '/fleet/drivers' })
    await screen.findByRole('row', { name: /Dana Levi/ })

    for (const name of ['Change Dana Levi', 'Add driver']) {
      await waitFor(() =>
        expect(screen.getByRole('button', { name })).toHaveProperty('disabled', false),
      )
      await user.click(screen.getByRole('button', { name }))
      await user.type(await screen.findByRole('textbox', { name: 'Driver name' }), 'X')
      // One form at a time, so nothing typed is lost to another driver's.
      expect(screen.getByRole('button', { name: 'Add driver' })).toHaveProperty('disabled', true)
      expect(screen.getByRole('button', { name: 'Change Dana Levi' })).toHaveProperty(
        'disabled',
        true,
      )

      await user.click(screen.getByRole('button', { name: 'Cancel' }))

      expect(screen.queryByRole('textbox', { name: 'Driver name' })).toBeNull()
      expect(document.activeElement).toBe(screen.getByRole('button', { name }))
    }
    expect(core.writes).toEqual([])
  })

  test('GivenNoDriver_WhenTheListLoads_ThenItSaysSo', async () => {
    renderApp({ path: '/fleet/drivers' })

    expect(await screen.findByText('No driver has been added yet.')).toBeDefined()
  })

  test.each([
    ['TheDrivers', '/api/v1/fleet/drivers'],
    ['TheRegister', '/api/v1/fleet/register'],
    ['TheFreeAccounts', '/api/v1/fleet/unlinked-driver-accounts'],
  ])('Given%sThatCannotBeRead_WhenTryAgainIsPressed_ThenADriverCanBeAdded', async (_, path) => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    server.use(http.get(path, () => problem(500, 'UNEXPECTED_ERROR'), { once: true }))
    renderApp({ path: '/fleet/drivers' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    const addButton = () => screen.getByRole('button', { name: 'Add driver' })
    expect(addButton()).toHaveProperty('disabled', true)

    await user.click(tryAgain)

    await waitFor(() => expect(addButton()).toHaveProperty('disabled', false))
    expect(await screen.findByRole('row', { name: /Dana Levi/ })).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenNoneOfTheListsCanBeRead_WhenTryAgainIsPressedOnce_ThenThePageRecovers', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    server.use(
      ...['drivers', 'register', 'unlinked-driver-accounts'].map((path) =>
        http.get(`/api/v1/fleet/${path}`, () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
      ),
    )
    renderApp({ path: '/fleet/drivers' })

    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByRole('row', { name: /Dana Levi/ })).toBeDefined()
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Add driver' })).toHaveProperty('disabled', false),
    )
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenADriverAndVehicleAddedSinceTheVehiclesFailed_WhenTriedAgain_ThenTheDriverIsReadAgainToo', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )
    const { queryClient } = renderApp({ path: '/fleet/drivers' })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    core.changeDriversElsewhere((drivers) => [...drivers, driver(2, 'Omer Katz')])

    await user.click(tryAgain)

    expect(await screen.findByRole('row', { name: /Omer Katz/ })).toBeDefined()
  })

  test('GivenTheVehiclesCannotBeReadAgain_WhenTheListShows_ThenNoDriverCanBeChangedUntilTheyAre', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    renderApp({ path: '/fleet/drivers' })
    const changeButton = () => screen.findByRole('button', { name: 'Change Dana Levi' })
    expect(await changeButton()).toHaveProperty('disabled', false)
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )

    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })

    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(await changeButton()).toHaveProperty('disabled', true)
    await user.click(tryAgain)
    await waitFor(async () => expect(await changeButton()).toHaveProperty('disabled', false))
  })

  test('GivenAVehiclesReadThatIsBeingTriedAgain_WhenTheListShows_ThenNoDriverCanBeChangedYet', async () => {
    startFleetCore({ ...FLEET, drivers: [driver(1, 'Dana Levi')] })
    renderApp({ path: '/fleet/drivers' })
    const changeButton = () => screen.findByRole('button', { name: 'Change Dana Levi' })
    expect(await changeButton()).toHaveProperty('disabled', false)
    let answerSecondTry: () => void = () => undefined
    const secondTry = new Promise<void>((resolve) => (answerSecondTry = resolve))
    let tries = 0
    server.use(
      http.get('/api/v1/fleet/register', async () => {
        tries += 1
        if (tries === 1) {
          return problem(503, 'TRY_AGAIN_LATER')
        }
        await secondTry
        // The fake core's own answer follows.
        return undefined
      }),
    )

    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })

    await waitFor(async () => expect(await changeButton()).toHaveProperty('disabled', true))
    expect(screen.queryByRole('alert')).toBeNull()
    act(answerSecondTry)
    await waitFor(async () => expect(await changeButton()).toHaveProperty('disabled', false))
  })

  test('GivenHebrewAndARetiredVehicleWithALatinName_WhenListed_ThenOnlyItsNameIsIsolated', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    startFleetCore({ ...FLEET, drivers: [driver(1, 'דנה לוי', 2)] })
    renderApp({ path: '/fleet/drivers' })

    // Isolated whole, the text would take its direction from the name, and run left to right.
    const name = await screen.findByText('V02')
    expect(name.tagName).toBe('BDI')
    expect(name.closest('td')?.textContent).toBe('V02 (הוצא משימוש)')
  })

  test('GivenOnlyTheKeyboard_WhenADriverIsAdded_ThenTheyAreListedAndFocusIsBackOnTheButton', async () => {
    const user = userEvent.setup()
    startFleetCore({
      ...FLEET,
      accounts: [{ accountId: accountIdOf(1), address: 'driver-1@dispatchflow.test' }],
    })
    renderApp({ path: '/fleet/drivers' })
    await screen.findByText('No driver has been added yet.')
    const add = screen.getByRole('button', { name: 'Add driver' })
    await waitFor(() => expect(add).toHaveProperty('disabled', false))
    add.focus()

    await user.keyboard('{Enter}')
    await screen.findByRole('heading', { level: 2, name: 'Add a driver' })
    await user.keyboard('driver-1{ArrowDown}{Enter}{Tab}Dana Levi{Tab}0500000001{Tab}')
    await user.keyboard('0700{Tab}1600{Tab}V01{ArrowDown}{Enter}{Tab}{Enter}')

    expect(await cellsOf('Dana Levi')).toEqual([
      'Dana Levi',
      '050-000-0001',
      '07:00–16:00',
      'V01',
      'Active',
      'Change',
    ])
    await waitFor(() =>
      expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add driver' })),
    )
  })

  test('GivenHebrew_WhenTheFormOpens_ThenItIsInHebrewRightToLeft', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    startFleetCore({ ...FLEET, drivers: [driver(1, 'דנה לוי')] })
    renderApp({ path: '/fleet/drivers' })

    await user.click(await screen.findByRole('button', { name: 'שינוי דנה לוי' }))

    expect(document.documentElement.dir).toBe('rtl')
    expect(screen.getByRole('heading', { level: 1, name: 'נהגים' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'שינוי דנה לוי' })).toBeDefined()
    expect(screen.getByRole('group', { name: 'משמרת ברירת המחדל' })).toBeDefined()
    // A phone reads left to right in a right-to-left form.
    expect(
      screen.getByRole('textbox', { name: 'טלפון' }).closest('[dir]')?.getAttribute('dir'),
    ).toBe('ltr')
  })
})
