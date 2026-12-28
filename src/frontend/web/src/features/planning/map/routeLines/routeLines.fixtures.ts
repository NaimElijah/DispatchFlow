import type { RouteLine, RouteStop } from './routeLinesSource.ts'

/**
 * Sample routes in Be'er Sheva, with no customer data: straight lines between invented points near the
 * city centre, for the tests and for looking at the layer before #228 feeds it.
 */

/** The delivery date the samples are planned for. */
export const SAMPLE_DATE = '2027-01-12'

const DEPOT = { latitude: 31.2455, longitude: 34.7925 } as const

export const SAMPLE_ROUTES: readonly RouteLine[] = [
  {
    routeId: routeIdOf(1),
    index: 1,
    label: '1',
    line: [
      DEPOT,
      { latitude: 31.2482, longitude: 34.7931 },
      { latitude: 31.2511, longitude: 34.7958 },
      { latitude: 31.2526, longitude: 34.7994 },
      { latitude: 31.2497, longitude: 34.8012 },
      { latitude: 31.2468, longitude: 34.7979 },
      DEPOT,
    ],
  },
  {
    routeId: routeIdOf(2),
    index: 2,
    label: '2',
    line: [
      DEPOT,
      { latitude: 31.2431, longitude: 34.7898 },
      { latitude: 31.2403, longitude: 34.7861 },
      { latitude: 31.2379, longitude: 34.7884 },
      { latitude: 31.2412, longitude: 34.7937 },
      DEPOT,
    ],
  },
  {
    routeId: routeIdOf(3),
    index: 3,
    label: '3',
    line: [
      DEPOT,
      { latitude: 31.2449, longitude: 34.7983 },
      { latitude: 31.2421, longitude: 34.8035 },
      { latitude: 31.2457, longitude: 34.8068 },
      DEPOT,
    ],
  },
]

export const SAMPLE_STOPS: readonly RouteStop[] = [
  stop('1a', 1, 1, 31.2511, 34.7958, '2027-01-12T06:05:00Z'),
  stop('1b', 1, 2, 31.2526, 34.7994, '2027-01-12T06:20:00Z'),
  stop('1c', 1, 3, 31.2497, 34.8012, '2027-01-12T06:41:00Z'),
  stop('2a', 2, 1, 31.2403, 34.7861, '2027-01-12T07:10:00Z'),
  stop('2b', 2, 2, 31.2379, 34.7884, '2027-01-12T07:32:00Z'),
  stop('3a', 3, 1, 31.2421, 34.8035, '2027-01-12T21:50:00Z'),
  stop('3b', 3, 2, 31.2457, 34.8068, '2027-01-12T22:15:00Z'),
]

function stop(
  id: string,
  index: number,
  sequence: number,
  latitude: number,
  longitude: number,
  plannedArrival: string,
): RouteStop {
  return {
    stopId: `stop-${id}`,
    routeId: routeIdOf(index),
    index,
    sequence,
    location: { latitude, longitude },
    plannedArrival,
  }
}

function routeIdOf(index: number): string {
  return `0b6f2a4e-1c3d-4e5f-8a9b-0c1d2e3f4a5${String(index)}`
}
