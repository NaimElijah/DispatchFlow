import { MAX_ROUTE_INDEX, routeColour } from '@dispatchflow/map-style'
import type { ExpressionSpecification } from 'maplibre-gl'
import { useEffect, useMemo, useState } from 'react'
import { Layer, Source, useMap, type MapLayerMouseEvent } from 'react-map-gl/maplibre'
import { themeColour } from '../../../../components/map/themeColour.ts'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import {
  routeLinesSource,
  routeStopsSource,
  type RouteLine,
  type RouteStop,
} from './routeLinesSource.ts'
import { ROUTE_LAYERS } from './routeLayers.ts'
import { StopPopup } from './StopPopup.tsx'

/** A font the basemap's own labels use, so `just data` has copied it. */
const LABEL_FONT = ['Noto Sans Medium']

/** How strongly a route that isn't the chosen one is drawn, so the chosen one stands out. */
const FADED = 0.35

/** The widths of a line, in pixels: a route, the chosen route, and the casing's extra each side. */
const LINE_WIDTH = 4
const CHOSEN_LINE_WIDTH = 7
const CASING = 2

const STOP_RADIUS = 10
const STOP_EDGE = 2.5

/**
 * Each route's colour by its index: a `match` over every index from 1 to 30. An index outside that
 * range never comes from the server; MapLibre needs a fallback all the same.
 */
function colourByIndex(fallback: string): ExpressionSpecification {
  const cases = Array.from({ length: MAX_ROUTE_INDEX }, (_, at) => [at + 1, routeColour(at + 1)])
  // MapLibre's type spells out a match of a fixed length; this one has thirty cases.
  return [
    'match',
    ['get', 'index'],
    ...cases.flat(),
    fallback,
  ] as unknown as ExpressionSpecification
}

/** The chosen route's value and the others', or `none` for every route when none is chosen. */
function forChosen(
  selectedRoute: string | undefined,
  { chosen, other, none }: { chosen: number; other: number; none: number },
): ExpressionSpecification | number {
  return selectedRoute === undefined
    ? none
    : ['case', ['==', ['get', 'routeId'], selectedRoute], chosen, other]
}

/**
 * The routes of a plan, drawn along the roads on `BaseMap`, and their stops (FR-24, FR-148). Each
 * route is a line in its colour over a neutral casing, with its label along it, so routes are told
 * apart by more than colour (FR-240, NFR-46). Each stop is a white circle edged in its route's colour,
 * with its sequence number, and a click on it opens its popup and reports it (FR-150).
 *
 * Layers on the map's canvas, never an element per stop, to hold 30 frames a second (NFR-109). It
 * never moves the map: the screen fits it to the plan.
 */
export function RouteLines({
  routes,
  stops,
  date,
  selectedRoute,
  selectedStopId,
  onStopClick,
  onPopupClose,
  beneath,
}: {
  readonly routes: readonly RouteLine[]
  readonly stops: readonly RouteStop[]
  /** The plan's delivery date, which each planned arrival is compared with. */
  readonly date: DeliveryDate
  /** The chosen route's ID: it draws at full strength and wider, and the others fade. */
  readonly selectedRoute?: string
  /**
   * The stop whose popup is open, when the screen keeps the choice; `null` for none. Left out, the
   * layer keeps the stop last clicked itself.
   */
  readonly selectedStopId?: string | null
  /** Told the ID of a stop clicked on the map. */
  readonly onStopClick?: (stopId: string) => void
  /** Told the open popup was closed, so a screen that keeps the choice can clear it. */
  readonly onPopupClose?: () => void
  /**
   * The ID of a layer to draw beneath, while the map has it: the dropped orders' signs stay on top
   * (`DROPPED_ORDERS_RING`). MapLibre draws a layer it gets later on top otherwise.
   */
  readonly beneath?: string
}) {
  const { current: map } = useMap()
  const [clickedStopId, setClickedStopId] = useState<string>()
  const openStopId = selectedStopId === undefined ? clickedStopId : selectedStopId
  const openStop = stops.find(({ stopId }) => stopId === openStopId)

  useEffect(() => {
    if (map === undefined) {
      return undefined
    }
    const clicked = ({ features }: MapLayerMouseEvent) => {
      const stopId = features?.[0]?.properties['stopId']
      if (typeof stopId === 'string') {
        setClickedStopId(stopId)
        onStopClick?.(stopId)
      }
    }
    map.on('click', ROUTE_LAYERS.stop, clicked)
    return () => {
      map.off('click', ROUTE_LAYERS.stop, clicked)
    }
  }, [map, onStopClick])

  const lines = useMemo(() => routeLinesSource(routes), [routes])
  const points = useMemo(() => routeStopsSource(stops), [stops])
  const colours = useMemo(() => {
    const neutral = themeColour('--app-color-field-line')
    return {
      route: colourByIndex(neutral),
      casing: themeColour('--app-color-card'),
      stop: themeColour('--app-color-card'),
      number: themeColour('--app-color-text'),
    }
  }, [])
  const width = forChosen(selectedRoute, {
    chosen: CHOSEN_LINE_WIDTH,
    other: LINE_WIDTH,
    none: LINE_WIDTH,
  })
  const opacity = forChosen(selectedRoute, { chosen: 1, other: FADED, none: 1 })
  // A stop knows its route by index, so the chosen route's index fades the others' stops.
  const chosenIndex = routes.find(({ routeId }) => routeId === selectedRoute)?.index
  const stopOpacity: ExpressionSpecification | number =
    chosenIndex === undefined ? 1 : ['case', ['==', ['get', 'index'], chosenIndex], 1, FADED]

  return (
    <>
      <Source id="route-lines" type="geojson" data={lines}>
        <Layer
          id={ROUTE_LAYERS.casing}
          type="line"
          beforeId={beneath}
          layout={{ 'line-join': 'round', 'line-cap': 'round' }}
          paint={{
            'line-color': colours.casing,
            'line-width': forChosen(selectedRoute, {
              chosen: CHOSEN_LINE_WIDTH + 2 * CASING,
              other: LINE_WIDTH + 2 * CASING,
              none: LINE_WIDTH + 2 * CASING,
            }),
            'line-opacity': opacity,
          }}
        />
        <Layer
          id={ROUTE_LAYERS.line}
          type="line"
          beforeId={beneath}
          layout={{ 'line-join': 'round', 'line-cap': 'round' }}
          paint={{ 'line-color': colours.route, 'line-width': width, 'line-opacity': opacity }}
        />
        <Layer
          id={ROUTE_LAYERS.label}
          type="symbol"
          beforeId={beneath}
          layout={{
            'symbol-placement': 'line',
            'text-field': ['get', 'label'],
            'text-font': LABEL_FONT,
            'text-size': 13,
            'symbol-spacing': 200,
          }}
          // A faded route's label stays at full strength, so it can still be read (FR-240).
          paint={{
            'text-color': colours.route,
            'text-halo-color': colours.casing,
            'text-halo-width': 2,
          }}
        />
      </Source>
      <Source id="route-stops" type="geojson" data={points}>
        <Layer
          id={ROUTE_LAYERS.stop}
          type="circle"
          beforeId={beneath}
          paint={{
            'circle-radius': STOP_RADIUS,
            'circle-color': colours.stop,
            'circle-stroke-width': STOP_EDGE,
            'circle-stroke-color': colours.route,
            'circle-stroke-opacity': stopOpacity,
          }}
        />
        <Layer
          id={ROUTE_LAYERS.number}
          type="symbol"
          beforeId={beneath}
          layout={{
            'text-field': ['to-string', ['get', 'sequence']],
            'text-font': LABEL_FONT,
            'text-size': 11,
            // Every stop's number shows, however close another stop is.
            'text-allow-overlap': true,
            'text-ignore-placement': true,
          }}
          paint={{ 'text-color': colours.number }}
        />
      </Source>
      {openStop !== undefined && (
        <StopPopup
          stop={openStop}
          date={date}
          onClose={() => {
            setClickedStopId(undefined)
            onPopupClose?.()
          }}
        />
      )}
    </>
  )
}
