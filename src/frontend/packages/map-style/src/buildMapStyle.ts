import type { Language } from '@dispatchflow/i18n'
import type {
  ExpressionSpecification,
  LayerSpecification,
  StyleSpecification,
} from '@maplibre/maplibre-gl-style-spec'
// The basemaps version in package.json, 5.7.2, must match the tiles, fonts and sprite the root
// justfile pins as protomaps_build and basemaps_assets_commit: its layers read their fields, font
// stacks and sprite names. Whoever bumps one checks the other.
import { layers, namedFlavor } from '@protomaps/basemaps'
import { FLAVOR } from './mapBackgrounds.ts'

/** The style's one source, the Protomaps basemap, named as `layers` expects. */
const SOURCE = 'protomaps'

/**
 * The credit the basemap's data needs: OpenStreetMap's licence asks for its copyright page
 * (NFR-18), and Protomaps asks for its own name beside it.
 */
const ATTRIBUTION =
  '<a href="https://protomaps.com">Protomaps</a> © <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'

/** The basemap's one layer of places of interest, whose icon is named after each place's kind. */
const POIS_LAYER = 'pois'

// The pois layer names an icon for each place kind it draws, and the pinned sprite has each of
// those icons but a town hall's, so a town hall would show no icon, and MapLibre would log that the
// image could not be loaded. It borrows the building icon until the sprite pinned at
// basemaps_assets_commit has a townhall icon; then delete the swap.
/** The place kind the pinned sprite has no icon for. */
const TOWN_HALL_KIND = 'townhall'
/** The sprite's icon a town hall shows instead. */
const TOWN_HALL_ICON = 'building'

/** The placeholders MapLibre fills in a glyphs URL, one file per font and range of characters. */
const GLYPH_PLACEHOLDERS = ['{fontstack}', '{range}'] as const

/**
 * What {@link buildMapStyle} needs: the labels' language, and where the map's files are, each on
 * the app's own origin (NFR-209, ADR-084).
 */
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
 * Gives town halls the {@link TOWN_HALL_ICON}, wrapping the icon expression the basemap package
 * gives rather than copying it, so a later version's changes to it still come through. Every other
 * layer is returned as it is. Exported for its tests only: the package's index leaves it out.
 *
 * @throws Error when no symbol layer is named {@link POIS_LAYER}, or its icon is neither a name nor
 *   an expression, so a basemap version that changes either fails a test instead of only the map
 */
export function withTownHallIcon(basemapLayers: LayerSpecification[]): LayerSpecification[] {
  const pois = basemapLayers.find((layer) => layer.id === POIS_LAYER)
  if (pois?.type !== 'symbol') {
    throw new Error(`The basemap has no symbol layer named ${POIS_LAYER}`)
  }
  const icon = pois.layout?.['icon-image']
  // A legacy function object, or no icon at all, can't be the fallback of a match expression.
  if (typeof icon !== 'string' && !Array.isArray(icon)) {
    throw new Error(`The ${POIS_LAYER} layer's icon is neither a name nor an expression`)
  }
  const iconWithTownHall: ExpressionSpecification = [
    'match',
    ['get', 'kind'],
    TOWN_HALL_KIND,
    TOWN_HALL_ICON,
    icon,
  ]
  return basemapLayers.map((layer) =>
    layer === pois
      ? { ...pois, layout: { ...pois.layout, 'icon-image': iconWithTownHall } }
      : layer,
  )
}

/**
 * Builds the MapLibre style for the apps' maps: Protomaps' light basemap from our own PMTiles file,
 * labelled in the screen's language, with our own fonts and sprite (ADR-084, TS §12). The source
 * carries the OpenStreetMap attribution. Town halls take the building icon, which the pinned sprite
 * has, in place of their own, which it lacks. Pure: the same options give an equal style, so a
 * caller rebuilds it only when an option changes, such as the language.
 *
 * @throws RangeError when `glyphsUrl` lacks `{fontstack}` or `{range}`, since MapLibre would then
 *   ask for one file for every label and draw none
 * @throws Error when the basemap has no symbol layer named `pois`, whose icons this changes, or
 *   that layer's icon is neither a name nor an expression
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
    layers: withTownHallIcon(layers(SOURCE, namedFlavor(FLAVOR), { lang: language })),
  }
}
