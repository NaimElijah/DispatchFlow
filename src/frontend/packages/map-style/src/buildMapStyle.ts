import type { Language } from '@dispatchflow/i18n'
import type { StyleSpecification } from '@maplibre/maplibre-gl-style-spec'
// The basemaps version in package.json, 5.7.2, must match the tiles, fonts and sprite the root
// justfile pins as protomaps_build and basemaps_assets_commit: its layers read their fields, font
// stacks and sprite names. A bump of one checks the other.
import { layers, namedFlavor } from '@protomaps/basemaps'

/** The style's one source, the Protomaps basemap, named as `layers` expects. */
const SOURCE = 'protomaps'

/** The Protomaps flavour drawn under the routes: light, so route colours stand out on it. */
const FLAVOR = 'light'

/**
 * The credit the basemap's data needs: OpenStreetMap's licence asks for its copyright page
 * (NFR-18), and Protomaps asks for its own name beside it.
 */
const ATTRIBUTION =
  '<a href="https://protomaps.com">Protomaps</a> © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'

/** The placeholders MapLibre fills in a glyphs URL, one file per font and range of characters. */
const GLYPH_PLACEHOLDERS = ['{fontstack}', '{range}'] as const

/** Where the map's files are, each on the app's own origin (NFR-209, ADR-084). */
export interface MapStyleOptions {
  /** The screen's language, which the labels are written in. */
  language: Language
  /** The PMTiles file's absolute URL, without the `pmtiles://` scheme. */
  tilesUrl: string
  /** The fonts' absolute URL, with MapLibre's `{fontstack}` and `{range}` placeholders. */
  glyphsUrl: string
  /** The sprite's absolute URL, without its `.json` or `.png` extension. */
  spriteUrl: string
}

/**
 * Builds the MapLibre style both apps draw their maps with: Protomaps' light basemap from our
 * own PMTiles file, labelled in the screen's language, with our own fonts and sprite (ADR-084,
 * TS §12). The source carries the OpenStreetMap attribution. Pure: the same options give an equal
 * style, so a caller rebuilds it only when the language changes.
 *
 * @throws RangeError when `glyphsUrl` lacks `{fontstack}` or `{range}`, since MapLibre would then
 *   ask for one file for every label and draw none
 */
export function buildMapStyle({
  language,
  tilesUrl,
  glyphsUrl,
  spriteUrl,
}: MapStyleOptions): StyleSpecification {
  const missing = GLYPH_PLACEHOLDERS.filter((placeholder) => !glyphsUrl.includes(placeholder))
  if (missing.length > 0) {
    throw new RangeError(`The glyphs URL ${glyphsUrl} lacks ${missing.join(' and ')}`)
  }
  return {
    version: 8,
    glyphs: glyphsUrl,
    sprite: spriteUrl,
    sources: {
      [SOURCE]: {
        type: 'vector',
        url: `pmtiles://${tilesUrl}`,
        attribution: ATTRIBUTION,
      },
    },
    layers: layers(SOURCE, namedFlavor(FLAVOR), { lang: language }),
  }
}
