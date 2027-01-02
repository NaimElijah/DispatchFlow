/**
 * The English strings of the web app's shell: its top bar, its navigation and the pages no area
 * owns. The source of the namespace's shape, which `he/shell.ts` must match key for key.
 *
 * `navigation` names each area and each of its pages. `deliveryDate.shown` names the bar's date
 * button by what it is and what it shows, since a button's name must hold its visible text
 * (WCAG 2.2 SC 2.5.3).
 */
export const shell = {
  productName: 'DispatchFlow',
  pageTitle: '{{page}} · DispatchFlow',
  navigation: {
    label: 'Main',
    open: 'Open the menu',
    close: 'Close the menu',
    pagesOf: 'Pages of {{area}}',
    plan: 'Plan',
    orders: 'Orders',
    allOrders: 'All orders',
    newOrder: 'New order',
    import: 'Import',
    customers: 'Customers',
    allCustomers: 'All customers',
    flagged: 'Flagged addresses',
    newCustomer: 'New customer',
    fleet: 'Fleet',
    depots: 'Depots',
    vehicles: 'Vehicles',
    drivers: 'Drivers',
    roster: 'Roster',
  },
  deliveryDate: {
    shown: 'Delivery date: {{date}}',
    previous: 'Previous day',
    next: 'Next day',
  },
  language: 'Interface language',
  notFound: {
    title: 'Page not found',
    body: 'No page has this address.',
    home: 'Go to the planning screen',
  },
  error: {
    title: 'Something went wrong',
    body: 'This page could not be shown. Try again, and reload the page if it keeps happening.',
    retry: 'Try again',
    reload: 'The app could not be shown. Reload the page.',
  },
} as const
