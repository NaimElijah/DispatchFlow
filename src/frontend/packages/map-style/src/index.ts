/**
 * The one MapLibre style both apps draw their maps with: Protomaps' basemap from our own tiles,
 * fonts and sprite, labelled in the screen's language (ADR-084, ADR-189, TS §12), the colour
 * each route is drawn in, on the map and beside it (FR-148, FR-240), and the basemap's colours
 * what is drawn on it must stand out from (NFR-46).
 *
 * Only the web app draws a map so far: the phone app takes the package once it joins the pnpm
 * workspace.
 *
 * @module @dispatchflow/map-style
 */
export { buildMapStyle, type MapStyleOptions } from './buildMapStyle.ts'
export { mapBackgroundColours } from './mapBackgrounds.ts'
export { MAX_ROUTE_INDEX, routeColour } from './routeColour.ts'
