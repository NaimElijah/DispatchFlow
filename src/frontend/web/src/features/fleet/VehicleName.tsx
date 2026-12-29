import { Trans, useTranslation } from 'react-i18next'
import type { FleetRegister } from '../../lib/useFleetRegister.ts'

/**
 * A vehicle's name, marked as retired when it is. Only the name is isolated for direction (NFR-136):
 * the words around it follow the page's, so a Latin name in Hebrew keeps its brackets in place.
 */
export function VehicleName({ vehicle }: { readonly vehicle: FleetRegister['vehicles'][number] }) {
  const { t } = useTranslation('fleet')
  if (vehicle.active) {
    return <bdi>{vehicle.name}</bdi>
  }
  return (
    <Trans
      t={t}
      i18nKey="drivers.retiredVehicle"
      values={{ name: vehicle.name }}
      components={{ name: <bdi /> }}
    />
  )
}
