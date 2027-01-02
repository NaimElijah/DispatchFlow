import { resources } from '@dispatchflow/i18n'
import { onlineManager } from '@tanstack/react-query'
import { act, screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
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

/** A vehicle the register holds, told apart by its number. */
const vehicle = (number: number, active = true) => ({
  vehicleId: vehicleIdOf(number),
  name: `V0${number}`,
  plate: `100000${number}`,
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: NORTH.depotId,
  endDepotId: NORTH.depotId,
  active,
})
const FLEET = { depots: [NORTH], vehicles: [vehicle(1), vehicle(2), vehicle(3, false)] }

/** A driver account with no driver record, told apart by its number. */
const account = (number: number) => ({
  accountId: accountIdOf(number),
  address: `driver-${number}@dispatchflow.test`,
})

const DETAILS = {
  name: 'Dana Levi',
  phone: '+972500000001',
  defaultShift: { start: '07:00', end: '16:00' },
  defaultVehicleId: vehicleIdOf(1),
}
const DANA = { accountId: accountIdOf(1), active: true, etag: '"3"', ...DETAILS }

type User = ReturnType<typeof userEvent.setup>

const ACCOUNT = 'Account'
const NAME = 'Driver name'
const PHONE = 'Phone'
const SHIFT = 'Default shift'
const VEHICLE = 'Default vehicle'

const field = (name: string) => screen.getByRole('textbox', { name })
const selectBox = (name: string) => screen.getByRole('combobox', { name })
const hoursBox = (name: string) => screen.getByRole('spinbutton', { name })

/** Matches an accessible description that holds this text, beside the field's hint. */
const containing = (text: string) => (description: string) => description.includes(text)

/** Opens the page, then the form that this button opens. */
async function openForm(user: User, button: string) {
  const app = renderApp({ path: '/fleet/drivers' })
  await screen.findByRole('table')
  await user.click(screen.getByRole('button', { name: button }))
  return app
}

/** Replaces what a text field holds. */
async function retype(user: User, name: string, value: string) {
  await user.clear(field(name))
  await user.type(field(name), value)
}

async function choose(user: User, name: string, option: string) {
  await user.click(selectBox(name))
  await user.keyboard(option)
  await user.keyboard('{ArrowDown}{Enter}')
}

/** Fills in every field of the add form. */
async function fillInForm(user: User, { phone = '0500000002', from = '0700', to = '1600' } = {}) {
  await choose(user, ACCOUNT, 'driver-2')
  await user.type(field(NAME), 'Omer Katz')
  await user.type(field(PHONE), phone)
  await user.type(hoursBox('From, hours'), from)
  await user.type(hoursBox('To, hours'), to)
  await choose(user, VEHICLE, 'V02')
}

/** TanStack Query reads the lists again when the browser's tab is shown. */
const showTheTabAgain = () =>
  act(() => {
    document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
  })

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save driver' }))

/** Waits until the form has closed. */
const waitUntilFormCloses = () =>
  waitFor(() => expect(screen.queryByRole('button', { name: 'Save driver' })).toBeNull())

describe('registering a driver', () => {
  test('GivenUnlinkedDriverAccounts_WhenOpeningTheForm_ThenTheyAreOfferedByTheirSignInAddress', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [DANA], accounts: [account(2), account(3)] })
    await openForm(user, 'Add driver')
    await waitFor(() => expect(document.activeElement).toBe(selectBox(ACCOUNT)))

    await user.click(selectBox(ACCOUNT))

    expect(screen.getByText('driver-2@dispatchflow.test')).toBeDefined()
    expect(screen.getByText('driver-3@dispatchflow.test')).toBeDefined()
    expect(screen.queryByText('driver-1@dispatchflow.test')).toBeNull()
  })

  test('GivenNoFreeDriverAccount_WhenOpeningTheForm_ThenItSaysNoAccountIsFree', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Add driver')

    expect(await screen.findByText(/No driver account is free/)).toBeDefined()
    expect(screen.queryByRole('textbox', { name: NAME })).toBeNull()
    const cancel = screen.getByRole('button', { name: 'Cancel' })
    expect(document.activeElement).toBe(cancel)

    await user.click(cancel)

    expect(screen.queryByText(/No driver account is free/)).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add driver' }))
  })

  test('GivenNoVehicleInUse_WhenOpeningTheForm_ThenItLeadsToTheVehicles', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH], vehicles: [vehicle(3, false)], accounts: [account(2)] })
    await openForm(user, 'Add driver')

    expect(await screen.findByText(/no vehicle is in use\. Add a vehicle first\./)).toBeDefined()
    const link = screen.getByRole('link', { name: 'Go to the vehicles' })
    expect(document.activeElement).toBe(link)

    await user.click(link)

    expect(await screen.findByRole('heading', { level: 1, name: 'Vehicles' })).toBeDefined()
  })

  test('GivenNoFreeAccountAndNoVehicle_WhenOpeningTheForm_ThenItNamesTheAccountFirst', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add driver')

    // Only an account is out of the dispatcher's hands, so adding a vehicle first would be for nothing.
    expect(await screen.findByText(/No driver account is free/)).toBeDefined()
    expect(screen.queryByText(/no vehicle is in use/)).toBeNull()
  })

  test('GivenNoFreeAccountAndOneOpenedElsewhere_WhenTheTabShowsAgain_ThenTheFormTakesTheMessagesPlace', async () => {
    const user = userEvent.setup()
    const core = startFleetCore(FLEET)
    await openForm(user, 'Add driver')
    expect(await screen.findByText(/No driver account is free/)).toBeDefined()
    core.changeAccountsElsewhere([account(2)])
    showTheTabAgain()
    expect(await screen.findByRole('button', { name: 'Save driver' })).toBeDefined()
    await fillInForm(user)

    await pressSave(user)

    expect(await screen.findByText('The driver is saved.')).toBeDefined()
    expect(screen.queryByText(/No driver account is free/)).toBeNull()
  })

  test('GivenNoVehicleInUseAndOneAddedElsewhere_WhenTheTabShowsAgain_ThenTheFormOffersIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH], accounts: [account(2)] })
    await openForm(user, 'Add driver')
    expect(await screen.findByText(/no vehicle is in use/)).toBeDefined()
    core.changeVehiclesElsewhere(() => [vehicle(2)])
    showTheTabAgain()
    expect(await screen.findByRole('button', { name: 'Save driver' })).toBeDefined()
    await fillInForm(user)

    await pressSave(user)

    expect(await screen.findByText('The driver is saved.')).toBeDefined()
  })

  test('GivenAPhoneCopiedWithAnInvisibleDirectionMark_WhenSaving_ThenItIsSentWithoutIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)
    await user.clear(field(PHONE))
    await user.paste('\u200f050-000-0002')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toMatchObject([{ phone: '050-000-0002' }])
  })

  test('GivenANameWithADirectionMarkInside_WhenSaving_ThenItIsSentWithIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)
    await user.clear(field(NAME))
    // Unlike a phone, a name may need a mark inside it to read in the right order.
    await user.paste('Dana\u200f Levi')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toMatchObject([{ name: 'Dana\u200f Levi' }])
  })

  test('GivenTheChosenVehicleGoesOutOfUse_WhenSaving_ThenTheFieldSaysSoAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)
    core.changeVehiclesElsewhere(() => [vehicle(1), vehicle(2, false)])
    showTheTabAgain()
    await waitFor(() => expect(core.countReads()).toBe(2))
    await screen.findByRole('table')

    await pressSave(user)

    expect(
      await screen.findByRole('combobox', {
        name: VEHICLE,
        description: containing(resources.en.problems.codes.VEHICLE_NOT_ACTIVE.text),
      }),
    ).toBe(document.activeElement)
    expect(core.writes).toEqual([])

    await user.clear(selectBox(VEHICLE))
    await choose(user, VEHICLE, 'V01')
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toMatchObject([
      { defaultVehicleId: vehicleIdOf(1) },
    ])
  })

  test('GivenTheBrowserOffline_WhenSaving_ThenTheFormSaysNoAnswerCame', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    core.answerNext('registerDriver', () => HttpResponse.error())
    await openForm(user, 'Add driver')
    await fillInForm(user)
    onlineManager.setOnline(false)
    try {
      await pressSave(user)

      expect(await screen.findByText(/No answer came from the server/)).toBeDefined()
    } finally {
      onlineManager.setOnline(true)
    }
  })

  test('GivenADriverRegistered_WhenTheFormCloses_ThenTheirDetailsAreNoLongerInMemory', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, accounts: [account(2)] })
    const { queryClient } = await openForm(user, 'Add driver')
    await fillInForm(user)

    await pressSave(user)
    await waitUntilFormCloses()

    await waitFor(() => expect(queryClient.getMutationCache().getAll()).toEqual([]))
  })

  test('GivenAnAccountTheCoreNoLongerHas_WhenRegistering_ThenTheAccountFieldShowsWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    core.answerNext('registerDriver', () => problem(404, 'NOT_FOUND'))
    await openForm(user, 'Add driver')
    await fillInForm(user)

    await pressSave(user)

    expect(
      await screen.findByRole('combobox', {
        name: ACCOUNT,
        description: containing(resources.en.problems.codes.NOT_FOUND.text),
      }),
    ).toBeDefined()
  })

  test('GivenAllFields_WhenRegistering_ThenTheDriverIsSavedWithTheirDefaults', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2), account(3)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)

    await pressSave(user)

    expect(await screen.findByText('The driver is saved.')).toBeDefined()
    expect(await screen.findByRole('row', { name: /Omer Katz/ })).toBeDefined()
    // A new record has no version, so neither header is sent.
    expect(core.writes).toEqual([
      {
        operation: 'registerDriver',
        ifMatch: null,
        ifNoneMatch: null,
        body: {
          accountId: accountIdOf(2),
          name: 'Omer Katz',
          phone: '0500000002',
          defaultShift: { start: '07:00', end: '16:00' },
          defaultVehicleId: vehicleIdOf(2),
        },
      },
    ])

    // Their account is not free any more.
    await user.click(screen.getByRole('button', { name: 'Add driver' }))
    await user.click(selectBox(ACCOUNT))
    expect(screen.getByText('driver-3@dispatchflow.test')).toBeDefined()
    expect(screen.queryByText('driver-2@dispatchflow.test')).toBeNull()
  })

  test('GivenAVehicleAddedElsewhereAndGivenToAnotherDriver_WhenOneIsRegistered_ThenTheListNamesIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA], accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(4)])
    core.changeDriversElsewhere(() => [{ ...DANA, defaultVehicleId: vehicleIdOf(4) }])

    await pressSave(user)

    await waitUntilFormCloses()
    expect(await screen.findByRole('row', { name: /Dana Levi.*V04/ })).toBeDefined()
  })

  test('GivenAnEmptyForm_WhenSaving_ThenEveryFieldIsAskedForAndFocusIsOnTheFirst', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')

    await pressSave(user)

    const required = { description: containing('This is required.') }
    expect(await screen.findAllByRole('textbox', required)).toHaveLength(2)
    expect(screen.getAllByRole('combobox', required)).toHaveLength(2)
    expect(screen.getAllByRole('spinbutton', required)).toHaveLength(4)
    expect(document.activeElement).toBe(selectBox(ACCOUNT))
    expect(core.writes).toEqual([])
  })

  test('GivenAnEndBeforeTheStart_WhenSaving_ThenTheFormRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user, { from: '1600', to: '0700' })

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: SHIFT,
        description: containing('The shift does not end after it starts.'),
      }),
    ).toBeDefined()
    expect(document.activeElement).toBe(hoursBox('From, hours'))
    expect(core.writes).toEqual([])
  })

  test('GivenAnInvalidPhone_WhenSaving_ThenThePhoneFieldShowsWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')
    await fillInForm(user, { phone: '123' })

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: PHONE,
        description: containing('This is not a valid phone number.'),
      }),
    ).toBe(document.activeElement)
    expect(core.writes).toEqual([])
  })

  test('GivenARetiredVehicle_WhenOpeningTheForm_ThenItIsNotOffered', async () => {
    const user = userEvent.setup()
    startFleetCore({ ...FLEET, accounts: [account(2)] })
    await openForm(user, 'Add driver')

    await user.click(selectBox(VEHICLE))

    expect(screen.getByText('V01')).toBeDefined()
    expect(screen.getByText('V02')).toBeDefined()
    expect(screen.queryByText('V03')).toBeNull()
  })

  test('GivenTheServerAnswersNotAnActiveDriver_WhenRegistering_ThenTheFormSaysWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2), account(3)] })
    await openForm(user, 'Add driver')
    await fillInForm(user)
    core.changeAccountsElsewhere([account(3)])

    await pressSave(user)

    expect(
      await screen.findByRole('combobox', {
        name: ACCOUNT,
        description: containing(resources.en.problems.codes.NOT_AN_ACTIVE_DRIVER.text),
      }),
    ).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Omer Katz')
  })

  test('GivenTheLastAccountStoredWhoseAnswerWasLost_WhenSavedAgain_ThenTheFormStaysAndSaysItHasADriver', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, accounts: [account(2)] })
    core.answerNext('registerDriver', () => {
      core.changeDriversElsewhere(() => [{ ...DANA, ...account(2), name: 'Omer Katz' }])
      core.changeAccountsElsewhere([])
      return HttpResponse.error()
    })
    await openForm(user, 'Add driver')
    await fillInForm(user)

    await pressSave(user)

    expect(await screen.findByText(/this may already be saved/)).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    // The lists are read again, so they show the driver was stored, and the form keeps its input.
    expect(await screen.findByRole('row', { name: /Omer Katz/ })).toBeDefined()
    expect(selectBox(ACCOUNT)).toHaveProperty('value', 'driver-2@dispatchflow.test')

    await pressSave(user)

    expect(
      await screen.findByRole('combobox', {
        name: ACCOUNT,
        description: containing('This account already has a driver.'),
      }),
    ).toHaveProperty('value', 'driver-2@dispatchflow.test')
    expect(screen.getAllByRole('row', { name: /Omer Katz/ })).toHaveLength(1)
  })
})

describe('changing a driver', () => {
  test('GivenADriverView_WhenChanging_ThenTheRequestSendsItsVersionAsIfMatch', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    expect(screen.queryByRole('combobox', { name: ACCOUNT })).toBeNull()
    await waitFor(() => expect(document.activeElement).toBe(field(NAME)))
    expect(field(PHONE)).toHaveProperty('value', '050-000-0001')
    expect(hoursBox('To, hours')).toHaveProperty('value', '16')
    expect(selectBox(VEHICLE)).toHaveProperty('value', 'V01')
    await user.type(hoursBox('To, hours'), '1730')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([
      {
        operation: 'changeDriverDetails',
        ifMatch: '"3"',
        ifNoneMatch: null,
        body: { ...DETAILS, defaultShift: { start: '07:00', end: '17:30' } },
      },
    ])
    expect(await screen.findByRole('cell', { name: '07:00–17:30' })).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Change Dana Levi' }))
  })

  test('GivenAnotherVehicleTyped_WhenEnteredThenSaved_ThenItAloneIsSentAndOnlyByTheSecondEnter', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await user.clear(selectBox(VEHICLE))

    await user.keyboard('V02{Enter}')
    expect(selectBox(VEHICLE)).toHaveProperty('value', 'V02')
    await user.keyboard('{Enter}')
    await waitUntilFormCloses()

    // An Enter that had sent the old vehicle would have closed the form, or be the first write here.
    expect(core.writes.map(({ body }) => body)).toEqual([
      { ...DETAILS, defaultVehicleId: vehicleIdOf(2) },
    ])
  })

  test('GivenAStoredPhone_WhenTabbedIntoAndTypedOver_ThenTheNewOneReplacesIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await waitFor(() => expect(document.activeElement).toBe(field(NAME)))

    // Tab selects all a field holds, so what is typed next takes its place.
    await user.keyboard('{Tab}0500000009')
    expect(field(PHONE)).toHaveProperty('value', '0500000009')
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes[0].body).toEqual({ ...DETAILS, phone: '0500000009' })
  })

  test('GivenTheShiftsStartAlone_WhenChanged_ThenEveryDetailIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await user.type(hoursBox('From, hours'), '0830')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toEqual([
      { ...DETAILS, defaultShift: { start: '08:30', end: '16:00' } },
    ])
  })

  test('GivenANameWithMarkupInIt_WhenTheFormOpens_ThenTheHeadingShowsItAsTyped', async () => {
    const user = userEvent.setup()
    const name = '<strong>Dana</strong>'
    startFleetCore({ ...FLEET, drivers: [{ ...DANA, name }] })

    await openForm(user, `Change ${name}`)

    expect(screen.getByRole('heading', { level: 2, name: `Change ${name}` })).toBeDefined()
  })

  test('GivenNothingChanged_WhenSaving_ThenTheFormClosesAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([])
  })

  test('GivenTheDriversReadAgainWhileAFormIsOpen_WhenSaving_ThenTheVersionTheFormOpenedWithIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeDriversElsewhere(() => [{ ...DANA, name: 'Theirs', etag: '"4"' }])
    showTheTabAgain()
    await screen.findByRole('row', { name: /Theirs/ })

    await pressSave(user)

    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"3"'])
  })

  test('GivenTheServerAnswersStaleVersion_WhenChanging_ThenTheFormSaysWhyKeepsTheInputAndOffersAReload', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeDriversElsewhere(() => [
      {
        ...DANA,
        name: 'Theirs',
        phone: '+972500000009',
        defaultShift: { start: '08:00', end: '15:00' },
        defaultVehicleId: vehicleIdOf(2),
        etag: '"4"',
      },
    ])

    await pressSave(user)

    expect(
      await screen.findByText(/Someone else changed this after it was opened here/),
    ).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Mine')

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    // The driver as they are now, for the dispatcher to change again.
    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs'))
    expect(screen.getByRole('heading', { level: 2, name: 'Change Theirs' })).toBeDefined()
    expect(field(PHONE)).toHaveProperty('value', '050-000-0009')
    expect(hoursBox('From, hours')).toHaveProperty('value', '08')
    expect(selectBox(VEHICLE)).toHaveProperty('value', 'V02')
    await waitFor(() => expect(document.activeElement).toBe(field(NAME)))
    await retype(user, NAME, 'Mine')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"3"', '"4"'])
  })

  test('GivenAVehicleAddedElsewhereAndGivenToTheDriver_WhenReloaded_ThenTheFormAndTheListShowIt', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(4)])
    core.changeDriversElsewhere(() => [
      { ...DANA, name: 'Theirs', defaultVehicleId: vehicleIdOf(4), etag: '"4"' },
    ])

    await pressSave(user)
    // The refused save has the lists read again, the vehicles too.
    expect(await screen.findByRole('row', { name: /Theirs.*V04/ })).toBeDefined()
    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(5)])
    core.changeDriversElsewhere(() => [
      { ...DANA, name: 'Theirs again', defaultVehicleId: vehicleIdOf(5), etag: '"5"' },
    ])
    await user.click(screen.getByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs again'))
    expect(selectBox(VEHICLE)).toHaveProperty('value', 'V05')
    expect(screen.queryByText(/default vehicle is no longer in use/)).toBeNull()
  })

  test('GivenASlowRead_WhenReloading_ThenTheFormSaysItIsReadingAndNotThatItFailed', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeDriversElsewhere(() => [{ ...DANA, name: 'Theirs', etag: '"4"' }])
    await pressSave(user)
    await screen.findByRole('row', { name: /Theirs/ })
    const answerReads = core.holdReads()

    await user.click(await screen.findByRole('button', { name: 'Reload' }))

    expect(await screen.findByText('Loading the drivers…')).toBeDefined()
    expect(screen.queryByText(/The drivers could not be read again/)).toBeNull()
    expect(screen.getByText(/Someone else changed this/)).toBeDefined()
    expect(field(NAME)).toHaveProperty('readOnly', true)

    answerReads()
    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs'))
  })

  test('GivenAReadThatFails_WhenReloading_ThenTheFormSaysSoAndKeepsItsInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeDriversElsewhere(() => [{ ...DANA, name: 'Theirs', etag: '"4"' }])
    await pressSave(user)
    await screen.findByRole('row', { name: /Theirs/ })
    server.use(
      http.get('/api/v1/fleet/drivers', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )

    await user.click(await screen.findByRole('button', { name: 'Reload' }))

    expect(await screen.findByText(/The drivers could not be read again/)).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Mine')
    expect(screen.getByRole('button', { name: 'Reload' })).toBeDefined()
  })

  test('GivenVehiclesThatCannotBeRead_WhenReloading_ThenTheFormSaysSoAndKeepsItsInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.answerNext('changeDriverDetails', () => problem(412, 'STALE_VERSION'))
    await pressSave(user)
    const reload = await screen.findByRole('button', { name: 'Reload' })
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )

    await user.click(reload)

    expect(await screen.findByText(/The drivers could not be read again/)).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Mine')
  })

  test('GivenADriverRetiredSinceTheFormOpened_WhenReloaded_ThenTheFormClosesAndFocusIsOnAdd', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Mine')
    core.changeDriversElsewhere(() => [{ ...DANA, active: false, etag: '"4"' }])
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitUntilFormCloses()

    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add driver' }))
  })

  test('GivenARenameStoredWhoseAnswerWasLost_WhenTheOldNameIsPutBack_ThenItIsSentAndRefusedAsStale', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('changeDriverDetails', () => {
      core.changeDriversElsewhere(() => [{ ...DANA, name: 'Dana Katz', etag: '"4"' }])
      return HttpResponse.error()
    })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Dana Katz')
    await pressSave(user)
    expect(await screen.findByRole('row', { name: /Dana Katz/ })).toBeDefined()

    await retype(user, NAME, 'Dana Levi')
    await pressSave(user)

    // Closing with nothing sent would leave the new name stored, and say nothing of it.
    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"3"', '"3"'])
  })

  test.each([
    ['ARetiredDefaultVehicle', vehicleIdOf(3)],
    ['ADefaultVehicleTheFleetDoesNotHave', vehicleIdOf(9)],
  ])('Given%s_WhenTheFormOpens_ThenItSaysSoAndAsksForAnother', async (_case, defaultVehicleId) => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [{ ...DANA, defaultVehicleId }] })
    await openForm(user, 'Change Dana Levi')
    const notInUse = { name: VEHICLE, description: containing('is no longer in use') }
    expect(screen.getByRole('combobox', notInUse)).toHaveProperty('value', '')

    await pressSave(user)
    expect(
      await screen.findByRole('combobox', {
        name: VEHICLE,
        description: containing('This is required.'),
      }),
    ).toBe(document.activeElement)
    expect(core.writes).toEqual([])
    await choose(user, VEHICLE, 'V02')
    // The hint speaks of the vehicle that was, so it goes once another is chosen.
    expect(screen.queryByText(/default vehicle is no longer in use/)).toBeNull()
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes[0].body).toEqual({ ...DETAILS, defaultVehicleId: vehicleIdOf(2) })
  })

  test('GivenTheDriversVehicleGoesOutOfUseWhileTheFormIsOpen_WhenSaving_ThenTheFieldSaysSoAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    await openForm(user, 'Change Dana Levi')
    await retype(user, NAME, 'Dana Katz')
    core.changeVehiclesElsewhere(() => [vehicle(1, false), vehicle(2)])
    showTheTabAgain()
    expect(await screen.findByText(/default vehicle is no longer in use/)).toBeDefined()

    await pressSave(user)

    expect(
      await screen.findByRole('combobox', {
        name: VEHICLE,
        description: containing(resources.en.problems.codes.VEHICLE_NOT_ACTIVE.text),
      }),
    ).toBe(document.activeElement)
    expect(core.writes).toEqual([])
  })

  test('GivenADefaultVehicleNotInUse_WhenAReloadBringsOneThatIs_ThenTheHintGoes', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      ...FLEET,
      drivers: [{ ...DANA, defaultVehicleId: vehicleIdOf(3) }],
    })
    await openForm(user, 'Change Dana Levi')
    expect(screen.getByText(/default vehicle is no longer in use/)).toBeDefined()
    await choose(user, VEHICLE, 'V01')
    core.changeDriversElsewhere(() => [{ ...DANA, defaultVehicleId: vehicleIdOf(2), etag: '"4"' }])
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(selectBox(VEHICLE)).toHaveProperty('value', 'V02'))
    expect(screen.queryByText(/default vehicle is no longer in use/)).toBeNull()
  })

  test('GivenNoVehicleInUse_WhenChangingADriver_ThenItLeadsToTheVehiclesUntilThereIsOne', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({
      depots: [NORTH],
      vehicles: [vehicle(3, false)],
      drivers: [{ ...DANA, defaultVehicleId: vehicleIdOf(3) }],
    })
    await openForm(user, 'Change Dana Levi')

    expect(await screen.findByText(/no vehicle is in use\. Add a vehicle first\./)).toBeDefined()
    expect(screen.getByRole('heading', { level: 2, name: 'Change Dana Levi' })).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('link', { name: 'Go to the vehicles' }))
    expect(screen.queryByRole('textbox', { name: NAME })).toBeNull()

    core.changeVehiclesElsewhere((vehicles) => [...vehicles, vehicle(2)])
    showTheTabAgain()

    expect(await screen.findByRole('button', { name: 'Save driver' })).toBeDefined()
    await choose(user, VEHICLE, 'V02')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes[0].body).toEqual({ ...DETAILS, defaultVehicleId: vehicleIdOf(2) })
  })
})

describe('a refused driver', () => {
  test.each([
    ['BLANK_DRIVER_NAME', { field: 'name' }, 'textbox', NAME],
    ['TEXT_HAS_FORBIDDEN_CHARACTERS', { field: 'name', kind: 'NAME' }, 'textbox', NAME],
    ['INVALID_PHONE_NUMBER', { field: 'phone' }, 'textbox', PHONE],
    ['INVALID_SHIFT', { start: '16:00:00', end: '07:00:00' }, 'group', SHIFT],
  ] as const)(
    'Given%s_WhenSaving_ThenItsTextShowsOnItsOwnField',
    async (code, params, role, name) => {
      const user = userEvent.setup()
      const core = startFleetCore({ ...FLEET, drivers: [DANA] })
      core.answerNext('changeDriverDetails', () => problem(422, code, params))
      await openForm(user, 'Change Dana Levi')
      await user.type(field(NAME), ' 2')

      await pressSave(user)

      const { text } = resources.en.problems.codes[code]
      expect(await screen.findByRole(role, { name, description: containing(text) })).toBeDefined()
    },
  )

  test('GivenADriverRetiredElsewhere_WhenTheChangeIsRefused_ThenTheSummarySaysWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('changeDriverDetails', () =>
      problem(422, 'NOT_AN_ACTIVE_DRIVER', { driver: DANA.accountId }),
    )
    await openForm(user, 'Change Dana Levi')
    await user.type(field(NAME), ' 2')

    await pressSave(user)

    // This form has no account field to mark.
    expect(
      await screen.findByText(resources.en.problems.codes.NOT_AN_ACTIVE_DRIVER.text),
    ).toBeDefined()
    expect(document.querySelectorAll('input[aria-invalid="true"]')).toHaveLength(0)
  })

  test('GivenHebrew_WhenTheServerRefusesTheDriver_ThenItsHebrewTextShows', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    const core = startFleetCore({ ...FLEET, drivers: [DANA] })
    core.answerNext('changeDriverDetails', () =>
      problem(422, 'NOT_AN_ACTIVE_DRIVER', { driver: DANA.accountId }),
    )
    await openForm(user, 'שינוי Dana Levi')
    await user.type(field('שם הנהג'), ' 2')

    await user.click(screen.getByRole('button', { name: 'שמירת הנהג' }))

    expect(
      await screen.findByText(resources.he.problems.codes.NOT_AN_ACTIVE_DRIVER.text),
    ).toBeDefined()
  })

  test('GivenEveryCodeTheContractListsForADriver_WhenLookedUp_ThenEachHasItsOwnTextInBothLanguages', () => {
    for (const operation of ['registerDriver', 'changeDriverDetails']) {
      const codes = codesInOperationTable(operation, '422')
      expect(codes.length, operation).toBeGreaterThan(0)
      for (const code of [...codes, 'STALE_VERSION', 'NOT_FOUND']) {
        expect(isProblemCode(code), code).toBe(true)
        expect(Object.keys(resources.he.problems.codes), code).toContain(code)
      }
    }
  })
})
