import { namedFlavor, type Flavor } from '@protomaps/basemaps'
import { describe, expect, test } from 'vitest'
import { MAX_ROUTE_INDEX, routeColour } from './routeColour.ts'

const EVERY_INDEX = Array.from({ length: MAX_ROUTE_INDEX }, (_, position) => position + 1)

/** What a route is drawn over: the basemap's fills and roads, not its labels, borders or rails. */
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

/** A colour's relative luminance, as WCAG 2.2 defines it. */
function luminance(colour: string): number {
  const digits = colour.slice(1)
  const pairs =
    digits.length === 3 ? [...digits].map((digit) => digit + digit) : digits.match(/../g)
  const [red, green, blue] = (pairs ?? []).map((pair) => {
    const channel = Number.parseInt(pair, 16) / 255
    return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue
}

/** The contrast of two colours, from 1 to 21, as WCAG 2.2 defines it. */
function contrast(one: string, other: string): number {
  const [darker, lighter] = [luminance(one), luminance(other)].sort((a, b) => a - b)
  return (lighter + 0.05) / (darker + 0.05)
}

describe('routeColour', () => {
  test('GivenEveryRouteIndexFrom1To30_WhenAskingForItsColour_ThenThereAre30DistinctColours', () => {
    expect(MAX_ROUTE_INDEX).toBe(30)
    expect(new Set(EVERY_INDEX.map(routeColour)).size).toBe(30)
  })

  test('GivenAnIndexNoRouteHas_WhenAskingForItsColour_ThenItThrows', () => {
    for (const index of [0, 31, -1, 1.5, Number.NaN]) {
      expect(() => routeColour(index), String(index)).toThrow(RangeError)
    }
  })

  test('GivenEveryRouteColour_WhenComparedWithTheMapsBackgrounds_ThenEachReaches3To1', () => {
    const flavor = namedFlavor('light')
    for (const index of EVERY_INDEX) {
      for (const background of BACKGROUNDS) {
        expect(
          contrast(routeColour(index), flavor[background]),
          `route ${index} on ${background}`,
        ).toBeGreaterThanOrEqual(3)
      }
    }
  })
})
