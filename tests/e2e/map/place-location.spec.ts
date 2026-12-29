import { expect, test, type Locator, type Page } from '@playwright/test'
import { expectMapDrawn, openMap } from './openMap.ts'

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

/** One placing of a location, as the core would get it. */
interface SentPlacing {
  readonly ifMatch: string | undefined
  readonly body: { readonly latitude: number; readonly longitude: number }
}

/** Opens the customer's location page, and records each placing it sends. */
async function openLocationPage(page: Page): Promise<SentPlacing[]> {
  const sent: SentPlacing[] = []
  const map = await openMap(page, `/customers/${CUSTOMER.customerId}/location`, {
    answers: {
      '/api/v1/customers/flagged': (route) =>
        route.fulfill({ json: { customers: sent.length === 0 ? [CUSTOMER] : [] } }),
      [`/api/v1/customers/${CUSTOMER.customerId}/location`]: async (route) => {
        const request = route.request()
        expect(request.method()).toBe('PUT')
        sent.push({
          ifMatch: request.headers()['if-match'],
          body: request.postDataJSON() as SentPlacing['body'],
        })
        await route.fulfill({ status: 204, headers: { ETag: '"1"' } })
      },
      // The list's own page, which opens after the save, asks how many lookups still wait.
      '/api/v1/customers/geocoding-backlog': (route) =>
        route.fulfill({ json: { waiting: 0, capReached: false } }),
    },
  })
  await expectMapDrawn(page, map)
  return sent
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

/** Where an element's middle is, from the window's start edge. */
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
  const sent = await openLocationPage(page)
  const canvas = page.getByRole('region', { name: 'Map', exact: true })
  const marker = page.getByTestId('customer-location-marker')

  await tabTo(page, page.getByRole('button', { name: 'Choose on the map' }))
  await page.keyboard.press('Enter')
  await tabTo(page, canvas)
  const start = await middleOf(marker)
  await page.keyboard.press('ArrowRight')
  // The map glides there, and the marker, still at the old place, goes with it.
  await expect
    .poll(async () => start.x - (await middleOf(marker)).x, { message: 'the map’s move, in px' })
    .toBeCloseTo(ARROW_KEY_STEP_PX, 0)
  await tabTo(page, page.getByRole('button', { name: "Use the map's centre" }))
  await page.keyboard.press('Enter')
  await tabTo(page, page.getByRole('button', { name: 'Save location' }))
  await page.keyboard.press('Enter')

  await expect(page.getByText('The location is saved.')).toBeVisible()
  expect(sent).toHaveLength(1)
  expect(sent[0].ifMatch).toBe('"0"')
  // To about a metre: the map glides, so its end is not exact to the last digit.
  expect(sent[0].body.latitude).toBeCloseTo(CITY_CENTRE.latitude, 5)
  expect(sent[0].body.longitude).toBeCloseTo(
    CITY_CENTRE.longitude + ARROW_KEY_STEP_PX * DEGREES_PER_PX,
    5,
  )
})

test('GivenChooseModeOn_WhenTheMapIsClickedOnce_ThenTheMarkersTipIsWhereTheClickWas', async ({
  page,
}) => {
  await openLocationPage(page)
  const box = await page.getByRole('region', { name: 'Map', exact: true }).boundingBox()
  if (box === null) {
    throw new Error('the map is not shown')
  }
  const click = { x: box.x + box.width / 4, y: box.y + box.height / 3 }

  await page.getByRole('button', { name: 'Choose on the map' }).click()
  await page.mouse.click(click.x, click.y)

  // The marker is a square turned by 45°, so its box's lowest point is its tip.
  const tip = async () => {
    const marker = await page.getByTestId('customer-location-marker').boundingBox()
    return marker && { x: marker.x + marker.width / 2, y: marker.y + marker.height }
  }
  await expect.poll(async () => Math.abs(((await tip())?.x ?? 0) - click.x)).toBeLessThan(2)
  await expect.poll(async () => Math.abs(((await tip())?.y ?? 0) - click.y)).toBeLessThan(2)
  await expect(page.getByRole('button', { name: 'Save location' })).toBeEnabled()
})

test('GivenChooseModeOn_WhenLookingAtTheMap_ThenTheCrosshairMarksItsMiddle', async ({ page }) => {
  await openLocationPage(page)
  await page.getByRole('button', { name: 'Choose on the map' }).click()

  const cross = await middleOf(page.getByTestId('map-centre-crosshair'))
  const map = await middleOf(page.getByRole('region', { name: 'Map', exact: true }))

  expect(Math.abs(cross.x - map.x)).toBeLessThan(1)
  expect(Math.abs(cross.y - map.y)).toBeLessThan(1)
})
