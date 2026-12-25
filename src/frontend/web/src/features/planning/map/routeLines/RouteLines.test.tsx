import { MAX_ROUTE_INDEX, routeColour } from '@dispatchflow/map-style'
import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { LayerProps } from 'react-map-gl/maplibre'
import { beforeEach, describe, expect, it, onTestFinished, vi } from 'vitest'
import theme from '../../../../styles/theme.css?raw'
import { BaseMap } from '../../../../components/map/BaseMap.tsx'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import { drawnOnMaps } from '../../../../test/drawnMaps.ts'
import { renderComponent } from '../../../../test/renderComponent.tsx'
import { fireOnLayer } from '../../../../test/useMapStub.ts'
import { ROUTE_LAYERS } from './routeLayers.ts'
import { RouteLines } from './RouteLines.tsx'
import { SAMPLE_DATE, SAMPLE_ROUTES, SAMPLE_STOPS } from './routeLines.fixtures.ts'

const DATE = SAMPLE_DATE as DeliveryDate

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

type Props = Partial<Parameters<typeof RouteLines>[0]>

/** Draws the samples on a map, and waits until the map's stand-in holds them. */
async function draw(props: Props = {}) {
  const drawn = renderComponent(
    <BaseMap>
      <RouteLines routes={SAMPLE_ROUTES} stops={SAMPLE_STOPS} date={DATE} {...props} />
    </BaseMap>,
  )
  await waitFor(() => {
    expect(drawnOnMaps.sources.length).toBeGreaterThan(0)
  })
  return drawn
}

/** The props a layer last rendered with. */
function layer(id: string): LayerProps {
  const found = drawnOnMaps.layers.findLast((drawn) => drawn.id === id)
  if (found === undefined) {
    throw new Error(`no layer ${id} was drawn`)
  }
  return found
}

/** A layer's paint, which only some kinds of layer have. */
function paintOf(id: string): Record<string, unknown> {
  return (layer(id) as { readonly paint?: Record<string, unknown> }).paint ?? {}
}

function clickStop(stopId: string) {
  act(() => {
    fireOnLayer('click', ROUTE_LAYERS.stop, { features: [{ properties: { stopId } }] })
  })
}

describe('the route lines', () => {
  it('GivenRoutes_WhenRendered_ThenOneSourceAndItsLineLabelAndCasingLayersRender', async () => {
    await draw()

    const lines = drawnOnMaps.sources.findLast(({ id }) => id === 'route-lines')
    expect(lines?.type).toBe('geojson')
    expect(layer(ROUTE_LAYERS.casing).type).toBe('line')
    expect(layer(ROUTE_LAYERS.line).type).toBe('line')
    expect(layer(ROUTE_LAYERS.label)).toMatchObject({
      type: 'symbol',
      layout: { 'symbol-placement': 'line', 'text-field': ['get', 'label'] },
    })
  })

  it('GivenStops_WhenRendered_ThenTheStopsSourceHasACircleLayerAndASymbolLayerWithTheSequenceNumber', async () => {
    await draw()

    const stops = drawnOnMaps.sources.findLast(({ id }) => id === 'route-stops')
    expect(stops?.type).toBe('geojson')
    expect(layer(ROUTE_LAYERS.stop).type).toBe('circle')
    expect(layer(ROUTE_LAYERS.number)).toMatchObject({
      type: 'symbol',
      layout: { 'text-field': ['to-string', ['get', 'sequence']] },
    })
  })

  it('GivenTheLineLayer_WhenRendered_ThenItsColourExpressionCoversEveryIndex', async () => {
    await draw()

    const colour = paintOf(ROUTE_LAYERS.line)['line-color']
    const expected = Array.from({ length: MAX_ROUTE_INDEX }, (_, at) => [
      at + 1,
      routeColour(at + 1),
    ]).flat()
    expect(colour).toEqual(['match', ['get', 'index'], ...expected, expect.any(String)])
  })

  it('GivenNoSelectedRoute_WhenRendered_ThenEveryRouteIsAtFullStrength', async () => {
    await draw()

    expect(paintOf(ROUTE_LAYERS.line)).toMatchObject({ 'line-opacity': 1, 'line-width': 4 })
    expect(paintOf(ROUTE_LAYERS.stop)['circle-stroke-opacity']).toBe(1)
  })

  it('GivenASelectedRoute_WhenRendered_ThenTheOtherRoutesAreFaded', async () => {
    const chosen = SAMPLE_ROUTES[1]?.routeId
    await draw({ selectedRoute: chosen })

    expect(paintOf(ROUTE_LAYERS.line)).toMatchObject({
      'line-opacity': ['case', ['==', ['get', 'routeId'], chosen], 1, 0.35],
      'line-width': ['case', ['==', ['get', 'routeId'], chosen], 7, 4],
    })
    // Its stops stay at full strength, and the others' fade, as the design's picture draws them.
    expect(paintOf(ROUTE_LAYERS.stop)['circle-stroke-opacity']).toEqual([
      'case',
      ['==', ['get', 'index'], 2],
      1,
      0.35,
    ])
    // Labels stay readable on a faded route (FR-240).
    expect(paintOf(ROUTE_LAYERS.label)).not.toHaveProperty('text-opacity')
  })

  it('GivenTheDroppedOrdersSigns_WhenRendered_ThenEveryLayerGoesBeneathThem', async () => {
    await draw({ beneath: 'dropped-orders-ring' })

    for (const id of Object.values(ROUTE_LAYERS)) {
      expect(layer(id).beforeId).toBe('dropped-orders-ring')
    }
  })

  it('GivenAStopClicked_WhenRendered_ThenOnStopClickGetsItsId', async () => {
    const onStopClick = vi.fn()
    await draw({ onStopClick })

    clickStop('stop-2a')

    expect(onStopClick).toHaveBeenCalledExactlyOnceWith('stop-2a')
  })

  it('GivenASelectedStop_WhenRendered_ThenItsPopupShowsItsSequenceAndPlannedArrival', async () => {
    await draw({ selectedStopId: 'stop-1b' })

    const popup = await screen.findByRole('dialog')
    expect(within(popup).getByText('Stop 2')).toBeTruthy()
    expect(within(popup).getByText('08:20').getAttribute('datetime')).toBe('2027-01-12T06:20:00Z')
  })

  it('GivenAStopClickedWithNoSelectedStopIdPassed_WhenRendered_ThenItsPopupShowsItsSequenceAndPlannedArrival', async () => {
    await draw()
    expect(screen.queryByRole('dialog')).toBeNull()

    clickStop('stop-1c')

    const popup = await screen.findByRole('dialog')
    expect(within(popup).getByText('Stop 3')).toBeTruthy()
    expect(within(popup).getByText('08:41')).toBeTruthy()
  })

  it('GivenASelectedStopIdOfNull_WhenAStopIsClicked_ThenNoPopupOpensUntilTheScreenChoosesIt', async () => {
    const onStopClick = vi.fn()
    await draw({ selectedStopId: null, onStopClick })

    clickStop('stop-1a')

    expect(onStopClick).toHaveBeenCalledWith('stop-1a')
    expect(screen.queryByRole('dialog')).toBeNull()
  })

  it('GivenAnOpenPopup_WhenClosed_ThenItGoesAndTheScreenIsTold', async () => {
    const onPopupClose = vi.fn()
    await draw({ onPopupClose })
    clickStop('stop-1a')

    await userEvent.click(await screen.findByRole('button', { name: 'Close popup' }))

    expect(screen.queryByRole('dialog')).toBeNull()
    expect(onPopupClose).toHaveBeenCalledOnce()
  })
})

describe('the arrival time in a stop popup', () => {
  it('GivenAStopPlannedAt0605Utc_WhenFormattingItsArrival_ThenItShows0805InWinter', async () => {
    await draw({ selectedStopId: 'stop-1a' })

    const popup = await screen.findByRole('dialog')
    expect(within(popup).getByText('08:05').getAttribute('datetime')).toBe('2027-01-12T06:05:00Z')
  })

  it('GivenAnArrivalPastMidnight_WhenFormattingIt_ThenTheDateShowsToo', async () => {
    // 22:15 UTC on the 12th is 00:15 on the 13th in Israel.
    await draw({ selectedStopId: 'stop-3b' })

    const popup = await screen.findByRole('dialog')
    expect(within(popup).getByText('00:15 on 13/01/2027')).toBeTruthy()
  })

  it('GivenAStopThePlanHasNotTimed_WhenItsPopupOpens_ThenItSaysSo', async () => {
    renderComponent(
      <BaseMap>
        <RouteLines
          routes={[]}
          stops={[
            {
              stopId: 'untimed',
              index: 1,
              sequence: 1,
              location: { latitude: 31.25, longitude: 34.79 },
            },
          ]}
          date={DATE}
          selectedStopId="untimed"
        />
      </BaseMap>,
    )

    const popup = await screen.findByRole('dialog')
    expect(within(popup).getByText('Not timed')).toBeTruthy()
  })
})
