import { expect, test } from 'vitest'
import { menuPlaceOf } from './areas.ts'

test('GivenAnAddress_WhenItsPlaceInTheMenuIsFound_ThenItIsItsAreaAndTheClosestPage', () => {
  for (const [address, area, page] of [
    ['/plans/2026-11-26', 'plan', '/plans'],
    // The area's own address is no page: its item opens the list of every order.
    ['/orders', 'orders', undefined],
    ['/orders/all', 'orders', '/orders/all'],
    ['/orders/import', 'orders', '/orders/import'],
    ['/orders/new', 'orders', '/orders/new'],
    ['/customers/flagged', 'customers', '/customers/flagged'],
    ['/customers/new', 'customers', '/customers/new'],
    // A page the menu doesn't show, such as the one that places a customer's location (#220).
    ['/customers/42/location', 'customers', undefined],
    ['/fleet/depots', 'fleet', '/fleet/depots'],
    ['/fleet/vehicles', 'fleet', '/fleet/vehicles'],
    ['/fleet/drivers', 'fleet', '/fleet/drivers'],
    ['/fleet/roster/2026-11-26', 'fleet', '/fleet/roster'],
    ['/', undefined, undefined],
    ['/ordersome', undefined, undefined],
  ]) {
    const place = menuPlaceOf(address ?? '')

    expect(place.area?.label, address).toBe(area)
    expect(place.page?.to, address).toBe(page)
  }
})
