import { createRoute } from '@tanstack/react-router'
import { shellRoute } from '../../routes/shellRoute.ts'
import { DepotsPage } from './depots/DepotsPage.tsx'
import { DriversPage } from './drivers/DriversPage.tsx'
import { VehiclesPage } from './vehicles/VehiclesPage.tsx'

/** `/fleet/depots`: the company's depots, and the form that adds and changes one (FR-04). */
export const depotsRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/depots',
  component: DepotsPage,
})

/** `/fleet/vehicles`: the company's vehicles, and the form that adds and changes one (FR-05). */
export const vehiclesRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/vehicles',
  component: VehiclesPage,
})

/** `/fleet/drivers`: the company's drivers, and the form that adds and changes one (FR-06). */
export const driversRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/drivers',
  component: DriversPage,
})

/** The Fleet area's routes, which `src/routeTree.ts` gathers. */
export const fleetRoutes = [depotsRoute, vehiclesRoute, driversRoute] as const
