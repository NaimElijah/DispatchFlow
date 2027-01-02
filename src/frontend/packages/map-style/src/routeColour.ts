/**
 * The route colours, in the order of a route's index. The first five are the design's (ADR-216),
 * darkened until each reaches a 3:1 contrast with every land, park, water, building and road colour
 * of the basemap (WCAG 2.2 SC 1.4.11). The rest were chosen to stay as far apart as that limit
 * allows; thirty colours can't all be told apart by eye, so a label always goes with one (FR-240).
 */
const ROUTE_COLOURS = [
  '#0E7882',
  '#956203',
  '#684AFF',
  '#CE2B45',
  '#2E7B49',
  '#055EB8',
  '#C7058D',
  '#A93604',
  '#33446B',
  '#8B048B',
  '#024102',
  '#8B0404',
  '#7C5AAF',
  '#0404A9',
  '#63471D',
  '#AC05D6',
  '#025E4C',
  '#470A35',
  '#5E5E64',
  '#5719B3',
  '#8A425F',
  '#022741',
  '#A90446',
  '#1010F9',
  '#412702',
  '#653D7F',
  '#701053',
  '#7D1FDB',
  '#620E16',
  '#361070',
] as const

/** The highest index a route can have (ADR-101). */
export const MAX_ROUTE_INDEX = ROUTE_COLOURS.length

/**
 * The one colour a route is drawn in everywhere: on the map, the timeline, lists and printouts
 * (FR-148). Show the route's label beside it, never the colour alone (FR-240, NFR-46).
 *
 * @param index the route's stable index, 1 to {@link MAX_ROUTE_INDEX}, as the plan read gives it
 * @returns the colour as `#RRGGBB`
 * @throws RangeError for any other index, which only damaged data could hold
 */
export function routeColour(index: number): string {
  const colour = ROUTE_COLOURS.at(index - 1)
  if (!Number.isInteger(index) || index < 1 || colour === undefined) {
    throw new RangeError(`A route's index is a whole number from 1 to ${MAX_ROUTE_INDEX}: ${index}`)
  }
  return colour
}
