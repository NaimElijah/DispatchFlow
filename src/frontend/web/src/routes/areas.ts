import type { Resources } from '@dispatchflow/i18n'
import type { LinkProps } from '@tanstack/react-router'

/** The menu's names among the shell's `navigation` strings, without the ones that name a control. */
type MenuLabel = Exclude<
  keyof Resources['shell']['navigation'],
  'label' | 'open' | 'close' | 'pagesOf'
>

/** A page the menu leads to. */
export interface AreaPage {
  /**
   * Its address, checked against the route tree. It holds no parameter, which a menu couldn't fill:
   * a page with a date has a path without one that leads to tomorrow's, as `/plans` does.
   */
  readonly to: Exclude<NonNullable<LinkProps['to']>, '.' | '..' | `${string}$${string}`>
  readonly label: MenuLabel
}

/** An area of the app: an item of the top bar, and the pages it holds. */
export interface Area {
  /** What the address of each of its pages begins with, those the menu doesn't show included. */
  readonly path: `/${string}`
  readonly label: MenuLabel
  /**
   * The pages the menu shows, the first being the one the area's item opens. With more than one,
   * they are listed in a row under the bar. A screen that must be reachable from the menu adds its
   * page here, and its name to the `navigation` strings of both languages.
   */
  readonly pages: readonly [AreaPage, ...AreaPage[]]
}

/** The menu, in the order the top bar shows it (ADR-216). */
export const areas: readonly Area[] = [
  // `/plans` opens tomorrow's plan, and the area stays current on every plan's page.
  { path: '/plans', label: 'plan', pages: [{ to: '/plans', label: 'plan' }] },
  {
    path: '/orders',
    label: 'orders',
    pages: [
      { to: '/orders/all', label: 'allOrders' },
      { to: '/orders/new', label: 'newOrder' },
      { to: '/orders/import', label: 'import' },
    ],
  },
  {
    path: '/customers',
    label: 'customers',
    pages: [
      { to: '/customers/all', label: 'allCustomers' },
      { to: '/customers/flagged', label: 'flagged' },
      { to: '/customers/new', label: 'newCustomer' },
    ],
  },
  {
    path: '/fleet',
    label: 'fleet',
    pages: [
      { to: '/fleet/depots', label: 'depots' },
      { to: '/fleet/vehicles', label: 'vehicles' },
      { to: '/fleet/drivers', label: 'drivers' },
      // Opens tomorrow's roster, as `/plans` opens its plan.
      { to: '/fleet/roster', label: 'roster' },
    ],
  },
]

/** Whether an address is a path's own or lies under it: `/orders/1` is under `/orders`. */
function isUnder(address: string, path: string): boolean {
  return address === path || address.startsWith(`${path}/`)
}

/** Where an address stands in the menu: its area, and the page of it that is open, if either is. */
export interface MenuPlace {
  readonly area: Area | undefined
  readonly page: AreaPage | undefined
}

/**
 * Finds where an address stands in the menu. The page is the one with the longest address the open
 * one lies under, so an address under a page's, such as a date's roster, keeps that page current.
 */
export function menuPlaceOf(address: string): MenuPlace {
  const area = areas.find(({ path }) => isUnder(address, path))
  const page = area?.pages
    .filter(({ to }) => isUnder(address, to))
    .reduce<AreaPage | undefined>(
      (longest, each) =>
        longest === undefined || each.to.length > longest.to.length ? each : longest,
      undefined,
    )
  return { area, page }
}
