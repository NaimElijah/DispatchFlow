import { useTranslation } from 'react-i18next'
import { Marker } from 'react-map-gl/maplibre'
import classes from './LocationMarker.module.css'
import { toPlacement, type Placement } from './usePlaceLocation.ts'

/** What the marker shows, and what it reports. */
export interface LocationMarkerProps {
  /** The customer's name, which names the marker for a screen reader. */
  readonly name: string
  /** Where the marker sits. */
  readonly at: Placement
  /** Called once a drag ends, with the point the marker was dropped on; never during the drag. */
  readonly onDropped: (point: Placement) => void
  /** Whether it can be dragged now: not during a save, nor once no save can succeed. */
  readonly isDraggable: boolean
}

/**
 * A customer's location as a marker a dispatcher drags into place (FR-14, FR-218): one DOM marker,
 * which is fine for one customer (NFR-109 is about 200 stops, drawn as layers). It reports where it
 * was dropped and saves nothing, so the screen keeps the point as a candidate until the dispatcher
 * saves it. The way to move it without a drag, which WCAG 2.2 SC 2.5.7 asks for, is the page's own:
 * `ChooseOnMapControls.tsx`.
 *
 * Its element carries `data-testid="customer-location-marker"`, for a browser test to find on the
 * map (#259).
 */
export function LocationMarker({ name, at, onDropped, isDraggable }: LocationMarkerProps) {
  const { t } = useTranslation('orders')
  return (
    <Marker
      latitude={at.latitude}
      longitude={at.longitude}
      anchor="bottom"
      // Above the faded marker, which is drawn after it: after a short move the two overlap, and
      // the next drag must pick up this one, not move the map.
      style={{ zIndex: 1 }}
      draggable={isDraggable}
      onDragEnd={({ lngLat }) => onDropped(toPlacement(lngLat))}
    >
      <div
        role="img"
        aria-label={t('placeLocation.marker', { name })}
        data-testid="customer-location-marker"
        className={classes.marker}
      />
    </Marker>
  )
}

/**
 * Where the customer's location was before the dispatcher moved it: a faded marker that stays put,
 * so the move shows from where to where.
 */
export function OldLocationMarker({ at }: { readonly at: Placement }) {
  const { t } = useTranslation('orders')
  return (
    <Marker
      latitude={at.latitude}
      longitude={at.longitude}
      anchor="bottom"
      // A click on it is meant for the map under it.
      style={{ pointerEvents: 'none' }}
    >
      <div
        role="img"
        aria-label={t('placeLocation.oldMarker')}
        className={classes.marker}
        data-old
      />
    </Marker>
  )
}
