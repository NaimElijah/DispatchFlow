/**
 * The start of every route shape's query key, for the planning map that reads the shapes and the
 * location page that changes them. A shape runs through the stops' places as the core knows them now,
 * so a placed location changes a line while its plan's version stays the same (#228): a saved location
 * marks every shape stale with this key. The two features meet here, since neither imports the other.
 */
export const ROUTE_SHAPES_KEY = ['routeShapes'] as const
