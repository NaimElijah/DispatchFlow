import type { components } from '@dispatchflow/api-client'
import { coreClient } from '../../../lib/coreClient.ts'
import { useVersionedSave, type VersionedSaveOptions } from '../../../lib/versionedSave.ts'

/** The point a location is placed at, latitude and longitude in WGS 84 degrees. */
export type Placement = components['schemas']['PlaceCustomerLocationRequest']

/**
 * A point the map gave, by a drop, a click or its middle, as the request carries it. MapLibre's
 * `lngLat` and GeoJSON put the longitude first, and the request names each axis, so this is the one
 * place the two meet.
 *
 * @param lngLat the point as MapLibre gives it
 */
export function placementOf(lngLat: { readonly lng: number; readonly lat: number }): Placement {
  return { latitude: lngLat.lat, longitude: lngLat.lng }
}

/** One customer's location to place: whose it is, and the point. */
export interface LocationPlacing {
  readonly customerId: string
  readonly point: Placement
}

/**
 * Places a customer's location by hand (FR-14, FR-218), at the version the flagged list gave
 * (BR-76): `mutate({ body: { customerId, point }, etag })` sends the point with `If-Match`. The
 * request names its customer, so a screen that shows several can tell whose save it is reading. The
 * core answers 204 with nothing to read; a refusal rejects with a `RequestError`, as
 * `useVersionedSave` says.
 *
 * The point is personal data: it stays in the mutation's memory and is never logged (NFR-19).
 *
 * @param onSaved called once a location is stored, such as to read the flagged list again
 */
export function usePlaceLocation(
  onSaved: VersionedSaveOptions<LocationPlacing, never, string>['onSaved'],
) {
  return useVersionedSave<LocationPlacing, never, string>({
    send: ({ customerId, point }, header) =>
      coreClient.PUT('/customers/{customerId}/location', {
        params: { path: { customerId }, header },
        body: point,
      }),
    onSaved,
  })
}
