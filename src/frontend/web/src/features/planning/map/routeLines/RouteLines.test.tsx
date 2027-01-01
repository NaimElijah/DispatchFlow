import { MAX_ROUTE_INDEX, routeColour } from '@dispatchflow/map-style'
import { act, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ComponentProps, ReactNode } from 'react'
import type { LayerProps, SourceProps } from 'react-map-gl/maplibre'
import { beforeEach, describe, expect, it, onTestFinished, vi } from 'vitest'
import { AppProviders } from '../../../../AppProviders.tsx'
import theme from '../../../../styles/theme.css?raw'
import { BaseMap } from '../../../../components/map/BaseMap.tsx'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import { drawnMaps, drawnOnMaps } from '../../../../test/drawnMaps.ts'
import { renderComponent } from '../../../../test/renderComponent.tsx'
import {
  fireOnLayer,
  imageOnMap,
  isListenedToOnLayer,
  isListenedToOnMap,
} from '../../../../test/useMapStub.ts'
import { DROPPED_ORDERS_RING, DroppedOrderSigns } from '../DroppedOrderSigns.tsx'
import { ROUTE_LAYERS } from './routeLayers.ts'
import { RouteLines } from './RouteLines.tsx'
import { SAMPLE_DATE, SAMPLE_ROUTES, SAMPLE_STOPS } from './routeLines.fixtures.ts'
import { toRouteLinesGeoJson, toRouteStopsGeoJson } from './toRouteLinesGeoJson.ts'

const DATE = SAMPLE_DATE as DeliveryDate

/** How strongly a route that isn't the chosen one is drawn. */
const FADED = 0.35

/** The theme's own colours, which the layers read and no stylesheet gives in a test. */
const THEME = new Map(
  [...theme.matchAll(/^\s*(--app-color-[\w-]+):\s*(#\w+);/gm)].map(([, name, colour]) => [
    name,
    colour,
  ]),
)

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

type Props = ComponentProps<typeof RouteLines>

/** What a test gives the layer in place of the samples, and what else it draws on the map. */
type Drawing = Partial<Props> & {
  readonly drawnBefore?: ReactNode
  readonly drawnAfter?: ReactNode
}

function mapWith({ drawnBefore, drawnAfter, ...given }: Drawing) {
  // `Partial` lets a test leave out a prop that the layer's own type asks for beside another.
  const props = { routes: SAMPLE_ROUTES, stops: SAMPLE_STOPS, date: DATE, ...given } as Props
  return (
    <BaseMap>
      {drawnBefore}
      <RouteLines {...props} />
      {drawnAfter}
    </BaseMap>
  )
}

/** Draws the samples on a map, and waits until the layer listens to it, which it does last. */
async function draw(drawing: Drawing = {}) {
  const { rerender, unmount, i18n, queryClient } = renderComponent(mapWith(drawing))
  await waitFor(() => {
    expect(isListenedToOnLayer('click', ROUTE_LAYERS.stop)).toBe(true)
  })
  return {
    unmount,
    i18n,
    /** Draws it again on the same map, with other props. */
    redraw: (next: Drawing) => {
      rerender(
        <AppProviders i18n={i18n} queryClient={queryClient}>
          {mapWith(next)}
        </AppProviders>,
      )
    },
  }
}

/** The props a layer last rendered with. */
function layer(id: string): LayerProps {
  const found = drawnOnMaps.layers.findLast((drawn) => drawn.id === id)
  if (found === undefined) {
    throw new Error(`no layer ${id} was drawn`)
  }
  return found
}

/** A layer's layout and paint together, whose names never meet. */
function styleOf(id: string): Record<string, unknown> {
  const { layout, paint } = layer(id) as { readonly layout?: object; readonly paint?: object }
  return { ...layout, ...paint }
}

/** What a source last rendered with. Every source here is GeoJSON, the kind that holds its data. */
function source(id: string) {
  return drawnOnMaps.sources.findLast((drawn) => drawn.id === id) as
    Extract<SourceProps, { type: 'geojson' }> | undefined
}

/**
 * What an expression comes to for a feature, as MapLibre works it out, for the operators these layers
 * use where a value depends on the choice.
 */
function evaluateExpression(expression: unknown, properties: Record<string, unknown>): unknown {
  if (!Array.isArray(expression)) {
    return expression
  }
  const [operator, ...operands] = expression as [string, ...unknown[]]
  if (operator === 'get') {
    return properties[String(operands[0])]
  }
  const values = operands.map((operand) => evaluateExpression(operand, properties))
  switch (operator) {
    case '==':
      return values[0] === values[1]
    case 'case':
      return values[0] === true ? values[1] : values[2]
    case '+':
      return Number(values[0]) + Number(values[1])
    case '-':
      return -Number(values[0])
    default:
      throw new Error(`no test reads the operator ${operator}`)
  }
}

/** What a layer's style gives each feature its source holds, in the source's order. */
function valuesOf(id: string, name: string): unknown[] {
  const isOfStops = id === ROUTE_LAYERS.stop || id === ROUTE_LAYERS.number
  const { features } = source(isOfStops ? 'route-stops' : 'route-lines')?.data as {
    readonly features: readonly { readonly properties: Record<string, unknown> }[]
  }
  return features.map(({ properties }) => evaluateExpression(styleOf(id)[name], properties))
}

function clickStop(stopId: string) {
  act(() => {
    fireOnLayer('click', ROUTE_LAYERS.stop, { features: [{ properties: { stopId } }] })
  })
}

/** Clicks where stops overlap. MapLibre lists them in no sure order when they are of two of its tiles. */
function clickWhereStopsOverlap(...stopIds: string[]) {
  const { features } = toRouteStopsGeoJson(SAMPLE_STOPS)
  act(() => {
    fireOnLayer('click', ROUTE_LAYERS.stop, {
      features: stopIds.flatMap((id) =>
        features
          .filter(({ properties }) => properties.stopId === id)
          .map(({ properties }) => ({ properties: { ...properties } })),
      ),
    })
  })
}

function closeButton() {
  return screen.getByRole('button', { name: 'Close popup' })
}

const mapCanvas = () => screen.getByRole('region')

describe('the route lines', () => {
  it('GivenRoutes_WhenRendered_ThenOneSourceAndItsLineLabelAndCasingLayersRender', async () => {
    await draw()

    expect(source('route-lines')).toMatchObject({
      type: 'geojson',
      data: toRouteLinesGeoJson(SAMPLE_ROUTES),
    })
    expect(layer(ROUTE_LAYERS.casing).type).toBe('line')
    expect(layer(ROUTE_LAYERS.line).type).toBe('line')
    expect(layer(ROUTE_LAYERS.label)).toMatchObject({
      type: 'symbol',
      layout: { 'symbol-placement': 'line', 'text-field': ['get', 'label'] },
    })
  })

  it('GivenStops_WhenRendered_ThenTheStopsSourceHasACircleLayerAndASymbolLayerWithTheSequenceNumber', async () => {
    await draw()

    expect(source('route-stops')).toMatchObject({
      type: 'geojson',
      data: toRouteStopsGeoJson(SAMPLE_STOPS),
    })
    expect(layer(ROUTE_LAYERS.stop).type).toBe('circle')
    expect(layer(ROUTE_LAYERS.number)).toMatchObject({
      type: 'symbol',
      layout: { 'text-field': ['to-string', ['get', 'sequence']] },
    })
  })

  it('GivenOtherRoutesAndStops_WhenTheyArrive_ThenTheMapDrawsThem', async () => {
    const { redraw } = await draw()
    const routes = SAMPLE_ROUTES.slice(1)
    const stops = SAMPLE_STOPS.slice(3)

    redraw({ routes, stops })

    expect(source('route-lines')?.data).toEqual(toRouteLinesGeoJson(routes))
    expect(source('route-stops')?.data).toEqual(toRouteStopsGeoJson(stops))
  })

  it('GivenTheLayers_WhenRendered_ThenTheyDrawFromTheCasingUpToTheNumbers', async () => {
    await draw()

    const order = Object.values(ROUTE_LAYERS)
    expect(drawnOnMaps.layers.slice(-order.length).map(({ id }) => id)).toEqual(order)
  })

  it('GivenTheLineLayer_WhenRendered_ThenItsColourExpressionCoversEveryIndex', async () => {
    await draw()

    const colour = styleOf(ROUTE_LAYERS.line)['line-color']
    const expected = Array.from({ length: MAX_ROUTE_INDEX }, (_, at) => [
      at + 1,
      routeColour(at + 1),
    ]).flat()
    expect(colour).toEqual(['match', ['get', 'index'], ...expected, expect.any(String)])
    // A stop's edge and a route's label are in the route's colour too.
    expect(styleOf(ROUTE_LAYERS.stop)['circle-stroke-color']).toEqual(colour)
    expect(styleOf(ROUTE_LAYERS.label)['text-color']).toEqual(colour)
  })

  it('GivenTheTheme_WhenRendered_ThenTheCasingAndTheStopsAreInItsColours', async () => {
    await draw()

    const card = THEME.get('--app-color-card')
    expect(styleOf(ROUTE_LAYERS.casing)['line-color']).toBe(card)
    expect(styleOf(ROUTE_LAYERS.stop)['circle-color']).toBe(card)
    expect(styleOf(ROUTE_LAYERS.stop)['circle-stroke-width']).toBeGreaterThan(0)
    expect(styleOf(ROUTE_LAYERS.label)['text-halo-color']).toBe(card)
    expect(styleOf(ROUTE_LAYERS.number)['text-color']).toBe(THEME.get('--app-color-text'))
  })

  it('GivenTheLabelsAndTheNumbers_WhenRendered_ThenTheirFontIsOneTheBasemapUses', async () => {
    await draw()

    // `just data` copies the basemap's fonts and no other.
    const { layers } = drawnMaps.at(-1)?.mapStyle as { readonly layers: unknown }
    for (const id of [ROUTE_LAYERS.label, ROUTE_LAYERS.number]) {
      expect(JSON.stringify(layers)).toContain(JSON.stringify(styleOf(id)['text-font']))
    }
  })

  it('GivenARoadThatRunsNorth_WhenRendered_ThenTheRoutesLabelStaysUpright', async () => {
    await draw()

    expect(styleOf(ROUTE_LAYERS.label)['text-rotation-alignment']).toBe('viewport')
  })

  it('GivenNoSelectedRoute_WhenRendered_ThenEveryRouteIsAtFullStrength', async () => {
    await draw()

    for (const id of [ROUTE_LAYERS.casing, ROUTE_LAYERS.line]) {
      expect(valuesOf(id, 'line-opacity')).toEqual([1, 1, 1])
    }
    expect(valuesOf(ROUTE_LAYERS.line, 'line-width')).toEqual([4, 4, 4])
    expect(valuesOf(ROUTE_LAYERS.casing, 'line-width')).toEqual([8, 8, 8])
    expect(new Set(valuesOf(ROUTE_LAYERS.stop, 'circle-stroke-opacity'))).toEqual(new Set([1]))
  })

  it('GivenASelectedRoute_WhenRendered_ThenTheOtherRoutesAreFaded', async () => {
    await draw({ selectedRoute: SAMPLE_ROUTES[1]?.routeId })

    expect(valuesOf(ROUTE_LAYERS.line, 'line-opacity')).toEqual([FADED, 1, FADED])
    expect(valuesOf(ROUTE_LAYERS.line, 'line-width')).toEqual([4, 7, 4])
    // The casing goes with its line, and shows on both sides of it.
    expect(valuesOf(ROUTE_LAYERS.casing, 'line-opacity')).toEqual([FADED, 1, FADED])
    expect(valuesOf(ROUTE_LAYERS.casing, 'line-width')).toEqual([8, 11, 8])
    // Its stops stay at full strength, and the others' fade, as the design's picture draws them.
    expect(valuesOf(ROUTE_LAYERS.stop, 'circle-stroke-opacity')).toEqual([
      ...[FADED, FADED, FADED],
      ...[1, 1],
      ...[FADED, FADED],
    ])
    // Labels and numbers stay readable on a faded route (FR-240).
    expect(styleOf(ROUTE_LAYERS.label)).not.toHaveProperty('text-opacity')
    expect(styleOf(ROUTE_LAYERS.number)).not.toHaveProperty('text-opacity')
  })

  it('GivenASelectedRoute_WhenItSharesARoad_ThenItAndItsStopsDrawOverTheOthers', async () => {
    await draw({ selectedRoute: SAMPLE_ROUTES[0]?.routeId })

    for (const id of [ROUTE_LAYERS.casing, ROUTE_LAYERS.line]) {
      const [chosen, ...others] = valuesOf(id, 'line-sort-key').map(Number)
      expect(chosen).toBeGreaterThan(Math.max(...others))
    }
    // Where two labels meet, MapLibre keeps the one of the lower key.
    const [chosenLabel, ...otherLabels] = valuesOf(ROUTE_LAYERS.label, 'symbol-sort-key').map(
      Number,
    )
    expect(chosenLabel).toBeLessThan(Math.min(...otherLabels))
    const heights = valuesOf(ROUTE_LAYERS.stop, 'circle-sort-key').map(Number)
    expect(Math.min(...heights.slice(0, 3))).toBeGreaterThan(Math.max(...heights.slice(3)))
  })

  it('GivenRoutes1And3Alone_When3IsSelected_ThenItAloneStandsOut', async () => {
    const isDrawn = ({ index }: { readonly index: number }) => index !== 2
    await draw({
      routes: SAMPLE_ROUTES.filter(isDrawn),
      stops: SAMPLE_STOPS.filter(isDrawn),
      selectedRoute: SAMPLE_ROUTES[2]?.routeId,
    })

    expect(valuesOf(ROUTE_LAYERS.line, 'line-opacity')).toEqual([FADED, 1])
    expect(valuesOf(ROUTE_LAYERS.stop, 'circle-stroke-opacity')).toEqual([
      ...[FADED, FADED, FADED],
      ...[1, 1],
    ])
  })

  it('GivenASelectedRouteWithNoLine_WhenRendered_ThenItsStopsStandOutAndTheOtherRoutesFade', async () => {
    await draw({
      routes: SAMPLE_ROUTES.slice(1),
      selectedRoute: SAMPLE_ROUTES[0]?.routeId,
    })

    expect(valuesOf(ROUTE_LAYERS.line, 'line-opacity')).toEqual([FADED, FADED])
    expect(valuesOf(ROUTE_LAYERS.stop, 'circle-stroke-opacity')).toEqual([
      ...[1, 1, 1],
      ...[FADED, FADED, FADED, FADED],
    ])
  })

  it('GivenStopsOnTopOfEachOther_WhenRendered_ThenOnlyTheTopOnesNumberShows', async () => {
    await draw({ selectedRoute: SAMPLE_ROUTES[0]?.routeId })

    // Each stop takes its circle's room, its own number showing or not, and no number shows in a
    // room that is taken.
    const number = styleOf(ROUTE_LAYERS.number)
    const width = 2 * Number(styleOf(ROUTE_LAYERS.stop)['circle-radius'])
    expect(imageOnMap(String(number['icon-image']))).toMatchObject({ width, height: width })
    expect(number).toMatchObject({ 'icon-allow-overlap': true, 'text-optional': true })
    for (const name of ['text-allow-overlap', 'text-ignore-placement', 'icon-ignore-placement']) {
      expect(number[name] ?? false).toBe(false)
    }
    // MapLibre draws a circle of a higher key on top, and gives the room to a number of a lower one.
    const featuresTopFirst = (id: string, name: string, direction: 1 | -1) =>
      valuesOf(id, name)
        .map((key, at) => ({ at, key: Number(key) * direction }))
        .sort((one, other) => one.key - other.key)
    const circles = featuresTopFirst(ROUTE_LAYERS.stop, 'circle-sort-key', -1)
    expect(new Set(circles.map(({ key }) => key)).size).toBe(SAMPLE_STOPS.length)
    expect(featuresTopFirst(ROUTE_LAYERS.number, 'symbol-sort-key', 1)).toEqual(circles)
  })
})

describe('the route lines beneath the dropped orders', () => {
  const signs = <DroppedOrderSigns places={[{ latitude: 31.25, longitude: 34.79 }]} />
  const beneath = DROPPED_ORDERS_RING
  const layersAbove = () => Object.values(ROUTE_LAYERS).map((id) => layer(id).beforeId)
  const signsAbove = Object.values(ROUTE_LAYERS).map(() => DROPPED_ORDERS_RING)
  const nothingAbove = Object.values(ROUTE_LAYERS).map(() => undefined)

  it('GivenTheDroppedOrdersSigns_WhenRendered_ThenEveryLayerGoesBeneathThem', async () => {
    await draw({ beneath, drawnBefore: signs })

    expect(layersAbove()).toEqual(signsAbove)
  })

  it('GivenSignsThatAreNotOnTheMapYet_WhenTheyCome_ThenTheRoutesDrawBeforeAndGoBeneathThemAfter', async () => {
    const { redraw } = await draw({ beneath })
    expect(layersAbove()).toEqual(nothingAbove)

    redraw({ beneath, drawnAfter: signs })

    expect(layersAbove()).toEqual(signsAbove)
  })

  it('GivenTheSigns_WhenTheyLeaveTheMap_ThenTheRoutesStillDraw', async () => {
    const { redraw } = await draw({ beneath, drawnAfter: signs })
    expect(layersAbove()).toEqual(signsAbove)

    redraw({ beneath })

    expect(layersAbove()).toEqual(nothingAbove)
  })
})

describe('the stops of the route lines', () => {
  it('GivenAStopClicked_WhenRendered_ThenOnStopClickGetsItsId', async () => {
    const onStopClick = vi.fn()
    await draw({ onStopClick })

    clickStop('stop-2a')

    expect(onStopClick).toHaveBeenCalledExactlyOnceWith('stop-2a')
  })

  it('GivenAnotherOnStopClick_WhenAStopIsClicked_ThenOnlyTheNewOneIsTold', async () => {
    const first = vi.fn()
    const second = vi.fn()
    const { redraw } = await draw({ onStopClick: first })
    redraw({ onStopClick: second })

    clickStop('stop-2a')

    expect(first).not.toHaveBeenCalled()
    expect(second).toHaveBeenCalledExactlyOnceWith('stop-2a')
  })

  it.each([
    ['stop-1a', 'stop-1b'],
    ['stop-1b', 'stop-1a'],
  ])(
    'GivenStopsThatOverlap_WhenClicked_ThenTheOneDrawnOnTopIsReported (%s listed first)',
    async (...listed) => {
      const onStopClick = vi.fn()
      await draw({ onStopClick })

      clickWhereStopsOverlap(...listed)

      expect(onStopClick).toHaveBeenCalledExactlyOnceWith('stop-1b')
    },
  )

  it.each([
    ['stop-1a', 'stop-3b'],
    ['stop-3b', 'stop-1a'],
  ])(
    'GivenAStopOfTheChosenRouteUnderAnother_WhenClicked_ThenItIsReported (%s listed first)',
    async (...listed) => {
      const onStopClick = vi.fn()
      const { redraw } = await draw({ onStopClick })

      for (const { routeId, stopId } of SAMPLE_STOPS.filter(({ stopId: id }) =>
        listed.includes(id),
      )) {
        redraw({ onStopClick, selectedRoute: routeId })
        clickWhereStopsOverlap(...listed)
        expect(onStopClick).toHaveBeenLastCalledWith(stopId)
      }
    },
  )

  it('GivenThePointer_WhenItIsOverAStop_ThenItSaysTheStopCanBeClicked', async () => {
    const { unmount } = await draw()
    const canvas = mapCanvas()

    fireOnLayer('mouseenter', ROUTE_LAYERS.stop, {})
    expect(canvas.style.cursor).toBe('pointer')
    fireOnLayer('mouseleave', ROUTE_LAYERS.stop, {})
    expect(canvas.style.cursor).toBe('')

    fireOnLayer('mouseenter', ROUTE_LAYERS.stop, {})
    unmount()
    expect(canvas.style.cursor).toBe('')
  })

  it('GivenTheLayerGone_WhenItUnmounts_ThenItNoLongerListensToTheMap', async () => {
    const { unmount } = await draw()

    unmount()

    for (const type of ['click', 'mouseenter', 'mouseleave']) {
      expect(isListenedToOnLayer(type, ROUTE_LAYERS.stop)).toBe(false)
    }
    expect(isListenedToOnMap('styledata')).toBe(false)
  })
})

describe('the popup of a stop', () => {
  /** What a screen that keeps the choice passes. */
  function selectionProps(selectedStopId: string | undefined) {
    return { selectedStopId, onStopClick: vi.fn(), onPopupClose: vi.fn() }
  }

  it('GivenASelectedStop_WhenRendered_ThenItsPopupShowsItsSequenceAndPlannedArrival', async () => {
    await draw(selectionProps('stop-1b'))

    expect(screen.getByText('Stop 2')).toBeTruthy()
    expect(screen.getByText('Arrival')).toBeTruthy()
    expect(screen.getByText('08:20').getAttribute('datetime')).toBe('2027-01-12T06:20:00Z')
    // At the stop, and still there after a click elsewhere on the map.
    expect(drawnOnMaps.popups.at(-1)).toMatchObject({
      latitude: 31.2526,
      longitude: 34.7994,
      closeOnClick: false,
    })
  })

  it('GivenAStopClickedWithNoSelectedStopIdPassed_WhenRendered_ThenItsPopupShowsItsSequenceAndPlannedArrival', async () => {
    await draw()
    expect(drawnOnMaps.popups).toEqual([])

    clickStop('stop-1c')

    expect(screen.getByText('Stop 3')).toBeTruthy()
    expect(screen.getByText('08:41')).toBeTruthy()
  })

  it('GivenAScreenThatChoseNoStop_WhenAStopIsClicked_ThenNoPopupOpensUntilTheScreenChoosesIt', async () => {
    const choice = selectionProps(undefined)
    const { redraw } = await draw(choice)

    clickStop('stop-1a')
    expect(choice.onStopClick).toHaveBeenCalledExactlyOnceWith('stop-1a')
    expect(screen.queryByText('Stop 1')).toBeNull()

    redraw({ ...choice, selectedStopId: 'stop-1a' })
    expect(screen.getByText('Stop 1')).toBeTruthy()

    redraw({ ...choice, selectedStopId: undefined })
    expect(screen.queryByText('Stop 1')).toBeNull()
  })

  it('GivenAScreenThatChoseAStop_WhenAnotherIsClicked_ThenThePopupMovesOnlyWhenTheScreenSaysSo', async () => {
    const choice = selectionProps('stop-1a')
    const { redraw } = await draw(choice)

    clickStop('stop-1b')
    expect(screen.getByText('Stop 1')).toBeTruthy()
    expect(screen.queryByText('Stop 2')).toBeNull()

    redraw({ ...choice, selectedStopId: 'stop-1b' })
    expect(screen.getByText('Stop 2')).toBeTruthy()
    expect(screen.queryByText('Stop 1')).toBeNull()
  })

  it('GivenASelectedStopThePlanDoesNotHold_WhenRendered_ThenTheMapShowsNoPopup', async () => {
    await draw(selectionProps('another-plans-stop'))

    expect(screen.queryByRole('button', { name: 'Close popup' })).toBeNull()
    expect(mapCanvas()).toBeTruthy()
    expect(source('route-stops')?.data).toEqual(toRouteStopsGeoJson(SAMPLE_STOPS))
  })

  it('GivenAPopupTheScreenKeeps_WhenClosed_ThenTheScreenIsToldOnceAndTheMapTakesTheFocus', async () => {
    const choice = selectionProps('stop-1a')
    const { redraw } = await draw(choice)

    await userEvent.click(closeButton())
    expect(choice.onPopupClose).toHaveBeenCalledOnce()
    redraw({ ...choice, selectedStopId: undefined })

    expect(screen.queryByText('Stop 1')).toBeNull()
    expect(document.activeElement).toBe(mapCanvas())
  })

  it('GivenAPopupClosed_WhenAStopIsChosenAgain_ThenItsPopupOpens', async () => {
    const choice = selectionProps('stop-1a')
    const { redraw } = await draw(choice)
    await userEvent.click(closeButton())

    redraw({ ...choice, selectedStopId: 'stop-1b' })

    expect(screen.getByText('Stop 2')).toBeTruthy()
  })

  it('GivenAPopupTheLayerKeeps_WhenClosed_ThenItGoesAndTheMapTakesTheFocus', async () => {
    await draw()
    clickStop('stop-1a')

    await userEvent.click(closeButton())

    expect(screen.queryByText('Stop 1')).toBeNull()
    expect(document.activeElement).toBe(mapCanvas())
  })

  it('GivenAControlInUse_WhenAPopupOpens_ThenItKeepsTheFocus', async () => {
    const choice = selectionProps(undefined)
    const { redraw } = await draw(choice)
    const control = screen.getByRole('button', { name: 'Zoom in' })
    control.focus()

    redraw({ ...choice, selectedStopId: 'stop-1a' })

    expect(closeButton()).toBeTruthy()
    expect(document.activeElement).toBe(control)
  })

  it('GivenAnOpenPopup_WhenTheLanguageChangesTheMap_ThenTheStopStaysChosen', async () => {
    const choice = selectionProps('stop-1b')
    const { i18n } = await draw(choice)

    await act(() => i18n.changeLanguage('he'))

    expect(await screen.findByText('תחנה 2')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'סגירת החלון הקופץ' })).toBeTruthy()
    expect(choice.onPopupClose).not.toHaveBeenCalled()
  })
})

describe('the arrival time in a stop popup', () => {
  it('GivenAStopPlannedAt0605Utc_WhenFormattingItsArrival_ThenItShows0805InWinter', async () => {
    await draw()

    clickStop('stop-1a')

    expect(screen.getByText('08:05').getAttribute('datetime')).toBe('2027-01-12T06:05:00Z')
  })

  it('GivenAnArrivalPastMidnight_WhenFormattingIt_ThenTheDateShowsToo', async () => {
    await draw()

    // 22:15 UTC on the 12th is 00:15 on the 13th in Israel.
    clickStop('stop-3b')

    expect(screen.getByText('00:15 on 13/01/2027')).toBeTruthy()
  })

  it('GivenAStopThePlanHasNotTimed_WhenItsPopupOpens_ThenItSaysSoAndNamesNoArrival', async () => {
    const untimed = SAMPLE_STOPS.slice(0, 1).map((stop) => ({ ...stop, plannedArrival: undefined }))
    await draw({ stops: untimed })

    clickStop('stop-1a')

    expect(screen.getByText('Not timed')).toBeTruthy()
    expect(screen.queryByText(/Arrival/)).toBeNull()
  })
})
