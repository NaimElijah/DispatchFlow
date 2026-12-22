import type { components } from '@dispatchflow/api-client'
import type { Language } from '@dispatchflow/i18n'
import { screen } from '@testing-library/react'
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
  SHIFT: 'Shift: the latest return the shift allows is at 17:00; the earliest return is at 17:35',
  DEPOT_HOURS: 'Depot hours: the depot closes at 18:00; the earliest return is at 18:20',
  VEHICLE_LIMIT: 'Vehicle limit: a limit on the vehicles prevents serving it',
  DISPLACED: 'No room: it would fit alone, but other orders took its place',
}

const HEBREW: { readonly [TKind in DropReason['kind']]: string } = {
  MISSING_LOCATION: 'אין מיקום: לכתובת של הלקוח עדיין אין מיקום',
  NO_VEHICLE_AVAILABLE: 'אין רכב: אף רכב לא יכול לצאת למסלול בתאריך הזה',
  UNREACHABLE_LOCATION: 'אין גישה: אף רכב לא יכול להגיע אליה בכביש ולחזור למרכז ההפצה שלו',
  REMOVED_BY_DISPATCHER: 'הוסרה: סדרן הוציא אותה מהמסלול שלה',
  PIN_NOT_HONOURED: 'הצמדה: לרכב שאליו היא מוצמדת (V2) אין מסלול בתוכנית הזאת',
  CAPACITY: 'קיבולת: 450 ק״ג; הרכב הגדול ביותר נושא 400 ק״ג',
  TIME_WINDOW: 'חלון זמן: הוא מסתיים בשעה 09:00; ההגעה המוקדמת ביותר היא בשעה 09:20',
  SHIFT:
    'משמרת: החזרה המאוחרת ביותר שהמשמרת מאפשרת היא בשעה 17:00; החזרה המוקדמת ביותר היא בשעה 17:35',
  DEPOT_HOURS: 'שעות מרכז ההפצה: מרכז ההפצה נסגר בשעה 18:00; החזרה המוקדמת ביותר היא בשעה 18:20',
  VEHICLE_LIMIT: 'מגבלת רכב: מגבלה על הרכבים לא מאפשרת לשבץ אותה',
  DISPLACED: 'אין מקום: לבדה היא הייתה נכנסת, אבל הזמנות אחרות תפסו את מקומה',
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
      expect(wordsOf(reason, { language: 'he' }), reason.kind).toBe(HEBREW[reason.kind])
    }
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

  // The largest vehicle for weight holds 400 kg, and the largest for volume 2,000 L.
  test.each([
    [
      'too heavy and exactly as large as fits',
      { weight: 450, volume: 2000 },
      'Capacity: 450 kg; the largest vehicle holds 400 kg',
      'קיבולת: 450 ק״ג; הרכב הגדול ביותר נושא 400 ק״ג',
    ],
    [
      'too large and exactly as heavy as fits',
      { weight: 400, volume: 2500 },
      'Capacity: 2,500 L; the largest vehicle holds 2,000 L',
      'קיבולת: 2,500 ל׳; הרכב הגדול ביותר נושא 2,000 ל׳',
    ],
    [
      'too heavy and too large',
      { weight: 450, volume: 2500 },
      'Capacity: 450 kg and 2,500 L; the largest vehicles hold 400 kg and 2,000 L',
      'קיבולת: 450 ק״ג וגם 2,500 ל׳; הרכבים הגדולים ביותר נושאים 400 ק״ג וגם 2,000 ל׳',
    ],
    [
      'within the largest of each, which are two vehicles',
      { weight: 390, volume: 1900 },
      'Capacity: 390 kg and 1,900 L; no one vehicle holds both, though the largest hold 400 kg and 2,000 L',
      'קיבולת: 390 ק״ג וגם 1,900 ל׳; אין רכב אחד שנושא את שניהם, אף שהגדולים ביותר נושאים 400 ק״ג וגם 2,000 ל׳',
    ],
  ])('GivenAnOrder %s_WhenShown_ThenItNamesWhatDoesNotFit', (_, order, english, hebrew) => {
    const reason = { ...REASONS.CAPACITY, ...order }

    expect(wordsOf(reason)).toBe(english)
    expect(wordsOf(reason, { language: 'he' })).toBe(hebrew)
  })

  test('GivenAnArrivalPastTheDatesEnd_WhenShown_ThenItsDateShowsToo', () => {
    const reason = { ...REASONS.TIME_WINDOW, earliestArrival: '2026-11-26T22:20:00Z' }

    expect(wordsOf(reason)).toBe(
      'Time window: it ends at 09:00; the earliest arrival is at 00:20 on 27/11/2026',
    )
    expect(wordsOf(reason, { language: 'he' })).toBe(
      'חלון זמן: הוא מסתיים בשעה 09:00; ההגעה המוקדמת ביותר היא בשעה 00:20 ביום 27/11/2026',
    )
  })

  // Cut down to the minute, both times would read the same, as if the order had been in time. Each
  // limit here is 40 seconds past its minute, and what misses it is 10 seconds later.
  test.each([
    [
      'arrival after its window',
      {
        kind: 'TIME_WINDOW',
        windowEnd: '2026-11-26T07:00:40Z',
        earliestArrival: '2026-11-26T07:00:50Z',
      },
      'Time window: it ends at 09:00; the earliest arrival is at 09:01',
    ],
    [
      'return after its shift',
      {
        kind: 'SHIFT',
        latestReturn: '2026-11-26T15:00:40Z',
        earliestReturn: '2026-11-26T15:00:50Z',
      },
      'Shift: the latest return the shift allows is at 17:00; the earliest return is at 17:01',
    ],
    [
      'return after its depot closes',
      {
        kind: 'DEPOT_HOURS',
        depotCloses: '2026-11-26T16:00:40Z',
        earliestReturn: '2026-11-26T16:00:50Z',
      },
      'Depot hours: the depot closes at 18:00; the earliest return is at 18:01',
    ],
  ] as const)('GivenAn %s by seconds_WhenShown_ThenItNeverReadsAsInTime', (_, reason, words) => {
    expect(wordsOf(reason)).toBe(words)
  })

  test('GivenANoVehicleAvailableDrop_WhenVehiclesWereLeftOut_ThenItPointsToThem', () => {
    const shown = { hasExcludedVehicles: true }

    expect(wordsOf(REASONS.NO_VEHICLE_AVAILABLE, shown)).toBe(
      'No vehicle: no vehicle can drive a route on this date; see the vehicles left out below',
    )
    expect(wordsOf(REASONS.NO_VEHICLE_AVAILABLE, { ...shown, language: 'he' })).toBe(
      'אין רכב: אף רכב לא יכול לצאת למסלול בתאריך הזה; הרכבים שנשארו בחוץ מופיעים למטה',
    )
  })

  test.each([
    [
      'a vehicle that cannot serve it',
      { pin: REASONS.PIN_NOT_HONOURED.pin, targetOut: false },
      'Pin: the vehicle it is pinned to (V2) cannot serve it',
      'הצמדה: הרכב שאליו היא מוצמדת (V2) לא יכול לשרת אותה',
    ],
    [
      'a driver without a route',
      { pin: { kind: 'TO_DRIVER', driverId: DRIVER_ID }, targetOut: true },
      'Pin: the driver it is pinned to drives no route in this plan',
      'הצמדה: לנהג שאליו היא מוצמדת אין מסלול בתוכנית הזאת',
    ],
    [
      'a driver who cannot serve it',
      { pin: { kind: 'TO_DRIVER', driverId: DRIVER_ID }, targetOut: false },
      'Pin: the driver it is pinned to cannot serve it',
      'הצמדה: הנהג שאליו היא מוצמדת לא יכול לשרת אותה',
    ],
  ] as const)('GivenAPinTo %s_WhenShown_ThenItSaysSo', (_, pin, english, hebrew) => {
    const reason = { kind: 'PIN_NOT_HONOURED', ...pin } as const

    expect(wordsOf(reason)).toBe(english)
    expect(wordsOf(reason, { language: 'he' })).toBe(hebrew)
  })

  test('GivenAPinToAVehicleWithNoNameToShow_WhenShown_ThenTheSentenceStandsWithoutIt', () => {
    expect(wordsOf(REASONS.PIN_NOT_HONOURED, { vehicleNames: new Map() })).toBe(
      'Pin: the vehicle it is pinned to drives no route in this plan',
    )
  })

  // A person typed the name: a Hebrew one keeps its own direction, and markup in it is only text.
  test('GivenAPinnedVehicleNamedInHebrewWithMarkup_WhenShown_ThenItIsThatTextInItsOwnDirection', () => {
    renderComponent(
      <DropReasonText
        reason={REASONS.PIN_NOT_HONOURED}
        date={DATE}
        hasExcludedVehicles={false}
        vehicleNames={new Map([[VEHICLE_ID, '<b>רכב 2</b>']])}
      />,
    )

    expect(screen.getByText('<b>רכב 2</b>').tagName).toBe('BDI')
  })
})
