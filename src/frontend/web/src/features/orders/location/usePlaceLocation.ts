import type { components } from '@dispatchflow/api-client'
import { coreClient } from '../../../lib/coreClient.ts'
import { useVersionedSave, type VersionedSaveOptions } from '../../../lib/versionedSave.ts'

/** The point a location is placed at, latitude and longitude in WGS 84 degrees. */
export type Placement = components['schemas']['PlaceCustomerLocationRequest']

/**
 * The point a marker was dropped on, as the request carries it. MapLibre's `lngLat` and GeoJSON put
 * the longitude first, and the request names each axis, so this is the one place the two meet.
 *
 * @param lngLat the point as MapLibre gives it
 */
export function placementOf(lngLat: { readonly lng: number; readonly lat: number }): Placement {
  return { latitude: lngLat.lat, longitude: lngLat.lng }
}

/**
 * Places a customer's location by hand (FR-14, FR-218), at the version the flagged list gave
 * (BR-76): `mutate({ body, etag })` sends the point with `If-Match`. The core answers 204 with
 * nothing to read; a refusal rejects with a `RequestError`, as `useVersionedSave` says.
 *
 * The point is personal data: it stays in the mutation's memory and is never logged (NFR-19).
 *
 * @param customerId the customer whose location is placed
 * @param onSaved called once the location is stored, such as to read the flagged list again
 */
export function usePlaceLocation(
  customerId: string,
  onSaved: VersionedSaveOptions<Placement, never, string>['onSaved'],
) {
  return useVersionedSave<Placement, never, string>({
    send: (body, header) =>
      coreClient.PUT('/customers/{customerId}/location', {
        params: { path: { customerId }, header },
        body,
      }),
    onSaved,
  })
}
