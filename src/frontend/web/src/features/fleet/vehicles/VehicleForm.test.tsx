import { resources } from '@dispatchflow/i18n'
import { act, screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { depotIdOf, problem, startFleetCore, vehicleIdOf } from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const NORTH = { depotId: depotIdOf(1), name: 'North depot', active: true }
const SOUTH = { depotId: depotIdOf(2), name: 'South depot', active: true }
const OLD = { depotId: depotIdOf(3), name: 'Old depot', active: false }

const DETAILS = {
  name: 'V01',
  plate: '1234567',
  capacityKg: 180,
  capacityLitres: 390,
  startDepotId: NORTH.depotId,
  endDepotId: SOUTH.depotId,
}
const V01 = { vehicleId: vehicleIdOf(1), active: true, ...DETAILS }

type User = ReturnType<typeof userEvent.setup>

const NAME = 'Vehicle name'
const PLATE = 'Licence plate'
const WEIGHT = 'Weight capacity (kg)'
const VOLUME = 'Volume capacity (L)'

const field = (name: string) => screen.getByRole('textbox', { name })
const depotField = (name: string) => screen.getByRole('combobox', { name })

/** Matches an accessible description that holds this text, beside the field's hint. */
const containing = (text: string) => (description: string) => description.includes(text)

/** Opens the page, then the form that this button opens. */
async function openForm(user: User, button: string) {
  renderApp({ path: '/fleet/vehicles' })
  await screen.findByRole('table')
  await user.click(screen.getByRole('button', { name: button }))
}

/** Replaces what a text or number field holds. */
async function retype(user: User, name: string, value: string) {
  await user.clear(field(name))
  await user.type(field(name), value)
}

/** Fills in everything but the depots. */
async function fillInAllButDepots(
  user: User,
  { plate = '12-345-67', weight = '180', volume = '390' } = {},
) {
  await user.type(field(NAME), 'V02')
  await user.type(field(PLATE), plate)
  await user.type(field(WEIGHT), weight)
  await user.type(field(VOLUME), volume)
}

async function choose(user: User, name: string, depot: string) {
  await user.click(depotField(name))
  await user.keyboard(depot)
  await user.keyboard('{Enter}')
}

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save vehicle' }))

/** Waits until the form has closed. */
const waitUntilFormCloses = () =>
  waitFor(() => expect(screen.queryByRole('button', { name: 'Save vehicle' })).toBeNull())

describe('adding a vehicle', () => {
  test('GivenAllFields_WhenSaving_ThenTheVehicleIsAddedWithItsDepots', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { weight: '180.25', volume: '390.5' })
    expect(depotField('Start depot')).toHaveProperty('value', '')
    await choose(user, 'Start depot', 'North')
    await choose(user, 'End depot', 'South')

    await pressSave(user)

    expect(await screen.findByText('The vehicle is saved.')).toBeDefined()
    expect(await screen.findByRole('row', { name: /V02/ })).toBeDefined()
    expect(core.writes).toEqual([
      {
        operation: 'addVehicle',
        ifMatch: '"5"',
        ifNoneMatch: null,
        body: {
          name: 'V02',
          plate: '12-345-67',
          capacityKg: 180.25,
          capacityLitres: 390.5,
          startDepotId: NORTH.depotId,
          endDepotId: SOUTH.depotId,
        },
      },
    ])
  })

  test('GivenOneDepotInUse_WhenTheFormOpens_ThenItIsBothDepotsAlready', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, OLD] })
    await openForm(user, 'Add vehicle')
    expect(depotField('Start depot')).toHaveProperty('value', 'North depot')
    expect(depotField('End depot')).toHaveProperty('value', 'North depot')
    await fillInAllButDepots(user)

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes[0].body).toMatchObject({
      startDepotId: NORTH.depotId,
      endDepotId: NORTH.depotId,
    })
  })

  test('GivenARetiredDepot_WhenTheDepotsAreListed_ThenItIsNotOffered', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH, SOUTH, OLD] })
    await openForm(user, 'Add vehicle')

    await user.click(depotField('Start depot'))

    expect(screen.getAllByText('North depot').length).toBeGreaterThan(0)
    expect(screen.queryByText('Old depot')).toBeNull()
  })

  test('GivenNoActiveDepot_WhenOpeningTheForm_ThenItSaysToAddADepotFirst', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [OLD] })
    await openForm(user, 'Add vehicle')

    expect(await screen.findByText(/no depot is in use\. Add a depot first\./)).toBeDefined()
    expect(screen.queryByRole('textbox', { name: NAME })).toBeNull()
    const link = screen.getByRole('link', { name: 'Go to the depots' })
    expect(document.activeElement).toBe(link)

    await user.click(link)

    expect(await screen.findByRole('heading', { level: 1, name: 'Depots' })).toBeDefined()
  })

  test('GivenAPlateWithSpacesAndHyphens_WhenSaving_ThenItIsAccepted', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { plate: '793-45 571' })

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes[0].body).toMatchObject({ plate: '793-45 571' })
    expect(await screen.findByRole('cell', { name: '79345571' })).toBeDefined()
  })

  test('GivenAPlateCopiedWithInvisibleDirectionMarks_WhenPasted_ThenTheBoxHoldsItWithoutThem', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')

    // A mark left in the box would draw the groups in the opposite order, though the box reads left
    // to right.
    await user.click(field(PLATE))
    await user.paste('\u200f12 345 67')

    expect(field(PLATE)).toHaveProperty('value', '12 345 67')
  })

  test('GivenAPlateOfElevenCharacters_WhenSaving_ThenTheFormRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { plate: '123-456-789-01' })

    await pressSave(user)

    expect(document.activeElement).toBe(
      await screen.findByRole('textbox', {
        name: PLATE,
        description: containing('A licence plate has 1 to 10 Latin letters or digits.'),
      }),
    )
    expect(field(PLATE)).toHaveProperty('value', '123-456-789-01')
    expect(core.writes).toEqual([])
  })

  test('GivenAZeroWeight_WhenSaving_ThenTheFormRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { weight: '0' })

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: WEIGHT,
        description: containing('The amount must be more than zero.'),
      }),
    ).toBeDefined()
    expect(core.writes).toEqual([])
  })

  test.each([
    ['Weight', { weight: '1000000' }, WEIGHT],
    ['Volume', { volume: '10000000' }, VOLUME],
  ])(
    'GivenA%sPastTheMostTheServerKeeps_WhenSaving_ThenTheFormRefusesBeforeSending',
    async (_, amount, name) => {
      const user = userEvent.setup()
      const core = startFleetCore({ depots: [NORTH] })
      await openForm(user, 'Add vehicle')
      await fillInAllButDepots(user, amount)

      await pressSave(user)

      expect(
        await screen.findByRole('textbox', {
          name,
          description: containing('This amount is too large'),
        }),
      ).toBeDefined()
      expect(document.querySelectorAll('input[aria-invalid="true"]')).toHaveLength(1)
      expect(core.writes).toEqual([])
    },
  )

  test('GivenTheMostTheServerKeeps_WhenSaving_ThenBothAmountsAreSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { weight: '999999.99', volume: '9999999.99' })

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes[0].body).toMatchObject({
      capacityKg: 999_999.99,
      capacityLitres: 9_999_999.99,
    })
  })

  test('GivenAThirdDecimal_WhenTyped_ThenNeitherAmountTakesIt', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')

    await fillInAllButDepots(user, { weight: '180.255', volume: '390.125' })

    expect(field(WEIGHT)).toHaveProperty('value', '180.25')
    expect(field(VOLUME)).toHaveProperty('value', '390.12')
  })

  test('GivenAnEmptyForm_WhenSaving_ThenEveryFieldIsAskedForAndFocusIsOnTheFirst', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH] })
    await openForm(user, 'Add vehicle')

    await pressSave(user)

    const required = { description: containing('This is required.') }
    expect(await screen.findAllByRole('textbox', required)).toHaveLength(4)
    expect(screen.getAllByRole('combobox', required)).toHaveLength(2)
    expect(document.activeElement).toBe(field(NAME))
    expect(core.writes).toEqual([])
  })

  test('GivenNoAnswerFromTheCore_WhenSaving_ThenTheFormOffersNoSecondSendAndKeepsTheInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addVehicle', () => HttpResponse.error())
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)

    await pressSave(user)

    expect(await screen.findByText(/this may already be saved/)).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(field(PLATE)).toHaveProperty('value', '12-345-67')
    // The list is read again, so it shows whether the vehicle was stored.
    await waitFor(() => expect(core.countReads()).toBe(2))
  })

  test('GivenTheRegisterChangedSinceTheFormOpened_WhenReloaded_ThenTheInputStaysAndTheNewVersionIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)
    core.changeDepotsElsewhere((depots) => [...depots])

    await pressSave(user)
    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull())
    expect(field(NAME)).toHaveProperty('value', 'V02')
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"6"'])
  })
})

describe('changing a vehicle', () => {
  test('GivenANewWeight_WhenSaving_ThenEveryDetailIsSentAtTheRegistersVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')
    expect(field(PLATE)).toHaveProperty('value', '1234567')
    expect(depotField('End depot')).toHaveProperty('value', 'South depot')
    await retype(user, WEIGHT, '250')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([
      {
        operation: 'changeVehicle',
        ifMatch: '"5"',
        ifNoneMatch: null,
        body: { ...DETAILS, capacityKg: 250 },
      },
    ])
    expect(await screen.findByRole('cell', { name: '250 kg' })).toBeDefined()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Change V01' }))
  })

  test('GivenANameWithMarkupInIt_WhenTheFormOpens_ThenTheHeadingShowsItAsTyped', async () => {
    const user = userEvent.setup()
    const name = '<strong>V01</strong>'
    startFleetCore({ depots: [NORTH, SOUTH], vehicles: [{ ...V01, name }] })

    await openForm(user, `Change ${name}`)

    expect(screen.getByRole('heading', { level: 2, name: `Change ${name}` })).toBeDefined()
  })

  test('GivenNothingChanged_WhenSaving_ThenTheFormClosesAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([])
  })

  test('GivenTheServerAnswersStaleVersion_WhenSaving_ThenTheFormSaysWhyKeepsTheInputAndOffersAReload', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')
    await retype(user, NAME, 'Mine')
    core.changeVehiclesElsewhere(([vehicle]) => [{ ...vehicle, name: 'Theirs' }])

    await pressSave(user)

    expect(
      await screen.findByText(/Someone else changed this after it was opened here/),
    ).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Mine')

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    // The vehicle as it is now, for the dispatcher to change again.
    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs'))
    await retype(user, NAME, 'Mine')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"6"'])
  })

  test('GivenAVehicleRetiredSinceTheFormOpened_WhenReloaded_ThenTheFormClosesAndFocusIsOnAdd', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')
    await retype(user, NAME, 'Mine')
    core.changeVehiclesElsewhere(([vehicle]) => [{ ...vehicle, active: false }])
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitUntilFormCloses()

    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add vehicle' }))
  })
})

describe('after a save that failed', () => {
  /** What the refused vehicle is on the server by the time the form is reloaded. */
  const THEIRS = {
    ...V01,
    name: 'Theirs',
    plate: '7654321',
    capacityKg: 200,
    capacityLitres: 400,
    startDepotId: SOUTH.depotId,
    endDepotId: NORTH.depotId,
  }

  /** Opens the change form and has its save refused, because someone else changed the vehicle. */
  async function saveStaleChange(user: User) {
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')
    await retype(user, NAME, 'Mine')
    core.changeVehiclesElsewhere(() => [THEIRS])
    await pressSave(user)
    await screen.findByRole('button', { name: 'Reload' })
    await screen.findByRole('row', { name: /Theirs/ })
    return core
  }

  const failReads = (options?: { once: boolean }) =>
    server.use(http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), options))

  test('GivenAStaleVehicle_WhenReloaded_ThenEveryFieldAndTheHeadingAreTheirsAndFocusIsOnTheName', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs'))
    expect(screen.getByRole('heading', { level: 2, name: 'Change Theirs' })).toBeDefined()
    expect(field(PLATE)).toHaveProperty('value', '7654321')
    expect(field(WEIGHT)).toHaveProperty('value', '200')
    expect(field(VOLUME)).toHaveProperty('value', '400')
    expect(depotField('Start depot')).toHaveProperty('value', 'South depot')
    expect(depotField('End depot')).toHaveProperty('value', 'North depot')
    await waitFor(() => expect(document.activeElement).toBe(field(NAME)))

    // Compared with the vehicle as it is now: the name it had before is a change again.
    await retype(user, NAME, 'V01')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes.at(-1)).toMatchObject({
      ifMatch: '"6"',
      body: { name: 'V01', plate: '7654321' },
    })
  })

  test('GivenASlowRead_WhenReloading_ThenTheRefusalStaysAndNothingTypedIsLost', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)
    const answerReads = core.holdReads()

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(field(NAME)).toHaveProperty('readOnly', true))
    expect(screen.getByText(/Someone else changed this/)).toBeDefined()
    expect(screen.getByText('Loading the vehicles…')).toBeDefined()
    expect(screen.queryByText(/The vehicles could not be read again/)).toBeNull()
    await user.type(field(NAME), ' lost')
    expect(field(NAME)).toHaveProperty('value', 'Mine')

    answerReads()
    await waitFor(() => expect(field(NAME)).toHaveProperty('value', 'Theirs'))
    expect(field(NAME)).toHaveProperty('readOnly', false)
    expect(screen.queryByText(/Someone else changed this/)).toBeNull()
  })

  test('GivenAReadThatFails_WhenReloading_ThenTheFormSaysSoUntilTheNextSaveAndKeepsItsInput', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)
    failReads({ once: true })

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText(/The vehicles could not be read again/)).toBeDefined()
    expect(field(NAME)).toHaveProperty('value', 'Mine')
    expect(screen.getByRole('button', { name: 'Reload' })).toBeDefined()

    await pressSave(user)
    await waitFor(() => expect(core.writes).toHaveLength(2))
    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(screen.queryByText(/The vehicles could not be read again/)).toBeNull()
  })

  test('GivenAReadThatFails_WhenReloadingTheAddForm_ThenItStaysOpenWithItsInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)
    core.changeDepotsElsewhere((depots) => [...depots])
    await pressSave(user)
    await screen.findByRole('button', { name: 'Reload' })
    failReads()

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText(/The vehicles could not be read again/)).toBeDefined()
    expect(field(PLATE)).toHaveProperty('value', '12-345-67')
    expect(screen.getByRole('button', { name: 'Reload' })).toBeDefined()
  })

  test('GivenAVehicleStoredWhoseAnswerWasLost_WhenSavedAgainAndAfterAReload_ThenItIsNeverStoredTwice', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addVehicle', () => {
      core.changeVehiclesElsewhere(() => [{ ...V01, name: 'V02', endDepotId: NORTH.depotId }])
      return HttpResponse.error()
    })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)
    await pressSave(user)
    expect(await screen.findByRole('row', { name: /V02/ })).toBeDefined()

    await pressSave(user)

    expect(await screen.findByText(/an earlier save of yours may have stored it/)).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"5"'])

    await user.click(screen.getByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull())
    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: NAME,
        description: containing('Another active vehicle already has this name'),
      }),
    ).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"5"', '"6"'])
    expect(screen.getAllByRole('row', { name: /V02/ })).toHaveLength(1)
  })

  test('GivenARenameStoredWhoseAnswerWasLost_WhenTheOldNameIsPutBack_ThenItIsSentAndRefusedAsStale', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    core.answerNext('changeVehicle', () => {
      core.changeVehiclesElsewhere(([vehicle]) => [{ ...vehicle, name: 'V09' }])
      return HttpResponse.error()
    })
    await openForm(user, 'Change V01')
    await retype(user, NAME, 'V09')
    await pressSave(user)
    expect(await screen.findByRole('row', { name: /V09/ })).toBeDefined()

    await retype(user, NAME, 'V01')
    await pressSave(user)

    // Closing with nothing sent would leave the new name stored, and say nothing of it.
    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(core.writes.map(({ ifMatch, body }) => [ifMatch, body])).toEqual([
      ['"5"', { ...DETAILS, name: 'V09' }],
      ['"5"', DETAILS],
    ])
  })
})

describe('a refused vehicle', () => {
  test('GivenThePlateOfAnotherVehicle_WhenSaving_ThenThePlateFieldShowsWhy', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH], vehicles: [V01] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: PLATE,
        description: containing('Another active vehicle already has this licence plate.'),
      }),
    ).toBeDefined()
    expect(field(PLATE)).toHaveProperty('value', '12-345-67')
  })

  test.each([
    ['DUPLICATE_VEHICLE_NAME', { usedBy: V01.vehicleId }, 'textbox', NAME],
    ['BLANK_VEHICLE_NAME', { field: 'name' }, 'textbox', NAME],
    ['INVALID_PLATE', { field: 'plate' }, 'textbox', PLATE],
    ['QUANTITY_OUT_OF_RANGE', { measure: 'WEIGHT' }, 'textbox', WEIGHT],
    ['QUANTITY_OUT_OF_RANGE', { measure: 'VOLUME' }, 'textbox', VOLUME],
    ['UNKNOWN_DEPOT', { depot: NORTH.depotId }, 'combobox', 'Start depot'],
    ['UNKNOWN_DEPOT', { depot: SOUTH.depotId }, 'combobox', 'End depot'],
  ] as const)(
    'Given%sWith%o_WhenSaving_ThenItsTextShowsOnItsOwnFieldAlone',
    async (code, params, role, name) => {
      const user = userEvent.setup()
      const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
      core.answerNext('changeVehicle', () => problem(422, code, params))
      await openForm(user, 'Change V01')
      await retype(user, WEIGHT, '250')

      await pressSave(user)

      const { text } = resources.en.problems.codes[code]
      expect(await screen.findByRole(role, { name, description: containing(text) })).toBeDefined()
      expect(document.querySelectorAll('input[aria-invalid="true"]')).toHaveLength(1)
    },
  )

  test('GivenOneDepotAsBothThatIsNoLongerInUse_WhenAdding_ThenTheStartDepotAloneShowsWhy', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addVehicle', () => problem(422, 'UNKNOWN_DEPOT', { depot: NORTH.depotId }))
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)

    await pressSave(user)

    // The core checks the start depot first.
    const { text } = resources.en.problems.codes.UNKNOWN_DEPOT
    expect(
      await screen.findByRole('combobox', { name: 'Start depot', description: containing(text) }),
    ).toBeDefined()
    expect(document.querySelectorAll('input[aria-invalid="true"]')).toHaveLength(1)
  })

  test('GivenAFullFleetTheListDidNotShow_WhenSaving_ThenTheTextNamesTheLimit', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addVehicle', () => problem(422, 'FLEET_FULL', { limit: 15 }))
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user)

    await pressSave(user)

    expect(
      await screen.findByText('The fleet already has the most active vehicles it can: 15.'),
    ).toBeDefined()
  })

  test('GivenHebrew_WhenTheServerRefusesTheVehicle_ThenItsHebrewTextShows', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    core.answerNext('changeVehicle', () =>
      problem(422, 'VEHICLE_NOT_ACTIVE', { vehicle: V01.vehicleId }),
    )
    await openForm(user, 'שינוי V01')
    await user.type(field('שם הרכב'), ' 2')

    await user.click(screen.getByRole('button', { name: 'שמירת הרכב' }))

    expect(await screen.findByText('הרכב הזה כבר לא בשימוש.')).toBeDefined()
  })

  test('GivenEveryCodeTheContractListsForAVehicle_WhenLookedUp_ThenEachHasItsOwnTextInBothLanguages', () => {
    for (const operation of ['addVehicle', 'changeVehicle']) {
      const codes = codesInOperationTable(operation, '422')
      expect(codes.length, operation).toBeGreaterThan(0)
      for (const code of [...codes, 'STALE_VERSION', 'TOO_SMALL']) {
        expect(isProblemCode(code), code).toBe(true)
        expect(Object.keys(resources.he.problems.codes), code).toContain(code)
      }
    }
  })
})

/** TanStack Query reads the register again when the browser's tab is shown. */
const showTheTabAgain = () =>
  act(() => {
    document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
  })

describe('a register read again while a form is open', () => {
  test('GivenTheRegisterReadAgainWhileAFormIsOpen_WhenSaving_ThenTheVersionTheFormOpenedWithIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')
    await retype(user, WEIGHT, '200')
    core.changeVehiclesElsewhere(([v01]) => [{ ...v01, name: 'Theirs' }])
    showTheTabAgain()
    expect(await screen.findByRole('row', { name: /Theirs/ })).toBeDefined()

    await pressSave(user)

    expect(await screen.findByRole('button', { name: 'Reload' })).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"'])
  })

  test('GivenTheRegisterReadAgainWhileTheAddFormIsOpen_WhenSaving_ThenTheVersionTheFormOpenedWithIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH], vehicles: [V01] })
    await openForm(user, 'Add vehicle')
    await fillInAllButDepots(user, { plate: '7654321' })
    core.changeVehiclesElsewhere(([v01]) => [{ ...v01, name: 'Theirs' }])
    showTheTabAgain()
    expect(await screen.findByRole('row', { name: /Theirs/ })).toBeDefined()

    await pressSave(user)

    expect(await screen.findByRole('button', { name: 'Reload' })).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"'])
  })

  test('GivenNoDepotAndOneAddedElsewhere_WhenTheFormOpensAndIsSaved_ThenTheVehicleIsAdded', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [OLD] })
    await openForm(user, 'Add vehicle')
    expect(screen.queryByRole('button', { name: 'Save vehicle' })).toBeNull()
    core.changeDepotsElsewhere((depots) => [...depots, NORTH])
    showTheTabAgain()
    expect(await screen.findByRole('button', { name: 'Save vehicle' })).toBeDefined()
    await fillInAllButDepots(user)

    await pressSave(user)

    expect(await screen.findByText('The vehicle is saved.')).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"6"'])
  })
})

describe('one detail changed alone', () => {
  test.for<[string, (user: User) => Promise<void>, Partial<typeof DETAILS>]>([
    ['Plate', (user) => retype(user, PLATE, '7654321'), { plate: '7654321' }],
    ['Volume', (user) => retype(user, VOLUME, '400'), { capacityLitres: 400 }],
    [
      'StartDepot',
      (user) => choose(user, 'Start depot', '{Control>}a{/Control}South'),
      { startDepotId: SOUTH.depotId },
    ],
    [
      'EndDepot',
      (user) => choose(user, 'End depot', '{Control>}a{/Control}North'),
      { endDepotId: NORTH.depotId },
    ],
  ])('Given%sAlone_WhenChanged_ThenEveryDetailIsSent', async ([, change, changed]) => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH, SOUTH], vehicles: [V01] })
    await openForm(user, 'Change V01')

    await change(user)
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toEqual([{ ...DETAILS, ...changed }])
  })
})

test('GivenTheVehicleForm_WhenItOpens_ThenItsPlateReadsLeftToRightInEveryLanguage', async () => {
  const user = userEvent.setup()
  startFleetCore({ depots: [NORTH] })
  await openForm(user, 'Add vehicle')

  expect(field(PLATE).getAttribute('dir')).toBe('ltr')
})
