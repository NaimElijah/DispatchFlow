import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, test, vi } from 'vitest'
import { loadMapLibre, type MapLibreModule } from '../../../components/map/loadMapLibre.ts'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { clickMapAt, draggableMarker, dragMarkerTo } from '../../../test/dragMarker.ts'
import { shownMarkers } from '../../../test/drawnMaps.ts'
import {
  answerFlaggedListReads,
  answerPlacings,
  ENTRANCE,
  giveThemeColours,
  heldAnswer,
  locationPath,
  NO_MATCH,
  problem,
  ROUGH,
  ROUGH_POINT,
  locationStored,
} from '../../../test/flaggedCore.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { centreMapAt } from '../../../test/useMapStub.ts'
import type { FlaggedCustomer } from '../flagged/flaggedQueries.ts'

// The real one, unless a test holds the map back.
vi.mock(import('../../../components/map/loadMapLibre.ts'), { spy: true })

/** Another point inside the service area, a street away from the entrance. */
const NEXT_STREET = { latitude: 31.2452, longitude: 34.7939 }

/** What a screen reader is told once a location is chosen. */
const CHOSEN = 'Location chosen. Press Save location to keep it.'

/** Opens a customer's location page, and waits for its marker. */
async function openLocationPage(customer: FlaggedCustomer) {
  const app = renderApp({ path: locationPath(customer) })
  await screen.findByRole('img', { name: `Location of ${customer.name}` })
  return app
}

function button(name: string): HTMLElement {
  return screen.getByRole('button', { name })
}

/** The customer's marker as it is on the map now, which can't be dragged while a save runs. */
function customerMarker() {
  const marker = [...shownMarkers.values()].find(({ onDragEnd }) => onDragEnd !== undefined)
  if (marker === undefined) {
    throw new Error('The customer has no marker on the map.')
  }
  return marker
}

/** How to use the mode, which describes its button even while it doesn't show. */
function hint(): HTMLElement {
  return screen.getByText(/^Click the place on the map\./)
}

/** The crosshair at the map's middle, which only a sighted user is shown. */
function crosshair(): HTMLElement | null {
  return screen.queryByTestId('map-centre-crosshair')
}

describe('choosing a location on the map', () => {
  beforeEach(giveThemeColours)

  test('GivenChooseModeOn_WhenTheMapIsClicked_ThenTheCandidateMovesThere', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)

    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)

    expect(button('Choose on the map')).toHaveProperty('ariaPressed', 'true')
    expect(draggableMarker()).toMatchObject(ENTRANCE)
    // As after a drag, the marker of the old location shows where it moved from.
    expect(screen.getByRole('img', { name: 'Location before the move' })).toBeDefined()
    expect(button('Save location')).toHaveProperty('disabled', false)
  })

  test('GivenAMovedLocation_WhenTheOldMarkerShows_ThenAClickPassesThroughItToTheMap', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)

    dragMarkerTo(ENTRANCE)

    const old = [...shownMarkers.values()].find(({ onDragEnd }) => onDragEnd === undefined)
    expect(old).toMatchObject({ ...ROUGH_POINT, style: { pointerEvents: 'none' } })
  })

  test('GivenChooseModeOff_WhenTheMapIsClicked_ThenTheCandidateStays', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)

    clickMapAt(ENTRANCE)

    expect(button('Choose on the map')).toHaveProperty('ariaPressed', 'false')
    expect(draggableMarker()).toMatchObject(ROUGH_POINT)
    expect(button('Save location')).toHaveProperty('disabled', true)
  })

  test('GivenChooseModeTurnedOffAgain_WhenTheMapIsClicked_ThenTheChosenCandidateStays', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)

    await userEvent.click(button('Choose on the map'))
    clickMapAt(NEXT_STREET)

    expect(draggableMarker()).toMatchObject(ENTRANCE)
    expect(button('Save location')).toHaveProperty('disabled', false)
  })

  test('GivenChooseModeOn_WhenUsingTheMapsCentre_ThenTheCandidateIsTheCentre', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))

    centreMapAt(NEXT_STREET)
    await userEvent.click(button("Use the map's centre"))

    expect(draggableMarker()).toMatchObject(NEXT_STREET)
  })

  test('GivenTheMode_WhenItTurnsOnAndOff_ThenTheCrosshairAndTheCentreButtonFollow', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)
    expect(crosshair()).toBeNull()
    expect(button("Use the map's centre")).toHaveProperty('disabled', true)

    await userEvent.click(button('Choose on the map'))

    expect(crosshair()).toHaveProperty('ariaHidden', 'true')
    expect(button("Use the map's centre")).toHaveProperty('disabled', false)
    expect(hint()).toHaveProperty('hidden', false)
    expect(screen.queryByText(/^Drag the location/)).toBeNull()

    await userEvent.click(button('Choose on the map'))

    expect(crosshair()).toBeNull()
    expect(button("Use the map's centre")).toHaveProperty('disabled', true)
    expect(hint()).toHaveProperty('hidden', true)
    expect(screen.getByText(/^Drag the location/)).toBeDefined()
  })

  test('GivenTheModeOff_WhenAScreenReaderReachesTheToggle_ThenTheHintDescribesIt', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)

    expect(
      screen.getByRole('button', {
        name: 'Choose on the map',
        pressed: false,
        description: /^Click the place on the map\./,
      }),
    ).toBeDefined()
  })

  test('GivenTheMapStillLoading_WhenTheModeTurnsOn_ThenTheCentreButtonWaitsForTheMap', async () => {
    let finishLoadingMapLibre: (mapLibre: MapLibreModule) => void = () => undefined
    vi.mocked(loadMapLibre).mockReturnValueOnce(
      new Promise((resolve) => {
        finishLoadingMapLibre = resolve
      }),
    )
    answerFlaggedListReads([ROUGH])
    renderApp({ path: locationPath(ROUGH) })

    await userEvent.click(await screen.findByRole('button', { name: 'Choose on the map' }))

    expect(button("Use the map's centre")).toHaveProperty('disabled', true)
    // The stand-in reads nothing of the module, only that it came.
    finishLoadingMapLibre({} as MapLibreModule)
    await waitFor(() => {
      expect(button("Use the map's centre")).toHaveProperty('disabled', false)
    })
  })

  test('GivenAChosenCandidate_WhenSaving_ThenTheSameRequestAsDraggingIsSent', async () => {
    answerFlaggedListReads([ROUGH])
    const sent = answerPlacings(() => problem(503, 'TRY_AGAIN_LATER'), locationStored('"2"'))
    await openLocationPage(ROUGH)
    dragMarkerTo(ENTRANCE)
    await userEvent.click(button('Save location'))
    await waitFor(() => {
      expect(button('Save location')).toHaveProperty('disabled', false)
    })
    await userEvent.click(button('Cancel'))

    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)
    await userEvent.click(button('Save location'))

    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent).toHaveLength(2)
    expect(sent[1]).toEqual(sent[0])
    expect(sent[1]).toEqual({ customerId: ROUGH.customerId, ifMatch: '"1"', body: ENTRANCE })
  })

  test('GivenARefusalOutsideTheArea_WhenAnotherPointIsClicked_ThenTheRefusalGoes', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'))
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt({ latitude: 32.0779, longitude: 34.774 })
    await userEvent.click(button('Save location'))
    await screen.findByText('This point is outside the area the company delivers to.')

    clickMapAt(ENTRANCE)

    expect(screen.queryByText('This point is outside the area the company delivers to.')).toBeNull()
    expect(draggableMarker()).toMatchObject(ENTRANCE)
  })

  test('GivenASaveRunning_WhenTheMapIsClicked_ThenThePointBeingSavedStays', async () => {
    answerFlaggedListReads([ROUGH], [])
    const held = heldAnswer(locationStored('"2"'))
    const sent = answerPlacings(held.answer)
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)
    await userEvent.click(button('Save location'))
    await waitFor(() => {
      expect(sent).toHaveLength(1)
    })

    clickMapAt(NEXT_STREET)

    expect(button("Use the map's centre")).toHaveProperty('disabled', true)
    held.release()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent.map(({ body }) => body)).toEqual([ENTRANCE])
  })

  test('GivenADragUnderWay_WhenASaveStartsBeforeTheDrop_ThenThePointBeingSavedStays', async () => {
    answerFlaggedListReads([ROUGH], [])
    const held = heldAnswer(locationStored('"2"'))
    const sent = answerPlacings(held.answer)
    await openLocationPage(ROUGH)
    dragMarkerTo(ENTRANCE)
    await userEvent.click(button('Save location'))
    await waitFor(() => {
      expect(sent).toHaveLength(1)
    })

    // MapLibre ends a drag that was under way even once the marker can't be dragged.
    dragMarkerTo(NEXT_STREET, customerMarker())

    expect(customerMarker()).toMatchObject(ENTRANCE)
    held.release()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
  })

  test('GivenAFinalRefusal_WhenTheMapIsClicked_ThenTheRefusalAndThePointStay', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'CUSTOMER_RETIRED', { customer: ROUGH.customerId }))
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)
    await userEvent.click(button('Save location'))
    await screen.findByText(/^This customer has been retired/)

    clickMapAt(NEXT_STREET)

    expect(screen.getByText(/^This customer has been retired/)).toBeDefined()
    expect(customerMarker()).toMatchObject({ ...ENTRANCE, draggable: false })
    expect(button('Save location')).toHaveProperty('disabled', true)
    expect(button("Use the map's centre")).toHaveProperty('disabled', true)
  })

  test('GivenChooseModeOn_WhenTheSaveIsRefusedForGood_ThenTheModeIsOffAndItsButtonDisabled', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'CUSTOMER_RETIRED', { customer: ROUGH.customerId }))
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)

    await userEvent.click(button('Save location'))

    await screen.findByText(/^This customer has been retired/)
    const toggle = button('Choose on the map')
    expect(toggle).toHaveProperty('disabled', true)
    expect(toggle.getAttribute('aria-pressed')).toBe('false')
    expect(crosshair()).toBeNull()
    // Nothing tells the dispatcher to place a location that can't be saved.
    expect(toggle.getAttribute('aria-describedby')).toBeNull()
    expect(hint()).toHaveProperty('hidden', true)
  })

  test('GivenACustomerWithNoLocationThatChanged_WhenTheNextSaveIsRefusedForGood_ThenNoTextAsksToMoveOrSave', async () => {
    answerFlaggedListReads([NO_MATCH])
    answerPlacings(
      () => problem(412, 'STALE_VERSION', { kind: 'Customer', id: NO_MATCH.customerId }),
      () => problem(422, 'CUSTOMER_RETIRED', { customer: NO_MATCH.customerId }),
    )
    await openLocationPage(NO_MATCH)
    dragMarkerTo(ENTRANCE)
    await userEvent.click(button('Save location'))
    await screen.findByText(/check it, then save again\.$/)
    expect(screen.getByText(/Move it to the delivery entrance\.$/)).toBeDefined()
    await waitFor(() => expect(button('Save location')).toHaveProperty('disabled', false))

    await userEvent.click(button('Save location'))

    await screen.findByText(/^This customer has been retired/)
    expect(screen.queryByText(/check it, then save again\.$/)).toBeNull()
    expect(screen.queryByText(/Move it to the delivery entrance\.$/)).toBeNull()
  })

  test('GivenAFinalRefusal_WhenCancelling_ThenTheMarkerGoesBackAndStaysHeldWithTheRefusal', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'CUSTOMER_RETIRED', { customer: ROUGH.customerId }))
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))
    clickMapAt(ENTRANCE)
    await userEvent.click(button('Save location'))
    await screen.findByText(/^This customer has been retired/)

    await userEvent.click(button('Cancel'))

    expect(customerMarker()).toMatchObject({ ...ROUGH_POINT, draggable: false })
    expect(screen.getByText(/^This customer has been retired/)).toBeDefined()
    expect(screen.getByRole('link', { name: 'Back to the flagged addresses' })).toBeDefined()
    // A new point could only be refused again.
    clickMapAt(NEXT_STREET)
    expect(customerMarker()).toMatchObject(ROUGH_POINT)
    expect(button('Choose on the map')).toHaveProperty('disabled', true)
    expect(crosshair()).toBeNull()
    expect(button("Use the map's centre")).toHaveProperty('disabled', true)
    expect(button('Save location')).toHaveProperty('disabled', true)
  })

  test('GivenChooseModeOn_WhenAnotherCustomerOpens_ThenItsModeIsOff', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH])
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))

    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    await userEvent.click(within(cards).getByRole('link', { name: 'Avi Cohen' }))
    await screen.findByRole('img', { name: 'Location of Avi Cohen' })
    clickMapAt(ENTRANCE)

    expect(button('Choose on the map')).toHaveProperty('ariaPressed', 'false')
    expect(button('Save location')).toHaveProperty('disabled', true)
  })

  test('GivenChooseModeOn_WhenTheCustomerOpensAgainAfterAnother_ThenItsModeIsOff', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH])
    await openLocationPage(ROUGH)
    await userEvent.click(button('Choose on the map'))

    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    await userEvent.click(within(cards).getByRole('link', { name: 'Avi Cohen' }))
    await screen.findByRole('img', { name: 'Location of Avi Cohen' })
    await userEvent.click(within(cards).getByRole('link', { name: 'Dana Levi' }))
    await screen.findByRole('img', { name: 'Location of Dana Levi' })

    expect(button('Choose on the map')).toHaveProperty('ariaPressed', 'false')
  })

  test('GivenTheCandidateMoves_WhenItMoves_ThenTheLiveRegionAnnouncesIt', async () => {
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)
    // The region is there, empty, before anything is said: one added with its text may go unheard.
    const regions = [...document.querySelectorAll('[aria-live="polite"]')]
    expect(screen.queryByText(CHOSEN)).toBeNull()

    dragMarkerTo(ENTRANCE)

    const first = screen.getByText(CHOSEN).closest('[aria-live]')
    expect(regions).toContain(first)

    // The same words again go to a region that was empty: NVDA says nothing when a region's words are
    // replaced by the same ones, even in a new element.
    await userEvent.click(button('Choose on the map'))
    clickMapAt(NEXT_STREET)

    const second = screen.getByText(CHOSEN).closest('[aria-live]')
    expect(regions).toContain(second)
    expect(second).not.toBe(first)

    await userEvent.click(button('Cancel'))
    expect(screen.queryByText(CHOSEN)).toBeNull()
  })

  test('GivenOnlyTheKeyboard_WhenTabbing_ThenTheToggleMapCentreSaveAndCancelAreReachedInOrder', async () => {
    const user = userEvent.setup()
    answerFlaggedListReads([ROUGH])
    await openLocationPage(ROUGH)
    dragMarkerTo(ENTRANCE)
    button('Choose on the map').focus()
    await user.keyboard('{Enter}')

    const reached = [document.activeElement]
    while (document.activeElement !== button('Cancel') && reached.length < 10) {
      await user.tab()
      reached.push(document.activeElement)
    }

    expect(reached).toEqual([
      button('Choose on the map'),
      screen.getByRole('region', { name: 'Map' }),
      // The map's own buttons, which are part of it.
      button('Zoom in'),
      button('Zoom out'),
      button('Drag to rotate the map, click to turn north up'),
      button("Use the map's centre"),
      button('Save location'),
      button('Cancel'),
    ])
  })

  test('GivenHebrew_WhenTheModeIsOn_ThenItsControlsAndAnnouncementAreInHebrew', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    answerFlaggedListReads([ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    await screen.findByRole('img', { name: 'המיקום של Dana Levi' })

    await userEvent.click(button('בחירה במפה'))
    await userEvent.click(button('שימוש במרכז המפה'))

    expect(screen.getByText(/^המיקום נבחר\./)).toBeDefined()
  })
})
