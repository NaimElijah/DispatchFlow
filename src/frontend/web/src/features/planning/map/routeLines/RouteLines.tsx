import { MAX_ROUTE_INDEX, routeColour } from '@dispatchflow/map-style'
import type { ExpressionSpecification } from 'maplibre-gl'
import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useMemo,
  useState,
  useSyncExternalStore,
} from 'react'
import {
  Layer,
  Source,
  useMap,
  type MapGeoJSONFeature,
  type MapLayerMouseEvent,
  type MapRef,
} from 'react-map-gl/maplibre'
import { themeColour } from '../../../../components/map/themeColour.ts'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import {
  toRouteLinesGeoJson,
  toRouteStopsGeoJson,
  type RouteLine,
  type RouteStop,
} from './toRouteLinesGeoJson.ts'
import { MAP_LABEL_FONT } from '../mapFont.ts'
import { ROUTE_LAYERS } from './routeLayers.ts'
import { StopPopup } from './StopPopup.tsx'

/** How strongly a route that isn't the chosen one is drawn, so the chosen one stands out. */
const FADED = 0.35

/** The widths of a line, in pixels: a route, the chosen route, and the casing's extra each side. */
const LINE_WIDTH = 4
const CHOSEN_LINE_WIDTH = 7
const CASING = 2

const STOP_RADIUS = 10
const STOP_EDGE = 2.5

/** The ID of an empty picture as wide as a stop, which holds the room of each stop's circle. */
const STOP_ROOM = 'route-stop-room'

/**
 * Each route's colour by its index: a `match` over every index from 1 to 30. An index outside that
 * range never comes from the server; MapLibre needs a fallback all the same.
 */
function colourByIndex(fallback: string): ExpressionSpecification {
  const cases = Array.from({ length: MAX_ROUTE_INDEX }, (_, at) => [at + 1, routeColour(at + 1)])
  // MapLibre's type spells out a match's first case, which TypeScript can't find in a spread list.
  return [
    'match',
    ['get', 'index'],
    ...cases.flat(),
    fallback,
  ] as unknown as ExpressionSpecification
}

/** The chosen route's value and the others', or `none` for every route when none is chosen. */
function valueByChosenRoute(
  selectedRoute: string | undefined,
  { chosen, other, none }: { chosen: number; other: number; none: number },
): ExpressionSpecification | number {
  return selectedRoute === undefined
    ? none
    : ['case', ['==', ['get', 'routeId'], selectedRoute], chosen, other]
}

/** Whether the map has a layer now, followed as layers come and go, which `styledata` says. */
function useIsOnMap(map: MapRef | undefined, layerId: string | undefined): boolean {
  const subscribe = useCallback(
    (onChange: () => void) => {
      map?.on('styledata', onChange)
      return () => {
        map?.off('styledata', onChange)
      }
    },
    [map],
  )
  return useSyncExternalStore(
    subscribe,
    () => layerId !== undefined && map?.getLayer(layerId) !== undefined,
  )
}

/** What the layer draws, whoever keeps the chosen stop. */
interface DrawnRoutes {
  readonly routes: readonly RouteLine[]
  readonly stops: readonly RouteStop[]
  /** The plan's delivery date, which each planned arrival is compared with. */
  readonly date: DeliveryDate
  /** The chosen route's ID: it draws on top, at full strength and wider, and the others fade. */
  readonly selectedRoute?: string
  /**
   * The ID of a layer to draw beneath whenever the map has it: the dropped orders' signs stay on top
   * (`DROPPED_ORDERS_RING`). MapLibre draws a layer it gets later on top otherwise.
   */
  readonly beneath?: string
}

/** The screen keeps the chosen stop: the popup that is open is the one it says, and no other. */
interface StopKeptByScreen {
  /** The stop whose popup is open, or `undefined` for none. */
  readonly selectedStopId: string | undefined
  /** Told the ID of a stop clicked on the map. */
  readonly onStopClick: (stopId: string) => void
  /** Told that the user closed the popup, so the screen chooses no stop. */
  readonly onPopupClose: () => void
}

/** The layer keeps the stop last clicked itself, for a screen that passes no `selectedStopId`. */
interface StopKeptByLayer {
  readonly selectedStopId?: never
  readonly onStopClick?: (stopId: string) => void
  readonly onPopupClose?: never
}

/**
 * The routes of a plan, drawn along the roads on `BaseMap`, and their stops (FR-24, FR-148). Each
 * route is a line in its colour over a neutral casing, with its label along it, so routes are told
 * apart by more than colour (FR-240, NFR-46). Each stop is a white circle edged in its route's colour,
 * with its sequence number, and a click on it reports it (FR-150). The chosen stop's popup is open.
 *
 * Layers on the map's canvas, never an element per stop, to hold 30 frames a second (NFR-109). It
 * never moves the map: the screen fits it to the plan.
 */
export function RouteLines(props: DrawnRoutes & (StopKeptByScreen | StopKeptByLayer)) {
  const { routes, stops, date, selectedRoute, beneath, onStopClick, onPopupClose } = props
  const { current: map } = useMap()
  const beforeId = useIsOnMap(map, beneath) ? beneath : undefined
  const [clickedStopId, setClickedStopId] = useState<string>()
  // By the prop's presence, not its value: a screen that keeps the choice passes `undefined` for none.
  const openStopId = 'selectedStopId' in props ? props.selectedStopId : clickedStopId
  const openStop = stops.find(({ stopId }) => stopId === openStopId)
  const stopCount = stops.length

  useEffect(() => {
    if (map === undefined) {
      return undefined
    }
    const drawOrderOf = ({ properties }: MapGeoJSONFeature) =>
      Number(properties['drawOrder']) + (properties['routeId'] === selectedRoute ? stopCount : 0)
    const selectClickedStop = ({ features = [] }: MapLayerMouseEvent) => {
      // MapLibre lists what lies under the pointer from the top down only within one of its tiles.
      const [top] = [...features].sort((one, other) => drawOrderOf(other) - drawOrderOf(one))
      const stopId: unknown = top?.properties['stopId']
      if (typeof stopId === 'string') {
        setClickedStopId(stopId)
        onStopClick?.(stopId)
      }
    }
    map.on('click', ROUTE_LAYERS.stop, selectClickedStop)
    return () => {
      map.off('click', ROUTE_LAYERS.stop, selectClickedStop)
    }
  }, [map, onStopClick, selectedRoute, stopCount])

  useEffect(() => {
    if (map === undefined) {
      return undefined
    }
    const { style } = map.getCanvas()
    const showPointerCursor = () => {
      style.cursor = 'pointer'
    }
    const showPlainCursor = () => {
      style.cursor = ''
    }
    map.on('mouseenter', ROUTE_LAYERS.stop, showPointerCursor)
    map.on('mouseleave', ROUTE_LAYERS.stop, showPlainCursor)
    return () => {
      map.off('mouseenter', ROUTE_LAYERS.stop, showPointerCursor)
      map.off('mouseleave', ROUTE_LAYERS.stop, showPlainCursor)
      showPlainCursor()
    }
  }, [map])

  // Before the page is painted, so the map has the picture by the time it looks for it.
  useLayoutEffect(() => {
    if (map !== undefined && !map.hasImage(STOP_ROOM)) {
      const size = 2 * STOP_RADIUS
      const bytesPerPixel = 4
      const data = new Uint8Array(size * size * bytesPerPixel)
      map.addImage(STOP_ROOM, { width: size, height: size, data })
    }
  }, [map])

  const lines = useMemo(() => toRouteLinesGeoJson(routes), [routes])
  const points = useMemo(() => toRouteStopsGeoJson(stops), [stops])
  const colours = useMemo(() => {
    const neutral = themeColour('--app-color-field-line')
    return {
      route: colourByIndex(neutral),
      casing: themeColour('--app-color-card'),
      stop: themeColour('--app-color-card'),
      number: themeColour('--app-color-text'),
    }
  }, [])
  const width = valueByChosenRoute(selectedRoute, {
    chosen: CHOSEN_LINE_WIDTH,
    other: LINE_WIDTH,
    none: LINE_WIDTH,
  })
  const opacity = valueByChosenRoute(selectedRoute, { chosen: 1, other: FADED, none: 1 })
  // On a road that routes share, the chosen one's line and stops draw over the others'.
  const lineOrder = valueByChosenRoute(selectedRoute, { chosen: 1, other: 0, none: 0 })
  const stopOrder: ExpressionSpecification = [
    '+',
    ['get', 'drawOrder'],
    valueByChosenRoute(selectedRoute, { chosen: stopCount, other: 0, none: 0 }),
  ]

  return (
    <>
      <Source id="route-lines" type="geojson" data={lines}>
        <Layer
          id={ROUTE_LAYERS.casing}
          type="line"
          beforeId={beforeId}
          layout={{ 'line-join': 'round', 'line-cap': 'round', 'line-sort-key': lineOrder }}
          paint={{
            'line-color': colours.casing,
            'line-width': valueByChosenRoute(selectedRoute, {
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
          beforeId={beforeId}
          layout={{ 'line-join': 'round', 'line-cap': 'round', 'line-sort-key': lineOrder }}
          paint={{ 'line-color': colours.route, 'line-width': width, 'line-opacity': opacity }}
        />
        <Layer
          id={ROUTE_LAYERS.label}
          type="symbol"
          beforeId={beforeId}
          layout={{
            'symbol-placement': 'line',
            'text-field': ['get', 'label'],
            'text-font': MAP_LABEL_FONT,
            'text-size': 13,
            // Often enough that most routes have a label clear of the stops on a day of 15 routes.
            'symbol-spacing': 75,
            // The chosen route's first, or another's would show on the road they share.
            'symbol-sort-key': ['-', lineOrder],
            // Upright on a road that runs north, where a 1 on its side reads as a dash.
            'text-rotation-alignment': 'viewport',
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
          beforeId={beforeId}
          layout={{ 'circle-sort-key': stopOrder }}
          paint={{
            'circle-radius': STOP_RADIUS,
            'circle-color': colours.stop,
            'circle-stroke-width': STOP_EDGE,
            'circle-stroke-color': colours.route,
            'circle-stroke-opacity': opacity,
          }}
        />
        <Layer
          id={ROUTE_LAYERS.number}
          type="symbol"
          beforeId={beforeId}
          layout={{
            'text-field': ['to-string', ['get', 'sequence']],
            'text-font': MAP_LABEL_FONT,
            'text-size': 11,
            // Where stops overlap, a number under another's circle hides until the user zooms in: 3
            // under 4 would read as 34. MapLibre gives out the room from the lowest key up, and hides
            // a number that finds it taken. The empty picture takes each circle's room even when the
            // circle's own number hides, or a third stop's would show on it.
            'symbol-sort-key': ['-', stopOrder],
            'icon-image': STOP_ROOM,
            'icon-allow-overlap': true,
            'icon-padding': 0,
            'text-optional': true,
            'text-padding': 0,
          }}
          paint={{ 'text-color': colours.number }}
        />
      </Source>
      {openStop !== undefined && (
        <StopPopup
          // A new one for each stop, so MapLibre places it by the size of what it now holds.
          key={openStop.stopId}
          stop={openStop}
          date={date}
          onClose={() => {
            // The button that closes it goes with it, and would leave the focus on nothing.
            map?.getCanvas().focus({ preventScroll: true })
            setClickedStopId(undefined)
            onPopupClose?.()
          }}
        />
      )}
    </>
  )
}
