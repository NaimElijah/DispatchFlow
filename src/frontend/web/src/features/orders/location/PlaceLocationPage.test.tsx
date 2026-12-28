import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { focusManager } from '@tanstack/react-query'
import { http, HttpResponse } from 'msw/http'
import { beforeEach, describe, expect, onTestFinished, test } from 'vitest'
import type { Problem } from '@dispatchflow/api-client'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import theme from '../../../styles/theme.css?raw'
import { drawnMaps, drawnOnMaps, shownMarkers } from '../../../test/drawnMaps.ts'
import { draggableMarker, dragMarkerTo } from '../../../test/dragMarker.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import type { FlaggedCustomer } from '../flagged/flaggedQueries.ts'
import { placementOf } from './usePlaceLocation.ts'

const FLAGGED_PATH = '/api/v1/customers/flagged'

/** The theme's own colours, which the moved location's line reads and no stylesheet gives in a test. */
const THEME = new Map(
  [...theme.matchAll(/^\s*(--app-color-[\w-]+):\s*(#\w+);/gm)].map(([, name, colour]) => [
    name,
    colour,
  ]),
)

/** Where geocoding placed the demo's doubtful address, roughly. */
const ROUGH_POINT = { latitude: 31.2433, longitude: 34.7965 }

/** Be'er Sheva's centre, where the marker starts for a customer with no location. */
const CITY_CENTRE = { latitude: 31.2518, longitude: 34.7913 }

/** A customer geocoding placed only roughly: the demo's doubtful address. */
const ROUGH: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  address: 'Herzl 5, Be’er Sheva',
  location: ROUGH_POINT,
  flags: ['PARTIAL_MATCH'],
  etag: '"1"',
}

/** A customer geocoding found nothing for, so it has no location yet. */
const NO_MATCH: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'Avi Cohen',
  address: 'Rager 99, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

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

/** Where the dispatcher drops the marker: the delivery entrance, inside the service area. */
const ENTRANCE = { latitude: 31.2441, longitude: 34.7952 }

function locationPath(customer: FlaggedCustomer): string {
  return `/customers/${customer.customerId}/location`
}

/** A read of the flagged list that never reaches the core, as a lost connection fails. */
const UNREACHABLE = 'unreachable'

/** A read that fails for good: the read and the three times the app tries it again (`retryRead`). */
const FAILED_READ = [UNREACHABLE, UNREACHABLE, UNREACHABLE, UNREACHABLE] as const

/**
 * Answers each read of the flagged list in turn with these customers, the last for every later read,
 * or fails a read where the list is `UNREACHABLE`; and counts each read.
 */
function answering(...lists: (readonly FlaggedCustomer[] | typeof UNREACHABLE)[]): {
  reads: () => number
} {
  let reads = 0
  server.use(
    http.get(FLAGGED_PATH, () => {
      const customers = lists[Math.min(reads, lists.length - 1)]
      reads += 1
      return customers === UNREACHABLE ? HttpResponse.error() : HttpResponse.json({ customers })
    }),
  )
  return { reads: () => reads }
}

/** A problem the core answers with, as `application/problem+json`. */
function problem(status: number, code: string, params: Problem['params'] = {}): Response {
  const body: Problem = {
    type: 'about:blank',
    title: code,
    status,
    code,
    params,
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
  }
  return HttpResponse.json(body, {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })
}

/** One placing as the core received it. */
interface SentPlacing {
  readonly customerId: string | readonly string[] | undefined
  readonly ifMatch: string | null
  readonly body: unknown
}

/** Answers each placing in turn with these answers, the last for every later one, and records each. */
function answeringPlacings(...answers: (() => Response | Promise<Response>)[]): SentPlacing[] {
  const sent: SentPlacing[] = []
  server.use(
    http.put('/api/v1/customers/:customerId/location', async ({ request, params }) => {
      sent.push({
        customerId: params.customerId,
        ifMatch: request.headers.get('If-Match'),
        body: await request.json(),
      })
      const answer = answers[Math.min(sent.length - 1, answers.length - 1)]
      return answer()
    }),
  )
  return sent
}

function stored(etag: string): () => Response {
  return () => new HttpResponse(null, { status: 204, headers: { ETag: etag } })
}

/** An answer the core holds back until the test lets it go, so the test sees the save running. */
function heldBack(answer: () => Response): { answer: () => Promise<Response>; letGo: () => void } {
  // A promise runs what builds it at once, so `release` is set before this returns.
  let release: (response: Response) => void = () => undefined
  const answered = new Promise<Response>((resolve) => {
    release = resolve
  })
  return { answer: () => answered, letGo: () => release(answer()) }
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
  beforeEach(() => {
    const { style } = document.documentElement
    for (const [name, colour] of THEME) {
      style.setProperty(name, colour)
    }
    onTestFinished(() => {
      for (const name of THEME.keys()) {
        style.removeProperty(name)
      }
    })
  })

  test('GivenAFlaggedCustomer_WhenThePageOpens_ThenTheMarkerSitsAtItsLocation', async () => {
    answering([ROUGH])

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
    answering([NO_MATCH])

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
    answering([ROUGH])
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
    answering([ROUGH])

    renderApp({ path: `/customers/${ROUGH.customerId.toUpperCase()}/location` })

    expect(await marker('Dana Levi')).toBeDefined()
  })

  test('GivenTheListCanNotBeRead_WhenThePageOpens_ThenItSaysSoAndTriesAgainOnRequest', async () => {
    answering(...FAILED_READ, [ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    expect(await screen.findByText('The server could not be reached.')).toBeDefined()
    expect(screen.queryByRole('img', { name: /^Location of/ })).toBeNull()

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await marker('Dana Levi')).toBeDefined()
    expect(screen.queryByText('The server could not be reached.')).toBeNull()
  })

  test('GivenAFlaggedCustomer_WhenThePageOpens_ThenTheTabAndItsCardSayWhatToCheck', async () => {
    answering([ROUGH, NO_MATCH])

    renderApp({ path: locationPath(ROUGH) })

    await marker('Dana Levi')
    expect(document.title).toBe('Addresses to check · DispatchFlow')
    expect(
      screen.getByText('2 of 2 flagged customers shown. A flag never blocks the solve.'),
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
    answering([ROUGH], [])
    const sent = answeringPlacings(stored('"2"'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')

    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))

    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent).toEqual([{ customerId: ROUGH.customerId, ifMatch: '"1"', body: ENTRANCE }])
  })

  test('GivenADraggedMarker_WhenItIsDropped_ThenTheOldLocationStaysFadedAndTheMarkerMoves', async () => {
    answering([ROUGH])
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
    answering([ROUGH])
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')

    // A few metres onto the entrance: the faded marker, drawn after it, would take the next drag.
    dragMarkerTo({ latitude: 31.24331, longitude: 34.79651 })

    expect(oldLocationMarker()?.style?.zIndex).toBeUndefined()
    expect(draggableMarker().style?.zIndex).toBe(1)
  })

  test('GivenASaveRunning_WhenTheDispatcherTriesToDrag_ThenTheMarkerStaysPut', async () => {
    answering([ROUGH], [])
    const held = heldBack(stored('"2"'))
    const sent = answeringPlacings(held.answer)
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
    held.letGo()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
    expect(sent.map(({ body }) => body)).toEqual([ENTRANCE])
  })

  test('GivenASaveRunning_WhenLookingAtTheCards_ThenNoOtherCustomerCanBeOpened', async () => {
    answering([ROUGH, NO_MATCH], [NO_MATCH])
    const held = heldBack(stored('"2"'))
    const sent = answeringPlacings(held.answer)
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
    held.letGo()
    expect(await screen.findByText('The location is saved.')).toBeDefined()
  })

  test('GivenASaveOfOneCustomer_WhenItAnswersAfterAnotherOpened_ThenThePageStaysOnTheOther', async () => {
    answering([ROUGH, NO_MATCH], [NO_MATCH])
    const held = heldBack(stored('"2"'))
    const sent = answeringPlacings(held.answer)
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
    held.letGo()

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
    answering([ROUGH])
    const sent = answeringPlacings(stored('"2"'))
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
    const list = answering([ROUGH], [regeocoded], [])
    const sent = answeringPlacings(
      () => problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
      stored('"3"'),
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
    expect(list.reads()).toBe(2)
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
    answering([ROUGH], ...FAILED_READ, [regeocoded])
    answeringPlacings(() =>
      problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
    )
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
    answering([ROUGH], [readdressed])
    const sent = answeringPlacings(() =>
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
      answering([ROUGH], [])
      const sent = answeringPlacings(answer, stored('"2"'))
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
    answering([ROUGH], [])
    answeringPlacings(() =>
      problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
    )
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
    answering([ROUGH])
    answeringPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'))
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
    answering([ROUGH], [])
    const sent = answeringPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'), stored('"2"'))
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
    answering([ROUGH])
    answeringPlacings(() => problem(422, 'OUTSIDE_SERVICE_AREA'))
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
    const held = heldBack(() => HttpResponse.json({ customers: [regeocoded] }))
    let reads = 0
    server.use(
      http.get(FLAGGED_PATH, () => {
        reads += 1
        return reads === 1 ? HttpResponse.json({ customers: [ROUGH] }) : held.answer()
      }),
    )
    answeringPlacings(() =>
      problem(412, 'STALE_VERSION', { kind: 'Customer', id: ROUGH.customerId }),
    )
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
    held.letGo()
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty(
        'disabled',
        false,
      )
    })
  })

  test('GivenASaveThatFailedUnexpectedly_WhenReloading_ThenTheMessageGoesAndThePointStays', async () => {
    const list = answering([ROUGH])
    answeringPlacings(() => problem(500, 'UNEXPECTED_ERROR'))
    renderApp({ path: locationPath(ROUGH) })
    await marker('Dana Levi')
    dragMarkerTo(ENTRANCE)
    await userEvent.click(screen.getByRole('button', { name: 'Save location' }))
    const reload = await screen.findByRole('button', { name: 'Reload' })

    await userEvent.click(reload)

    await waitFor(() => {
      expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull()
    })
    expect(list.reads()).toBe(2)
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
      answering([ROUGH])
      answeringPlacings(() => problem(status, code, { customer: ROUGH.customerId }))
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
    const list = answering([ROUGH, NO_MATCH], [NO_MATCH])
    answeringPlacings(stored('"2"'))
    // The list's own page reads it once more with the count of lookups waiting, held back here.
    const count = heldBack(() => HttpResponse.json({ waiting: 0, capReached: false }))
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
    expect(list.reads()).toBe(2)
    count.letGo()
    // A screen reader's announcement holds the same words as the line that shows.
    await screen.findByText('No address lookups waiting.', { ignore: '[role="status"]' })
    expect(list.reads()).toBe(3)
    expect(router.state.location.pathname).toBe('/customers/flagged')
  })

  test('GivenACustomerTheFilterWouldHide_WhenItsPageOpens_ThenItsCardStillShowsChosen', async () => {
    answering([ROUGH, IMPORTED, IMPORTED_TOO])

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
      screen.getByText('2 of 3 flagged customers shown. A flag never blocks the solve.'),
    ).toBeDefined()
  })

  test('GivenTheCards_WhenChoosingAnotherCustomer_ThenItsLocationOpens', async () => {
    answering([ROUGH, NO_MATCH])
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
    // Its map opens at its own place, not where the last customer's was.
    expect(drawnMaps.at(-1)?.initialViewState).toMatchObject(CITY_CENTRE)
    expect(screen.getByRole('button', { name: 'Save location' })).toHaveProperty('disabled', true)
  })

  test('GivenTheCards_WhenChoosingAnotherCustomerByKeyboard_ThenTheFocusStaysOnItsCard', async () => {
    answering([ROUGH, NO_MATCH])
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
    answering([ROUGH])

    renderApp({ path: locationPath(ROUGH) })

    expect(await screen.findByRole('img', { name: 'המיקום של Dana Levi' })).toBeDefined()
    expect(screen.getByRole('heading', { level: 1, name: 'כתובות לבדיקה' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'שמירת המיקום' })).toBeDefined()
  })
})

describe('placementOf', () => {
  test('GivenALngLat_WhenBuildingTheBody_ThenLatitudeAndLongitudeAreNotSwapped', () => {
    expect(placementOf({ lng: 34.7965, lat: 31.2433 })).toEqual({
      latitude: 31.2433,
      longitude: 34.7965,
    })
  })
})
