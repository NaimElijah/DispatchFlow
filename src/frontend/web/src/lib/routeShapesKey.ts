/**
 * The start of every route shape's query key, for the planning screen that reads the shapes and the
 * pages that change them. A shape runs from the vehicle's start depot through the stops' places to its
 * end depot, all as the core knows them now, so a placed location, or a saved depot or vehicle, changes
 * a line while its plan's version stays the same (#228): each marks every shape stale with this key.
 * The features meet here, since none imports another.
 */
export const ROUTE_SHAPES_KEY = ['routeShapes'] as const
