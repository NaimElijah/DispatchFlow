import type { MapStyleOptions } from '@dispatchflow/map-style'

/**
 * Where the map's files are: the tiles service that `just data` fills (#152), reached under
 * `/map/` on the app's own origin, which the Vite proxy and, later, Caddy forward to it. The policy's
 * `'self'` covers them, and nothing about the map is loaded from another host (NFR-209, ADR-084).
 */

/** The PMTiles file of Be'er Sheva's tiles. */
export const MAP_TILES_PATH = '/map/israel.pmtiles'

/** The fonts, one file per font and range of characters, as MapLibre fills the placeholders. */
export const MAP_GLYPHS_PATH = '/map/fonts/{fontstack}/{range}.pbf'

/** The sprite of icons, without the `.json` and `.png` MapLibre adds. */
export const MAP_SPRITE_PATH = '/map/sprites/light'

/** The map's file URLs on one origin, as `buildMapStyle` takes them beside the language. */
export type MapUrls = Omit<MapStyleOptions, 'language'>

/**
 * The map's file URLs on an origin, absolute because MapLibre loads some of them in its worker,
 * which has no page to resolve a path against. Joined as text, never through `URL`, which would
 * escape the glyphs' `{fontstack}` and `{range}` placeholders.
 *
 * @param origin the page's origin, such as `window.location.origin`, with no trailing slash
 */
export function mapUrlsOn(origin: string): MapUrls {
  return {
    tilesUrl: origin + MAP_TILES_PATH,
    glyphsUrl: origin + MAP_GLYPHS_PATH,
    spriteUrl: origin + MAP_SPRITE_PATH,
  }
}
