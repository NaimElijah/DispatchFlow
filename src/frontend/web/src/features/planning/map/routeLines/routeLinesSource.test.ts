import { describe, expect, it } from 'vitest'
import { SAMPLE_ROUTES, SAMPLE_STOPS } from './routeLines.fixtures.ts'
import { routeLinesSource, routeStopsSource } from './routeLinesSource.ts'

describe('routeLinesSource', () => {
  it('GivenTwoRoutes_WhenBuildingTheSource_ThenEachLineKeepsItsIndexAndLabel', () => {
    const source = routeLinesSource(SAMPLE_ROUTES.slice(0, 2))

    expect(source.features.map(({ properties }) => properties)).toEqual([
      { routeId: SAMPLE_ROUTES[0]?.routeId, index: 1, label: '1' },
      { routeId: SAMPLE_ROUTES[1]?.routeId, index: 2, label: '2' },
    ])
    expect(source.features.map(({ geometry }) => geometry.coordinates.length)).toEqual([7, 6])
  })

  it('GivenAGeoPoint_WhenBuildingTheSource_ThenItsCoordinatesAreLongitudeFirst', () => {
    const source = routeLinesSource([
      {
        routeId: 'r',
        index: 4,
        label: '4',
        line: [
          { latitude: 31.25, longitude: 34.79 },
          { latitude: 31.262, longitude: 34.8 },
        ],
      },
    ])

    expect(source.features[0]?.geometry).toEqual({
      type: 'LineString',
      coordinates: [
        [34.79, 31.25],
        [34.8, 31.262],
      ],
    })
  })

  it('GivenNoRoutes_WhenBuildingTheSource_ThenTheCollectionIsEmpty', () => {
    expect(routeLinesSource([])).toEqual({ type: 'FeatureCollection', features: [] })
  })

  it('GivenARouteWithFewerThanTwoPoints_WhenBuildingTheSource_ThenItHasNoLine', () => {
    const source = routeLinesSource([
      { routeId: 'empty', index: 1, label: '1', line: [] },
      { routeId: 'one', index: 2, label: '2', line: [{ latitude: 31.25, longitude: 34.79 }] },
    ])

    expect(source.features).toEqual([])
  })
})

describe('routeStopsSource', () => {
  it('GivenStops_WhenBuildingTheSource_ThenEachIsAPointLongitudeFirstWithItsIdIndexAndSequence', () => {
    const source = routeStopsSource(SAMPLE_STOPS.slice(0, 1))

    expect(source.features).toEqual([
      {
        type: 'Feature',
        properties: { stopId: 'stop-1a', index: 1, sequence: 1 },
        geometry: { type: 'Point', coordinates: [34.7958, 31.2511] },
      },
    ])
  })

  it('GivenNoStops_WhenBuildingTheSource_ThenTheCollectionIsEmpty', () => {
    expect(routeStopsSource([]).features).toEqual([])
  })
})
