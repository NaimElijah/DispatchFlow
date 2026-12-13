import type { ReactNode } from 'react'
import type { AttributionControlProps, MapProps } from 'react-map-gl/maplibre'
import { drawnMaps } from './drawnMaps.ts'

/**
 * react-map-gl's MapLibre components as every test sees them, put in place by `setup.ts`: jsdom has
 * no WebGL, so a real map draws nothing and fails. The stand-in shows what a user would find
 * without the drawing: the map's named region with its children, and the credits. A browser test
 * draws the real map (#187).
 */

/**
 * Stands in for `Map`: the region MapLibre's canvas is, named as its locale names it. Its props go
 * to `drawnMaps`.
 */
export function Map(props: MapProps & { children?: ReactNode }) {
  drawnMaps.push(props)
  return (
    <div role="region" aria-label={props.locale?.['Map.Title']}>
      {props.children}
    </div>
  )
}

/** Stands in for `NavigationControl`, whose buttons only MapLibre draws. */
export function NavigationControl() {
  return null
}

/**
 * Stands in for `AttributionControl`: its custom credits, as text, only when kept open. MapLibre
 * collapses them behind a button on a map 640 px wide or less, at the first drag, unless `compact`
 * is `false`, and jsdom has no width to tell.
 */
export function AttributionControl({ customAttribution, compact }: AttributionControlProps) {
  if (compact !== false) {
    return null
  }
  const credits = typeof customAttribution === 'string' ? [customAttribution] : customAttribution
  return <div>{credits?.join(' | ')}</div>
}
