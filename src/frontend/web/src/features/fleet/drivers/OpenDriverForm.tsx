import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { FormCard } from '../FormCard.tsx'
import { NothingToChoose } from '../NothingToChoose.tsx'
import {
  AddDriverForm,
  ChangeDriverForm,
  ChangeDriverTitle,
  type AddDriverFormProps,
  type ChangeDriverFormProps,
} from './DriverForm.tsx'

/**
 * Whether a form shows: once it can be filled in, and from then on whatever happens to its choices,
 * so nothing typed is lost.
 */
function useIsFormShown(canBeFilledIn: boolean): boolean {
  const [isShown, setIsShown] = useState(canBeFilledIn)
  if (canBeFilledIn && !isShown) {
    setIsShown(true)
  }
  return isShown
}

/** Says that no vehicle is in use, which every driver needs by default, and leads to the vehicles. */
function NoVehicle({ onClose }: { readonly onClose: () => void }) {
  const { t } = useTranslation('fleet')
  return (
    <NothingToChoose
      text={t('driverForm.noVehicle')}
      link={{ to: '/fleet/vehicles', label: t('driverForm.toVehicles') }}
      onClose={onClose}
    />
  )
}

/**
 * The form that registers a driver, or why there is none: every driver account has a driver
 * already, or no vehicle is in use. Once shown, the form stays: a save whose answer was lost may
 * have taken the last free account, and the form still has to say so.
 */
export function AddDriver(props: AddDriverFormProps) {
  const { accounts, vehicles, onClose } = props
  const { t } = useTranslation('fleet')

  if (useIsFormShown(accounts.length > 0 && vehicles.length > 0)) {
    return <AddDriverForm {...props} />
  }
  return (
    <FormCard heading={t('driverForm.addTitle')}>
      {accounts.length === 0 ? (
        <NothingToChoose text={t('driverForm.noAccount')} onClose={onClose} />
      ) : (
        <NoVehicle onClose={onClose} />
      )}
    </FormCard>
  )
}

/** The form that changes a driver, or that no vehicle is in use, so no change could be saved. */
export function ChangeDriver(props: ChangeDriverFormProps) {
  const { driver, vehicles, onClose } = props

  if (useIsFormShown(vehicles.length > 0)) {
    return <ChangeDriverForm {...props} />
  }
  return (
    <FormCard heading={<ChangeDriverTitle driver={driver} />}>
      <NoVehicle onClose={onClose} />
    </FormCard>
  )
}
