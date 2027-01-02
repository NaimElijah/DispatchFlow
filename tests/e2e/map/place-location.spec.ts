import { expect, test, type Locator, type Page } from '@playwright/test'
import { expectMapDrawn, openMap, type OpenedMap } from './openMap.ts'

/** Where the page opens the map for a customer with no location: central Be'er Sheva, at zoom 12. */
const CITY_CENTRE = { latitude: 31.2518, longitude: 34.7913 }

/** How far MapLibre moves the map for one press of an arrow key. */
const ARROW_KEY_STEP_PX = 100

/** The degrees of longitude in a pixel at zoom 12: the world is 512 px wide at zoom 0, and doubles. */
const DEGREES_PER_PX = 360 / (512 * 2 ** 12)

/**
 * A customer with no location, whose map opens where the tile fixture is. Its name and address are
 * made up.
 */
const CUSTOMER = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'Avi Cohen',
  address: 'Rager 99, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

/** What a 1366×768 laptop leaves of its screen to a page in a browser's window. */
const LAPTOP_WINDOW = { width: 1366, height: 650 }

/** Enough other customers for a list longer than the laptop window, before this one by name. */
const OTHER_CUSTOMERS = Array.from({ length: 29 }, (_, index) => ({
  ...CUSTOMER,
  customerId: `0190a5e2-0000-7000-8000-0000000001${String(index).padStart(2, '0')}`,
  name: `Another customer ${index + 1}`,
}))

/** One placing of a location, as the core would get it. */
interface SentPlacing {
  readonly ifMatch: string | undefined
  readonly body: { readonly latitude: number; readonly longitude: number }
}

/**
 * Opens the customer's location page, and records each placing it sends.
 *
 * @param options.others the flagged customers listed before this one, none when left out
 * @param options.refusal the code the core refuses a placing with; when left out, the core stores
 *   the placing
 */
async function openLocationPage(
  page: Page,
  { others = [], refusal }: { others?: readonly (typeof CUSTOMER)[]; refusal?: string } = {},
): Promise<{ sent: SentPlacing[]; map: OpenedMap }> {
  const sent: SentPlacing[] = []
  const map = await openMap(page, `/customers/${CUSTOMER.customerId}/location`, {
    answers: {
      '/api/v1/customers/flagged': (route) =>
        route.fulfill({ json: { customers: sent.length === 0 ? [...others, CUSTOMER] : others } }),
      [`/api/v1/customers/${CUSTOMER.customerId}/location`]: async (route) => {
        const request = route.request()
        expect(request.method()).toBe('PUT')
        sent.push({
          ifMatch: request.headers()['if-match'],
          body: request.postDataJSON() as SentPlacing['body'],
        })
        await (refusal === undefined
          ? route.fulfill({ status: 204, headers: { ETag: '"1"' } })
          : route.fulfill({
              status: 422,
              contentType: 'application/problem+json',
              json: {
                type: 'about:blank',
                title: refusal,
                status: 422,
                code: refusal,
                params: {},
                traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
              },
            }))
      },
      // The list's own page, which opens after the save, asks how many lookups still wait.
      '/api/v1/customers/geocoding-backlog': (route) =>
        route.fulfill({ json: { waiting: 0, capReached: false } }),
    },
  })
  await expectMapDrawn(page, map)
  return { sent, map }
}

/** Presses Tab until a control has the focus, as a user with no mouse reaches it. */
async function tabTo(page: Page, control: Locator): Promise<void> {
  const MOST_STOPS = 30
  for (let stop = 0; stop < MOST_STOPS; stop += 1) {
    await page.keyboard.press('Tab')
    if (await control.evaluate((element) => element === document.activeElement)) {
      return
    }
  }
  throw new Error(`Tab did not reach ${control.toString()} in ${MOST_STOPS} stops`)
}

/** Where a point of the map is in the window, given as shares of the map's width and height. */
async function pointOnMap(
  { canvas }: OpenedMap,
  across: number,
  down: number,
): Promise<{ x: number; y: number }> {
  const box = await canvas.boundingBox()
  if (box === null) {
    throw new Error('the map is not shown')
  }
  return { x: box.x + box.width * across, y: box.y + box.height * down }
}

/** Waits until the marker's tip is at a point of the window, to within 2 px. */
async function expectMarkerAt(page: Page, point: { x: number; y: number }): Promise<void> {
  await expect
    .poll(async () => {
      // The marker is a square turned by 45°, so its box's lowest point is its tip.
      const box = await page.getByTestId('customer-location-marker').boundingBox()
      return box && Math.hypot(box.x + box.width / 2 - point.x, box.y + box.height - point.y)
    })
    .toBeLessThan(2)
}

/** Where an element's middle is in the window, from its left and top edges. */
async function middleOf(element: Locator): Promise<{ x: number; y: number }> {
  const box = await element.boundingBox()
  if (box === null) {
    throw new Error(`${element.toString()} is not shown`)
  }
  return { x: box.x + box.width / 2, y: box.y + box.height / 2 }
}

test('GivenOnlyTheKeyboard_WhenPlacingALocation_ThenThePutCarriesTheMapCentre', async ({
  page,
}) => {
  const { sent, map } = await openLocationPage(page)
  const { canvas } = map
  const marker = page.getByTestId('customer-location-marker')

  await tabTo(page, page.getByRole('button', { name: 'Choose on the map' }))
  await page.keyboard.press('Enter')
  await tabTo(page, canvas)
  await expect(canvas).toHaveCSS('outline-style', 'solid')
  const start = await middleOf(marker)
  await page.keyboard.press('ArrowRight')
  // The map glides there, and the marker, still at the old place, goes with it.
  await expect
    .poll(async () => start.x - (await middleOf(marker)).x, { message: 'the map’s move, in px' })
    .toBeCloseTo(ARROW_KEY_STEP_PX, 2)
  await tabTo(page, page.getByRole('button', { name: "Use the map's centre" }))
  await page.keyboard.press('Enter')
  await tabTo(page, page.getByRole('button', { name: 'Save location' }))
  await page.keyboard.press('Enter')

  await expect(page.getByText('The location is saved.')).toBeVisible()
  expect(sent).toHaveLength(1)
  expect(sent[0].ifMatch).toBe('"0"')
  // To about half a metre, which is 0.03 px: the wait above is what lets the glide end.
  expect(sent[0].body.latitude).toBeCloseTo(CITY_CENTRE.latitude, 5)
  expect(sent[0].body.longitude).toBeCloseTo(
    CITY_CENTRE.longitude + ARROW_KEY_STEP_PX * DEGREES_PER_PX,
    5,
  )
  expect(map.violations).toEqual([])
})

test('GivenChooseModeOn_WhenTheMapIsClickedOnce_ThenTheMarkersTipIsWhereTheClickWas', async ({
  page,
}) => {
  const { map } = await openLocationPage(page)
  const click = await pointOnMap(map, 1 / 4, 1 / 3)

  await page.getByRole('button', { name: 'Choose on the map' }).click()
  await page.mouse.click(click.x, click.y)

  await expectMarkerAt(page, click)
  await expect(page.getByRole('button', { name: 'Save location' })).toBeEnabled()
})

test('GivenChooseModeOn_WhenAClickIsJustOffTheMiddle_ThenItPlacesThereThroughTheCrosshair', async ({
  page,
}) => {
  const { map } = await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const middle = await pointOnMap(map, 1 / 2, 1 / 2)
  // On the crosshair's lower arm, clear of the marker, whose tip is at the middle.
  const click = { x: middle.x, y: middle.y + 12 }

  await page.mouse.click(click.x, click.y)

  await expectMarkerAt(page, click)
})

test('GivenChooseModeOn_WhenTheMarkerIsDraggedAwayAndPutBack_ThenItStaysWhereItWasPut', async ({
  page,
}) => {
  const { map } = await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const tip = await pointOnMap(map, 1 / 2, 1 / 2)
  const head = await middleOf(page.getByTestId('customer-location-marker'))

  await page.mouse.move(head.x, head.y)
  await page.mouse.down()
  await page.mouse.move(head.x + 80, head.y + 60, { steps: 4 })
  await page.mouse.move(head.x, head.y, { steps: 4 })
  await page.mouse.up()

  await expect(page.getByRole('button', { name: 'Save location' })).toBeEnabled()
  await expectMarkerAt(page, tip)
})

test('GivenChooseModeOn_WhenTheMarkerItselfIsClicked_ThenTheLocationStays', async ({ page }) => {
  await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const head = await middleOf(page.getByTestId('customer-location-marker'))

  await page.mouse.click(head.x, head.y)

  await expect(page.getByRole('button', { name: 'Save location' })).toBeDisabled()
})

test('GivenChooseModeOn_WhenTheMapIsPanned_ThenNothingIsPlaced', async ({ page }) => {
  const { map } = await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const marker = page.getByTestId('customer-location-marker')
  const before = await middleOf(marker)
  const from = await pointOnMap(map, 1 / 4, 1 / 3)

  await page.mouse.move(from.x, from.y)
  await page.mouse.down()
  await page.mouse.move(from.x + 60, from.y + 40, { steps: 4 })
  await page.mouse.up()

  await expect.poll(async () => (await middleOf(marker)).x - before.x).toBeGreaterThan(50)
  await expect(page.getByRole('button', { name: 'Save location' })).toBeDisabled()
})

test('GivenChooseModeOn_WhenTheMapIsDoubleClicked_ThenItPlacesThereAndTheMapStays', async ({
  page,
}) => {
  const { sent, map } = await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const click = await pointOnMap(map, 1 / 4, 1 / 3)

  await page.mouse.dblclick(click.x, click.y)

  await expectMarkerAt(page, click)
  // A zoom towards the click would move the map's middle.
  await page.getByRole('button', { name: "Use the map's centre" }).click()
  await page.getByRole('button', { name: 'Save location' }).click()
  await expect(page.getByText('The location is saved.')).toBeVisible()
  expect(sent[0].body.latitude).toBeCloseTo(CITY_CENTRE.latitude, 5)
  expect(sent[0].body.longitude).toBeCloseTo(CITY_CENTRE.longitude, 5)
})

test('GivenALongListOnALaptop_WhenTheLastCustomersPageOpens_ThenItsCardIsInSight', async ({
  page,
}) => {
  await page.setViewportSize(LAPTOP_WINDOW)
  await openLocationPage(page, { others: OTHER_CUSTOMERS })

  const card = page.getByRole('listitem').filter({ hasText: CUSTOMER.name })
  await expect(card).toBeInViewport({ ratio: 1 })
  expect(await page.evaluate(() => window.scrollY)).toBe(0)
})

test('GivenALongListOnALaptop_WhenTheSaveIsRefused_ThenSaveAndCancelStayInSightAndTheMapStays', async ({
  page,
}) => {
  await page.setViewportSize(LAPTOP_WINDOW)
  const { map } = await openLocationPage(page, {
    others: OTHER_CUSTOMERS,
    refusal: 'OUTSIDE_SERVICE_AREA',
  })
  await page.getByRole('button', { name: 'Choose on the map' }).click()
  const click = await pointOnMap(map, 1 / 4, 1 / 3)
  await page.mouse.click(click.x, click.y)
  const before = await map.canvas.boundingBox()

  await page.getByRole('button', { name: 'Save location' }).click()
  await expect(page.getByText(/^This point is outside the area/)).toBeVisible()

  for (const name of ['Save location', 'Cancel']) {
    await expect(page.getByRole('button', { name })).toBeInViewport({ ratio: 1 })
  }
  expect(await map.canvas.boundingBox()).toEqual(before)
})

test('GivenChooseModeOn_WhenLookingAtTheMap_ThenTheCrosshairMarksItsMiddle', async ({ page }) => {
  await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()

  const cross = await middleOf(page.getByTestId('map-centre-crosshair'))
  const map = await middleOf(page.getByRole('region', { name: 'Map', exact: true }))

  expect(Math.abs(cross.x - map.x)).toBeLessThan(1)
  expect(Math.abs(cross.y - map.y)).toBeLessThan(1)
})

test('GivenTheMode_WhenItTurnsOnAndOff_ThenThePointerOverTheMapFollows', async ({ page }) => {
  const { map } = await openLocationPage(page)
  const toggle = page.getByRole('button', { name: 'Choose on the map' })
  await expect(map.canvas).toHaveCSS('cursor', 'grab')

  await toggle.click()
  await expect(map.canvas).toHaveCSS('cursor', 'crosshair')

  await toggle.click()
  await expect(map.canvas).toHaveCSS('cursor', 'grab')
})
