import { createRoute, redirect } from '@tanstack/react-router'
import { isDeliveryDate, tomorrowInIsrael } from '../../lib/deliveryDate.ts'
import { shellRoute } from '../../routes/shellRoute.ts'
import { DepotsPage } from './depots/DepotsPage.tsx'
import { DriversPage } from './drivers/DriversPage.tsx'
import { RosterPage } from './roster/RosterPage.tsx'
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

/**
 * `/fleet/roster` leads to tomorrow's roster in Israel, the date a dispatcher plans, as `/plans`
 * leads to its plan. It replaces its own entry in the history, so Back leaves the roster.
 */
export const rostersRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/roster',
  beforeLoad: ({ context }) => {
    throw redirect({
      to: '/fleet/roster/$date',
      params: { date: tomorrowInIsrael(context.now()) },
      replace: true,
    })
  },
})

/**
 * `/fleet/roster/$date`: who drives what on one delivery date (FR-54). An address whose date is not
 * a real `YYYY-MM-DD` date shows the not-found page.
 */
export const rosterRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'fleet/roster/$date',
  params: {
    parse: ({ date }) => (isDeliveryDate(date) ? { date } : false),
    stringify: ({ date }) => ({ date }),
  },
  component: RosterPage,
})

/** The Fleet area's routes, which `src/routeTree.ts` gathers. */
export const fleetRoutes = [
  depotsRoute,
  vehiclesRoute,
  driversRoute,
  rostersRoute,
  rosterRoute,
] as const
