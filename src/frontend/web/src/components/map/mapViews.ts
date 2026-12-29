/** Where a map opens unless told otherwise: central Be'er Sheva, close enough to read its streets. */
export const CENTRAL_BEER_SHEVA_VIEW = { longitude: 34.7913, latitude: 31.2518, zoom: 12 } as const

/** Where a map opens: its centre, in WGS 84 degrees, and MapLibre's zoom. */
export interface MapView {
  readonly latitude: number
  readonly longitude: number
  readonly zoom: number
}
