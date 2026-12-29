import { createContext, useContext } from 'react'

/** What a map stand-in gives what it holds: the labels the map was created with. */
export interface MapAround {
  readonly locale: Record<string, string> | undefined
}

/** The map stand-in around a component, or `undefined` outside one. */
export const MapAroundContext = createContext<MapAround | undefined>(undefined)

/**
 * The map stand-in around the calling one. react-map-gl's components read their map while rendering,
 * so one that is not inside a map breaks the page, and a stand-in for it must too.
 *
 * @param component the calling component's name, for the failure
 * @throws Error outside a map
 */
export function useMapAround(component: string): MapAround {
  const map = useContext(MapAroundContext)
  if (map === undefined) {
    throw new Error(`${component} is not inside a map: put it in BaseMap`)
  }
  return map
}
