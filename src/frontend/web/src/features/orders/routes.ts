import { createRoute } from '@tanstack/react-router'
import { shellRoute } from '../../routes/shellRoute.ts'
import { CustomersPage } from './customers/CustomersPage.tsx'
import { NewCustomerPage } from './customers/NewCustomerPage.tsx'
import { FlaggedAddressesPage } from './flagged/FlaggedAddressesPage.tsx'
import { ImportScreen } from './import/ImportScreen.tsx'
import { PlaceLocationPage } from './location/PlaceLocationPage.tsx'
import { AllOrdersPage } from './orders/AllOrdersPage.tsx'
import { NewOrderPage } from './orders/NewOrderPage.tsx'

/**
 * `/orders/all`: every order, of every delivery date, with a search and filters over them (FR-421,
 * FR-259), which the Orders area opens.
 */
export const allOrdersRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'orders/all',
  component: AllOrdersPage,
})

/** `/orders/new`: the form that places an order (FR-09). */
export const newOrderRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'orders/new',
  component: NewOrderPage,
})

/**
 * `/orders/import`: an orders file's upload and preview, then its confirmation or discard (FR-10,
 * FR-203, FR-204).
 */
export const orderImportRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'orders/import',
  component: ImportScreen,
})

/**
 * `/customers/all`: every customer but the anonymized, by name, and a search over them (FR-56,
 * FR-134).
 */
export const customersRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'customers/all',
  component: CustomersPage,
})

/** `/customers/flagged`: the customers whose address is flagged, to check before a solve. */
export const flaggedAddressesRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'customers/flagged',
  component: FlaggedAddressesPage,
})

/** `/customers/new`: the form that registers a customer (FR-08). */
export const newCustomerRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'customers/new',
  component: NewCustomerPage,
})

/** A UUID in its written form, the contract's `CustomerId`, in either case. */
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/**
 * `/customers/$customerId/location`: where a dispatcher places a flagged customer's location by
 * hand (FR-14, FR-218). An ID that is no UUID matches no route, so it shows the not-found page. The
 * ID is kept in lower case, the core's own form, so it finds the customer in the flagged list.
 */
export const placeLocationRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: 'customers/$customerId/location',
  params: {
    parse: ({ customerId }) =>
      UUID_PATTERN.test(customerId) ? { customerId: customerId.toLowerCase() } : false,
    stringify: ({ customerId }) => ({ customerId }),
  },
  component: PlaceLocationPage,
})

/** The routes of the menu's Orders and Customers areas, which `src/routeTree.ts` gathers. */
export const ordersRoutes = [
  allOrdersRoute,
  newOrderRoute,
  orderImportRoute,
  customersRoute,
  flaggedAddressesRoute,
  newCustomerRoute,
  placeLocationRoute,
] as const
