import { resources } from '@dispatchflow/i18n'
import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../../test/contractTable.ts'
import {
  accountIdOf,
  problem,
  startFleetCore,
  vehicleIdOf,
  type FleetWrite,
} from '../../../../test/fleetCore.ts'
import { renderApp } from '../../../../test/renderApp.tsx'
import {
  cellsOf,
  DANA,
  driver,
  entry,
  FLEET,
  OMER,
  ROSTER,
  rosterTable,
  TOMORROW,
  vehicle,
} from '../../../../test/rosterFleet.ts'
import { server } from '../../../../test/server.ts'

type User = ReturnType<typeof userEvent.setup>
type Core = ReturnType<typeof startFleetCore>

const NO_VEHICLE = { kind: 'NO_VEHICLE' } as const
const NOT_SET = { kind: 'NOT_SET' } as const
const NOA = driver(3, 'Noa Bar')

const PAST_LINE = 'This date has passed, so its roster can no longer be changed.'
const LEFT_WITHOUT = 'The previous vehicle was taken off, so this driver has no vehicle now.'

const vehicleOf = (name: string) =>
  screen.findByRole<HTMLInputElement>('combobox', { name: `Vehicle for ${name}` })
const shiftOf = (name: string) => screen.findByRole('group', { name: `Shift for ${name}` })
const saveOf = (name: string) => screen.findByRole('button', { name: `Save ${name}` })

/** Types over the start or the end of a driver's shift, four digits as `0830`. */
async function typeTime(user: User, name: string, end: 'From' | 'To', digits: string) {
  await user.type(
    within(await shiftOf(name)).getByRole('spinbutton', { name: `${end}, hours` }),
    digits,
  )
}

/** Chooses a driver's vehicle, or none, by typing its name. */
async function choose(user: User, name: string, option: string) {
  const select = await vehicleOf(name)
  await user.clear(select)
  await user.type(select, `${option}{Enter}`)
}

/** What a driver's vehicle list offers. */
async function offeredTo(user: User, name: string) {
  const select = await vehicleOf(name)
  await user.click(select)
  const list = document.getElementById(select.getAttribute('aria-controls') ?? '')
  const options = [...(list?.querySelectorAll('[role="option"]') ?? [])]
  await user.keyboard('{Escape}')
  return options.map(({ textContent }) => textContent)
}

const save = async (user: User, name: string) => user.click(await saveOf(name))

/** Waits until a driver's row says that it is saved. */
async function rowIsSaved(name: string) {
  const row = (await saveOf(name)).closest('tr') as HTMLElement
  await within(row).findByText('Saved')
}

/** The changes of the roster the core received, each with the version it was sent. */
const changesSent = (core: Core) =>
  core.writes.map(({ operation, ifMatch, ifNoneMatch, body }) => [
    operation,
    ifMatch ?? `none match ${ifNoneMatch}`,
    body,
  ])

/** The app reads the lists again when the browser's tab is shown. */
const showTheTabAgain = () =>
  act(() => {
    document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
  })

/** Holds the next write of this kind, until the function it gives answers it. */
function holdNext(core: Core, operation: FleetWrite) {
  let answer: (response: Response) => void = () => undefined
  core.answerNext(operation, () => new Promise((resolve) => (answer = resolve)))
  return (response: Response) => act(() => answer(response))
}

describe('a change of a row', () => {
  test('GivenARosterVersion_WhenAssigningAVehicle_ThenTheRequestSendsIfMatch', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1, { vehicle: NOT_SET })] },
    })
    renderApp({ path: ROSTER })

    await choose(user, 'Dana Levi', 'V02')
    // The figures beside it are the chosen vehicle's, before it is saved.
    expect((await cellsOf('Dana Levi')).slice(1, 5)).toEqual([
      'V02 · 1000002',
      '1,002',
      '2,002',
      'North depot',
    ])
    await save(user, 'Dana Levi')

    await rowIsSaved('Dana Levi')
    expect(changesSent(core)).toEqual([['assignVehicle', '"0"', { vehicleId: vehicleIdOf(2) }]])
    expect(core.writes[0].driver).toBe(DANA.accountId)
    expect(screen.getByText('Drivers on shift: 1 · Vehicles: 1')).toBeDefined()
    expect(document.activeElement).toBe(await saveOf('Dana Levi'))
  })

  test('GivenADriverWithAVehicle_WhenAnotherIsChosen_ThenItIsTakenOffFirstAndTheNewOneSendsTheNextETag', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })

    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')

    await rowIsSaved('Dana Levi')
    expect(changesSent(core)).toEqual([
      ['unassignVehicle', '"0"', undefined],
      ['assignVehicle', '"1"', { vehicleId: vehicleIdOf(2) }],
    ])
  })

  test('GivenAShiftAndAVehicleChanged_WhenSavedOnce_ThenEachIsSentAtTheVersionTheLastAnswered', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })

    await typeTime(user, 'Dana Levi', 'From', '0815')
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')

    await rowIsSaved('Dana Levi')
    expect(changesSent(core)).toEqual([
      ['changeShift', '"0"', { start: '08:15', end: '15:00' }],
      ['unassignVehicle', '"1"', undefined],
      ['assignVehicle', '"2"', { vehicleId: vehicleIdOf(2) }],
    ])
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
  })

  test.each([
    ['ADriverWithAVehicle', entry(1)],
    ['ADriverNobodyChoseAVehicleFor', entry(1, { vehicle: NOT_SET })],
  ])('Given%s_WhenNoVehicleIsChosen_ThenItIsRecordedAsNone', async (_given, rostered) => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [rostered] },
    })
    renderApp({ path: ROSTER })

    await choose(user, 'Dana Levi', 'No vehicle')
    await save(user, 'Dana Levi')

    await rowIsSaved('Dana Levi')
    expect(changesSent(core)).toEqual([['unassignVehicle', '"0"', undefined]])
    expect((await cellsOf('Dana Levi'))[1]).toBe('No vehicle')
  })

  test('GivenNothingChanged_WhenSaving_ThenNothingIsSentAndTheRowSaysSo', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })

    await save(user, 'Dana Levi')

    expect(await screen.findByText('No changes to save')).toBeDefined()
    expect(core.writes).toEqual([])
  })

  test('GivenOnlyTheKeyboard_WhenAShiftIsTypedAndEnterPressed_ThenTheRowIsSaved', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    const select = await vehicleOf('Dana Levi')
    act(() => select.focus())

    await user.tab()
    await user.keyboard('0815')
    await user.keyboard('{Enter}')

    await rowIsSaved('Dana Levi')
    expect(changesSent(core)).toEqual([['changeShift', '"0"', { start: '08:15', end: '15:00' }]])
  })

  test('GivenASaveOnItsWay_WhenPressedAgain_ThenOneIsSentAndTheFieldsWait', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    const answer = holdNext(core, 'changeShift')
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    const button = await saveOf('Dana Levi')
    await waitFor(() => expect(button.getAttribute('aria-busy')).toBe('true'))

    await user.click(button)

    expect((await vehicleOf('Dana Levi')).readOnly).toBe(true)
    answer(problem(503, 'TRY_AGAIN_LATER'))
    await screen.findByRole('button', { name: 'Try again' })
    expect(core.writes).toHaveLength(1)
  })

  test('GivenAScreenReader_WhenARowIsSavedOrRefused_ThenAPoliteRegionThatWasThereSaysSo', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await saveOf('Dana Levi')
    const regions = [...document.querySelectorAll('td [aria-live="polite"]')]

    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    expect(regions).toContain((await screen.findByText('Saved')).closest('[aria-live]'))

    core.answerNext('changeShift', () => problem(422, 'NOT_AN_ACTIVE_DRIVER'))
    await typeTime(user, 'Dana Levi', 'From', '0830')
    // What was said of the last save goes with the next edit.
    expect(screen.queryByText('Saved')).toBeNull()
    await save(user, 'Dana Levi')
    expect(regions).toContain((await screen.findByText('Not saved')).closest('[aria-live]'))
  })
})

describe('the vehicles a row offers', () => {
  test('GivenAVehicleAnotherDriverHas_WhenChoosingIt_ThenItIsNotOffered', async () => {
    const user = userEvent.setup()
    startFleetCore({
      ...FLEET,
      vehicles: [...FLEET.vehicles, vehicle(4)],
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    renderApp({ path: ROSTER })

    // Omer has V02, and V03 is retired.
    expect(await offeredTo(user, 'Dana Levi')).toEqual([
      'No vehicle',
      'V01 · 1000001',
      'V04 · 1000004',
    ])
  })

  test('GivenTheChosenVehicleGivenToSomeoneElseMeanwhile_WhenSaving_ThenItsFieldSaysSoAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2, { vehicle: NO_VEHICLE })] },
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    core.changeRosterElsewhere(TOMORROW, ([dana]) => [dana, entry(2)])
    showTheTabAgain()
    await waitFor(async () => expect((await vehicleOf('Omer Katz')).value).toBe('V02 · 1000002'))
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await save(user, 'Dana Levi')

    const field = await vehicleOf('Dana Levi')
    await waitFor(() => expect(field.getAttribute('aria-invalid')).toBe('true'))
    expect(screen.getByText(/Another driver already has this vehicle on that date/)).toBeDefined()
    expect(document.activeElement).toBe(field)
    expect(field.getAttribute('aria-expanded')).not.toBe('true')
    expect(core.writes).toEqual([])
  })

  test('GivenTheChosenVehicleGoesOutOfUse_WhenSaving_ThenItsFieldSaysSoAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    core.changeVehiclesElsewhere(() => [vehicle(1), vehicle(2, { active: false })])
    showTheTabAgain()
    await waitFor(() => expect(core.reads()).toBe(2))
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await save(user, 'Dana Levi')

    expect(await screen.findByText(/This vehicle is no longer in use/)).toBeDefined()
    expect(document.activeElement).toBe(await vehicleOf('Dana Levi'))
    expect(core.writes).toEqual([])
  })

  test('GivenARetiredVehicleOnTheRow_WhenOnlyTheShiftIsChanged_ThenItIsSaved', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [NOA],
      rosters: { [TOMORROW]: [entry(3)] },
    })
    renderApp({ path: ROSTER })

    await typeTime(user, 'Noa Bar', 'To', '1530')
    await save(user, 'Noa Bar')

    await rowIsSaved('Noa Bar')
    expect(changesSent(core)).toEqual([['changeShift', '"0"', { start: '08:30', end: '15:30' }]])
  })

  test('GivenAVehicleAddedElsewhereAndGivenToAnotherDriver_WhenARowIsSaved_ThenItsNameShows', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2, { vehicle: NO_VEHICLE })] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    const answer = holdNext(core, 'changeShift')
    await save(user, 'Dana Levi')
    await waitFor(() => expect(core.writes).toHaveLength(1))
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(4)])
    core.changeRosterElsewhere(TOMORROW, ([dana]) => [
      { ...dana, shift: { start: '08:15', end: '15:00' } },
      entry(2, { vehicle: { kind: 'ASSIGNED', vehicleId: vehicleIdOf(4) } }),
    ])

    answer(new HttpResponse(null, { status: 204, headers: { ETag: '"1"' } }))

    await rowIsSaved('Dana Levi')
    expect((await cellsOf('Omer Katz'))[1]).toBe('V04 · 1000004')
  })

  test('GivenADriverWhoCannotBePlanned_WhenTheirRowShows_ThenOnlyTheirVehicleCanBeTakenOff', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [{ ...DANA, active: false }, OMER],
      rosters: { [TOMORROW]: [entry(1, { status: 'RETIRED' }), entry(2, { vehicle: NO_VEHICLE })] },
    })
    renderApp({ path: ROSTER })

    expect(await offeredTo(user, 'Dana Levi')).toEqual(['No vehicle', 'V01 · 1000001'])
    expect(screen.queryByRole('group', { name: 'Shift for Dana Levi' })).toBeNull()
    expect(await offeredTo(user, 'Omer Katz')).not.toContain('V01 · 1000001')
    await choose(user, 'Dana Levi', 'No vehicle')
    await save(user, 'Dana Levi')

    // Their vehicle is free for someone else, and their own row has nothing left to change.
    await waitFor(() =>
      expect(screen.queryByRole('combobox', { name: 'Vehicle for Dana Levi' })).toBeNull(),
    )
    expect(document.activeElement).toBe(screen.getByRole('region', { name: 'Roster' }))
    expect(changesSent(core)).toEqual([['unassignVehicle', '"0"', undefined]])
    expect((await cellsOf('Dana Levi'))[1]).toBe('No vehicle')
    expect(await offeredTo(user, 'Omer Katz')).toContain('V01 · 1000001')
  })
})

describe('the version a row sends', () => {
  /** Two drivers with no vehicle, and what someone else then does to Omer's shift. */
  const BOTH = [entry(1, { vehicle: NO_VEHICLE }), entry(2, { vehicle: NO_VEHICLE })]
  const startWithBoth = () =>
    startFleetCore({ ...FLEET, drivers: [DANA, OMER], rosters: { [TOMORROW]: BOTH } })
  const changeOmerElsewhere = (core: Core) =>
    core.changeRosterElsewhere(TOMORROW, ([dana, omer]) => [
      dana,
      { ...omer, shift: { start: '09:45', end: '15:00' } },
    ])
  const omersShiftIsReadAgain = () =>
    waitFor(async () => expect((await cellsOf('Omer Katz'))[5]).toBe('09:45–15:00'))

  test('GivenAnEditedRowAndARosterReadAgain_WhenSaving_ThenTheVersionTheRowWasEditedAtIsSent', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    changeOmerElsewhere(core)
    showTheTabAgain()
    await omersShiftIsReadAgain()

    await save(user, 'Dana Levi')

    await screen.findByRole('button', { name: 'Reload' })
    expect(changesSent(core)).toEqual([['changeShift', '"0"', { start: '08:15', end: '15:00' }]])
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
  })

  test('GivenARowNobodyEdited_WhenTheRosterIsReadAgain_ThenItTakesTheValuesAndTheVersion', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    renderApp({ path: ROSTER })
    await rosterTable()
    changeOmerElsewhere(core)
    showTheTabAgain()
    await omersShiftIsReadAgain()

    await typeTime(user, 'Omer Katz', 'To', '1530')
    await save(user, 'Omer Katz')

    await rowIsSaved('Omer Katz')
    expect(changesSent(core)).toEqual([['changeShift', '"1"', { start: '09:45', end: '15:30' }]])
  })

  test('GivenAnEditedRowAndAFill_WhenSaving_ThenTheRowDoesNotSendTheFillsVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')

    await user.click(screen.getByRole('button', { name: 'Fill from defaults' }))
    await screen.findByText('Drivers filled from their defaults: 1.')
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
    await save(user, 'Dana Levi')

    await screen.findByRole('button', { name: 'Reload' })
    expect(changesSent(core).at(-1)).toEqual([
      'changeShift',
      '"0"',
      { start: '08:15', end: '15:00' },
    ])
  })

  test('GivenTwoEditedRows_WhenOneIsSaved_ThenTheOtherSendsTheVersionItAnswered', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await typeTime(user, 'Omer Katz', 'From', '0915')

    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    await save(user, 'Omer Katz')

    await rowIsSaved('Omer Katz')
    expect(changesSent(core).map(([, version]) => version)).toEqual(['"0"', '"1"'])
  })

  test('GivenTwoEditedRows_WhenTheSecondIsSavedBeforeTheFirstAnswers_ThenItWaitsForItsVersion', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    const answer = holdNext(core, 'changeShift')
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await typeTime(user, 'Omer Katz', 'From', '0915')

    await save(user, 'Dana Levi')
    await save(user, 'Omer Katz')
    const omers = await saveOf('Omer Katz')
    await waitFor(() => expect(omers.getAttribute('aria-busy')).toBe('true'))
    core.changeRosterElsewhere(TOMORROW, ([dana, omer]) => [
      { ...dana, shift: { start: '08:15', end: '15:00' } },
      omer,
    ])
    answer(new HttpResponse(null, { status: 204, headers: { ETag: '"1"' } }))

    await rowIsSaved('Dana Levi')
    await rowIsSaved('Omer Katz')
    expect(changesSent(core).map(([, version]) => version)).toEqual(['"0"', '"1"'])
  })

  test('GivenAnEditedRowOlderThanTheOneSaved_WhenItIsSavedToo_ThenItKeepsItsOwnVersion', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    renderApp({ path: ROSTER })
    // Dana's row is edited at the first version, and Omer's at the one someone else then made.
    await typeTime(user, 'Dana Levi', 'From', '0815')
    changeOmerElsewhere(core)
    showTheTabAgain()
    await omersShiftIsReadAgain()
    await typeTime(user, 'Omer Katz', 'To', '1530')
    await save(user, 'Omer Katz')
    await rowIsSaved('Omer Katz')

    await save(user, 'Dana Levi')

    await screen.findByRole('button', { name: 'Reload' })
    expect(changesSent(core).map(([, version]) => version)).toEqual(['"1"', '"0"'])
  })

  test('GivenTheRosterCannotBeReadAfterASave_WhenTheRowIsChangedAgain_ThenItKeepsWhatWasSavedAndItsVersion', async () => {
    const user = userEvent.setup()
    const core = startWithBoth()
    const { queryClient } = renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    server.use(
      http.get('/api/v1/fleet/rosters/:date', () => problem(500, 'UNEXPECTED_ERROR'), {
        once: true,
      }),
    )
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')

    await typeTime(user, 'Dana Levi', 'To', '1530')
    await save(user, 'Dana Levi')

    await waitFor(() =>
      expect(changesSent(core)).toEqual([
        ['changeShift', '"0"', { start: '08:15', end: '15:00' }],
        ['changeShift', '"1"', { start: '08:15', end: '15:30' }],
      ]),
    )
    await rowIsSaved('Dana Levi')
  })

  test('GivenAnEditedRow_WhenAFillRostersADriverNotReadYet_ThenTheEditIsStillThereOnceTheyAre', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    core.changeDriversElsewhere((drivers) => [...drivers, OMER])
    let answer: () => void = () => undefined
    const later = new Promise<void>((resolve) => (answer = resolve))
    // A handler that answers nothing leaves the call to the fake core's.
    server.use(http.get('/api/v1/fleet/drivers', async () => void (await later)))

    await user.click(screen.getByRole('button', { name: 'Fill from defaults' }))
    // Until Omer has a name the table is hidden.
    await screen.findByText('Loading the roster…')
    act(answer)

    expect((await cellsOf('Omer Katz'))[1]).toBe('V02 · 1000002')
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
  })
})

describe('a refused change of a row', () => {
  const startWithDana = (rostered = entry(1)) =>
    startFleetCore({ ...FLEET, drivers: [DANA, OMER], rosters: { [TOMORROW]: [rostered] } })

  test('GivenAnEndBeforeTheStart_WhenSaving_ThenTheRowRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'To', '0500')

    await save(user, 'Dana Levi')

    expect(await screen.findByText(/The shift does not end after it starts/)).toBeDefined()
    expect(document.activeElement).toBe(
      within(await shiftOf('Dana Levi')).getByRole('spinbutton', { name: 'From, hours' }),
    )
    expect(core.writes).toEqual([])
  })

  test('GivenAShiftInTheSkippedHour_WhenSaving_ThenTheRowShowsNonexistentLocalTime', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', () =>
      problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }),
    )
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0230')

    await save(user, 'Dana Levi')

    const shift = await shiftOf('Dana Levi')
    expect(await within(shift).findByText(/This time does not exist on that day/)).toBeDefined()
    expect(within(shift).getByRole('spinbutton', { name: 'From, hours' })).toHaveProperty(
      'value',
      '02',
    )
  })

  test('GivenTheServerAnswersVehicleAlreadyAssigned_WhenAssigning_ThenTheRowSaysWhy', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    core.answerNext('assignVehicle', () =>
      problem(422, 'VEHICLE_ALREADY_ASSIGNED', {
        vehicle: vehicleIdOf(2),
        driver: OMER.accountId,
      }),
    )

    await save(user, 'Dana Levi')

    const message = await screen.findByRole('alert')
    expect(within(message).getByText(LEFT_WITHOUT)).toBeDefined()
    expect(document.activeElement).toBe(message)
    const field = await vehicleOf('Dana Levi')
    expect(field.getAttribute('aria-invalid')).toBe('true')
    expect(field.value).toBe('V02 · 1000002')
    expect(screen.getByText(/Another driver already has this vehicle on that date/)).toBeDefined()

    // Choosing the old one back sends it alone, since it was taken off.
    await choose(user, 'Dana Levi', 'V01')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    expect(changesSent(core).at(-1)).toEqual([
      'assignVehicle',
      '"1"',
      { vehicleId: vehicleIdOf(1) },
    ])
    expect(screen.queryByText(LEFT_WITHOUT)).toBeNull()
  })

  test('GivenTheShiftIsSavedAndTheVehicleRefused_WhenSaving_ThenTheRowSaysOnlyTheShiftWasSaved', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await choose(user, 'Dana Levi', 'V02')
    core.answerNext('unassignVehicle', () => problem(412, 'STALE_VERSION'))

    await save(user, 'Dana Levi')

    const message = await screen.findByRole('alert')
    expect(message.textContent).toContain('Only the new shift was saved.')
  })

  test('GivenTheNewVehiclesAnswerIsLost_WhenTriedAgain_ThenTheRowSaysWhatIsUnsureAndOnlyTheVehicleIsSent', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await choose(user, 'Dana Levi', 'V02')
    core.answerNext('assignVehicle', () => HttpResponse.error())

    await save(user, 'Dana Levi')

    const message = await screen.findByRole('alert')
    expect(message.textContent).toContain('The new shift was saved.')
    expect(message.textContent).toContain(
      'The previous vehicle was taken off, but the new one may not have been saved.',
    )
    await user.click(within(message).getByRole('button', { name: 'Try again' }))
    await rowIsSaved('Dana Levi')
    expect(changesSent(core).map(([operation, version]) => [operation, version])).toEqual([
      ['changeShift', '"0"'],
      ['unassignVehicle', '"1"'],
      ['assignVehicle', '"2"'],
      ['assignVehicle', '"2"'],
    ])
  })

  test('GivenTheServerAnswersStaleVersion_WhenChanging_ThenTheRosterSaysWhyKeepsTheChangeAndOffersAReload', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await typeTime(user, 'Omer Katz', 'From', '0915')
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(4)])
    core.changeRosterElsewhere(TOMORROW, ([dana, omer]) => [
      {
        ...dana,
        shift: { start: '10:00', end: '14:00' },
        vehicle: { kind: 'ASSIGNED', vehicleId: vehicleIdOf(4) },
      },
      omer,
    ])

    await save(user, 'Dana Levi')

    expect(
      await screen.findByText(/The roster changed after you started editing this row/),
    ).toBeDefined()
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
    await user.click(screen.getByRole('button', { name: 'Reload' }))

    // The vehicle that someone added is read with the row that names it.
    await waitFor(async () => expect((await cellsOf('Dana Levi'))[5]).toBe('10:00–14:00'))
    expect((await cellsOf('Dana Levi'))[1]).toBe('V04 · 1000004')
    expect(screen.queryByRole('alert')).toBeNull()
    expect(document.activeElement).toBe(
      within(await shiftOf('Dana Levi')).getByRole('spinbutton', { name: 'From, hours' }),
    )
    // The reload is this row's alone.
    expect((await cellsOf('Omer Katz'))[5]).toBe('09:15–15:00')
    await typeTime(user, 'Dana Levi', 'To', '1430')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    expect(changesSent(core).at(-1)).toEqual([
      'changeShift',
      '"1"',
      { start: '10:00', end: '14:30' },
    ])
  })

  test.each(['rosters/:date', 'drivers', 'register'])(
    'Given%sThatCannotBeRead_WhenReloading_ThenTheRowSaysSoAndKeepsItsChange',
    async (path) => {
      const user = userEvent.setup()
      const core = startWithDana()
      core.answerNext('changeShift', () => problem(412, 'STALE_VERSION'))
      const { queryClient } = renderApp({ path: ROSTER })
      await typeTime(user, 'Dana Levi', 'From', '0815')
      await save(user, 'Dana Levi')
      const reload = await screen.findByRole('button', { name: 'Reload' })
      await waitFor(() => expect(queryClient.isFetching()).toBe(0))
      server.use(
        http.get(`/api/v1/fleet/${path}`, () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
      )

      await user.click(reload)

      expect(await screen.findByText(/The roster could not be read again/)).toBeDefined()
      expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
      await user.click(screen.getByRole('button', { name: 'Reload' }))
      await waitFor(async () => expect((await cellsOf('Dana Levi'))[5]).toBe('06:30–15:00'))
    },
  )

  test('GivenAStoredShiftWhoseAnswerWasLost_WhenTheOldOneIsPutBack_ThenItIsSentAndRefusedAsStale', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', () => {
      core.changeRosterElsewhere(TOMORROW, ([dana]) => [
        { ...dana, shift: { start: '08:15', end: '15:00' } },
      ])
      return HttpResponse.error()
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    await screen.findByRole('button', { name: 'Try again' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await typeTime(user, 'Dana Levi', 'From', '0630')
    await save(user, 'Dana Levi')

    await screen.findByRole('button', { name: 'Reload' })
    expect(changesSent(core).at(-1)).toEqual([
      'changeShift',
      '"0"',
      { start: '06:30', end: '15:00' },
    ])
  })

  test('GivenMidnightPassed_WhenAShiftIsSaved_ThenTheRosterSaysWhyAndBecomesReadOnly', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', () => problem(422, 'DATE_IN_PAST', { date: TOMORROW }))
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')

    await save(user, 'Dana Levi')

    const line = await screen.findByText(PAST_LINE)
    expect(line.closest('[role="status"]')).toBe(document.activeElement)
    expect(screen.queryByRole('alert')).toBeNull()
    for (const role of ['spinbutton', 'combobox'] as const) {
      expect(within(await rosterTable()).queryByRole(role)).toBeNull()
    }
    expect(screen.queryByRole('button', { name: /^Save/ })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Add driver to date' })).toBeNull()
    expect((await cellsOf('Dana Levi'))[5]).toBe('06:30–15:00')
  })

  test('GivenMidnightPassedBetweenTheTwoCalls_WhenAVehicleIsChanged_ThenTheRowSaysThereIsNoneAndNothingSaysTryAgain', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('assignVehicle', () => problem(422, 'DATE_IN_PAST', { date: TOMORROW }))
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')

    await save(user, 'Dana Levi')

    expect(await screen.findByText(PAST_LINE)).toBeDefined()
    expect(screen.getByText(LEFT_WITHOUT)).toBeDefined()
    await waitFor(async () => expect((await cellsOf('Dana Levi'))[1]).toBe('No vehicle'))
    expect(screen.queryByText(/today or a later date/)).toBeNull()
    expect(screen.queryByRole('button', { name: /Try again|Reload/ })).toBeNull()
  })

  test('GivenASaveOnItsWay_WhenAnotherDateIsOpenedAndItFails_ThenANoticeNamesTheDateAlone', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    const answer = holdNext(core, 'changeShift')
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    await waitFor(() => expect(core.writes).toHaveLength(1))

    await user.click(screen.getByRole('button', { name: 'Next day' }))
    await screen.findByRole('heading', { level: 1, name: 'Roster for 27/11/2026' })
    answer(problem(500, 'UNEXPECTED_ERROR'))

    const notice = await screen.findByText(/^A change to the roster for 26\/11\/2026 may not/)
    expect(notice.textContent).not.toContain('Dana')
  })

  test('GivenEveryCodeTheContractListsForARow_WhenLookedUp_ThenEachHasItsOwnTextInBothLanguages', () => {
    for (const operation of ['changeShift', 'assignVehicle', 'unassignVehicle']) {
      const codes = codesInOperationTable(operation, '422')
      expect(codes.length, operation).toBeGreaterThan(0)
      for (const code of [...codes, 'STALE_VERSION', 'NOT_FOUND']) {
        expect(isProblemCode(code), code).toBe(true)
        expect(Object.keys(resources.he.problems.codes), code).toContain(code)
      }
    }
  })
})

describe('adding a driver to the date', () => {
  const addShiftTo = (name: string) =>
    screen.findByRole('button', { name: `Add a shift for ${name}` })

  test('GivenADateNobodyRostered_WhenSettingTheFirstShift_ThenTheRequestSendsIfNoneMatch', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA, OMER] })
    renderApp({ path: ROSTER })
    await rosterTable()

    await user.click(screen.getByRole('button', { name: 'Add driver to date' }))
    const list = screen.getByRole('region', { name: 'Drivers not on this date yet' })
    expect(document.activeElement).toBe(list)
    await user.click(await addShiftTo('Dana Levi'))
    // It opens with the driver's own default hours, and offers no vehicle before the shift is saved.
    const from = within(await shiftOf('Dana Levi')).getByRole('spinbutton', {
      name: 'From, hours',
    })
    expect(document.activeElement).toBe(from)
    expect(from).toHaveProperty('value', '06')
    expect(screen.queryByRole('combobox', { name: 'Vehicle for Dana Levi' })).toBeNull()
    await save(user, 'Dana Levi')

    expect((await cellsOf('Dana Levi')).slice(1, 6)).toEqual([
      'Not chosen yet',
      '',
      '',
      '',
      '06:00–16:00',
    ])
    expect(changesSent(core)).toEqual([
      ['changeShift', 'none match *', { start: '06:00', end: '16:00' }],
    ])
    await waitFor(async () => expect(document.activeElement).toBe(await vehicleOf('Dana Levi')))
    expect(within(list).queryByText('Dana Levi')).toBeNull()

    // The next change goes on from the version the first one made.
    await choose(user, 'Dana Levi', 'V01')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    expect(changesSent(core).at(-1)?.[1]).toBe('"0"')
  })

  test('GivenAnOpenShift_WhenCancelled_ThenNothingIsSentAndFocusIsBackOnItsButton', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    await user.click(await addShiftTo('Dana Levi'))

    await user.click(screen.getByRole('button', { name: 'Cancel for Dana Levi' }))

    expect(document.activeElement).toBe(await addShiftTo('Dana Levi'))
    expect(core.writes).toEqual([])
  })

  test('GivenAnOpenShift_WhenSomeoneElseAddsTheDriver_ThenItIsKeptRefusedAsStaleAndReloadShowsTheirs', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    await user.click(await addShiftTo('Dana Levi'))
    await typeTime(user, 'Dana Levi', 'From', '0815')
    core.changeRosterElsewhere(TOMORROW, () => [entry(1)])
    showTheTabAgain()
    expect((await cellsOf('Dana Levi'))[5]).toBe('06:30–15:00')
    const list = screen.getByRole('region', { name: 'Drivers not on this date yet' })
    expect(within(list).getByRole('spinbutton', { name: 'From, hours' })).toHaveProperty(
      'value',
      '08',
    )

    await user.click(within(list).getByRole('button', { name: 'Save Dana Levi' }))

    await user.click(await within(list).findByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(within(list).queryByText('Dana Levi')).toBeNull())
    expect(changesSent(core)).toEqual([
      ['changeShift', 'none match *', { start: '08:15', end: '16:00' }],
    ])
    expect((await cellsOf('Dana Levi'))[5]).toBe('06:30–15:00')
    expect(document.activeElement).toBe(await vehicleOf('Dana Levi'))
  })

  test('GivenAnOpenShiftAndADateRosteredElsewhere_WhenReloaded_ThenWhatWasTypedStaysAndTheNewVersionIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA, OMER] })
    renderApp({ path: ROSTER })
    await user.click(await addShiftTo('Dana Levi'))
    await typeTime(user, 'Dana Levi', 'From', '0815')
    core.changeRosterElsewhere(TOMORROW, () => [entry(2)])
    await save(user, 'Dana Levi')

    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    const from = within(await shiftOf('Dana Levi')).getByRole('spinbutton', { name: 'From, hours' })
    await waitFor(() => expect(document.activeElement).toBe(from))
    await save(user, 'Dana Levi')

    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–16:00')
    expect(changesSent(core).map(([, version]) => version)).toEqual(['none match *', '"0"'])
  })

  test('GivenADriverRetiredMeanwhile_WhenAdded_ThenTheRowSaysWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    renderApp({ path: ROSTER })
    await user.click(await addShiftTo('Dana Levi'))
    core.changeDriversElsewhere(() => [{ ...DANA, active: false }])

    await save(user, 'Dana Levi')

    const message = await screen.findByRole('alert')
    expect(message.textContent).toContain("This driver can't be planned.")
    expect(message.textContent).toContain('Press Cancel, and add another driver instead.')
    expect(document.activeElement).toBe(message)
  })

  test('GivenEveryActiveDriverOnTheDate_WhenAddDriverIsPressed_ThenTheListSaysSo', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [DANA], rosters: { [TOMORROW]: [entry(1)] } })
    renderApp({ path: ROSTER })
    await rosterTable()

    await user.click(screen.getByRole('button', { name: 'Add driver to date' }))

    const list = screen.getByRole('region', { name: 'Drivers not on this date yet' })
    expect(document.activeElement).toBe(list)
    expect(within(list).getByText('Every active driver is on this date.')).toBeDefined()
  })
})

test('GivenHebrew_WhenARowIsEdited_ThenItsFieldsAndRefusalsAreHebrew', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  const user = userEvent.setup()
  const core = startFleetCore({
    ...FLEET,
    drivers: [DANA, driver(4, 'Gil Paz')],
    rosters: { [TOMORROW]: [entry(1)] },
  })
  core.answerNext('assignVehicle', () =>
    problem(422, 'DRIVER_ALREADY_HAS_VEHICLE', {
      driver: accountIdOf(1),
      vehicle: vehicleIdOf(1),
    }),
  )
  renderApp({ path: ROSTER })
  const select = await screen.findByRole('combobox', { name: 'הרכב של Dana Levi' })
  await user.clear(select)
  await user.type(select, 'V02{Enter}')

  await user.click(screen.getByRole('button', { name: 'שמירה עבור Dana Levi' }))

  const message = await screen.findByRole('alert')
  expect(message.textContent).toContain('לנהג הזה כבר יש רכב אחר בתאריך הזה.')
  expect(message.textContent).toContain('הרכב הקודם הוסר, ולכן לנהג הזה אין עכשיו רכב.')
  expect(screen.getByRole('button', { name: 'הוספת נהג לתאריך' })).toBeDefined()
  expect(screen.getByRole('button', { name: 'הוספת משמרת עבור Gil Paz' })).toBeDefined()
})

describe('a roster read again while a row is worked on', () => {
  const GIL = driver(4, 'Gil Paz', 2)
  const hoursOf = async (name: string) =>
    within(await shiftOf(name)).getByRole('spinbutton', { name: 'From, hours' })
  const addShiftFor = async (user: User, name: string) =>
    user.click(await screen.findByRole('button', { name: `Add a shift for ${name}` }))
  /** The driver's status is worked out on each read, so it changes at the roster's same version. */
  const danaIsNoLongerADriver = () =>
    server.use(
      http.get('/api/v1/fleet/rosters/:date', () =>
        HttpResponse.json(
          {
            date: TOMORROW,
            entries: [entry(1, { status: 'NOT_A_DRIVER' }), entry(2)],
            unavailableVehicleIds: [],
          },
          { headers: { ETag: '"0"' } },
        ),
      ),
    )
  const danasShiftIsLocked = () =>
    waitFor(() => expect(screen.queryByRole('group', { name: 'Shift for Dana Levi' })).toBeNull())

  test('GivenARowSavedBefore_WhenItsNextSaveIsRefusedAndReloaded_ThenItNoLongerSaysSaved', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    core.changeRosterElsewhere(TOMORROW, ([dana, omer]) => [
      dana,
      { ...omer, shift: { start: '09:45', end: '15:00' } },
    ])

    await typeTime(user, 'Dana Levi', 'From', '1000')
    await save(user, 'Dana Levi')
    await user.click(await screen.findByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
    expect(screen.queryByText('Saved')).toBeNull()
  })

  test('GivenAnEditedShiftOfADriverWhoCanNoLongerBePlanned_WhenNoVehicleIsSaved_ThenOnlyTheVehicleIsTakenOff', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    danaIsNoLongerADriver()
    showTheTabAgain()
    await danasShiftIsLocked()

    await choose(user, 'Dana Levi', 'No vehicle')
    await save(user, 'Dana Levi')

    await waitFor(() => expect(changesSent(core)).toEqual([['unassignVehicle', '"0"', undefined]]))
  })

  test('GivenAShiftBeingTyped_WhenAnotherRowsSaveIsReadAgain_ThenEveryDigitIsKept', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, GIL],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await addShiftFor(user, 'Gil Paz')
    await typeTime(user, 'Dana Levi', 'From', '0815')
    const answerReads = core.holdReads()
    await save(user, 'Dana Levi')
    await user.click(await hoursOf('Gil Paz'))
    await user.keyboard('10')

    act(answerReads)
    await rowIsSaved('Dana Levi')
    await user.keyboard('30')

    const boxes = within(await shiftOf('Gil Paz')).getAllByRole<HTMLInputElement>('spinbutton')
    expect(boxes.map(({ value }) => value)).toEqual(['10', '30', '16', '00'])
  })

  test('GivenTwoOpenShiftsOnADateNobodyRostered_WhenBothAreSavedAtOnce_ThenBothAreStored', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA, OMER] })
    renderApp({ path: ROSTER })
    await addShiftFor(user, 'Dana Levi')
    await addShiftFor(user, 'Omer Katz')

    await save(user, 'Dana Levi')
    await save(user, 'Omer Katz')

    await waitFor(() =>
      expect(changesSent(core).map(([, version]) => version)).toEqual(['none match *', '"0"']),
    )
    await vehicleOf('Dana Levi')
    await vehicleOf('Omer Katz')
  })

  test('GivenTwoOpenShifts_WhenOneIsStoredWhileTheOtherIsTyped_ThenTheFocusStaysWithTheTyping', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER, GIL],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await addShiftFor(user, 'Omer Katz')
    await addShiftFor(user, 'Gil Paz')
    const answerReads = core.holdReads()
    await save(user, 'Omer Katz')
    await user.click(await hoursOf('Gil Paz'))
    await user.keyboard('10')

    act(answerReads)
    await vehicleOf('Omer Katz')
    await user.keyboard('30')

    const boxes = within(await shiftOf('Gil Paz')).getAllByRole<HTMLInputElement>('spinbutton')
    expect(boxes.map(({ value }) => value)).toEqual(['10', '30', '16', '00'])
    expect((await vehicleOf('Omer Katz')).value).toBe('')
  })

  test('GivenARowBeingSaved_WhenItIsRefusedWhileAnotherIsWorkedOn_ThenTheFocusStaysThere', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    const answer = holdNext(core, 'changeShift')
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    const omersHours = await hoursOf('Omer Katz')
    await user.click(omersHours)

    answer(problem(422, 'NONEXISTENT_LOCAL_TIME', { time: '08:15' }))

    await screen.findByRole('alert')
    expect(document.activeElement).toBe(omersHours)
  })

  test('GivenARowReloadedOnce_WhenItsDriverCanNoLongerBePlanned_ThenTheFocusStaysInTheOtherRow', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    core.answerNext('changeShift', () => problem(412, 'STALE_VERSION'))
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    const omersHours = await hoursOf('Omer Katz')
    await user.click(omersHours)

    danaIsNoLongerADriver()
    showTheTabAgain()
    await danasShiftIsLocked()

    expect(document.activeElement).toBe(omersHours)
  })

  test('GivenARowReloading_WhenAnotherIsTypedIn_ThenEveryDigitLandsThere', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2)] },
    })
    core.answerNext('changeShift', () => problem(412, 'STALE_VERSION'))
    const { queryClient } = renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    const reload = await screen.findByRole('button', { name: 'Reload' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    const answerReads = core.holdReads()
    await user.click(reload)
    await user.click(await hoursOf('Omer Katz'))
    await user.keyboard('10')

    act(answerReads)
    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    await user.keyboard('45')

    expect((await cellsOf('Omer Katz'))[5]).toBe('10:45–15:00')
    expect((await cellsOf('Dana Levi'))[5]).toBe('06:30–15:00')
  })

  test.each([
    ['TheDriverIsStillNotOnTheDate', [entry(1)]],
    ['SomeoneElseAddedTheDriver', [entry(1), entry(2)]],
  ])(
    'GivenAnAddedShiftReloadingAnd%s_WhenAnotherRowIsTypedIn_ThenEveryDigitLandsThere',
    async (_given, stored) => {
      const user = userEvent.setup()
      const core = startFleetCore({
        ...FLEET,
        drivers: [DANA, OMER],
        rosters: { [TOMORROW]: [entry(1)] },
      })
      const { queryClient } = renderApp({ path: ROSTER })
      await addShiftFor(user, 'Omer Katz')
      core.changeRosterElsewhere(TOMORROW, () => stored)
      await save(user, 'Omer Katz')
      const reload = await screen.findByRole('button', { name: 'Reload' })
      await waitFor(() => expect(queryClient.isFetching()).toBe(0))
      const answerReads = core.holdReads()
      await user.click(reload)
      await user.click(await hoursOf('Dana Levi'))
      await user.keyboard('10')

      act(answerReads)
      await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
      await user.keyboard('45')

      expect((await cellsOf('Dana Levi'))[5]).toBe('10:45–15:00')
    },
  )

  test('GivenADriverWhoCannotBePlannedBeingFreed_WhenAnotherRowIsTypedIn_ThenEveryDigitLandsThere', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1, { status: 'NOT_A_DRIVER' }), entry(2)] },
    })
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'No vehicle')
    const answerReads = core.holdReads()
    await save(user, 'Dana Levi')
    await user.click(await hoursOf('Omer Katz'))
    await user.keyboard('10')

    act(answerReads)
    await screen.findByText('Saved')
    await user.keyboard('45')

    expect((await cellsOf('Omer Katz'))[5]).toBe('10:45–15:00')
  })

  test('GivenTheRowsFields_WhenTheyShow_ThenTheBrowserIsAskedNotToCheckOrPredictTheirText', async () => {
    startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    const user = userEvent.setup()
    renderApp({ path: ROSTER })
    await addShiftFor(user, 'Omer Katz')

    for (const field of [await vehicleOf('Dana Levi'), await hoursOf('Omer Katz')]) {
      expect(field.closest('[spellcheck="false"][writingsuggestions="false"]')).not.toBeNull()
    }
  })
})

describe('requests of a date in line', () => {
  test('GivenAnEditedRow_WhenAnotherSavesItsShiftAndItsVehicle_ThenItSendsTheLastVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1), entry(2, { vehicle: NO_VEHICLE })] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Omer Katz', 'From', '0915')
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')

    await save(user, 'Omer Katz')

    await rowIsSaved('Omer Katz')
    expect(changesSent(core).map(([operation, version]) => [operation, version])).toEqual([
      ['changeShift', '"0"'],
      ['unassignVehicle', '"1"'],
      ['assignVehicle', '"2"'],
      ['changeShift', '"3"'],
    ])
  })

  test('GivenAVehicleTakenOff_WhenAFillIsPressedBeforeTheNewOneIsGiven_ThenTheFillWaits', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    const answer = holdNext(core, 'unassignVehicle')
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')
    await waitFor(() => expect(core.writes).toHaveLength(1))

    await user.click(screen.getByRole('button', { name: 'Fill from defaults' }))
    core.changeRosterElsewhere(TOMORROW, ([dana]) => [{ ...dana, vehicle: NO_VEHICLE }])
    answer(new HttpResponse(null, { status: 204, headers: { ETag: '"1"' } }))

    await waitFor(() =>
      expect(core.writes.map(({ operation }) => operation)).toEqual([
        'unassignVehicle',
        'assignVehicle',
        'fillDayRoster',
      ]),
    )
  })

  test('GivenMidnightPassed_WhenADriverIsAdded_ThenTheRosterSaysWhyAndBecomesReadOnly', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    core.answerNext('changeShift', () => problem(422, 'DATE_IN_PAST', { date: TOMORROW }))
    renderApp({ path: ROSTER })
    await user.click(await screen.findByRole('button', { name: 'Add a shift for Omer Katz' }))

    await save(user, 'Omer Katz')

    await screen.findByText(PAST_LINE)
    expect(screen.queryByRole('button', { name: 'Fill from defaults' })).toBeNull()
  })

  test('GivenAVehicleTakenOff_WhenTheServerFailsOnTheNewOne_ThenTheRowSaysItMayNotBeSaved', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    core.answerNext('assignVehicle', () => problem(500, 'UNEXPECTED_ERROR'))
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')

    await save(user, 'Dana Levi')

    await screen.findByText(
      'The previous vehicle was taken off, but the new one may not have been saved.',
      { exact: false },
    )
    expect(screen.queryByText(LEFT_WITHOUT, { exact: false })).toBeNull()
  })
})

describe('what a row says of its change', () => {
  const rowOf = async (name: string) => within((await saveOf(name)).closest('tr') as HTMLElement)
  const startWithDana = () =>
    startFleetCore({ ...FLEET, drivers: [DANA], rosters: { [TOMORROW]: [entry(1)] } })

  test('GivenAChangeNotSaved_WhenItIsUndone_ThenTheRowSaysSoOnlyUntilThen', async () => {
    const user = userEvent.setup()
    startWithDana()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    expect((await rowOf('Dana Levi')).getByText('Not saved yet')).toBeDefined()

    await typeTime(user, 'Dana Levi', 'From', '0630')

    expect(screen.queryByText('Not saved yet')).toBeNull()
  })

  test.each([
    ['ARefusal', () => problem(422, 'NOT_AN_ACTIVE_DRIVER'), 'Not saved'],
    ['ALostAnswer', () => HttpResponse.error(), 'May not be saved'],
    ['AServerError', () => problem(500, 'UNEXPECTED_ERROR'), 'May not be saved'],
  ])('Given%s_WhenNothingWasStoredBefore_ThenTheRowSaysNoMore', async (_given, answer, said) => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', answer)
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')

    await save(user, 'Dana Levi')

    await screen.findByRole('alert')
    expect((await rowOf('Dana Levi')).getByText(said)).toBeDefined()
    expect(screen.queryByText('Not everything was saved')).toBeNull()
  })

  test('GivenAnEditedRow_WhenItIsSavedAfterOnesOwnFill_ThenNobodyElseIsBlamed', async () => {
    const user = userEvent.setup()
    startFleetCore({
      ...FLEET,
      drivers: [DANA, OMER],
      rosters: { [TOMORROW]: [entry(1)] },
    })
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await user.click(screen.getByRole('button', { name: 'Fill from defaults' }))
    await vehicleOf('Omer Katz')

    await save(user, 'Dana Levi')

    const message = await screen.findByRole('alert', {
      name: 'The roster changed after you started editing this row, by a fill or by someone else.',
    })
    expect(within(message).getByRole('button', { name: 'Reload' })).toBeDefined()
  })

  test.each([
    ['ADriverWithAVehicle', entry(1), true],
    ['ADriverWithNone', entry(1, { vehicle: NO_VEHICLE }), false],
  ])(
    'Given%s_WhenTheyCanNoLongerBePlanned_ThenTheNextStepIsOneTheRowHas',
    async (_given, rostered, canBeFreed) => {
      const user = userEvent.setup()
      const core = startFleetCore({
        ...FLEET,
        drivers: [DANA],
        rosters: { [TOMORROW]: [rostered] },
      })
      core.answerNext('changeShift', () => problem(422, 'NOT_AN_ACTIVE_DRIVER'))
      renderApp({ path: ROSTER })
      await typeTime(user, 'Dana Levi', 'From', '0815')

      await save(user, 'Dana Levi')

      const { textContent } = await screen.findByRole('alert')
      expect(textContent).toContain("This driver can't be planned.")
      expect(textContent?.includes('You can still take their vehicle off.')).toBe(canBeFreed)
      expect(textContent).not.toContain('Choose another')
    },
  )

  test('GivenAStoredChangeWhoseAnswerWasLost_WhenItIsSavedAgain_ThenTheRowNamesTheEarlierSaveAndIsUnsure', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', () => {
      core.changeRosterElsewhere(TOMORROW, ([dana]) => [
        { ...dana, shift: { start: '08:15', end: '15:00' } },
      ])
      return HttpResponse.error()
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await user.click(tryAgain)

    await screen.findByRole('button', { name: 'Reload' })
    expect(screen.getByRole('alert').textContent).toContain('or by an earlier save of yours')
    expect((await rowOf('Dana Levi')).getByText('May not be saved')).toBeDefined()
  })

  test('GivenAStoredVehicleWhoseAnswerWasLost_WhenItIsSavedAgain_ThenTheRowDoesNotSayThereIsNone', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('assignVehicle', () => {
      core.changeRosterElsewhere(TOMORROW, ([dana]) => [
        { ...dana, vehicle: { kind: 'ASSIGNED', vehicleId: vehicleIdOf(2) } },
      ])
      return HttpResponse.error()
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await user.click(tryAgain)

    await screen.findByRole('button', { name: 'Reload' })
    expect(screen.queryByText(LEFT_WITHOUT)).toBeNull()
  })

  test('GivenAServerError_WhenARowIsSaved_ThenItAsksForTheRowsOwnReload', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('changeShift', () => problem(500, 'UNEXPECTED_ERROR'))
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')

    await save(user, 'Dana Levi')

    const { textContent } = await screen.findByRole('alert')
    expect(textContent).toContain('Press Reload to check this driver.')
    expect(textContent).not.toContain('Reload the page')
  })

  test('GivenANewVehicleRefusedTwice_WhenTheRowSaysWhy_ThenTheTitleIsThatThereIsNoVehicle', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    const refuse = () => problem(422, 'VEHICLE_ALREADY_ASSIGNED', { vehicle: vehicleIdOf(2) })
    core.answerNext('assignVehicle', refuse)
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')
    await screen.findByRole('alert', { name: `The new shift was saved. ${LEFT_WITHOUT}` })
    expect((await rowOf('Dana Levi')).getByText('Not everything was saved')).toBeDefined()

    core.answerNext('assignVehicle', refuse)
    await save(user, 'Dana Levi')

    // The vehicle is still off, and the shift was the first save's.
    await screen.findByRole('alert', { name: LEFT_WITHOUT })
    expect(changesSent(core).map(([operation]) => operation)).toEqual([
      'changeShift',
      'unassignVehicle',
      'assignVehicle',
      'assignVehicle',
    ])
  })

  test('GivenAVehicleGivenAfterARefusal_WhenALaterSaveFails_ThenNothingIsSaidOfTheVehicle', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    core.answerNext('assignVehicle', () =>
      problem(422, 'VEHICLE_ALREADY_ASSIGNED', { vehicle: vehicleIdOf(2) }),
    )
    renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'V02')
    await save(user, 'Dana Levi')
    await screen.findByRole('alert', { name: LEFT_WITHOUT })
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')

    core.answerNext('changeShift', () => problem(422, 'NOT_AN_ACTIVE_DRIVER'))
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')

    const { textContent } = await screen.findByRole('alert')
    expect(textContent).not.toContain('vehicle was taken off')
    expect((await rowOf('Dana Levi')).getByText('Not saved')).toBeDefined()
  })

  test('GivenARowJustSaved_WhenItsNextEditIsTyped_ThenNothingIsRefusedBeforeItIsSaved', async () => {
    const user = userEvent.setup()
    startWithDana()
    renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    const hours = within(await shiftOf('Dana Levi')).getByRole('spinbutton', {
      name: 'From, hours',
    })

    // Later than the shift's end, until the end is typed too.
    await typeTime(user, 'Dana Levi', 'From', '1600')

    expect(hours.getAttribute('aria-invalid')).toBe('false')
    await save(user, 'Dana Levi')
    await waitFor(() => expect(hours.getAttribute('aria-invalid')).toBe('true'))
  })

  test('GivenAVehicleTakenOffWhoseAnswerWasLost_WhenADriverWhoCannotBePlannedIsPutBackAndSaved_ThenTheRowReadsAgain', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [DANA],
      rosters: { [TOMORROW]: [entry(1, { status: 'NOT_A_DRIVER' })] },
    })
    core.answerNext('unassignVehicle', () => {
      core.changeRosterElsewhere(TOMORROW, ([dana]) => [{ ...dana, vehicle: NO_VEHICLE }])
      return HttpResponse.error()
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await choose(user, 'Dana Levi', 'No vehicle')
    await save(user, 'Dana Levi')
    await screen.findByRole('alert')
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await choose(user, 'Dana Levi', 'V01')
    await save(user, 'Dana Levi')

    await waitFor(() => expect(screen.queryByRole('alert')).toBeNull())
    expect((await cellsOf('Dana Levi'))[1]).toBe('No vehicle')
    expect(core.writes).toHaveLength(1)
  })

  test('GivenAReadOnItsWay_WhenASaveIsStored_ThenItsOldValuesNeverReplaceWhatWasSaved', async () => {
    const user = userEvent.setup()
    const core = startWithDana()
    const { queryClient } = renderApp({ path: ROSTER })
    await typeTime(user, 'Dana Levi', 'From', '0815')
    let answerOldRead: () => void = () => undefined
    let isOldReadOnItsWay = false
    server.use(
      http.get(
        '/api/v1/fleet/rosters/:date',
        async () => {
          isOldReadOnItsWay = true
          await new Promise<void>((resolve) => (answerOldRead = resolve))
          return HttpResponse.json(
            { date: TOMORROW, entries: [entry(1)], unavailableVehicleIds: [] },
            { headers: { ETag: '"0"' } },
          )
        },
        { once: true },
      ),
    )
    showTheTabAgain()
    await waitFor(() => expect(isOldReadOnItsWay).toBe(true))

    await save(user, 'Dana Levi')
    await rowIsSaved('Dana Levi')
    act(() => answerOldRead())

    await waitFor(() => expect(queryClient.isFetching()).toBe(0))
    expect((await cellsOf('Dana Levi'))[5]).toBe('08:15–15:00')
    await typeTime(user, 'Dana Levi', 'To', '1430')
    await save(user, 'Dana Levi')
    await waitFor(() => expect(changesSent(core).at(-1)?.[1]).toBe('"1"'))
  })
})

describe('the row of a driver being added', () => {
  const openOmersShift = async (user: User) =>
    user.click(await screen.findByRole('button', { name: 'Add a shift for Omer Katz' }))
  const startWithoutOmer = () =>
    startFleetCore({ ...FLEET, drivers: [DANA, OMER], rosters: { [TOMORROW]: [entry(1)] } })

  test('GivenAnHourTheClockSkips_WhenADriverIsAdded_ThenTheirShiftSaysSo', async () => {
    const user = userEvent.setup()
    const core = startWithoutOmer()
    core.answerNext('changeShift', () =>
      problem(422, 'NONEXISTENT_LOCAL_TIME', { localTime: '2027-03-26T02:30:00' }),
    )
    renderApp({ path: ROSTER })
    await openOmersShift(user)

    await save(user, 'Omer Katz')

    await screen.findByRole('alert')
    const shift = await shiftOf('Omer Katz')
    for (const box of within(shift).getAllByRole('spinbutton')) {
      expect(box.getAttribute('aria-invalid')).toBe('true')
    }
    const reason = document.getElementById(shift.getAttribute('aria-describedby') ?? '')
    expect(reason?.textContent).toMatch(/This time does not exist on that day/)
  })

  test.each([
    ['English', 'en', 'Add a shift for Omer Katz', 'Save Omer Katz', 'Your hours are still here.'],
    [
      'Hebrew',
      'he',
      'הוספת משמרת עבור Omer Katz',
      'שמירה עבור Omer Katz',
      'השעות שהזנת עדיין כאן.',
    ],
  ])(
    'GivenAShiftBeingAddedIn%s_WhenItIsRefusedAsStale_ThenTheNextStepIsToReloadAndSaveAgain',
    async (_in, language, add, saveIt, said) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
      const user = userEvent.setup()
      const core = startWithoutOmer()
      core.answerNext('changeShift', () => problem(412, 'STALE_VERSION'))
      renderApp({ path: ROSTER })
      await user.click(await screen.findByRole('button', { name: add }))

      await user.click(screen.getByRole('button', { name: saveIt }))

      expect((await screen.findByRole('alert')).textContent).toContain(said)
    },
  )

  test('GivenAStoredShiftWhoseAnswerWasLost_WhenItIsAddedAgain_ThenTheEarlierSaveIsNamed', async () => {
    const user = userEvent.setup()
    const core = startWithoutOmer()
    core.answerNext('changeShift', () => {
      core.changeRosterElsewhere(TOMORROW, ([dana]) => [dana, entry(2)])
      return HttpResponse.error()
    })
    const { queryClient } = renderApp({ path: ROSTER })
    await openOmersShift(user)
    await save(user, 'Omer Katz')
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    await waitFor(() => expect(queryClient.isFetching()).toBe(0))

    await user.click(tryAgain)

    await screen.findByRole('button', { name: 'Reload' })
    expect(screen.getByRole('alert').textContent).toContain('or by an earlier save of yours')
  })

  test('GivenAShiftBeingAdded_WhenItsSaveIsOnItsWay_ThenItCannotBeCancelled', async () => {
    const user = userEvent.setup()
    const core = startWithoutOmer()
    const answer = holdNext(core, 'changeShift')
    renderApp({ path: ROSTER })
    await openOmersShift(user)
    const cancel = screen.getByRole('button', { name: 'Cancel for Omer Katz' })

    await save(user, 'Omer Katz')

    await waitFor(() => expect(cancel).toHaveProperty('disabled', true))
    answer(problem(503, 'TRY_AGAIN_LATER'))
    await waitFor(() => expect(cancel).toHaveProperty('disabled', false))
  })
})

test('GivenHebrew_WhenAShiftCanBeChanged_ThenItStillRunsFromLeftToRightWithADashBetween', async () => {
  localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
  startFleetCore({ ...FLEET, drivers: [DANA], rosters: { [TOMORROW]: [entry(1)] } })
  renderApp({ path: ROSTER })

  const shift = await screen.findByRole('group', { name: 'המשמרת של Dana Levi' })

  const boxes = within(shift).getAllByRole<HTMLInputElement>('spinbutton')
  expect(boxes.map(({ value }) => value)).toEqual(['06', '30', '15', '00'])
  const pair = shift.querySelector('[data-in-cell]')
  expect(pair?.getAttribute('dir')).toBe('ltr')
  expect(shift.textContent).toContain('–')
})
