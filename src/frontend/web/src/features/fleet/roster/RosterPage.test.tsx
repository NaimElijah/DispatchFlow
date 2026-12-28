import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { codesInContractTable } from '../../../test/contractTable.ts'
import {
  accountIdOf,
  depotIdOf,
  problem,
  startFleetCore,
  vehicleIdOf,
} from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

/** Tomorrow in Israel at `renderApp`'s clock, and yesterday. */
const TOMORROW = '2026-11-26'
const YESTERDAY = '2026-11-24'
const ROSTER = `/fleet/roster/${TOMORROW}`

const NORTH = {
  depotId: depotIdOf(1),
  name: 'North depot',
  active: true,
  hours: { opens: '06:30', closes: '17:00' },
}
const SOUTH = { depotId: depotIdOf(2), name: 'South depot', active: true }

const vehicle = (number: number, changes: { active?: boolean; endDepotId?: string } = {}) => ({
  vehicleId: vehicleIdOf(number),
  name: `V0${number}`,
  plate: `100000${number}`,
  capacityKg: 1000 + number,
  capacityLitres: 2000 + number,
  startDepotId: NORTH.depotId,
  endDepotId: NORTH.depotId,
  active: true,
  ...changes,
})

/** The hour a driver starts at, each one later than the last. */
const hour = (digit: number) => String(digit + 5).padStart(2, '0')

/** A driver whose default vehicle has this number, their own when left out. */
const driver = (digit: number, name: string, vehicleNumber = digit) => ({
  accountId: accountIdOf(digit),
  name,
  phone: `+97250000000${digit}`,
  defaultShift: { start: `${hour(digit)}:00`, end: '16:00' },
  defaultVehicleId: vehicleIdOf(vehicleNumber),
  active: true,
  etag: '"0"',
})

/** A rostered driver, in the vehicle with their own digit unless `changes` says otherwise. */
const entry = (
  digit: number,
  changes: {
    vehicle?: { kind: 'NOT_SET' } | { kind: 'NO_VEHICLE' }
    status?: 'NOT_A_DRIVER' | 'RETIRED' | 'ANONYMIZED'
  } = {},
) => ({
  accountId: accountIdOf(digit),
  shift: { start: `${hour(digit)}:30`, end: '15:00' },
  vehicle: { kind: 'ASSIGNED' as const, vehicleId: vehicleIdOf(digit) },
  available: true,
  status: 'ACTIVE' as const,
  ...changes,
})

const FLEET = {
  depots: [NORTH, SOUTH],
  vehicles: [vehicle(1), vehicle(2), vehicle(3, { active: false })],
}
const DANA = driver(1, 'Dana Levi')
const OMER = driver(2, 'Omer Katz')

const rosterTable = () =>
  screen.findByRole('table', { name: 'Who works on this date, when, and with which vehicle' })

/** The texts of a driver's row of the roster, cell by cell. */
async function cellsOf(name: string): Promise<(string | null)[]> {
  const row = await within(await rosterTable()).findByRole('row', { name: new RegExp(name) })
  return within(row)
    .getAllByRole('cell')
    .map(({ textContent }) => textContent)
}

const fillButton = () => screen.findByRole('button', { name: 'Fill from defaults' })

/** Opens the roster and presses the fill once the page can take it. */
async function pressFill() {
  const user = userEvent.setup()
  await rosterTable()
  await user.click(await fillButton())
  return user
}

describe('the date', () => {
  test('GivenNoDateInTheUrl_WhenOpening_ThenTomorrowInIsraelIsShown', async () => {
    // 22:30 UTC on 25 November is 00:30 on 26 November in Israel, so tomorrow there is the 27th.
    const { router } = renderApp({ path: '/fleet/roster', now: new Date('2026-11-25T22:30:00Z') })

    const heading = await screen.findByRole('heading', { level: 1, name: 'Roster for 27/11/2026' })
    expect(heading.querySelector('bdi > time')?.getAttribute('datetime')).toBe('2026-11-27')
    expect(router.state.location.pathname).toBe('/fleet/roster/2026-11-27')
    expect(document.title).toBe('Roster for 27/11/2026 · DispatchFlow')
  })

  test('GivenTheMenu_WhenFleetThenRosterIsFollowed_ThenTomorrowsRosterOpens', async () => {
    const user = userEvent.setup()
    renderApp({ path: '/plans/2026-11-26' })

    const main = await screen.findByRole('navigation', { name: 'Main' })
    await user.click(within(main).getByRole('link', { name: 'Fleet' }))
    const pages = await screen.findByRole('navigation', { name: 'Pages of Fleet' })
    await user.click(within(pages).getByRole('link', { name: 'Roster' }))

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Roster for 26/11/2026' }),
    ).toBeDefined()
    expect(screen.getByText('Fleet › Roster')).toBeDefined()
  })

  test('GivenAnImpossibleDate_WhenOpened_ThenTheNotFoundPageShows', async () => {
    renderApp({ path: '/fleet/roster/2026-02-30' })

    expect(await screen.findByRole('heading', { level: 1, name: 'Page not found' })).toBeDefined()
  })

  test('GivenAFilledDate_WhenTheNextDayIsOpened_ThenItShowsItsOwnRosterAndNoFill', async () => {
    startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    const user = await pressFill()
    expect(await screen.findByText('Drivers filled from their defaults: 1.')).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Next day' }))

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Roster for 27/11/2026' }),
    ).toBeDefined()
    expect(within(await rosterTable()).getByText('No driver is on this date yet.')).toBeDefined()
    expect(screen.queryByText('Drivers filled from their defaults: 1.')).toBeNull()
  })
})

describe('the roster', () => {
  test('GivenARoster_WhenItLoads_ThenEachDriverShowsTheirVehicleShiftAndStatus', async () => {
    startFleetCore({
      ...FLEET,
      vehicles: [
        vehicle(1),
        vehicle(2, { endDepotId: SOUTH.depotId }),
        vehicle(3, { active: false }),
      ],
      drivers: [
        DANA,
        OMER,
        driver(3, 'Noa Bar'),
        driver(4, 'Gil Paz'),
        { ...driver(5, 'Tal Gabay'), active: false },
        { ...driver(6, ''), name: undefined, phone: undefined, active: false },
        driver(7, 'Ben Azulay'),
      ],
      rosters: {
        [TOMORROW]: [
          entry(1),
          entry(2),
          entry(3),
          entry(4, { vehicle: { kind: 'NOT_SET' } }),
          entry(5, { vehicle: { kind: 'NO_VEHICLE' }, status: 'RETIRED' }),
          entry(6, { status: 'ANONYMIZED' }),
          entry(7, { vehicle: { kind: 'NO_VEHICLE' }, status: 'NOT_A_DRIVER' }),
          entry(8),
        ],
      },
    })
    renderApp({ path: ROSTER })

    expect(await cellsOf('Dana Levi')).toEqual([
      'Dana Levi',
      'V01 · 1000001',
      '1,001',
      '2,001',
      'North depot',
      '06:30–15:00',
      'On shift',
    ])
    expect((await cellsOf('Omer Katz'))[4]).toBe('Start depot: North depotEnd depot: South depot')
    expect((await cellsOf('Noa Bar'))[1]).toBe('V03 (retired) · 1000003')
    // A fill may still give Gil the default vehicle, and never Ben, whose "none" was chosen.
    expect((await cellsOf('Gil Paz')).slice(1, 5)).toEqual(['Not chosen yet', '', '', ''])
    expect((await cellsOf('Ben Azulay')).slice(1, 5)).toEqual(['No vehicle', '', '', ''])
    expect((await cellsOf('Ben Azulay')).at(-1)).toBe('Account may not drive')
    expect((await cellsOf('Tal Gabay')).at(-1)).toBe('Retired')
    expect((await cellsOf('Personal details removed'))[1]).toBe('Not in the fleet')
    expect((await cellsOf('Personal details removed')).at(-1)).toBe('Personal details removed')
    expect((await cellsOf('Not on the drivers list'))[0]).toBe('Not on the drivers list')
  })

  test('GivenDriversWhoCannotBePlanned_WhenTheRosterIsSummedUp_ThenOnlyThoseOnShiftAndVehiclesInUseCount', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER, driver(3, 'Noa Bar'), driver(4, 'Gil Paz')],
      rosters: {
        // Dana starts first and can't be planned; Noa's vehicle is retired; Gil has none.
        [TOMORROW]: [
          entry(1, { status: 'NOT_A_DRIVER' }),
          entry(3),
          entry(2),
          entry(4, { vehicle: { kind: 'NO_VEHICLE' } }),
        ],
      },
    })
    renderApp({ path: ROSTER })

    expect(await screen.findByText('Drivers on shift: 3 · Vehicles: 1')).toBeDefined()
    const tile = (label: string) =>
      screen.getByText(label, { selector: 'dt' }).parentElement?.textContent
    expect(tile('Depot')).toBe('DepotNorth depot06:30–17:00')
    expect(tile('Fleet capacity')).toBe('Fleet capacity1,002 kg')
    expect(tile('Earliest shift start')).toBe('Earliest shift start07:30')
  })

  test('GivenVehiclesOfTwoDepots_WhenTheRosterIsSummedUp_ThenEachDepotHasATile', async () => {
    startFleetCore({
      ...FLEET,
      vehicles: [vehicle(1), vehicle(2, { endDepotId: SOUTH.depotId })],
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    renderApp({ path: ROSTER })

    await rosterTable()
    const depots = screen.getAllByText('Depot', { selector: 'dt' })
    expect(depots.map(({ parentElement }) => parentElement?.textContent)).toEqual([
      'DepotNorth depot06:30–17:00',
      'DepotSouth depotNot set',
    ])
  })

  test('GivenDriversNotOnTheDate_WhenItOpens_ThenTheActiveOnesAreListedWithTheirDefaults', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER, { ...driver(4, 'Gil Paz'), active: false }],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })

    const table = await screen.findByRole('table', { name: /not on this date yet/ })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows.map(({ textContent }) => textContent)).toEqual(['Omer Katz07:00–16:00V02'])
  })

  test('GivenVehiclesNoLongerInUse_WhenTheRosterOpens_ThenBothTablesSaySoAndIsolateOnlyTheName', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [driver(3, 'Noa Bar'), driver(4, 'Gil Paz', 3)],
      rosters: { [TOMORROW]: [entry(3)] },
    })
    renderApp({ path: ROSTER })

    const rostered = await within(await rosterTable()).findByRole('cell', {
      name: 'V03 (retired) · 1000003',
    })
    const unrostered = within(
      screen.getByRole('table', { name: /not on this date yet/ }),
    ).getByRole('cell', { name: 'V03 (retired)' })
    const isolated = (cell: HTMLElement) =>
      [...cell.querySelectorAll('bdi')].map(({ textContent }) => textContent)
    expect(isolated(rostered)).toEqual(['V03', '1000003'])
    expect(isolated(unrostered)).toEqual(['V03'])
  })

  test('GivenTheVehiclesNotReadYet_WhenTheRosterIs_ThenThePageStillLoads', async () => {
    startFleetCore({ ...FLEET, drivers: [DANA], rosters: { [TOMORROW]: [entry(1)] } })
    server.use(http.get('/api/v1/fleet/register', () => new Promise<never>(() => undefined)))
    renderApp({ path: ROSTER })

    expect(await screen.findByText('Loading the roster…')).toBeDefined()
    await waitFor(() => expect(screen.queryByText('Not in the fleet')).toBeNull())
    expect((await fillButton()).hasAttribute('disabled')).toBe(true)
  })

  test('GivenAReadThatFails_WhenTriedAgain_ThenTheRosterShows', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [DANA], rosters: { [TOMORROW]: [entry(1)] } })
    server.use(
      http.get('/api/v1/fleet/rosters/:date', () => problem(500, 'UNEXPECTED_ERROR'), {
        once: true,
      }),
    )
    renderApp({ path: ROSTER })

    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect((await cellsOf('Dana Levi'))[1]).toBe('V01 · 1000001')
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  test('GivenADriverAndVehicleAddedSinceTheRosterFailed_WhenTriedAgain_ThenTheRosterNamesThem', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(4)] },
    })
    server.use(
      http.get('/api/v1/fleet/rosters/:date', () => problem(500, 'UNEXPECTED_ERROR'), {
        once: true,
      }),
    )
    renderApp({ path: ROSTER })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    // The drivers and the vehicles were read, so only the roster's read failed.
    await waitFor(() => expect(screen.queryByText('Loading the roster…')).toBeNull())
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(4)])
    core.changeDriversElsewhere((drivers) => [...drivers, driver(4, 'Gil Paz')])

    await user.click(tryAgain)

    expect((await cellsOf('Gil Paz'))[1]).toBe('V04 · 1000004')
  })
})

describe('the fill', () => {
  test('GivenADateNobodyRostered_WhenFilling_ThenEachDriverGetsTheirDefaults', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA, OMER] })
    renderApp({ path: ROSTER })

    await pressFill()

    expect(await screen.findByText('Drivers filled from their defaults: 2.')).toBeDefined()
    expect(screen.getByText('Drivers on shift: 2 · Vehicles: 2')).toBeDefined()
    expect((await cellsOf('Dana Levi')).slice(5)).toEqual(['06:00–16:00', 'On shift'])
    expect(screen.queryByRole('table', { name: /not on this date yet/ })).toBeNull()
    // A fill sets only what nobody set, so it sends no version (BR-76).
    expect(core.writes).toEqual([
      { operation: 'fillDayRoster', ifMatch: null, ifNoneMatch: null, body: undefined },
    ])
  })

  test('GivenAFillThatSkipsADriver_WhenFilling_ThenTheSkippedDriverIsListedWithTheReason', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [DANA, driver(2, 'Omer Katz', 1), driver(3, 'Noa Bar')],
    })
    renderApp({ path: ROSTER })

    await pressFill()

    expect(await screen.findByText('Drivers skipped: 2.')).toBeDefined()
    expect(screen.getByText('Drivers filled from their defaults: 1.')).toBeDefined()
    expect(screen.getAllByRole('listitem').map(({ textContent }) => textContent)).toEqual(
      expect.arrayContaining([
        'Omer Katz · V01Another driver already has this vehicle on that date.',
        'Noa Bar · V03This vehicle is no longer in use.',
      ]),
    )
    expect(screen.getByRole('link', { name: 'Go to the drivers' }).getAttribute('href')).toBe(
      '/fleet/drivers',
    )
  })

  test('GivenEveryReasonOfTheContract_WhenAFillSkipsForIt_ThenItHasItsOwnText', async () => {
    const codes = codesInContractTable('SkippedDriver')
    expect(codes).toHaveLength(4)
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER, driver(3, 'Noa'), driver(4, 'Gil')],
    })
    core.answerNext('fillDayRoster', () =>
      HttpResponse.json({
        filled: [],
        skipped: codes.map((code, index) => ({
          accountId: accountIdOf(index + 1),
          code,
          params: code === 'NONEXISTENT_LOCAL_TIME' ? { localTime: '2027-03-26T02:30:00' } : {},
        })),
      }),
    )
    renderApp({ path: ROSTER })

    await pressFill()

    expect(await screen.findByText('Drivers skipped: 4.')).toBeDefined()
    expect(screen.queryByText('Something went wrong.')).toBeNull()
  })

  test('GivenAFilledDate_WhenFilledAgain_ThenThePageSaysNothingWasLeft', async () => {
    startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    const user = await pressFill()
    await screen.findByText('Drivers filled from their defaults: 1.')

    await user.click(await fillButton())

    expect(
      await screen.findByText('There was nothing left to fill from the defaults.'),
    ).toBeDefined()
    expect(screen.queryByText('Drivers filled from their defaults: 1.')).toBeNull()
  })

  test('GivenADriverRegisteredSinceThePageOpened_WhenTheFillRostersThem_ThenTheirNameShows', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    await rosterTable()
    core.changeDriversElsewhere((drivers) => [...drivers, OMER])

    await pressFill()

    expect((await cellsOf('Omer Katz'))[1]).toBe('V02 · 1000002')
  })

  test('GivenAFillOnItsWay_WhenPressedAgain_ThenOneIsSentAndTheButtonKeepsFocus', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    let answer: (response: Response) => void = () => undefined
    core.answerNext('fillDayRoster', () => new Promise((resolve) => (answer = resolve)))
    renderApp({ path: ROSTER })
    const user = await pressFill()
    const button = await fillButton()
    await waitFor(() => expect(button.getAttribute('aria-busy')).toBe('true'))

    await user.click(button)
    act(() => answer(HttpResponse.json({ filled: [], skipped: [] })))

    await waitFor(() => expect(button.getAttribute('aria-busy')).toBe('false'))
    expect(core.writes).toHaveLength(1)
    expect(document.activeElement).toBe(button)
  })

  test('GivenABusyCore_WhenTheFillIsTriedAgain_ThenItFillsAndTheFocusIsOnTheButton', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('fillDayRoster', () => problem(503, 'TRY_AGAIN_LATER'))
    renderApp({ path: ROSTER })
    const user = await pressFill()

    await user.click(await screen.findByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Drivers filled from their defaults: 1.')).toBeDefined()
    expect(document.activeElement).toBe(await fillButton())
  })

  test('GivenAFillThatFailedButWasStored_WhenItAnswers_ThenTheRosterIsReadAgainAndReloadClearsTheFailure', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('fillDayRoster', () => {
      server.use(
        http.get('/api/v1/fleet/rosters/:date', ({ params }) =>
          HttpResponse.json({ date: params.date, entries: [entry(1)], unavailableVehicleIds: [] }),
        ),
      )
      return problem(500, 'UNEXPECTED_ERROR')
    })
    renderApp({ path: ROSTER })
    const user = await pressFill()

    const reload = await screen.findByRole('button', { name: 'Reload' })
    expect((await cellsOf('Dana Levi'))[1]).toBe('V01 · 1000001')
    await user.click(reload)

    await waitFor(() => expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull())
    expect(document.activeElement).toBe(await fillButton())
  })
})

describe('a past date', () => {
  const PAST_LINE = 'This date has passed, so its roster can no longer be changed.'

  test('GivenAPastDate_WhenOpening_ThenTheRosterIsShownReadOnly', async () => {
    startFleetCore({ ...FLEET, drivers: [DANA, OMER], rosters: { [YESTERDAY]: [entry(1)] } })
    renderApp({ path: `/fleet/roster/${YESTERDAY}` })

    expect((await cellsOf('Dana Levi'))[1]).toBe('V01 · 1000001')
    expect(screen.getByText(PAST_LINE)).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Fill from defaults' })).toBeNull()
    expect(screen.queryByRole('table', { name: /not on this date yet/ })).toBeNull()
  })

  test('GivenToday_WhenOpening_ThenItCanStillBeFilled', async () => {
    renderApp({ path: '/fleet/roster/2026-11-25' })

    expect(await fillButton()).toBeDefined()
    expect(screen.queryByText(PAST_LINE)).toBeNull()
  })

  test('GivenTheServerAnswersDateInPast_WhenChanging_ThenTheRosterSaysWhyAndBecomesReadOnly', async () => {
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('fillDayRoster', () => problem(422, 'DATE_IN_PAST', { date: TOMORROW }))
    renderApp({ path: ROSTER })

    await pressFill()

    const line = await screen.findByText(PAST_LINE)
    expect(screen.queryByRole('button', { name: 'Fill from defaults' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    // The button that had the focus is gone.
    expect(line.closest('[role="status"]')).toBe(document.activeElement)
  })
})

test('GivenHebrew_WhenTheRosterIsFilled_ThenEveryTextIsHebrewAndNamesAreIsolated', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  const user = userEvent.setup()
  startFleetCore({ ...FLEET, drivers: [DANA, driver(2, 'Omer Katz', 1)] })
  renderApp({ path: ROSTER })
  expect(
    await screen.findByRole('heading', { level: 1, name: 'סידור עבודה ליום 26/11/2026' }),
  ).toBeDefined()
  await screen.findByRole('table', { name: 'מי עובד בתאריך הזה, מתי ובאיזה רכב' })

  await user.click(screen.getByRole('button', { name: 'מילוי לפי ברירות המחדל' }))

  expect(await screen.findByText('נהגים שדולגו: 1.')).toBeDefined()
  expect(screen.getByText('לנהג אחר כבר יש את הרכב הזה בתאריך הזה.')).toBeDefined()
  expect(screen.getByText('נהגים במשמרת: 1 · רכבים: 1')).toBeDefined()
  expect(screen.getByText('06:00–16:00').tagName).toBe('BDI')
})
