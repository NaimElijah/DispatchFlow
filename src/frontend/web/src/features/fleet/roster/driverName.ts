import type { TFunction } from 'i18next'
import type { Drivers } from '../../../lib/useDrivers.ts'

/**
 * A driver's name as the roster shows it. Without one, it says why: the drivers that were read
 * don't include them, or they are anonymized (BR-98), which is the only time a driver has no name.
 */
export function driverName(
  t: TFunction<'fleet'>,
  driver: Drivers['drivers'][number] | undefined,
): string {
  return driver === undefined ? t('roster.unknownDriver') : (driver.name ?? t('drivers.anonymized'))
}
