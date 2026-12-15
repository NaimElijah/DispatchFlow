/**
 * The one MapLibre style both apps draw their maps with: Protomaps' basemap from our own tiles,
 * fonts and sprite, labelled in the screen's language (ADR-084, ADR-189, TS §12). The route
 * colours join it with the routes on the map (FR-148, FR-240).
 *
 * @module @dispatchflow/map-style
 */
export { buildMapStyle, type MapStyleOptions } from './buildMapStyle.ts'
