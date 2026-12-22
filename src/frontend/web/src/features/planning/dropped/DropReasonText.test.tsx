import type { components } from '@dispatchflow/api-client'
import type { Language } from '@dispatchflow/i18n'
import { describe, expect, test } from 'vitest'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { PLAN_DATE } from '../../../test/planningCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { DropReasonText } from './DropReasonText.tsx'

type DropReason = components['schemas']['DropReason']

const DATE = PLAN_DATE as DeliveryDate
const VEHICLE_ID = '0193a5b0-0000-7000-8000-0000000000f2'
const DRIVER_ID = '0193a5b0-0000-7000-8000-0000000000e1'

/** A drop for each kind of the contract: a new kind leaves this without an entry, which fails tsc. */
const REASONS: { readonly [TKind in DropReason['kind']]: Extract<DropReason, { kind: TKind }> } = {
  MISSING_LOCATION: { kind: 'MISSING_LOCATION' },
  NO_VEHICLE_AVAILABLE: { kind: 'NO_VEHICLE_AVAILABLE' },
  UNREACHABLE_LOCATION: { kind: 'UNREACHABLE_LOCATION' },
  REMOVED_BY_DISPATCHER: { kind: 'REMOVED_BY_DISPATCHER' },
  PIN_NOT_HONOURED: {
    kind: 'PIN_NOT_HONOURED',
    pin: { kind: 'TO_VEHICLE', vehicleId: VEHICLE_ID },
    targetOut: true,
  },
  CAPACITY: {
    kind: 'CAPACITY',
    weight: 450,
    volume: 900,
    largestWeightCapacity: 400,
    largestVolumeCapacity: 2000,
  },
  // 07:00 UTC is 09:00 in Israel's winter.
  TIME_WINDOW: {
    kind: 'TIME_WINDOW',
    windowEnd: '2026-11-26T07:00:00Z',
    earliestArrival: '2026-11-26T07:20:00Z',
  },
  SHIFT: {
    kind: 'SHIFT',
    latestReturn: '2026-11-26T15:00:00Z',
    earliestReturn: '2026-11-26T15:35:00Z',
  },
  DEPOT_HOURS: {
    kind: 'DEPOT_HOURS',
    depotCloses: '2026-11-26T16:00:00Z',
    earliestReturn: '2026-11-26T16:20:00Z',
  },
  VEHICLE_LIMIT: { kind: 'VEHICLE_LIMIT' },
  DISPLACED: { kind: 'DISPLACED' },
}

const ENGLISH: { readonly [TKind in DropReason['kind']]: string } = {
  MISSING_LOCATION: "No location: its customer's address has no location yet",
  NO_VEHICLE_AVAILABLE: 'No vehicle: no vehicle can drive a route on this date',
  UNREACHABLE_LOCATION: 'Unreachable: no vehicle can reach it by road and return to its depot',
  REMOVED_BY_DISPATCHER: 'Removed: a dispatcher took it off its route',
  PIN_NOT_HONOURED: 'Pin: the vehicle it is pinned to (V2) drives no route in this plan',
  CAPACITY: 'Capacity: 450 kg; the largest vehicle holds 400 kg',
  TIME_WINDOW: 'Time window: it ends at 09:00; the earliest arrival is at 09:20',
  SHIFT: 'Shift: the latest return is at 17:00; the earliest possible return is at 17:35',
  DEPOT_HOURS: 'Depot hours: the depot closes at 18:00; the earliest return is at 18:20',
  VEHICLE_LIMIT: 'Vehicle limit: a limit on the vehicles prevents serving it',
  DISPLACED: 'No room: it would fit alone, but other orders took its place',
}

function wordsOf(
  reason: DropReason,
  {
    language = 'en',
    hasExcludedVehicles = false,
    vehicleNames = new Map([[VEHICLE_ID, 'V2']]),
  }: {
    language?: Language
    hasExcludedVehicles?: boolean
    vehicleNames?: ReadonlyMap<string, string>
  } = {},
): string {
  const { container, unmount } = renderComponent(
    <DropReasonText
      reason={reason}
      date={DATE}
      hasExcludedVehicles={hasExcludedVehicles}
      vehicleNames={vehicleNames}
    />,
    { language },
  )
  const words = container.textContent
  unmount()
  // Intl puts a no-break space between a number and its unit.
  return words.replaceAll('\u00a0', ' ')
}

describe('a dropped order’s reason', () => {
  test('GivenEveryDropKind_WhenRendered_ThenEachHasAHebrewAndAnEnglishMessage', () => {
    for (const reason of Object.values(REASONS)) {
      expect(wordsOf(reason), reason.kind).toBe(ENGLISH[reason.kind])
    }
    const hebrew = Object.values(REASONS).map((reason) => wordsOf(reason, { language: 'he' }))
    for (const words of hebrew) {
      expect(words).toMatch(/^[\u05d0-\u05ea ]+: .*[\u05d0-\u05ea]/)
      expect(words).not.toMatch(/[{}<>]/)
    }
    expect(new Set(hebrew).size).toBe(hebrew.length)
  })

  test('GivenAReason_WhenShown_ThenItsNameStandsOutFromItsFact', () => {
    const { container } = renderComponent(
      <DropReasonText
        reason={REASONS.DISPLACED}
        date={DATE}
        hasExcludedVehicles={false}
        vehicleNames={new Map()}
      />,
    )

    expect(container.querySelector('strong')?.textContent).toBe('No room:')
  })

  test.each([
    [
      'too large and exactly as heavy as the largest holds',
      { weight: 400, volume: 2500 },
      'Capacity: 2,500 L; the largest vehicle holds 2,000 L',
    ],
    [
      'too heavy and too large',
      { weight: 450, volume: 2500 },
      'Capacity: 450 kg and 2,500 L; the largest vehicles hold 400 kg and 2,000 L',
    ],
    [
      'within the largest of each, which are two vehicles',
      { weight: 390, volume: 1900 },
      'Capacity: 390 kg and 1,900 L; no one vehicle holds both, though the largest hold 400 kg and 2,000 L',
    ],
  ])('GivenAnOrder %s_WhenShown_ThenItNamesWhatDoesNotFit', (_, order, words) => {
    expect(wordsOf({ ...REASONS.CAPACITY, ...order })).toBe(words)
  })

  test('GivenAnArrivalPastTheDatesEnd_WhenShown_ThenItsDateShowsToo', () => {
    expect(wordsOf({ ...REASONS.TIME_WINDOW, earliestArrival: '2026-11-26T22:20:00Z' })).toBe(
      'Time window: it ends at 09:00; the earliest arrival is at 00:20 on 27/11/2026',
    )
  })

  // Shown to the minute, 09:00:20 would read as in time for a window that ends at 09:00.
  test('GivenAnArrivalSecondsAfterTheWindow_WhenShown_ThenItIsRoundedUpToTheNextMinute', () => {
    expect(wordsOf({ ...REASONS.TIME_WINDOW, earliestArrival: '2026-11-26T07:00:20Z' })).toBe(
      'Time window: it ends at 09:00; the earliest arrival is at 09:01',
    )
  })

  test('GivenALimitWithSeconds_WhenShown_ThenItIsNeverShownLaterThanItIs', () => {
    expect(
      wordsOf({
        ...REASONS.SHIFT,
        latestReturn: '2026-11-26T15:00:40Z',
        earliestReturn: '2026-11-26T15:00:50Z',
      }),
    ).toBe('Shift: the latest return is at 17:00; the earliest possible return is at 17:01')
  })

  test('GivenANoVehicleAvailableDrop_WhenVehiclesWereLeftOut_ThenItPointsToThem', () => {
    expect(wordsOf(REASONS.NO_VEHICLE_AVAILABLE, { hasExcludedVehicles: true })).toBe(
      'No vehicle: no vehicle can drive a route on this date; see the vehicles left out below',
    )
  })

  test.each([
    [
      'a vehicle that cannot serve it',
      { pin: REASONS.PIN_NOT_HONOURED.pin, targetOut: false },
      'Pin: the vehicle it is pinned to (V2) cannot serve it',
    ],
    [
      'a driver without a route',
      { pin: { kind: 'TO_DRIVER', driverId: DRIVER_ID }, targetOut: true },
      'Pin: the driver it is pinned to drives no route in this plan',
    ],
    [
      'a driver who cannot serve it',
      { pin: { kind: 'TO_DRIVER', driverId: DRIVER_ID }, targetOut: false },
      'Pin: the driver it is pinned to cannot serve it',
    ],
  ] as const)('GivenAPinTo %s_WhenShown_ThenItSaysSo', (_, pin, words) => {
    expect(wordsOf({ kind: 'PIN_NOT_HONOURED', ...pin })).toBe(words)
  })

  test('GivenAPinToAVehicleWithNoNameToShow_WhenShown_ThenTheSentenceStandsWithoutIt', () => {
    expect(wordsOf(REASONS.PIN_NOT_HONOURED, { vehicleNames: new Map() })).toBe(
      'Pin: the vehicle it is pinned to drives no route in this plan',
    )
  })
})
