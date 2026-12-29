import { screen, within } from '@testing-library/react'
import { accountIdOf, depotIdOf, vehicleIdOf } from './fleetCore.ts'

/** Tomorrow in Israel at `renderApp`'s clock, and yesterday. */
export const TOMORROW = '2026-11-26'
export const YESTERDAY = '2026-11-24'
export const ROSTER = `/fleet/roster/${TOMORROW}`

/** A depot with a location and opening hours, and one with no hours. */
export const NORTH = {
  depotId: depotIdOf(1),
  name: 'North depot',
  active: true,
  location: { latitude: 31.2586832, longitude: 34.7976453 },
  hours: { opens: '06:30', closes: '17:00' },
}
export const SOUTH = {
  depotId: depotIdOf(2),
  name: 'South depot',
  active: true,
  location: { latitude: 31.23, longitude: 34.805 },
}

/** A vehicle told apart by its number, with a capacity of its own. */
export const vehicle = (
  number: number,
  changes: { active?: boolean; endDepotId?: string } = {},
) => ({
  vehicleId: vehicleIdOf(number),
  name: `V0${number}`,
  plate: `100000${number}`,
  capacityKg: 1000 + number,
  capacityLitres: 2000 + number,
  startDepotId: NORTH.depotId,
  endDepotId: NORTH.depotId,
  active: true,
  ...changes,
})

/** The hour a driver starts at, each one later than the last. */
const hour = (digit: number) => String(digit + 5).padStart(2, '0')

/** A driver whose default vehicle has this number, their own when left out. */
export const driver = (digit: number, name: string, vehicleNumber = digit) => ({
  accountId: accountIdOf(digit),
  name,
  phone: `+97250000000${digit}`,
  defaultShift: { start: `${hour(digit)}:00`, end: '16:00' },
  defaultVehicleId: vehicleIdOf(vehicleNumber),
  active: true,
  etag: '"0"',
})

/** A rostered driver, in the vehicle with their own digit unless `changes` says otherwise. */
export const entry = (
  digit: number,
  changes: {
    vehicle?: { kind: 'NOT_SET' } | { kind: 'NO_VEHICLE' } | { kind: 'ASSIGNED'; vehicleId: string }
    status?: 'NOT_A_DRIVER' | 'RETIRED' | 'ANONYMIZED'
  } = {},
) => ({
  accountId: accountIdOf(digit),
  shift: { start: `${hour(digit)}:30`, end: '15:00' },
  vehicle: { kind: 'ASSIGNED' as const, vehicleId: vehicleIdOf(digit) },
  available: true,
  status: 'ACTIVE' as const,
  ...changes,
})

/** Two depots, two vehicles in use, and a third that is retired. */
export const FLEET = {
  depots: [NORTH, SOUTH],
  vehicles: [vehicle(1), vehicle(2), vehicle(3, { active: false })],
}
export const DANA = driver(1, 'Dana Levi')
export const OMER = driver(2, 'Omer Katz')

/** The table of the drivers on the date. */
export const rosterTable = () =>
  screen.findByRole('table', { name: 'Who works on this date, when, and with which vehicle' })

/** What a cell shows: its text, or what its fields hold, a time window as `07:00–16:00`. */
function shownIn(cell: HTMLElement): string {
  const boxes = within(cell).queryAllByRole<HTMLInputElement>('spinbutton')
  if (boxes.length > 0) {
    const [fromHours, fromMinutes, toHours, toMinutes] = boxes.map(({ value }) => value)
    return `${fromHours}:${fromMinutes}–${toHours}:${toMinutes}`
  }
  const select = within(cell).queryByRole<HTMLInputElement>('combobox')
  return `${select === null ? '' : select.value || select.placeholder}${cell.textContent}`
}

/**
 * What a driver's row of the roster shows, cell by cell, but for the cell of its save button, which a
 * date that can still be changed ends each row with.
 */
export async function cellsOf(name: string): Promise<string[]> {
  const table = await rosterTable()
  const first = await within(table).findByText(name, { selector: 'td:first-child bdi' })
  const cells = within(first.closest('tr') as HTMLElement).getAllByRole('cell')
  return cells.slice(0, 7).map(shownIn)
}
