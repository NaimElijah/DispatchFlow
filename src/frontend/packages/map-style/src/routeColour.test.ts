import { namedFlavor, type Flavor } from '@protomaps/basemaps'
import { describe, expect, test } from 'vitest'
import { MOVED_LOCATION_COLOUR } from './movedLocationColour.ts'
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

/** A colour's red, green and blue, 0 to 255, from the two forms the basemap writes. */
function channelsOf(colour: string): number[] {
  const inRgba = /^rgba\((\d+), (\d+), (\d+), 1\)$/.exec(colour)
  if (inRgba !== null) {
    return inRgba.slice(1).map(Number)
  }
  const inHex = /^#(..)(..)(..)$/.exec(colour)
  if (inHex === null) {
    throw new Error(`The basemap writes a colour in a form this test can't read: ${colour}`)
  }
  return inHex.slice(1).map((pair) => Number.parseInt(pair, 16))
}

/** A colour's relative luminance, as WCAG 2.2 defines it. */
function luminance(colour: string): number {
  const [red, green, blue] = channelsOf(colour).map((value) => {
    const channel = value / 255
    return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue
}

/** The contrast of two colours, from 1 to 21, as WCAG 2.2 defines it. */
function contrast(one: string, other: string): number {
  const [darker, lighter] = [luminance(one), luminance(other)].sort((a, b) => a - b)
  return (lighter + 0.05) / (darker + 0.05)
}

/** Every colour of the light basemap a line is drawn over, each with its name. */
function mapBackgrounds(): (readonly [string, string])[] {
  const flavor = namedFlavor('light')
  const landcover = Object.entries(flavor.landcover ?? {})
  expect(landcover.length).toBeGreaterThan(0)
  return [...BACKGROUNDS.map((name) => [name, flavor[name]] as const), ...landcover]
}

describe('routeColour', () => {
  test('GivenEveryRouteIndexFrom1To30_WhenAskingForItsColour_ThenThereAre30DistinctColours', () => {
    expect(MAX_ROUTE_INDEX).toBe(30)
    expect(new Set(EVERY_INDEX.map(routeColour)).size).toBe(30)
  })

  test('GivenTheFirstFiveIndexes_WhenAskingForTheirColours_ThenTheyAreTheDesignsInItsOrder', () => {
    // Teal, amber, violet, red and green, as docs/design/planning.png gives them to V1 to V5.
    expect([1, 2, 3, 4, 5].map(routeColour)).toEqual([
      '#0E7882',
      '#956203',
      '#684AFF',
      '#CE2B45',
      '#2E7B49',
    ])
  })

  test('GivenAnIndexNoRouteHas_WhenAskingForItsColour_ThenItThrows', () => {
    for (const index of [0, 31, -1, 1.5, Number.NaN]) {
      expect(() => routeColour(index), String(index)).toThrow(RangeError)
    }
  })

  test('GivenEveryRouteColour_WhenComparedWithTheMapsBackgrounds_ThenEachReaches3To1', () => {
    const backgrounds = mapBackgrounds()
    for (const index of EVERY_INDEX) {
      for (const [name, colour] of backgrounds) {
        expect(
          contrast(routeColour(index), colour),
          `route ${index} on ${name}`,
        ).toBeGreaterThanOrEqual(3)
      }
    }
  })
})

describe('MOVED_LOCATION_COLOUR', () => {
  test('GivenTheMovedLocationsLine_WhenComparedWithTheMapsBackgrounds_ThenItReaches3To1', () => {
    for (const [name, colour] of mapBackgrounds()) {
      expect(contrast(MOVED_LOCATION_COLOUR, colour), name).toBeGreaterThanOrEqual(3)
    }
  })
})
