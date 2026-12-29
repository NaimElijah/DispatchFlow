import type { TFunction } from 'i18next'
import type { Drivers } from '../../../lib/useDrivers.ts'

/**
 * A driver's name as the roster shows it, or why there is none: the drivers read don't have them, or
 * they are anonymized, the only ones with no name (BR-98).
 */
export function driverName(
  t: TFunction<'fleet'>,
  driver: Drivers['drivers'][number] | undefined,
): string {
  return driver === undefined ? t('roster.unknownDriver') : (driver.name ?? t('drivers.anonymized'))
}
