import type { buildMapStyle } from '@dispatchflow/map-style'
import { act, screen } from '@testing-library/react'
import type { ViewStateChangeEvent } from 'react-map-gl/maplibre'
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
function hasHebrewLabels(style: StyleSpecification): boolean {
  return JSON.stringify(style.layers).includes('"name:he"')
}

describe('BaseMap', () => {
  test('GivenTheMap_WhenRendered_ThenItHasItsAccessibleName', () => {
    renderComponent(<BaseMap />, { language: 'he' })

    expect(screen.getByRole('region', { name: 'מפה' })).toBeDefined()
  })

  test('GivenTheMap_WhenRendered_ThenTheAttributionShowsPoweredByEsri', async () => {
    renderComponent(<BaseMap />)

    expect(await screen.findByText('Powered by Esri')).toBeDefined()
    expect(drawnMaps.at(-1)?.attributionControl).toBe(false)
  })

  test('GivenHebrew_WhenRendered_ThenTheEsriCreditStaysInEsrisEnglishWording', async () => {
    renderComponent(<BaseMap />, { language: 'he' })

    expect(await screen.findByText('Powered by Esri')).toBeDefined()
  })

  test('GivenAMapMovedByTheUser_WhenTheLanguageChanges_ThenTheNewMapOpensWhereTheLastWasLeft', async () => {
    const { i18n } = renderComponent(<BaseMap />)
    await screen.findByText('Powered by Esri')
    const viewState = { longitude: 35.2, latitude: 31.8, zoom: 9 }

    act(() => drawnMaps.at(-1)?.onMoveEnd?.({ viewState } as unknown as ViewStateChangeEvent))
    await act(() => i18n.changeLanguage('he'))

    expect(screen.getByRole('region', { name: 'מפה' })).toBeDefined()
    expect(drawnMaps.at(-1)?.initialViewState).toEqual(viewState)
  })

  test('GivenANarrowMapThatIsDragged_WhenRendered_ThenTheCreditsStayOpen', async () => {
    renderComponent(<BaseMap />)

    expect(await screen.findByText('Powered by Esri')).toBeDefined()
  })

  test('GivenChildren_WhenTheMapIsCreated_ThenTheyRenderOnIt', async () => {
    renderComponent(
      <BaseMap>
        <p>A route</p>
      </BaseMap>,
    )

    expect(await screen.findByText('A route')).toBeDefined()
  })

  test('GivenTheMap_WhenRendered_ThenItDrawsWithTheSetUpMapLibre', async () => {
    const maplibre = await import('maplibre-gl')

    renderComponent(<BaseMap />)

    await expect(drawnMaps.at(-1)?.mapLib).resolves.toBe(maplibre)
  })

  test('GivenTheMap_WhenRendered_ThenItOpensOnCentralBeerSheva', () => {
    renderComponent(<BaseMap />)

    expect(drawnMaps.at(-1)?.initialViewState).toEqual({
      longitude: 34.7913,
      latitude: 31.2518,
      zoom: 12,
    })
  })

  test('GivenAnInitialView_WhenRendered_ThenTheMapOpensThere', () => {
    const view = { latitude: 31.2433, longitude: 34.7965, zoom: 17 }

    renderComponent(<BaseMap initialView={view} />)

    expect(drawnMaps.at(-1)?.initialViewState).toEqual(view)
  })

  test('GivenHebrew_WhenRendered_ThenTheMapsButtonsHaveHebrewNames', async () => {
    renderComponent(<BaseMap />, { language: 'he' })

    expect(await screen.findByRole('button', { name: 'התקרבות' })).toBeDefined()
    expect(screen.getByRole('button', { name: 'התרחקות' })).toBeDefined()
    expect(
      screen.getByRole('button', { name: 'גרירה מסובבת את המפה, לחיצה מחזירה את הצפון למעלה' }),
    ).toBeDefined()
  })

  test('GivenHebrew_WhenRendered_ThenTheMarkersAndPopupsAreLabelledInHebrew', () => {
    renderComponent(<BaseMap />, { language: 'he' })

    expect(drawnMaps.at(-1)?.locale).toMatchObject({
      'Marker.Title': 'סמן במפה',
      'Popup.Close': 'סגירת החלון הקופץ',
    })
  })

  test('GivenTheLanguageChanges_WhenRendered_ThenANewMapIsDrawnInIt', async () => {
    const { i18n } = renderComponent(<BaseMap />)
    expect(await screen.findByRole('button', { name: 'Zoom in' })).toBeDefined()
    expect(hasHebrewLabels(lastStyle())).toBe(false)

    await act(() => i18n.changeLanguage('he'))

    expect(hasHebrewLabels(lastStyle())).toBe(true)
    expect(screen.getByRole('region', { name: 'מפה' })).toBeDefined()
    expect(await screen.findByRole('button', { name: 'התקרבות' })).toBeDefined()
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
  async function importFreshModules() {
    vi.resetModules()
    const maplibre = await import('maplibre-gl')
    const { loadMapLibre } = await import('./loadMapLibre.ts')
    return { maplibre, loadMapLibre }
  }

  test('GivenTwoCallsAtOnce_WhenMapLibreLoads_ThenItIsLoadedAndSetUpOnce', async () => {
    const { maplibre, loadMapLibre } = await importFreshModules()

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
