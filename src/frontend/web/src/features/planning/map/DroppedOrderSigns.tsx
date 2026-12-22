import { useMemo } from 'react'
import { Layer, Source } from 'react-map-gl/maplibre'
import { themeColour } from '../../../components/map/themeColour.ts'
import type { GeoPoint } from './mapPoints.ts'

/** The ID of the lower of the signs' two layers, for a layer that goes under them. */
export const DROPPED_ORDERS_RING = 'dropped-orders-ring'

/** A font the basemap's own labels use, so `just data` has copied it. */
const SIGN_FONT = ['Noto Sans Medium']

/**
 * A sign at the customer of each dropped order: a cross in a grey ring, unlike a stop, which has a
 * number in its route's colour (FR-149). Why each was dropped is the panel's to say, in words.
 *
 * Layers on the map's canvas rather than markers: a day with no vehicle drops every order (NFR-109).
 */
export function DroppedOrderSigns({ places }: { readonly places: readonly GeoPoint[] }) {
  const data = useMemo(
    () => ({
      type: 'FeatureCollection' as const,
      features: places.map(({ longitude, latitude }) => ({
        type: 'Feature' as const,
        properties: {},
        geometry: { type: 'Point' as const, coordinates: [longitude, latitude] },
      })),
    }),
    [places],
  )
  if (places.length === 0) {
    return null
  }
  return (
    <Source id="dropped-orders" type="geojson" data={data}>
      <Layer
        id={DROPPED_ORDERS_RING}
        type="circle"
        paint={{
          'circle-radius': 9,
          'circle-color': themeColour('--app-color-card'),
          'circle-stroke-width': 2,
          'circle-stroke-color': themeColour('--app-color-field-line'),
        }}
      />
      <Layer
        id="dropped-orders-cross"
        type="symbol"
        layout={{
          'text-field': '×',
          'text-font': SIGN_FONT,
          'text-size': 18,
          // Every dropped order shows, however close another is.
          'text-allow-overlap': true,
          'text-ignore-placement': true,
        }}
        paint={{ 'text-color': themeColour('--app-color-refused') }}
      />
    </Source>
  )
}
