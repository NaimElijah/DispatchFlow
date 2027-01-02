import { notifications } from '@mantine/notifications'
import { cleanup, configure } from '@testing-library/react'
import { afterAll, afterEach, beforeAll, beforeEach, vi } from 'vitest'
import { usePlanSelection } from '../features/planning/selectionStore.ts'
import theme from '../styles/theme.css?raw'
import { forgetDrawnMaps } from './drawnMaps.ts'
import { resetHandlersAndCheckRequests, startServer, server } from './server.ts'
import { assertNoStyleElements, removeStyleElements, watchForStyleElements } from './styleCheck.ts'

// Taken before any test can install fake timers, which would leave the yield below pending forever.
const realSetTimeout = globalThis.setTimeout

// How long `findBy…` and `waitFor` wait. Testing Library's 1 s failed the first whole-app test of a
// file on a busy computer, where the first render alone can take that long. What never shows
// still fails, by name, before the test's own 10 s run out (vite.config.ts).
configure({ asyncUtilTimeout: 5_000 })

// jsdom has no matchMedia, and MantineProvider calls it for the colour scheme. This one, as
// Mantine's Vitest guide gives it, matches no media query: the desktop layout, light scheme.
window.matchMedia = (query: string): MediaQueryList => ({
  matches: false,
  media: query,
  onchange: null,
  addListener: () => undefined,
  removeListener: () => undefined,
  addEventListener: () => undefined,
  removeEventListener: () => undefined,
  dispatchEvent: () => false,
})

// jsdom does not scroll: it says so on the console each time the router scrolls a new page to its
// top, and it has no scrollIntoView, which a select calls on the option the arrow keys reach.
// Nothing in a test depends on the scroll position.
window.scrollTo = () => undefined
Element.prototype.scrollIntoView = () => undefined

// jsdom has no ResizeObserver, and Mantine's select and time picker watch their sizes with one.
// jsdom lays nothing out, so this one, as Mantine's Vitest guide gives it, never reports a size.
window.ResizeObserver = class {
  observe(): void {}
  unobserve(): void {}
  disconnect(): void {}
}

// jsdom has no WebGL, so no map draws in a test: every test sees react-map-gl's stand-in, and a
// MapLibre that only records its setup, so no test loads the real library. A browser test in
// `tests/e2e/` draws it.
vi.mock('react-map-gl/maplibre', async () => ({
  ...(await import('./mapLibreStub.tsx')),
  ...(await import('./useMapStub.ts')),
}))
vi.mock('maplibre-gl', () => ({ addProtocol: vi.fn(), setWorkerUrl: vi.fn() }))

beforeAll(() => {
  startServer()
})

/**
 * The theme's own colours, which no stylesheet gives in jsdom. A browser always has them, and the map's
 * layers read them as they mount (`themeColour`), so every planning screen with routes needs them.
 */
const THEME_COLOURS = [...theme.matchAll(/^\s*(--app-color-[\w-]+):\s*(#\w+);/gm)].map(
  ([, name = '', colour = '']) => [name, colour] as const,
)

// From the test's first render, so a <style> element the test adds and removes is caught too.
beforeEach(() => {
  watchForStyleElements()
  const { style } = document.documentElement
  for (const [name, colour] of THEME_COLOURS) {
    style.setProperty(name, colour)
  }
})

/** Resolves after one turn of the event loop, on the real timer whatever a test faked. */
function waitOneEventLoopTurn(): Promise<void> {
  return new Promise((resolve) => realSetTimeout(resolve, 0))
}

/** Runs a step and records what it threw, so that every step runs and every failure is reported. */
function runAndRecordFailure(errors: unknown[], step: () => void): void {
  try {
    step()
  } catch (error) {
    errors.push(error)
  }
}

// Testing Library only unmounts between tests on its own when test globals are enabled; they are
// not. Every step runs, and every step's error is reported: a crash on unmount can't hide a missing
// handler or a <style> element, nor the reverse.
afterEach(async () => {
  const errors: unknown[] = []
  // Before unmounting: what the test left in the document, and what it added and took away.
  runAndRecordFailure(errors, assertNoStyleElements)
  runAndRecordFailure(errors, cleanup)
  removeStyleElements()
  // Mantine keeps its notifications in one store for the whole page, which unmounting leaves full.
  runAndRecordFailure(errors, () => {
    notifications.clean()
    notifications.cleanQueue()
  })
  // What the app writes outside its React tree, which unmounting leaves behind: the language
  // setting, the one thing it keeps in browser storage (ADR-143), the planning screen's selection,
  // and <html>'s language, direction and the tab's title, so no test passes on what an earlier one
  // set.
  localStorage.clear()
  for (const [name] of THEME_COLOURS) {
    document.documentElement.style.removeProperty(name)
  }
  usePlanSelection.setState(usePlanSelection.getInitialState(), true)
  forgetDrawnMaps()
  document.documentElement.removeAttribute('lang')
  document.documentElement.removeAttribute('dir')
  document.title = ''
  // MSW records an unanswered request a few process.nextTick turns after it is sent, and those
  // run only once this hook yields to the event loop. Without the yield, a request sent on unmount,
  // or one the test didn't await, would fail the next test, or none. One timer turn, not a sleep.
  await waitOneEventLoopTurn()
  runAndRecordFailure(errors, resetHandlersAndCheckRequests)
  if (errors.length === 1) {
    throw errors[0]
  }
  if (errors.length > 1) {
    throw new AggregateError(errors, 'More than one step of ending the test failed')
  }
})

// Fails the file for a request that the file's own afterAll sent; one still in flight when the file
// ends is missed.
afterAll(() => {
  try {
    resetHandlersAndCheckRequests()
  } finally {
    server.close()
  }
})
