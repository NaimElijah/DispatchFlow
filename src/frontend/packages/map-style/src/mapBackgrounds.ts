import { namedFlavor, type Flavor } from '@protomaps/basemaps'

/** The Protomaps flavour drawn under the routes: light, so route colours stand out on it. */
export const FLAVOR = 'light'

/**
 * What a route is drawn over: the basemap's fills and roads, not its labels, borders or rails. The
 * flavour's other road and casing keys are left out, since each repeats a colour listed here.
 */
const BACKGROUNDS = [
  'earth',
  'background',
  'buildings',
  'water',
  'park_a',
  'park_b',
  'wood_a',
  'wood_b',
  'scrub_a',
  'scrub_b',
  'sand',
  'beach',
  'hospital',
  'industrial',
  'school',
  'pedestrian',
  'zoo',
  'military',
  'aerodrome',
  'runway',
  'glacier',
  'pier',
  'other',
  'minor_service',
  'minor_a',
  'minor_b',
  'link',
  'major',
  'highway',
  'minor_casing',
  'major_casing_late',
  'highway_casing_late',
  'tunnel_minor',
  'tunnel_major',
  'tunnel_highway',
  'bridges_minor',
  'bridges_major',
  'bridges_highway',
] as const satisfies readonly (keyof Flavor)[]

/**
 * Every colour of the basemap a line or a mark is drawn over, each with its name: its fills and roads,
 * and every kind of land cover, but not its labels, borders or rails. Tests hold `routeColour`'s
 * colours, in this package, and the line of a moved location, in the web app, to a 3:1 contrast
 * with each (WCAG 2.2 SC 1.4.11, NFR-46).
 *
 * @throws Error when the basemap has no land cover, which would leave a check passing on too little
 */
export function mapBackgroundColours(): (readonly [name: string, colour: string])[] {
  const flavor = namedFlavor(FLAVOR)
  const landcover = Object.entries(flavor.landcover ?? {})
  if (landcover.length === 0) {
    throw new Error(`The ${FLAVOR} basemap names no land cover`)
  }
  return [...BACKGROUNDS.map((name) => [name, flavor[name]] as const), ...landcover]
}
