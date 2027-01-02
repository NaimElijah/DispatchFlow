import type { components } from '@dispatchflow/api-client'
import { formatInstantTimeOn, formatQuantity } from '@dispatchflow/formatters'
import type { Language } from '@dispatchflow/i18n'
import type { ParseKeys, TFunction } from 'i18next'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'

const MINUTE_MS = 60_000

/** Why an order was dropped, with the fact behind it, as the contract types it. */
export type DropReason = components['schemas']['DropReason']

/** The text that says a drop's reason, and what it is filled in with. */
export interface DropReasonWords {
  readonly key: Extract<ParseKeys<'planning'>, `dropped.reasons.${string}`>
  readonly values?: Readonly<Record<string, string>>
}

/** What a reason's words depend on besides the reason itself. */
export interface DropReasonContext {
  readonly t: TFunction<'planning'>
  readonly language: Language
  /** The plan's delivery date: a time on another day shows its date too (ADR-155). */
  readonly date: DeliveryDate
  /**
   * Whether the plan's solve left vehicles out, which the words of a `NO_VEHICLE_AVAILABLE` drop
   * then point to.
   */
  readonly hasExcludedVehicles: boolean
}

/**
 * Picks the text that says why an order was dropped, with its fact in the interface language's
 * units and in Israel's time (FR-144, FR-223, NFR-68). It has a branch for every kind the contract
 * lists and no other, so a new kind fails the type check instead of showing nothing.
 */
export function dropReasonWords(reason: DropReason, context: DropReasonContext): DropReasonWords {
  switch (reason.kind) {
    case 'MISSING_LOCATION':
      return { key: 'dropped.reasons.MISSING_LOCATION' }
    case 'NO_VEHICLE_AVAILABLE':
      return {
        key: context.hasExcludedVehicles
          ? 'dropped.reasons.NO_VEHICLE_AVAILABLE.withExcluded'
          : 'dropped.reasons.NO_VEHICLE_AVAILABLE.alone',
      }
    case 'UNREACHABLE_LOCATION':
      return { key: 'dropped.reasons.UNREACHABLE_LOCATION' }
    case 'REMOVED_BY_DISPATCHER':
      return { key: 'dropped.reasons.REMOVED_BY_DISPATCHER' }
    case 'PIN_NOT_HONOURED':
      return { key: pinKey(reason) }
    case 'CAPACITY':
      return capacityWords(reason, context.language)
    case 'TIME_WINDOW':
      return {
        key: 'dropped.reasons.TIME_WINDOW',
        values: {
          windowEnd: timeTextRoundedDown(reason.windowEnd, context),
          earliestArrival: timeTextRoundedUp(reason.earliestArrival, context),
        },
      }
    case 'SHIFT':
      return {
        key: 'dropped.reasons.SHIFT',
        values: {
          latestReturn: timeTextRoundedDown(reason.latestReturn, context),
          earliestReturn: timeTextRoundedUp(reason.earliestReturn, context),
        },
      }
    case 'DEPOT_HOURS':
      return {
        key: 'dropped.reasons.DEPOT_HOURS',
        values: {
          depotCloses: timeTextRoundedDown(reason.depotCloses, context),
          earliestReturn: timeTextRoundedUp(reason.earliestReturn, context),
        },
      }
    case 'VEHICLE_LIMIT':
      return { key: 'dropped.reasons.VEHICLE_LIMIT' }
    case 'DISPLACED':
      return { key: 'dropped.reasons.DISPLACED' }
  }
}

function pinKey({
  pin,
  targetOut,
}: Extract<DropReason, { kind: 'PIN_NOT_HONOURED' }>): DropReasonWords['key'] {
  switch (pin.kind) {
    case 'TO_VEHICLE':
      return targetOut
        ? 'dropped.reasons.PIN_NOT_HONOURED.vehicleOut'
        : 'dropped.reasons.PIN_NOT_HONOURED.vehicleUnable'
    case 'TO_DRIVER':
      return targetOut
        ? 'dropped.reasons.PIN_NOT_HONOURED.driverOut'
        : 'dropped.reasons.PIN_NOT_HONOURED.driverUnable'
  }
}

/**
 * Names only what doesn't fit, the weight, the volume or both. The largest capacities may be two
 * vehicles', so an order can be within each and still fit no one vehicle, which its words then say.
 */
function capacityWords(
  drop: Extract<DropReason, { kind: 'CAPACITY' }>,
  language: Language,
): DropReasonWords {
  const isTooHeavy = drop.weight > drop.largestWeightCapacity
  const isTooLarge = drop.volume > drop.largestVolumeCapacity
  const values = {
    weight: formatQuantity(drop.weight, 'kg', language),
    volume: formatQuantity(drop.volume, 'litres', language),
    largestWeight: formatQuantity(drop.largestWeightCapacity, 'kg', language),
    largestVolume: formatQuantity(drop.largestVolumeCapacity, 'litres', language),
  }
  if (isTooHeavy && isTooLarge) {
    return { key: 'dropped.reasons.CAPACITY.weightAndVolume', values }
  }
  if (isTooHeavy) {
    return { key: 'dropped.reasons.CAPACITY.weight', values }
  }
  if (isTooLarge) {
    return { key: 'dropped.reasons.CAPACITY.volume', values }
  }
  return { key: 'dropped.reasons.CAPACITY.noOneVehicle', values }
}

/** A limit's time, without its seconds, so it never reads as later than it is. */
function timeTextRoundedDown(instant: string, context: DropReasonContext): string {
  return timeText(new Date(instant), context)
}

/**
 * The earliest time something could happen, rounded up to a whole minute: cut down, an arrival 20
 * seconds after a window's end would read as the very minute the window ends.
 */
function timeTextRoundedUp(instant: string, context: DropReasonContext): string {
  const roundedUpMs = Math.ceil(Date.parse(instant) / MINUTE_MS) * MINUTE_MS
  return timeText(new Date(roundedUpMs), context)
}

function timeText(instant: Date, { t, date: deliveryDate }: DropReasonContext): string {
  const { time, date } = formatInstantTimeOn(instant, deliveryDate)
  return date === undefined ? time : t('timeOnDate', { time, date })
}
