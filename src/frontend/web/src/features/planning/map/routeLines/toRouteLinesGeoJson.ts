import type { GeoPoint, LongitudeLatitude } from '../mapPoints.ts'

/** A route's line as the layer draws it, shaped like the contract's `RouteShape`, plus its label. */
export interface RouteLine {
  readonly routeId: string
  /** The route's `RouteIndex`, 1 to 30, which picks its colour (FR-148). */
  readonly index: number
  /** The route's name as the cards, the stop table and the legend show it, such as `3`. */
  readonly label: string
  /** The road line, in driving order, latitude first as the API gives it. */
  readonly line: readonly GeoPoint[]
}

/** A stop as the layer draws it: where it is, which route it is on, and its place in that route. */
export interface RouteStop {
  readonly stopId: string
  /** Its route, by which it is drawn as the chosen route or as another. */
  readonly routeId: string
  /** Its route's `RouteIndex`, 1 to 30. */
  readonly index: number
  /** Its place in its route, from 1. */
  readonly sequence: number
  readonly location: GeoPoint
  /** When the vehicle reaches it, an RFC 3339 instant; absent when the plan hasn't timed it. */
  readonly plannedArrival?: string
}

/** The properties of a route's line: what the layers' expressions read. */
export interface RouteLineProperties {
  readonly routeId: string
  readonly index: number
  readonly label: string
}

/** The properties of a stop: what the layers' expressions read, and what a click reports. */
export interface RouteStopProperties {
  readonly stopId: string
  readonly routeId: string
  readonly index: number
  readonly sequence: number
  /**
   * Its place among the stops, one of its own: where stops overlap, the highest is on top, but the
   * chosen route's go above all the others.
   */
  readonly drawOrder: number
}

/** GeoJSON's collection of features of one kind of geometry. */
interface FeatureCollection<G, P> {
  readonly type: 'FeatureCollection'
  readonly features: readonly {
    readonly type: 'Feature'
    readonly properties: P
    readonly geometry: G
  }[]
}

type LineString = {
  readonly type: 'LineString'
  readonly coordinates: readonly LongitudeLatitude[]
}
type Point = { readonly type: 'Point'; readonly coordinates: LongitudeLatitude }

/** Turns a point longitude first, as GeoJSON writes it. */
function toLongitudeLatitude({ latitude, longitude }: GeoPoint): LongitudeLatitude {
  return [longitude, latitude]
}

/**
 * The GeoJSON of the routes' lines, one `LineString` each, carrying its index and label.
 *
 * A route with fewer than two points has no line to draw, so it gives no feature: the server
 * answers an empty line for a route with no stops.
 */
export function toRouteLinesGeoJson(
  routes: readonly RouteLine[],
): FeatureCollection<LineString, RouteLineProperties> {
  return {
    type: 'FeatureCollection',
    features: routes
      .filter(({ line }) => line.length >= 2)
      .map(({ routeId, index, label, line }) => ({
        type: 'Feature',
        properties: { routeId, index, label },
        geometry: { type: 'LineString', coordinates: line.map(toLongitudeLatitude) },
      })),
  }
}

/** The GeoJSON of the stops, one `Point` each, carrying its ID, its route and its sequence number. */
export function toRouteStopsGeoJson(
  stops: readonly RouteStop[],
): FeatureCollection<Point, RouteStopProperties> {
  return {
    type: 'FeatureCollection',
    features: stops.map(({ stopId, routeId, index, sequence, location }, drawOrder) => ({
      type: 'Feature',
      properties: { stopId, routeId, index, sequence, drawOrder },
      geometry: { type: 'Point', coordinates: toLongitudeLatitude(location) },
    })),
  }
}
