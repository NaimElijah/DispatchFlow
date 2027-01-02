import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { focusManager } from '@tanstack/react-query'
import { http, HttpResponse } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { drawnMaps, drawnOnMaps, shownMarkers } from '../../../test/drawnMaps.ts'
import { draggableMarker, dragMarkerTo } from '../../../test/dragMarker.ts'
import {
  answerFlaggedListReads,
  answerPlacings,
  CITY_CENTRE,
  ENTRANCE,
  FAILED_READ,
  FLAGGED_PATH,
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
import { server } from '../../../test/server.ts'
import type { FlaggedCustomer } from '../flagged/flaggedQueries.ts'
import { toPlacement } from './usePlaceLocation.ts'

/** A customer an import created and geocoding placed, flagged only for the import. */
const IMPORTED: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000003',
  name: 'Noa Mizrahi',
  address: 'Ha’Atzmaut 3, Be’er Sheva',
  location: { latitude: 31.25, longitude: 34.78 },
  flags: ['CREATED_BY_IMPORT'],
  etag: '"4"',
}

/** A second customer flagged only for an import, which the cards open without. */
const IMPORTED_TOO: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000004',
  name: 'Yossi Peretz',
  address: 'Ha’Tikva 7, Be’er Sheva',
  location: { latitude: 31.26, longitude: 34.8 },
  flags: ['CREATED_BY_IMPORT'],
  etag: '"1"',
}

/** The faded marker on the map now, where the location was before the move. */
function oldLocationMarker() {
  return [...shownMarkers.values()].find((props) => props.draggable !== true)
}

/** The points of the dashed line from the old location to the drop, as drawn now, if any. */
function movedLine(): unknown {
  const line = drawnOnMaps.sources.at(-1)
  if (line === undefined || oldLocationMarker() === undefined) {
    return undefined
  }
  return (line as { data: { geometry: { coordinates: unknown } } }).data.geometry.coordinates
}

/** What the page says once a save found the customer changed, and read it again. */
const CHANGED =
  'This customer changed while you were placing it. Your point is still on the map: check it, then save again.'

/** The marker the dispatcher drags, once the page has drawn it. */
async function marker(name: string): Promise<HTMLElement> {
  return screen.findByRole('img', { name: `Location of ${name}` })
}

describe('placing a location', () => {
  beforeEach(giveThemeColours)

  test('GivenAFlaggedCustomer_WhenThePageOpens_ThenTheMarkerSitsAtItsLocation', async () => {
    answerFlaggedListReads([ROUGH])

    renderApp({ path: locationPath(ROUGH) })

    expect((await marker('Dana Levi')).dataset.testid).toBe('customer-location-marker')
    // Its tip marks the point, and the map opens close enough to tell one entrance from the next.
    expect(draggableMarker()).toMatchObject({ ...ROUGH_POINT, anchor: 'bottom' })
    expect(drawnMaps.at(-1)?.initialViewState).toEqual({ ...ROUGH_POINT, zoom: 17 })
    // Before a move there is no line, and no old location to move from.
    expect(movedLine()).toBeUndefined()
    expect(oldLocationMarker()).toBeUndefined()
    // Before a move there is nothing to save or cancel.
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveProperty('disabled', true)
    // Esri geocoded the point this page shows (NFR-289).
    expect(screen.getByText('Powered by Esri')).toBeDefined()
  })

  test('GivenNoLocation_WhenThePageOpens_ThenTheMapStartsAtTheCityCentreAndSaysTheLocationIsMissing', async () => {
    answerFlaggedListReads([NO_MATCH])

    renderApp({ path: locationPath(NO_MATCH) })

    await marker('Avi Cohen')
    expect(draggableMarker()).toMatchObject(CITY_CENTRE)
    expect(drawnMaps.at(-1)?.initialViewState).toMatchObject(CITY_CENTRE)
    expect(
      screen.getByText(/This address has no location yet, so the marker starts at the city centre/),
    ).toBeDefined()
    // With no old location, there is no faded marker to move from.
    expect(screen.queryByRole('img', { name: 'Location before the move' })).toBeNull()
  })

  test('GivenACustomerNotOnTheFlaggedList_WhenThePageOpens_ThenItSaysSoAndLinksBackToTheList', async () => {
    answerFlaggedListReads([ROUGH])
    const { router } = renderApp({ path: locationPath(NO_MATCH) })

    expect(
      await screen.findByText(/This customer is not on the list of flagged addresses/),
    ).toBeDefined()
    expect(screen.queryByRole('img', { name: /^Location of/ })).toBeNull()
    await userEvent.click(screen.getByRole('link', { name: 'Back to the flagged addresses' }))

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Flagged addresses' }),
    ).toBeDefined()
    expect(router.state.location.pathname).toBe('/customers/flagged')
  })

  test('GivenAnIdInCapitals_WhenThePageOpens_ThenItsCustomerOpens', async () => {
    answerFlaggedListReads([ROUGH])

    renderApp({ path: `/customers/${ROUGH.customerId.toUpperCase()}/location` })

    expect(await marker('Dana Levi')).toBeDefined()
  })

  test('GivenTheListCanNotBeRead_WhenThePageOpens_ThenItSaysSoAndTriesAgainOnRequest', async () => {
    answerFlaggedListReads(...FAILED_READ, [ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    expect(await screen.findByText('The server could not be reached.')).toBeDefined()
    expect(screen.queryByRole('img', { name: /^Location of/ })).toBeNull()

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await marker('Dana Levi')).toBeDefined()
    expect(screen.queryByText('The server could not be reached.')).toBeNull()
  })

  test('GivenAFlaggedCustomer_WhenThePageOpens_ThenTheTabAndItsCardSayWhatToCheck', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH])

    renderApp({ path: locationPath(ROUGH) })

    await marker('Dana Levi')
    expect(document.title).toBe('Addresses to check · DispatchFlow')
    expect(
      screen.getByText(
        '2 of 2 flagged customers shown. A flag never stops you from planning routes.',
      ),
    ).toBeDefined()
    const card = within(screen.getByRole('list', { name: 'Flagged customers' }))
      .getByRole('link', { name: 'Dana Levi' })
      .closest('li')
    if (card === null) {
      throw new Error('The link is in no card.')
    }
    expect(within(card).getByText('Check')).toBeDefined()
    expect(within(card).getByText('Herzl 5, Be’er Sheva')).toBeDefined()
    expect(
      within(card).getByText(
        'Placed only roughly: unsure of the house, or only the street or the town found',
      ),
    ).toBeDefined()
  })

  test('GivenAnIdThatIsNoUuid_WhenThePageOpens_ThenTheNotFoundPageShows', async () => {
    renderApp({ path: '/customers/not-an-id/location' })

    expect(await screen.findByRole('heading', { level: 1, name: 'Page not found' })).toBeDefined()
  })

  test('GivenADraggedMarker_WhenSaving_ThenThePointIsSentWithIfMatch', async () => {
    answerFlaggedListReads([ROUGH], [])
    const sent = answerPlacings(locationStored('"2"'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')

    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent).toEqual([{ customerId: ROUGH.customerId, ifMatch: '"1"', body: ENTRANCE }])
  })

  test('GivenADraggedMarker_WhenItIsDropped_ThenTheOldLocationStaysFadedAndTheMarkerMoves', async () => {
    answerFlaggedListReads([ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')

    dragMarkerTo(ENTRANCE)

    expect(draggableMarker()).toMatchObject(ENTRANCE)
    expect(await screen.findByRole('img', { name: 'Location before the move' })).toBeDefined()
    // The faded marker stays where the location was, and can't be dragged.
    expect(oldLocationMarker()).toMatchObject({ ...ROUGH_POINT, anchor: 'bottom' })
    expect(oldLocationMarker()?.draggable).toBeUndefined()
    // A dashed line runs from there to the drop, longitude first as GeoJSON has it.
    expect(movedLine()).toEqual([
      [ROUGH_POINT.longitude, ROUGH_POINT.latitude],
      [ENTRANCE.longitude, ENTRANCE.latitude],
    ])
    expect(drawnOnMaps.layers.findLast(({ id }) => id === 'moved-location')).toMatchObject({
      type: 'line',
      paint: { 'line-dasharray': [2, 2] },
    })
  })

  test('GivenAShortMove_WhenBothMarkersOverlap_ThenTheDraggableOneLiesOnTop', async () => {
    answerFlaggedListReads([ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')

    // A few metres onto the entrance: the faded marker, drawn after it, would take the next drag.
    dragMarkerTo({ latitude: 31.24331, longitude: 34.79651 })

    expect(oldLocationMarker()?.style?.zIndex).toBeUndefined()
    expect(draggableMarker().style?.zIndex).toBe(1)
  })

  test('GivenASaveRunning_WhenTheDispatcherTriesToDrag_ThenTheMarkerStaysPut', async () => {
    answerFlaggedListReads([ROUGH], [])
    const held = heldAnswer(locationStored('"2"'))
    const sent = answerPlacings(held.answer)
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    await waitFor(() => {
      expect(sent).toHaveLength(1)
    })
    // While the point is being stored, no other point can take its place, and it can't be undone.
    expect(() => draggableMarker()).toThrow('No draggable marker is drawn.')
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveProperty('disabled', true)
    held.release()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent.map(({ body }) => body)).toEqual([ENTRANCE])
  })

  test('GivenASaveRunning_WhenLookingAtTheCards_ThenNoOtherCustomerCanBeOpened', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH], [NO_MATCH])
    const held = heldAnswer(locationStored('"2"'))
    const sent = answerPlacings(held.answer)
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    await waitFor(() => {
      expect(sent).toHaveLength(1)
    })
    // Its refusal, if it came, would show on a customer the dispatcher had left.
    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    expect(within(cards).queryByRole('link', { name: 'Avi Cohen' })).toBeNull()
    expect(within(cards).getByText('Avi Cohen')).toBeDefined()
    held.release()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
  })

  test('GivenASaveOfOneCustomer_WhenItAnswersAfterAnotherOpened_ThenThePageStaysOnTheOther', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH], [NO_MATCH])
    const held = heldAnswer(locationStored('"2"'))
    const sent = answerPlacings(held.answer)
    const { router } = renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    await waitFor(() => {
      expect(sent).toHaveLength(1)
    })

    // The browser's Back or Forward can still reach another customer while the save runs.
    await act(() => router.navigate({ to: locationPath(NO_MATCH) }))
    await marker('Avi Cohen')
    dragMarkerTo(ENTRANCE)
    held.release()

    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(router.state.location.pathname).toBe(locationPath(NO_MATCH))
    expect(draggableMarker()).toMatchObject(ENTRANCE)
    // The page still open reads the list again, so the placed customer leaves its cards.
    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    await waitFor(() => {
      expect(within(cards).queryByText('Dana Levi')).toBeNull()
    })
  })

  test('GivenADraggedMarker_WhenCancelling_ThenNothingIsSent', async () => {
    answerFlaggedListReads([ROUGH])
    const sent = answerPlacings(locationStored('"2"'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    // The marker goes back to the customer's location, and nothing was saved.
    expect(draggableMarker()).toMatchObject(ROUGH_POINT)
    expect(screen.queryByRole('img', { name: 'Location before the move' })).toBeNull()
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    expect(sent).toEqual([])
  })

  test('GivenTheServerAnswers412_WhenSaving_ThenTheCustomerIsReloadedAndTheCandidateKept', async () => {
    // The geocoding job saved the customer again after the list was read, so its version moved.
    const regeocodedPoint = { latitude: 31.243, longitude: 34.797 }
    const regeocoded: FlaggedCustomer = { ...ROUGH, location: regeocodedPoint, etag: '"2"' }
    const list = answerFlaggedListReads([ROUGH], [regeocoded], [])
    const sent = answerPlacings(
      () => problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
      locationStored('"3"'),
    )
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    // The page has read the customer again by itself, so it says to save again, not to reload.
    expect(await screen.findByText(CHANGED)).toBeDefined()
    expect(
      screen.queryByText(
        'Someone else changed this after it was opened here, so your changes were not saved.',
      ),
    ).toBeNull()
    // Only the list read again puts the old location where the geocoding job moved it.
    await waitFor(() => {
      expect(oldLocationMarker()).toMatchObject(regeocodedPoint)
    })
    expect(list.countReads()).toBe(2)
    expect(draggableMarker()).toMatchObject(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent.map(({ ifMatch, body }) => ({ ifMatch, body }))).toEqual([
      { ifMatch: '"1"', body: ENTRANCE },
      { ifMatch: '"2"', body: ENTRANCE },
    ])
  })

  test('GivenADroppedPoint_WhenTheReadAfterA412Fails_ThenThePointAndTheSaveStay', async () => {
    const regeocoded: FlaggedCustomer = { ...ROUGH, etag: '"2"' }
    answerFlaggedListReads([ROUGH], ...FAILED_READ, [regeocoded])
    answerPlacings(() => problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    // The list is still known, so only the read's failure shows, beside the point being placed.
    expect(await screen.findByText('The server could not be reached.')).toBeDefined()
    expect(draggableMarker()).toMatchObject(ENTRANCE)
    expect(screen.getByRole('button', { name: 'Save location' })).toBeDefined()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    await waitFor(() => {
      expect(screen.queryByText('The server could not be reached.')).toBeNull()
    })
    expect(draggableMarker()).toMatchObject(ENTRANCE)
  })

  test('GivenADroppedPoint_WhenTheListIsReadAgainInTheBackground_ThenTheSaveSendsTheVersionItWasDroppedOn', async () => {
    // Someone changed the address after the point was dropped for the old one.
    const readdressed: FlaggedCustomer = {
      ...ROUGH,
      address: 'Rager 120, Be’er Sheva',
      etag: '"2"',
    }
    answerFlaggedListReads([ROUGH], [readdressed])
    const sent = answerPlacings(() =>
      problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
    )
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    // The dispatcher looks at another tab and comes back, so the list is read again.
    onTestFinished(() => focusManager.setFocused(undefined))
    act(() => {
      focusManager.setFocused(false)
      focusManager.setFocused(true)
    })
    expect(await screen.findByText('Rager 120, Be’er Sheva')).toBeDefined()
    // A second drop moves the same candidate, which keeps its first drop's version.
    dragMarkerTo(ROUGH_POINT)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    // The point belongs to the address it was dropped for, so it goes with that version.
    await waitFor(() => {
      expect(sent.map(({ ifMatch }) => ifMatch)).toEqual(['"1"'])
    })
  })

  test.each([
    { failure: 'a busy core', answer: () => problem(503, 'TRY_AGAIN_LATER') },
    { failure: 'an unexpected failure', answer: () => problem(500, 'UNEXPECTED_ERROR') },
    { failure: 'no answer', answer: () => HttpResponse.error() },
  ])(
    'GivenASaveThatFails_WhenSavingAgain_ThenThePointStayedAndIsStored ($failure)',
    async ({ answer }) => {
      answerFlaggedListReads([ROUGH], [])
      const sent = answerPlacings(answer, locationStored('"2"'))
      renderApp({ path: locationPath(ROUGH) })
      await marker('Dana Levi')
      dragMarkerTo(ENTRANCE)
      await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
      await waitFor(() => {
        expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty(
          'disabled',
          false,
        )
      })
      expect(draggableMarker()).toMatchObject(ENTRANCE)

      await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

      expect(await screen.findByText('The location is saved.')).toBeDefined()
      expect(sent.map(({ body }) => body)).toEqual([ENTRANCE, ENTRANCE])
    },
  )

  test('GivenA412_WhenTheCustomerHasLeftTheListSince_ThenItSaysSoAndLinksBackToTheList', async () => {
    // Someone else placed the customer meanwhile, so it no longer has a flag.
    answerFlaggedListReads([ROUGH], [])
    answerPlacings(() => problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    expect(
      await screen.findByText(/This customer is not on the list of flagged addresses/),
    ).toBeDefined()
    expect(screen.getByRole('link', { name: 'Back to the flagged addresses' })).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Save location' })).toBeNull()
  })

  test('GivenTheServerAnswersOutsideServiceArea_WhenSaving_ThenTheMessageExplainsTheArea', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'))
    const tooFar = { latitude: 32.0779, longitude: 34.774 }
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(tooFar)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    expect(
      await screen.findByText('This point is outside the area the company delivers to.'),
    ).toBeDefined()
    expect(screen.getByText('Place the location inside the service area on the map.')).toBeDefined()
    // The marker stays where it was dropped, so the dispatcher can move it from there: a point
    // inside the area can still be saved, so the page doesn't send them back to the list.
    expect(draggableMarker()).toMatchObject(tooFar)
    expect(screen.queryByRole('link', { name: 'Back to the flagged addresses' })).toBeNull()
  })

  test('GivenARefusalOutsideTheArea_WhenTheMarkerIsDroppedInside_ThenTheRefusalGoesAndTheSaveIsStored', async () => {
    answerFlaggedListReads([ROUGH], [])
    const sent = answerPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'), locationStored('"2"'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo({ latitude: 32.0779, longitude: 34.774 })
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    await screen.findByText('This point is outside the area the company delivers to.')

    dragMarkerTo(ENTRANCE)

    expect(screen.queryByText('This point is outside the area the company delivers to.')).toBeNull()
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent.at(-1)?.body).toEqual(ENTRANCE)
  })

  test('GivenARefusal_WhenCancelling_ThenTheRefusalGoes', async () => {
    answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo({ latitude: 32.0779, longitude: 34.774 })
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    await screen.findByText('This point is outside the area the company delivers to.')

    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(screen.queryByText('This point is outside the area the company delivers to.')).toBeNull()
    expect(draggableMarker()).toMatchObject(ROUGH_POINT)
  })

  test('GivenA412_WhileTheCustomerIsReadAgain_ThenSaveWaitsForTheRead', async () => {
    const regeocoded: FlaggedCustomer = { ...ROUGH, etag: '"2"' }
    const held = heldAnswer(() => HttpResponse.json({ customers: [regeocoded] }))
    let reads = 0
    server.use(
      http.get(FLAGGED_PATH, () => {
        reads += 1
        return reads === 1 ? HttpResponse.json({ customers: [ROUGH] }) : held.answer()
      }),
    )
    answerPlacings(() => problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    // A save now would send the version that was just refused.
    await screen.findByText(CHANGED)
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    // A new drop still has no version but the refused one until the read ends.
    dragMarkerTo(ROUGH_POINT)
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    held.release()
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty(
        'disabled',
        false,
      )
    })
  })

  test('GivenASaveThatFailedUnexpectedly_WhenReloading_ThenTheMessageGoesAndThePointStays', async () => {
    const list = answerFlaggedListReads([ROUGH])
    answerPlacings(() => problem(500, 'UNEXPECTED_ERROR'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    const reload = await screen.findByRole('button', { name: 'Reload' })

    await userEvent.click(reload)

    await waitFor(() => {
      expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull()
    })
    expect(list.countReads()).toBe(2)
    expect(draggableMarker()).toMatchObject(ENTRANCE)
  })

  test.each([
    {
      status: 422,
      code: 'CUSTOMER_RETIRED',
      text: 'This customer has been retired, so it can no longer be changed or get new orders.',
    },
    {
      status: 422,
      code: 'CUSTOMER_ANONYMIZED',
      text: "This customer's personal details were removed at the end of their retention, so it can no longer be changed or get new orders.",
    },
    { status: 404, code: 'NOT_FOUND', text: 'This record no longer exists.' },
  ])(
    'GivenAFinalRefusal_WhenSaving_ThenItSaysSoAndLinksBackToTheList ($code)',
    async ({ status, code, text }) => {
      answerFlaggedListReads([ROUGH])
      answerPlacings(() => problem(status, code, { customer: ROUGH.customerId }))
      renderApp({ path: locationPath(ROUGH) })
      await marker('Dana Levi')
      dragMarkerTo(ENTRANCE)

      await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

      expect(await screen.findByText(text)).toBeDefined()
      expect(screen.getByRole('link', { name: 'Back to the flagged addresses' })).toBeDefined()
      // Saving again would be refused again.
      expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
    },
  )

  test('GivenASave_WhenItSucceeds_ThenTheFlaggedListIsRefetched', async () => {
    const list = answerFlaggedListReads([ROUGH, NO_MATCH], [NO_MATCH])
    answerPlacings(locationStored('"2"'))
    // The list's own page reads it once more with the count of lookups waiting, held back here.
    const count = heldAnswer(() => HttpResponse.json({ waiting: 0, capReached: false }))
    server.use(http.get('/api/v1/customers/geocoding-backlog', count.answer))
    const { router } = renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    // The list reads again without the placed customer, whose location now carries no flag.
    const table = await screen.findByRole('table', { name: 'Customers whose address is flagged' })
    expect(await within(table).findByText('Avi Cohen')).toBeDefined()
    // The list shown first may be the one in the cache, which still holds her.
    await waitFor(() => {
      expect(within(table).queryByText('Dana Levi')).toBeNull()
    })
    expect(list.countReads()).toBe(2)
    count.release()
    // A screen reader's announcement holds the same words as the line that shows.
    await screen.findByText('No address lookups waiting.', { ignore: '[role="status"]' })
    expect(list.countReads()).toBe(3)
    expect(router.state.location.pathname).toBe('/customers/flagged')
  })

  test('GivenACustomerTheFilterWouldHide_WhenItsPageOpens_ThenItsCardStillShowsChosen', async () => {
    answerFlaggedListReads([ROUGH, IMPORTED, IMPORTED_TOO])

    renderApp({ path: locationPath(IMPORTED) })

    await marker('Noa Mizrahi')
    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    // The list opens without the customers flagged only for an import, but the chosen one stays.
    expect(within(cards).getByRole('link', { name: 'Noa Mizrahi' })).toHaveProperty(
      'ariaCurrent',
      'page',
    )
    expect(within(cards).getByRole('link', { name: 'Dana Levi' })).toBeDefined()
    // The other customer flagged only for an import stays hidden.
    expect(within(cards).queryByText('Yossi Peretz')).toBeNull()
    expect(
      screen.getByText(
        '2 of 3 flagged customers shown. A flag never stops you from planning routes.',
      ),
    ).toBeDefined()
  })

  test('GivenTheCards_WhenChoosingAnotherCustomer_ThenItsLocationOpens', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH])
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)

    await userEvent.click(
      within(screen.getByRole('list', { name: 'Flagged customers' })).getByRole('link', {
        name: 'Avi Cohen',
      }),
    )

    // The other customer starts afresh, with no candidate carried over.
    await marker('Avi Cohen')
    expect(draggableMarker()).toMatchObject(CITY_CENTRE)
    // It has no location, so its map opens at the city centre, not where the last one's was.
    expect(drawnMaps.at(-1)?.initialViewState).toMatchObject(CITY_CENTRE)
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
  })

  test('GivenTheCards_WhenChoosingAnotherCustomerByKeyboard_ThenTheFocusStaysOnItsCard', async () => {
    answerFlaggedListReads([ROUGH, NO_MATCH])
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    const cards = screen.getByRole('list', { name: 'Flagged customers' })
    within(cards).getByRole('link', { name: 'Avi Cohen' }).focus()

    await userEvent.keyboard('{Enter}')

    await marker('Avi Cohen')
    const chosen = within(cards).getByRole('link', { name: 'Avi Cohen' })
    expect(chosen).toHaveProperty('ariaCurrent', 'page')
    expect(document.activeElement).toBe(chosen)
  })

  test('GivenHebrew_WhenThePageOpens_ThenItsTextAndMarkerAreInHebrew', async () => {
    localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
    answerFlaggedListReads([ROUGH])

    renderApp({ path: locationPath(ROUGH) })

    expect(await screen.findByRole('img', { name: 'המיקום של Dana Levi' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 1, name: 'כתובות לבדיקה' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'שמירת המיקום' })).toBeDefined()
  })
})

describe('toPlacement', () => {
  test('GivenALngLat_WhenBuildingTheBody_ThenLatitudeAndLongitudeAreNotSwapped', () => {
    expect(toPlacement({ lng: 34.7965, lat: 31.2433 })).toEqual({
      latitude: 31.2433,
      longitude: 34.7965,
    })
  })
})
