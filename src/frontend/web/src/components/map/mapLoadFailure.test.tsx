import * as maplibre from 'maplibre-gl'
import { fireEvent, screen } from '@testing-library/react'
import { expect, onTestFinished, test, vi } from 'vitest'
import { renderApp } from '../../test/renderApp.tsx'

// In a file of its own: loadMapLibre keeps one load for the whole module, so a test that drew a map
// before this one would leave MapLibre already loaded.

/** Keeps React's and the router's own reports of the caught error out of the test output. */
function silenceTheErrorReport(): void {
  const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined)
  const warnings = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
  onTestFinished(() => {
    errors.mockRestore()
    warnings.mockRestore()
  })
}

test('GivenMapLibreFailsToLoad_WhenTheMapOpens_ThenTheErrorShowsAndTryAgainDrawsTheMap', async () => {
  silenceTheErrorReport()
  // Setting MapLibre up fails once, as a chunk that can't be fetched would: the load is refused.
  vi.mocked(maplibre.addProtocol).mockImplementationOnce(() => {
    throw new Error('MapLibre could not be set up')
  })

  renderApp({ path: '/plans/2026-12-03' })

  expect(
    await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
  ).toBeDefined()
  expect(screen.queryByRole('region', { name: 'Map' })).toBeNull()

  fireEvent.click(screen.getByRole('button', { name: 'Try again' }))

  expect(await screen.findByRole('region', { name: 'Map' })).toBeDefined()
  expect(vi.mocked(maplibre.addProtocol)).toHaveBeenCalledTimes(2)
})
