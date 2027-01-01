import { readFile } from 'node:fs/promises'
import { expect, type Locator, type Page, type Route } from '@playwright/test'

/** A date's planning screen, where the map is. Its plans are answered here, so any date will do. */
const PLANNING_PATH = '/plans/2026-12-30'

/** One tile of central Be'er Sheva, at the zoom the map opens on (fixtures/README.md). */
const TILES_FILE = new URL('./fixtures/beer-sheva.pmtiles', import.meta.url)

/** The side of the square read from the map's middle, clear of its buttons and credits. */
const SAMPLE_SIDE_PX = 200

/**
 * The fixture's tile gives the middle over a thousand colours. A map with no tile drawn is one flat
 * colour, to which words over it add the shades of their smoothed edges.
 */
const FEWEST_COLOURS_OF_A_DRAWN_TILE = 500

/** The start of the path of MapLibre's worker, which the build gives a hash. */
const WORKER_PATH = '/assets/maplibre-gl-worker-'

/** Starts each line in which the worker names something its own policy refused. */
const WORKER_VIOLATION = 'worker violation '

/**
 * Put before the worker's own code. The page's listener hears nothing of what a worker is refused, and
 * the browser reports such a request to nobody else, so the worker says it on the console.
 */
const TELL_OF_VIOLATIONS = `addEventListener('securitypolicyviolation', ({ effectiveDirective, blockedURI }) =>
  console.error('${WORKER_VIOLATION}' + JSON.stringify({ effectiveDirective, blockedURI })));
`

/** What the browser says when it refuses something under the page's policy. */
export interface PolicyViolation {
  readonly effectiveDirective: string
  readonly blockedURI: string
}

/** A page with a map, opened under a policy, and what it has done since. Its lists still grow. */
export interface OpenedMap {
  readonly canvas: Locator
  readonly violations: readonly PolicyViolation[]
  readonly requestedUrls: readonly string[]
  /** The status of each answer to a read of the tiles file. */
  readonly tileStatuses: readonly number[]
  /** The policy the server sent with the worker's file, which is the only one the worker obeys. */
  readonly workerPolicies: readonly (string | undefined)[]
}

/** Answers a call to the core, by the path it was sent to. */
export type CoreAnswer = (route: Route, url: URL) => Promise<void>

/** Opens the planning screen, on a date with no plan, as `openMap` opens a page. */
export function openPlanningMap(page: Page, policy: string): Promise<OpenedMap> {
  return openMap(page, PLANNING_PATH, {
    policy,
    answers: {
      '/api/v1/plans': (route, url) =>
        route.fulfill({ json: { date: url.searchParams.get('date'), plans: [] } }),
    },
  })
}

/**
 * Opens a page with a map, and records every violation of its Content Security Policy and every
 * request from before its first script.
 *
 * Nothing leaves the laptop: the tiles come from the committed fixture, the fonts and sprite answer
 * 404, since the tests read no label, and a request to another origin is recorded and refused.
 *
 * @param path the page's address
 * @param options.policy the policy to send in place of the preview server's own, which it keeps when
 *   left out
 * @param options.answers what answers each call the page makes to the core, by the call's path; any
 *   other call answers 404
 */
export async function openMap(
  page: Page,
  path: string,
  { policy, answers }: { policy?: string; answers: Readonly<Record<string, CoreAnswer>> },
): Promise<OpenedMap> {
  const violations: PolicyViolation[] = []
  const requestedUrls: string[] = []
  const tileStatuses: number[] = []
  const workerPolicies: (string | undefined)[] = []

  await page.exposeFunction('recordViolation', (violation: PolicyViolation) => {
    violations.push(violation)
  })
  await page.addInitScript(() => {
    document.addEventListener('securitypolicyviolation', ({ effectiveDirective, blockedURI }) => {
      const { recordViolation } = window as unknown as {
        recordViolation: (violation: { effectiveDirective: string; blockedURI: string }) => void
      }
      recordViolation({ effectiveDirective, blockedURI })
    })
  })
  page.on('console', (message) => {
    if (message.text().startsWith(WORKER_VIOLATION)) {
      violations.push(JSON.parse(message.text().slice(WORKER_VIOLATION.length)) as PolicyViolation)
    }
  })
  page.on('request', (request) => requestedUrls.push(request.url()))
  page.on('response', (response) => {
    if (new URL(response.url()).pathname === '/map/israel.pmtiles') {
      tileStatuses.push(response.status())
    }
  })

  const tiles = await readFile(TILES_FILE)
  // The first request is for the page itself, so its origin is the app's.
  let appOrigin: string | undefined
  await page.route('**/*', async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    appOrigin ??= url.origin
    if (url.protocol.startsWith('http') && url.origin !== appOrigin) {
      await route.abort('blockedbyclient')
    } else if (request.isNavigationRequest()) {
      const response = await route.fetch()
      const headers = response.headers()
      if (policy !== undefined) {
        headers['content-security-policy'] = policy
      }
      await route.fulfill({ response, headers })
    } else if (url.pathname.startsWith(WORKER_PATH)) {
      const response = await route.fetch()
      workerPolicies.push(response.headers()['content-security-policy'])
      await route.fulfill({ response, body: TELL_OF_VIOLATIONS + (await response.text()) })
    } else if (url.pathname === '/map/israel.pmtiles') {
      await answerRange(route, tiles)
    } else if (Object.hasOwn(answers, url.pathname)) {
      await answers[url.pathname](route, url)
    } else if (url.pathname.startsWith('/map/') || url.pathname.startsWith('/api/')) {
      await route.fulfill({ status: 404 })
    } else {
      await route.continue()
    }
  })

  await page.goto(path)
  return {
    canvas: page.getByRole('region', { name: 'Map', exact: true }),
    violations,
    requestedUrls,
    tileStatuses,
    workerPolicies,
  }
}

/** Whether the map's middle shows a drawn tile. */
export async function isMapDrawn(page: Page, { canvas }: OpenedMap): Promise<boolean> {
  return (await countColoursInTheMiddle(page, canvas)) >= FEWEST_COLOURS_OF_A_DRAWN_TILE
}

/** Waits until the map has read its tiles by range and drawn one, which takes its worker. */
export async function expectMapDrawn(page: Page, map: OpenedMap): Promise<void> {
  await expect(map.canvas).toBeVisible()
  await expect
    .poll(() => countColoursInTheMiddle(page, map.canvas), {
      message: 'colours in the map’s middle',
    })
    .toBeGreaterThanOrEqual(FEWEST_COLOURS_OF_A_DRAWN_TILE)
  expect(new Set(map.tileStatuses)).toEqual(new Set([206]))
}

/** Answers a read of part of a file as the tiles service does, which `pmtiles` depends on. */
async function answerRange(route: Route, file: Buffer): Promise<void> {
  const range = /^bytes=(\d+)-(\d+)$/.exec(route.request().headers().range ?? '')
  if (range === null) {
    throw new Error('the map asked for its whole tiles file, not for a range of it')
  }
  const start = Number(range[1])
  const end = Math.min(Number(range[2]), file.length - 1)
  await route.fulfill({
    status: 206,
    contentType: 'application/octet-stream',
    headers: { 'Content-Range': `bytes ${start}-${end}/${file.length}` },
    body: file.subarray(start, end + 1),
  })
}

/**
 * How many colours a square in the canvas's middle shows. Read from a screenshot, because WebGL
 * clears its own buffer once a frame is on the screen.
 */
async function countColoursInTheMiddle(page: Page, canvas: Locator): Promise<number> {
  const box = await canvas.boundingBox()
  if (box === null) {
    return 0
  }
  const screenshot = await page.screenshot({
    clip: {
      x: box.x + (box.width - SAMPLE_SIDE_PX) / 2,
      y: box.y + (box.height - SAMPLE_SIDE_PX) / 2,
      width: SAMPLE_SIDE_PX,
      height: SAMPLE_SIDE_PX,
    },
  })
  return page.evaluate(async (png) => {
    const bytes = Uint8Array.from(atob(png), (character) => character.charCodeAt(0))
    const image = await createImageBitmap(new Blob([bytes], { type: 'image/png' }))
    const context = new OffscreenCanvas(image.width, image.height).getContext('2d')
    if (context === null) {
      throw new Error('the browser gave no 2D canvas to read the screenshot with')
    }
    context.drawImage(image, 0, 0)
    const { data } = context.getImageData(0, 0, image.width, image.height)
    return new Set(new Uint32Array(data.buffer)).size
  }, screenshot.toString('base64'))
}
