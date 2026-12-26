import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { FormCard } from '../FormCard.tsx'
import { NothingToChoose } from '../NothingToChoose.tsx'
import { AddDriverForm, type AddDriverFormProps } from './DriverForm.tsx'

/**
 * The form that registers a driver, or why there is none: every driver account has a driver
 * already, or no vehicle is in use. Once shown, the form stays: a save whose answer was lost may
 * have taken the last free account, and the form still has to say so.
 */
export function AddDriver(props: AddDriverFormProps) {
  const { accounts, vehicles, onClose } = props
  const { t } = useTranslation('fleet')
  const canBeFilledIn = accounts.length > 0 && vehicles.length > 0
  const [isShown, setIsShown] = useState(canBeFilledIn)
  if (canBeFilledIn && !isShown) {
    setIsShown(true)
  }

  if (isShown) {
    return <AddDriverForm {...props} />
  }
  return (
    <FormCard heading={t('driverForm.addTitle')}>
      {accounts.length === 0 ? (
        <NothingToChoose text={t('driverForm.noAccount')} onClose={onClose} />
      ) : (
        <NothingToChoose
          text={t('driverForm.noVehicle')}
          link={{ to: '/fleet/vehicles', label: t('driverForm.toVehicles') }}
          onClose={onClose}
        />
      )}
    </FormCard>
  )
}
