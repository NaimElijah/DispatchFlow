import { createRoute } from '@tanstack/react-router'
import { shellRoute } from '../../routes/shellRoute.ts'
import { DepotsPage } from './depots/DepotsPage.tsx'

/** `/fleet/depots`: the company's depots, and the form that adds and changes one (FR-04). */
export const depotsRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/depots',
  component: DepotsPage,
})

/** The Fleet area's routes, which `src/routeTree.ts` gathers. */
export const fleetRoutes = [depotsRoute] as const
