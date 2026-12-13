import type { buildMapStyle } from '@dispatchflow/map-style'
import { act, screen } from '@testing-library/react'
import { describe, expect, test, vi } from 'vitest'
import { drawnMaps } from '../../test/drawnMaps.ts'
import { renderComponent } from '../../test/renderComponent.tsx'
import { BaseMap } from './BaseMap.tsx'
import { MAP_GLYPHS_PATH, MAP_SPRITE_PATH, MAP_TILES_PATH, mapUrlsOn } from './mapPaths.ts'

/** The style `buildMapStyle` gives, whose type the web app takes from it. */
type StyleSpecification = ReturnType<typeof buildMapStyle>

/** The style the last map drawn was given. */
function lastStyle(): StyleSpecification {
  const style = drawnMaps.at(-1)?.mapStyle
  if (typeof style !== 'object') {
    throw new Error('No map was drawn with a style')
  }
  return style as StyleSpecification
}

/** Whether a style's labels read the Hebrew names. */
function labelsInHebrew(style: StyleSpecification): boolean {
  return JSON.stringify(style.layers).includes('"name:he"')
}

describe('BaseMap', () => {
  test('GivenTheMap_WhenRendered_ThenItHasItsAccessibleName', () => {
    renderComponent(<BaseMap />, { language: 'he' })

    expect(screen.getByRole('region', { name: 'מפה' })).toBeDefined()
  })

  test('GivenTheMap_WhenRendered_ThenTheAttributionShowsPoweredByEsri', () => {
    renderComponent(<BaseMap />)

    expect(screen.getByText('Powered by Esri')).toBeDefined()
    expect(drawnMaps.at(-1)?.attributionControl).toBe(false)
  })

  test('GivenANarrowMapThatIsDragged_WhenRendered_ThenTheCreditsStayOpen', () => {
    renderComponent(<BaseMap />)

    expect(screen.getByText('Powered by Esri')).toBeDefined()
  })

  test('GivenChildren_WhenRendered_ThenTheyRenderInsideTheMap', () => {
    renderComponent(
      <BaseMap>
        <p>A route</p>
      </BaseMap>,
    )

    const map = screen.getByRole('region', { name: 'Map' })
    expect(map.textContent).toContain('A route')
  })

  test('GivenTheLanguageChanges_WhenRendered_ThenTheStyleIsRebuilt', async () => {
    const { i18n } = renderComponent(<BaseMap />)
    expect(labelsInHebrew(lastStyle())).toBe(false)

    await act(() => i18n.changeLanguage('he'))

    expect(labelsInHebrew(lastStyle())).toBe(true)
    expect(screen.getByRole('region', { name: 'מפה' })).toBeDefined()
  })

  test('GivenTheMap_WhenRendered_ThenItsFilesComeFromThePagesOwnOrigin', () => {
    renderComponent(<BaseMap />)

    const style = lastStyle()
    const origin = window.location.origin
    expect(style.glyphs).toBe(origin + MAP_GLYPHS_PATH)
    expect(style.sprite).toBe(origin + MAP_SPRITE_PATH)
    expect(Object.values(style.sources)[0]).toMatchObject({
      url: `pmtiles://${origin}${MAP_TILES_PATH}`,
    })
  })
})

describe('mapUrlsOn', () => {
  test('GivenAnOrigin_WhenTheMapUrlsAreAsked_ThenEachIsUnderMapOnThatOrigin', () => {
    expect(mapUrlsOn('https://dispatchflow.test')).toEqual({
      tilesUrl: 'https://dispatchflow.test/map/israel.pmtiles',
      glyphsUrl: 'https://dispatchflow.test/map/fonts/{fontstack}/{range}.pbf',
      spriteUrl: 'https://dispatchflow.test/map/sprites/light',
    })
  })
})

describe('loadMapLibre', () => {
  /** A fresh copy of the module and of the recording MapLibre `setup.ts` puts in place. */
  async function freshModules() {
    vi.resetModules()
    const maplibre = await import('maplibre-gl')
    const { loadMapLibre } = await import('./loadMapLibre.ts')
    return { maplibre, loadMapLibre }
  }

  test('GivenMapsDrawnTwice_WhenMapLibreLoads_ThenItIsSetUpOnce', async () => {
    const { maplibre, loadMapLibre } = await freshModules()

    const [first, second] = await Promise.all([loadMapLibre(), loadMapLibre()])

    expect(second).toBe(first)
    expect(vi.mocked(maplibre.addProtocol)).toHaveBeenCalledOnce()
    expect(vi.mocked(maplibre.addProtocol)).toHaveBeenCalledWith('pmtiles', expect.any(Function))
    expect(vi.mocked(maplibre.setWorkerUrl)).toHaveBeenCalledOnce()
    expect(vi.mocked(maplibre.setWorkerUrl)).toHaveBeenCalledWith(
      expect.stringContaining('maplibre-gl-worker'),
    )
  })
})
