import { resources } from '@dispatchflow/i18n'
import { act, screen, waitFor, within } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { isProblemCode } from '../../../lib/problemText.ts'
import { codesInOperationTable } from '../../../test/contractTable.ts'
import { depotIdOf, problem, startFleetCore } from '../../../test/fleetCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'

const LOCATION = { latitude: 31.2586832, longitude: 34.7976453 }

const NORTH = {
  depotId: depotIdOf(1),
  name: 'North depot',
  location: LOCATION,
  hours: { opens: '06:00', closes: '20:00' },
  active: true,
}

const NO_ROUTE = /With no location, this depot starts and ends no route/

type User = ReturnType<typeof userEvent.setup>

/** Matches an accessible description that holds this text, beside the field's hint. */
const containing = (text: string) => (description: string) => description.includes(text)

const field = (name: string) => screen.getByRole('textbox', { name })
const hoursBox = (name: string) => screen.getByRole('spinbutton', { name })

/** Opens the page, then the form that this button opens. */
async function openForm(user: User, button: string) {
  const app = renderApp({ path: '/fleet/depots' })
  await screen.findByRole('table')
  await user.click(screen.getByRole('button', { name: button }))
  return app
}

/** Replaces what a text or number field holds. */
async function retype(user: User, name: string, value: string) {
  await user.clear(field(name))
  await user.type(field(name), value)
}

const pressSave = (user: User) => user.click(screen.getByRole('button', { name: 'Save depot' }))

/** Waits until the form has closed. */
const waitUntilFormCloses = () =>
  waitFor(() => expect(screen.queryByRole('button', { name: 'Save depot' })).toBeNull())

describe('adding a depot', () => {
  test('GivenANameAndALocation_WhenSaving_ThenTheDepotIsAdded', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')
    await user.type(field('Latitude'), '31.2')
    await user.type(field('Longitude'), '34.8')
    expect(screen.queryByText(NO_ROUTE)).toBeNull()

    await pressSave(user)

    expect(await screen.findByText('The depot is saved.')).toBeDefined()
    expect(await screen.findByRole('row', { name: /South depot/ })).toBeDefined()
    expect(core.writes).toEqual([
      {
        operation: 'addDepot',
        ifMatch: '"5"',
        ifNoneMatch: null,
        body: { name: 'South depot', location: { latitude: 31.2, longitude: 34.8 } },
      },
    ])
  })

  test('GivenNoRegisterYet_WhenAddingTheFirstDepot_ThenTheRequestSendsIfNoneMatch', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(hoursBox('From, hours'), '0600')
    await user.type(hoursBox('To, hours'), '2000')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([
      {
        operation: 'addDepot',
        ifMatch: null,
        ifNoneMatch: '*',
        body: { name: 'North depot', hours: { opens: '06:00', closes: '20:00' } },
      },
    ])

    // The register now has a version, which the next change sends.
    await user.click(screen.getByRole('button', { name: 'Change North depot' }))
    await retype(user, 'Depot name', 'Main depot')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes[1]).toMatchObject({ ifMatch: '"0"', ifNoneMatch: null })
  })

  test('GivenABlankName_WhenSaving_ThenTheFormRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), '   ')

    await pressSave(user)

    const name = await screen.findByRole('textbox', {
      name: 'Depot name',
      description: 'This is required. Fill it in.',
    })
    expect(document.activeElement).toBe(name)
    expect(core.writes).toEqual([])
  })

  test('GivenClosingBeforeOpening_WhenSaving_ThenTheFormRefusesBeforeSending', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(hoursBox('From, hours'), '2000')
    await user.type(hoursBox('To, hours'), '0600')

    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Opening hours',
        description: containing('The closing time is not later than the opening time.'),
      }),
    ).toBeDefined()
    expect(core.writes).toEqual([])
  })

  test('GivenNoLocation_WhenSaving_ThenTheFormWarnsThatTheDepotStartsNoRoute', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    expect(screen.getByText(NO_ROUTE)).toBeDefined()
    await user.type(field('Depot name'), 'North depot')

    await pressSave(user)

    expect(
      await screen.findByText(
        'The depot is saved. It starts and ends no route until it has a location.',
      ),
    ).toBeDefined()
    expect(core.writes).toHaveLength(1)
    expect(core.writes[0].body).toEqual({ name: 'North depot' })
  })

  test('GivenOneCoordinateWithoutTheOther_WhenSaving_ThenTheEmptyOneIsAskedForUntilBothAreEmpty', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(field('Latitude'), '31.2')

    await pressSave(user)

    const refused = {
      name: 'Longitude',
      description: containing('Fill in both coordinates, or leave both empty.'),
    }
    expect(document.activeElement).toBe(await screen.findByRole('textbox', refused))
    expect(core.writes).toEqual([])

    await user.clear(field('Latitude'))
    await waitFor(() => expect(screen.queryByRole('textbox', refused)).toBeNull())
  })

  test('GivenALongitudeAlone_WhenItIsClearedAfterARefusal_ThenTheLatitudeIsNoLongerAskedFor', async () => {
    const user = userEvent.setup()
    startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(field('Longitude'), '34.8')
    await pressSave(user)
    const refused = {
      name: 'Latitude',
      description: containing('Fill in both coordinates, or leave both empty.'),
    }
    expect(await screen.findByRole('textbox', refused)).toBeDefined()

    await user.clear(field('Longitude'))

    await waitFor(() => expect(screen.queryByRole('textbox', refused)).toBeNull())
  })

  test('GivenCoordinatesPastTheirRanges_WhenSaving_ThenEachSaysItsOwnLimit', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(field('Latitude'), '91')
    await user.type(field('Longitude'), '181')

    await pressSave(user)

    for (const [name, limit] of [
      ['Latitude', 90],
      ['Longitude', 180],
    ] as const) {
      const description = containing(`The largest value allowed here is ${limit} degrees.`)
      expect(await screen.findByRole('textbox', { name, description })).toBeDefined()
    }
    expect(core.writes).toEqual([])
  })

  test('GivenNoAnswerFromTheCore_WhenSaving_ThenTheFormOffersNoSecondSendAndKeepsTheInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addDepot', () => HttpResponse.error())
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')

    await pressSave(user)

    expect(await screen.findByText(/this may already be saved/)).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
    expect(field('Depot name')).toHaveProperty('value', 'South depot')
    // The list is read again, so it shows whether the depot was stored.
    await waitFor(() => expect(core.countReads()).toBe(2))
  })

  test('GivenTheRegisterChangedSinceTheFormOpened_WhenSaving_ThenReloadKeepsTheInputAndTakesTheNewVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')
    core.changeDepotsElsewhere((depots) => [...depots])

    await pressSave(user)
    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull())
    expect(field('Depot name')).toHaveProperty('value', 'South depot')
    await waitFor(() => expect(core.countReads()).toBeGreaterThan(1))
    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"6"'])
  })
})

describe('changing a depot', () => {
  test('GivenARegisterVersion_WhenChangingADepot_ThenTheRequestSendsIfMatch', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    expect(field('Latitude')).toHaveProperty('value', '31.2586832')
    await retype(user, 'Depot name', 'Main depot')

    await pressSave(user)

    expect(await screen.findByRole('row', { name: /Main depot/ })).toBeDefined()
    // The hours didn't change, so nothing is sent for them.
    expect(core.writes).toEqual([
      {
        operation: 'changeDepot',
        ifMatch: '"5"',
        ifNoneMatch: null,
        body: { name: 'Main depot', location: LOCATION },
      },
    ])
  })

  test('GivenANewLocation_WhenSaving_ThenTheDepotMoves', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Longitude', '34.81')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ body }) => body)).toEqual([
      { name: 'North depot', location: { latitude: 31.2586832, longitude: 34.81 } },
    ])
  })

  test('GivenANewNameAndNewHours_WhenSaving_ThenTheSecondRequestSendsTheFirstAnswersVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Main depot')
    await user.type(hoursBox('To, hours'), '2130')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([
      {
        operation: 'changeDepot',
        ifMatch: '"5"',
        ifNoneMatch: null,
        body: { name: 'Main depot', location: LOCATION },
      },
      {
        operation: 'changeDepotHours',
        ifMatch: '"6"',
        ifNoneMatch: null,
        body: { hours: { opens: '06:00', closes: '21:30' } },
      },
    ])
  })

  test('GivenALocationAndHours_WhenBothAreEmptiedAndSaved_ThenBothAreCleared', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await user.clear(field('Latitude'))
    await user.clear(field('Longitude'))
    for (const box of ['From, hours', 'From, minutes', 'To, hours', 'To, minutes']) {
      await user.click(hoursBox(box))
      await user.keyboard('{Backspace}')
    }

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map(({ operation, body }) => ({ operation, body }))).toEqual([
      { operation: 'changeDepot', body: { name: 'North depot' } },
      { operation: 'changeDepotHours', body: {} },
    ])
  })

  test('GivenNothingChanged_WhenSaving_ThenTheFormClosesAndNothingIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes).toEqual([])
  })

  test('GivenTheNameStoredAndTheHoursNot_WhenSavedAgain_ThenOnlyTheHoursAreSentAtTheNewVersion', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepotHours', () => HttpResponse.error())
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Main depot')
    await user.type(hoursBox('To, hours'), '2130')

    await pressSave(user)

    expect(
      await screen.findByText('The name and location are saved. The opening hours may not be.'),
    ).toBeDefined()
    expect(await screen.findByRole('row', { name: /Main depot/ })).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    await waitUntilFormCloses()

    expect(core.writes.map(({ operation, ifMatch }) => [operation, ifMatch])).toEqual([
      ['changeDepot', '"5"'],
      ['changeDepotHours', '"6"'],
      ['changeDepotHours', '"6"'],
    ])
    expect(within(screen.getByRole('table')).getByText('06:00–21:30')).toBeDefined()
  })

  test('GivenTheServerAnswersStaleVersion_WhenSaving_ThenTheFormSaysWhyKeepsTheInputAndOffersAReload', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Mine')
    core.changeDepotsElsewhere(([north]) => [{ ...north, name: 'Theirs' }])

    await pressSave(user)

    expect(
      await screen.findByText(/Someone else changed this after it was opened here/),
    ).toBeDefined()
    expect(field('Depot name')).toHaveProperty('value', 'Mine')

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    // The depot as it is now, for the dispatcher to change again.
    await waitFor(() => expect(field('Depot name')).toHaveProperty('value', 'Theirs'))
    await retype(user, 'Depot name', 'Mine')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"6"'])
  })

  test('GivenAReadInTheBackgroundThatFindsANewVersion_WhenSaving_ThenTheVersionTheFormOpenedWithIsSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Mine')
    core.changeDepotsElsewhere(([north]) => [{ ...north, name: 'Theirs' }])
    // TanStack Query reads again when the browser's tab is shown.
    act(() => {
      document.dispatchEvent(new Event('visibilitychange', { bubbles: true }))
    })
    expect(await screen.findByRole('row', { name: /Theirs/ })).toBeDefined()
    expect(field('Depot name')).toHaveProperty('value', 'Mine')

    await pressSave(user)

    expect(await screen.findByRole('button', { name: 'Reload' })).toBeDefined()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"'])
  })

  test('GivenADepotRetiredSinceTheFormOpened_WhenReloaded_ThenTheFormClosesAndFocusIsOnAdd', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Mine')
    core.changeDepotsElsewhere(([north]) => [{ ...north, active: false }])
    await pressSave(user)

    await user.click(await screen.findByRole('button', { name: 'Reload' }))
    await waitUntilFormCloses()

    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Add depot' }))
  })
})

describe('typing a location', () => {
  test('GivenACoordinate_WhenAnArrowKeyIsPressed_ThenTheDepotStaysWhereItIs', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')

    await user.click(field('Latitude'))
    await user.keyboard('{ArrowUp}')
    await user.clear(field('Longitude'))
    await user.keyboard('{ArrowDown}')

    expect(field('Latitude')).toHaveProperty('value', '31.2586832')
    expect(field('Longitude')).toHaveProperty('value', '')
  })

  test.for([
    ['31.2586832, 34.7976453', 'Latitude'],
    ['31.2586832 34.7976453', 'Longitude'],
    ['(31.25868321234567, 34.79764531234567)', 'Latitude'],
    ['\u200e31.2586832° N, 34.7976453° E', 'Latitude'],
    ['  31.2586832  ,\t 34.7976453 ', 'Latitude'],
  ])(
    'GivenALocationCopiedFromAMap_WhenPastedIntoOneBox_ThenBothAreFilled: %s into %s',
    async ([copied, box]) => {
      const user = userEvent.setup()
      const core = startFleetCore()
      await openForm(user, 'Add depot')
      await user.type(field('Depot name'), 'North depot')

      await user.click(field(box))
      await user.paste(copied)
      expect(field('Latitude')).toHaveProperty('value', '31.2586832')
      expect(field('Longitude')).toHaveProperty('value', '34.7976453')

      await pressSave(user)
      await waitUntilFormCloses()
      expect(core.writes[0].body).toEqual({ name: 'North depot', location: LOCATION })
    },
  )

  test('GivenLongRunsOfSpaces_WhenPasted_ThenThePageDoesNotFreeze', async () => {
    const user = userEvent.setup()
    startFleetCore()
    await openForm(user, 'Add depot')

    // Matched space by space, these two runs would take a minute, far past the test's own limit.
    const spaces = ' '.repeat(6000)
    await user.click(field('Latitude'))
    await user.paste(`31.25${spaces}34.79${spaces}x`)

    expect(field('Longitude')).toHaveProperty('value', '')
  })

  test('GivenOneNumber_WhenPasted_ThenOnlyItsBoxIsFilled', async () => {
    const user = userEvent.setup()
    startFleetCore()
    await openForm(user, 'Add depot')

    await user.click(field('Latitude'))
    await user.paste('31,2586832')

    expect(field('Latitude')).toHaveProperty('value', '31.2586832')
    expect(field('Longitude')).toHaveProperty('value', '')
  })

  test('GivenCoordinatesWithADecimalComma_WhenTypedAndPasted_ThenTheirDecimalsAreSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')

    await user.type(field('Latitude'), '31,2586832')
    await user.click(field('Longitude'))
    // Three decimals, which a box that groups thousands would take for 34,797.
    await user.paste('34,797')

    expect(field('Latitude')).toHaveProperty('value', '31.2586832')
    expect(field('Longitude')).toHaveProperty('value', '34.797')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes[0].body).toEqual({
      name: 'North depot',
      location: { latitude: 31.2586832, longitude: 34.797 },
    })
  })

  test('GivenOneCoordinateWasRefused_WhenALocationIsPasted_ThenNoBoxStaysRefused', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    await user.type(field('Latitude'), '31.2')
    await pressSave(user)
    const refused = {
      name: 'Longitude',
      description: containing('Fill in both coordinates, or leave both empty.'),
    }
    expect(await screen.findByRole('textbox', refused)).toBeDefined()

    await user.click(field('Latitude'))
    await user.paste('31.2586832, 34.7976453')

    await waitFor(() => expect(screen.queryByRole('textbox', refused)).toBeNull())
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes[0].body).toEqual({ name: 'North depot', location: LOCATION })
  })
})

describe('what a save changes', () => {
  test.for([
    [
      'Latitude',
      '31.3',
      { name: 'North depot', location: { latitude: 31.3, longitude: 34.7976453 } },
    ],
    [
      'Longitude',
      '34.9',
      { name: 'North depot', location: { latitude: 31.2586832, longitude: 34.9 } },
    ],
  ] as const)('Given%sAlone_WhenChanged_ThenTheLocationIsSent', async ([box, value, body]) => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, box, value)

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map((write) => write.body)).toEqual([body])
  })

  test('GivenTheOpeningTimeAlone_WhenChanged_ThenTheHoursAreSent', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await user.type(hoursBox('From, hours'), '0730')

    await pressSave(user)
    await waitUntilFormCloses()

    expect(core.writes.map((write) => write.body)).toEqual([
      { hours: { opens: '07:30', closes: '20:00' } },
    ])
  })
})

describe('after a save that failed', () => {
  /** What the refused depot is on the server by the time the form is reloaded. */
  const THEIRS = {
    ...NORTH,
    name: 'Theirs',
    location: { latitude: 32.1, longitude: 34.9 },
    hours: { opens: '05:00', closes: '22:00' },
  }

  /** Opens the change form and has its save refused, because someone else changed the depot. */
  async function saveStaleChange(user: User) {
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Mine')
    core.changeDepotsElsewhere(() => [THEIRS])
    await pressSave(user)
    await screen.findByRole('button', { name: 'Reload' })
    await screen.findByRole('row', { name: /Theirs/ })
    return core
  }

  test('GivenAStaleDepot_WhenReloaded_ThenEveryFieldIsTheirsAndFocusIsOnTheName', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(field('Depot name')).toHaveProperty('value', 'Theirs'))
    expect(screen.getByRole('heading', { level: 2, name: 'Change Theirs' })).toBeDefined()
    expect(field('Latitude')).toHaveProperty('value', '32.1')
    expect(field('Longitude')).toHaveProperty('value', '34.9')
    expect(hoursBox('From, hours')).toHaveProperty('value', '05')
    await waitFor(() => expect(document.activeElement).toBe(field('Depot name')))

    // Compared with the depot as it is now: the name it had before is a change again.
    await retype(user, 'Depot name', 'North depot')
    await pressSave(user)
    await waitUntilFormCloses()
    expect(core.writes.at(-1)).toMatchObject({
      ifMatch: '"6"',
      body: { name: 'North depot', location: THEIRS.location },
    })
  })

  test('GivenASlowRead_WhenReloading_ThenTheRefusalStaysAndNothingTypedIsLost', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)
    const answerReads = core.holdReads()

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    await waitFor(() => expect(field('Depot name')).toHaveProperty('readOnly', true))
    expect(screen.getByText(/Someone else changed this/)).toBeDefined()
    await user.type(field('Depot name'), ' lost')
    expect(field('Depot name')).toHaveProperty('value', 'Mine')

    answerReads()
    await waitFor(() => expect(field('Depot name')).toHaveProperty('value', 'Theirs'))
    expect(field('Depot name')).toHaveProperty('readOnly', false)
    expect(screen.queryByText(/Someone else changed this/)).toBeNull()
  })

  test('GivenAReadThatFails_WhenReloading_ThenTheFormKeepsItsInputAndOffersReloadAgain', async () => {
    const user = userEvent.setup()
    await saveStaleChange(user)
    server.use(http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR')))

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(await screen.findByText(/The depots could not be read again/)).toBeDefined()
    expect(field('Depot name')).toHaveProperty('readOnly', false)
    expect(screen.getByRole('button', { name: 'Reload' })).toBeDefined()
    expect(field('Depot name')).toHaveProperty('value', 'Mine')
  })

  test('GivenAReadThatFails_WhenReloadingTheAddForm_ThenItStaysOpenWithItsInput', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')
    core.changeDepotsElsewhere((depots) => [...depots])
    await pressSave(user)
    await screen.findByRole('button', { name: 'Reload' })
    server.use(http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR')))

    await user.click(screen.getByRole('button', { name: 'Reload' }))

    expect(
      await screen.findByText(
        'The depots could not be read again. What you typed is still here. Press Reload to try again.',
      ),
    ).toBeDefined()
    expect(field('Depot name')).toHaveProperty('value', 'South depot')
    expect(screen.getByRole('button', { name: 'Reload' })).toBeDefined()
  })

  test('GivenAReloadThatFailed_WhenALaterSaveIsRefused_ThenTheFormNoLongerSaysTheReadFailed', async () => {
    const user = userEvent.setup()
    const core = await saveStaleChange(user)
    server.use(
      http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR'), { once: true }),
    )
    await user.click(screen.getByRole('button', { name: 'Reload' }))
    expect(await screen.findByText(/The depots could not be read again/)).toBeDefined()

    await pressSave(user)

    await waitFor(() => expect(core.writes).toHaveLength(2))
    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(screen.queryByText(/The depots could not be read again/)).toBeNull()
  })

  test('GivenADepotStoredWhoseAnswerWasLost_WhenSavedAgain_ThenItIsRefusedAndTheListIsPointedTo', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('addDepot', () => {
      core.changeDepotsElsewhere((depots) => [
        ...depots,
        { depotId: depotIdOf(2), name: 'South depot', active: true },
      ])
      return HttpResponse.error()
    })
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')
    await pressSave(user)
    expect(await screen.findByText(/this may already be saved/)).toBeDefined()
    expect(await screen.findByRole('row', { name: /South depot/ })).toBeDefined()

    await pressSave(user)

    expect(await screen.findByText(/an earlier save of yours may have stored it/)).toBeDefined()
    expect(screen.queryByText(/Someone else changed this/)).toBeNull()
    expect(core.writes.map(({ ifMatch }) => ifMatch)).toEqual(['"5"', '"5"'])
    expect(screen.getAllByRole('row', { name: /South depot/ })).toHaveLength(1)
  })

  test('GivenARenameStoredWhoseAnswerWasLost_WhenTheOldNameIsPutBack_ThenItIsSentAndRefusedAsStale', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepot', () => {
      core.changeDepotsElsewhere(([north]) => [{ ...north, name: 'Main depot' }])
      return HttpResponse.error()
    })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Main depot')
    await pressSave(user)
    expect(await screen.findByRole('row', { name: /Main depot/ })).toBeDefined()

    await retype(user, 'Depot name', 'North depot')
    await pressSave(user)

    // Closing with nothing sent would leave the new name stored, and say nothing of it.
    expect(await screen.findByText(/Someone else changed this/)).toBeDefined()
    expect(core.writes.map(({ ifMatch, body }) => [ifMatch, body])).toEqual([
      ['"5"', { name: 'Main depot', location: LOCATION }],
      ['"5"', { name: 'North depot', location: LOCATION }],
    ])
  })

  test('GivenANameChangedAfterAPartialSave_WhenItsOwnSaveFails_ThenTheFormNoLongerSaysItIsSaved', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepotHours', () => HttpResponse.error())
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Second name')
    await user.type(hoursBox('To, hours'), '2130')
    await pressSave(user)
    expect(await screen.findByText(/The name and location are saved/)).toBeDefined()

    core.answerNext('changeDepot', () => HttpResponse.error())
    await retype(user, 'Depot name', 'Third name')
    await pressSave(user)

    await waitFor(() => expect(core.writes).toHaveLength(3))
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
    expect(screen.queryByText(/The name and location are saved/)).toBeNull()
  })

  test('GivenAPartialSave_WhenTheHoursAreSentAgain_ThenTheFormSaysTheyAreNotSavedOnlyOnceThatFails', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepotHours', () => HttpResponse.error())
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Second name')
    await user.type(hoursBox('To, hours'), '2130')
    await pressSave(user)
    expect(await screen.findByText(/The name and location are saved/)).toBeDefined()
    let answerRetry: (answer: Response) => void = () => undefined
    core.answerNext(
      'changeDepotHours',
      () =>
        new Promise((resolve) => {
          answerRetry = resolve
        }),
    )

    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await waitFor(() => expect(core.writes).toHaveLength(3))
    expect(screen.queryByText(/The name and location are saved/)).toBeNull()
    answerRetry(HttpResponse.error())
    expect(await screen.findByText(/The name and location are saved/)).toBeDefined()
  })

  test('GivenAPartialSaveReloaded_WhenTheHoursFailAlone_ThenTheFormSaysNothingOfTheName', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepotHours', () => problem(412, 'STALE_VERSION'))
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Second name')
    await user.type(hoursBox('To, hours'), '2130')
    await pressSave(user)
    expect(await screen.findByText(/The name and location are saved/)).toBeDefined()

    await user.click(screen.getByRole('button', { name: 'Reload' }))
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull())
    expect(screen.queryByText(/The name and location are saved/)).toBeNull()

    core.answerNext('changeDepotHours', () => HttpResponse.error())
    await user.type(hoursBox('To, hours'), '2130')
    await pressSave(user)

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
    expect(screen.queryByText(/The name and location are saved/)).toBeNull()
  })
})

describe('while a save is on its way', () => {
  test('GivenADepotStored_WhenTheListIsStillBeingRead_ThenTheFormStaysAndCannotBeCancelled', async () => {
    const user = userEvent.setup()
    const core = startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Change North depot')
    await retype(user, 'Depot name', 'Main depot')
    const answerReads = core.holdReads()

    await pressSave(user)
    await waitFor(() => expect(core.countReads()).toBe(2))

    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveProperty('disabled', true)
    answerReads()
    await waitUntilFormCloses()
  })

  test('GivenADepotStored_WhenTheListCannotBeRead_ThenTheFormStillCloses', async () => {
    const user = userEvent.setup()
    startFleetCore({ depots: [NORTH] })
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'South depot')
    server.use(http.get('/api/v1/fleet/register', () => problem(500, 'UNEXPECTED_ERROR')))

    await pressSave(user)
    await waitUntilFormCloses()

    expect(screen.getByRole('button', { name: 'Try again' })).toBeDefined()
  })
})

describe('a refused depot', () => {
  test('GivenTheServerRefusesWithACode_WhenSaving_ThenItsHebrewTextShows', async () => {
    const user = userEvent.setup()
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    const core = startFleetCore({ depots: [NORTH] })
    core.answerNext('changeDepot', () => problem(422, 'UNKNOWN_DEPOT', { depot: NORTH.depotId }))
    await openForm(user, 'שינוי North depot')
    await user.type(field('שם מרכז ההפצה'), ' 2')

    await user.click(screen.getByRole('button', { name: 'שמירת מרכז ההפצה' }))

    expect(await screen.findByText('מרכז ההפצה הזה כבר לא בשימוש.')).toBeDefined()
    expect(screen.getByText('יש לבחור מרכז הפצה שבשימוש.')).toBeDefined()
  })

  test('GivenTheServerRefusesTheNameOrTheHours_WhenSaving_ThenTheTextShowsOnThatField', async () => {
    const user = userEvent.setup()
    const core = startFleetCore()
    await openForm(user, 'Add depot')
    await user.type(field('Depot name'), 'North depot')
    core.answerNext('addDepot', () => problem(422, 'BLANK_DEPOT_NAME', { field: 'name' }))

    await pressSave(user)

    expect(
      await screen.findByRole('textbox', {
        name: 'Depot name',
        description: 'A depot name is needed. Enter the name, then save again.',
      }),
    ).toBeDefined()

    await user.type(field('Depot name'), '!')
    core.answerNext('addDepot', () =>
      problem(422, 'INVALID_DEPOT_HOURS', { opens: '20:00:00', closes: '06:00:00' }),
    )
    await pressSave(user)

    expect(
      await screen.findByRole('group', {
        name: 'Opening hours',
        description: containing('The closing time is not later than the opening time.'),
      }),
    ).toBeDefined()
  })

  test('GivenEveryCodeTheContractListsForADepot_WhenLookedUp_ThenEachHasItsOwnTextInBothLanguages', () => {
    for (const operation of ['addDepot', 'changeDepot', 'changeDepotHours']) {
      const codes = codesInOperationTable(operation, '422')
      expect(codes.length, operation).toBeGreaterThan(0)
      for (const code of [...codes, 'INVALID_COORDINATES', 'STALE_VERSION']) {
        expect(isProblemCode(code), code).toBe(true)
        expect(Object.keys(resources.he.problems.codes), code).toContain(code)
      }
    }
  })
})
