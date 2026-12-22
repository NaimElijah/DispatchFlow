import { useTranslation } from 'react-i18next'

/** A vehicle's name, as far as the fleet register gives it. */
export interface VehicleNameProps {
  /** Its name, or `undefined` while nobody has given it. */
  readonly name: string | undefined
  /** Once `true`, a name still missing is one nobody knows; before, it may be on its way. */
  readonly isRead: boolean
}

/** A vehicle by its name in the fleet register, in the name's own direction (NFR-136). */
export function VehicleName({ name, isRead }: VehicleNameProps) {
  const { t } = useTranslation('planning')
  if (name !== undefined) {
    return <bdi>{name}</bdi>
  }
  return isRead ? t('excluded.unnamedVehicle') : t('loadingName')
}
