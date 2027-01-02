import 'maplibre-gl/dist/maplibre-gl.css'
import { buildMapStyle } from '@dispatchflow/map-style'
import { useEffect, useMemo, useState, type ReactNode, type Ref } from 'react'
import { useTranslation } from 'react-i18next'
import {
  AttributionControl,
  Map as MapLibreMap,
  NavigationControl,
  type MapLayerMouseEvent,
  type MapRef,
  type ViewState,
} from 'react-map-gl/maplibre'
import { useLanguage } from '../useLanguage.ts'
import classes from './BaseMap.module.css'
import { mapUrlsOn } from './mapPaths.ts'
import { CENTRAL_BEER_SHEVA_VIEW, type MapView } from './mapViews.ts'
import { loadMapLibre } from './loadMapLibre.ts'

/**
 * The map that every screen with a map builds on: Be'er Sheva from our own tiles, labelled in the
 * screen's language, with a zoom control and the credits OpenStreetMap's licence and Esri's terms
 * ask for (NFR-18, NFR-289, ADR-084, ADR-173). A map may show locations Esri found, so the Esri
 * credit always shows. The credits stay open at every width: a compact control would hide them
 * behind a button on a narrow map once dragged. The canvas takes the keyboard, and its name and
 * buttons are translated.
 *
 * The map fills its parent, which gives it its size. A language change draws a new map at the view
 * the last one was left at, since MapLibre takes its button labels only when created.
 *
 * Each map loads MapLibre once, when mounted, since react-map-gl reads `mapLib` only then. When
 * that load fails, the map throws it while rendering, so the page's error boundary shows it, and
 * its Try again mounts a new map that loads MapLibre afresh. MapLibre's own `error` events stay
 * out of it: a missing tile is one.
 *
 * @param children the layers, sources and markers a caller draws on the map. Draw many points as a
 *   GeoJSON layer, never as one marker each, to hold 30 frames a second (NFR-109).
 * @param initialView where the map opens, central Be'er Sheva when left out. Read only when the
 *   map is first mounted: to open somewhere else, mount a new map with a new `key`.
 * @param onClick called when the map itself is clicked or tapped, never a marker on it, nor at the end
 *   of a drag, of the map or of a marker.
 * @param doubleClickZoom whether a double click zooms in, as it does when left out
 * @param cursor the pointer over the map, as CSS names it; MapLibre's hand when left out
 * @param ref the map itself, for what lies outside it, such as a button that reads its middle; `null`
 *   until MapLibre has loaded. What lies on the map takes it from `useMap`.
 */
export function BaseMap({
  children,
  initialView = CENTRAL_BEER_SHEVA_VIEW,
  onClick,
  doubleClickZoom,
  cursor,
  ref,
}: {
  children?: ReactNode
  initialView?: MapView
  onClick?: (event: MapLayerMouseEvent) => void
  doubleClickZoom?: boolean
  cursor?: string
  ref?: Ref<MapRef>
}) {
  const language = useLanguage()
  const { t } = useTranslation('common')
  const [mapLibre] = useState(loadMapLibre)
  const [view, setView] = useState<Partial<ViewState>>(initialView)
  // Wrapped, since a rejection's reason may be anything, undefined included.
  const [failure, setFailure] = useState<{ error: unknown }>()
  useEffect(() => {
    mapLibre.catch((error: unknown) => {
      setFailure({ error })
    })
  }, [mapLibre])
  const style = useMemo(
    () => buildMapStyle({ language, ...mapUrlsOn(window.location.origin) }),
    [language],
  )
  const locale = useMemo(
    () => ({
      'Map.Title': t('map.name'),
      'NavigationControl.ZoomIn': t('map.zoomIn'),
      'NavigationControl.ZoomOut': t('map.zoomOut'),
      'NavigationControl.ResetBearing': t('map.resetNorth'),
      'AttributionControl.ToggleAttribution': t('map.toggleAttribution'),
      'Marker.Title': t('map.marker'),
      'Popup.Close': t('map.closePopup'),
    }),
    [t],
  )

  if (failure) {
    throw failure.error
  }
  return (
    <div className={classes.map}>
      <MapLibreMap
        key={language}
        ref={ref}
        mapLib={mapLibre}
        mapStyle={style}
        initialViewState={view}
        onMoveEnd={({ viewState }) => setView(viewState)}
        onClick={(event) => {
          // MapLibre also tells of a click on a marker, and of one on the canvas's container, which the
          // browser sends when a marker is dragged away and put back.
          if (event.originalEvent.target === event.target.getCanvas()) {
            onClick?.(event)
          }
        }}
        doubleClickZoom={doubleClickZoom}
        cursor={cursor}
        locale={locale}
        attributionControl={false}
      >
        <NavigationControl />
        <AttributionControl compact={false} customAttribution={t('map.poweredByEsri')} />
        {children}
      </MapLibreMap>
    </div>
  )
}
