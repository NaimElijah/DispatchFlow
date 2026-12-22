import type { LinkProps } from '@tanstack/react-router'

/** A page the menu leads to. */
export interface AreaPage {
  /** Its address, checked against the route tree. */
  readonly to: NonNullable<LinkProps['to']>
  /** Its name among the shell's `navigation` strings. */
  readonly label: 'plan' | 'orders' | 'import' | 'flagged' | 'fleet'
}

/** An area of the app: an item of the top bar, and the pages it holds. */
export interface Area {
  /** What the address of each of its pages begins with, those the menu doesn't show included. */
  readonly path: `/${string}`
  /** Its name among the shell's `navigation` strings. */
  readonly label: 'plan' | 'orders' | 'customers' | 'fleet'
  /**
   * The pages the menu shows, the first being the one the area's item opens. With more than one,
   * they are listed in a row under the bar, so a screen that must be reachable from the menu adds
   * its page here and nothing else.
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
      { to: '/orders', label: 'orders' },
      { to: '/orders/import', label: 'import' },
    ],
  },
  {
    path: '/customers',
    label: 'customers',
    pages: [{ to: '/customers/flagged', label: 'flagged' }],
  },
  { path: '/fleet', label: 'fleet', pages: [{ to: '/fleet', label: 'fleet' }] },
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
 * one lies under, so `/orders/import` is the import and not the orders.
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
