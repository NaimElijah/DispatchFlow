import { describe, expect, it } from 'vitest'
import { SAMPLE_STOPS } from './routeLines.fixtures.ts'
import { toRouteLinesGeoJson, toRouteStopsGeoJson } from './toRouteLinesGeoJson.ts'

describe('toRouteLinesGeoJson', () => {
  it('GivenTwoRoutes_WhenTurnedIntoGeoJson_ThenEachLineKeepsItsIndexAndLabel', () => {
    const line = [
      { latitude: 31.25, longitude: 34.79 },
      { latitude: 31.262, longitude: 34.8 },
    ]

    const source = toRouteLinesGeoJson([
      { routeId: 'first', index: 1, label: '1', line },
      // A label that isn't the index as text, so one can't pass for the other.
      { routeId: 'second', index: 2, label: 'North', line },
    ])

    expect(source.features.map(({ properties }) => properties)).toEqual([
      { routeId: 'first', index: 1, label: '1' },
      { routeId: 'second', index: 2, label: 'North' },
    ])
  })

  it('GivenAGeoPoint_WhenTurnedIntoGeoJson_ThenItsCoordinatesAreLongitudeFirst', () => {
    const source = toRouteLinesGeoJson([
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

  it('GivenNoRoutes_WhenTurnedIntoGeoJson_ThenTheCollectionIsEmpty', () => {
    expect(toRouteLinesGeoJson([])).toEqual({ type: 'FeatureCollection', features: [] })
  })

  it('GivenARouteWithFewerThanTwoPoints_WhenTurnedIntoGeoJson_ThenItHasNoLine', () => {
    const source = toRouteLinesGeoJson([
      { routeId: 'empty', index: 1, label: '1', line: [] },
      { routeId: 'one', index: 2, label: '2', line: [{ latitude: 31.25, longitude: 34.79 }] },
    ])

    expect(source.features).toEqual([])
  })
})

describe('toRouteStopsGeoJson', () => {
  it('GivenStops_WhenTurnedIntoGeoJson_ThenEachIsAPointLongitudeFirstWithItsIdRouteAndSequence', () => {
    const source = toRouteStopsGeoJson(SAMPLE_STOPS.slice(0, 1))
    const [stop] = SAMPLE_STOPS

    expect(source.features).toEqual([
      {
        type: 'Feature',
        properties: {
          stopId: 'stop-1a',
          routeId: stop?.routeId,
          index: 1,
          sequence: 1,
          drawOrder: 0,
        },
        geometry: { type: 'Point', coordinates: [34.7958, 31.2511] },
      },
    ])
  })

  it('GivenNoStops_WhenTurnedIntoGeoJson_ThenTheCollectionIsEmpty', () => {
    expect(toRouteStopsGeoJson([]).features).toEqual([])
  })
})
