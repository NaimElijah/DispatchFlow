import { Trans, useTranslation } from 'react-i18next'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import classes from './LeftOutOfPlan.module.css'
import { dropReasonWords, type DropReason } from './dropReasonWords.ts'

/** A drop's reason, and what the plan's screen knows that its words need. */
export interface DropReasonTextProps {
  readonly reason: DropReason
  readonly date: DeliveryDate
  /**
   * Whether the plan's solve left vehicles out, which the words of a `NO_VEHICLE_AVAILABLE` drop
   * then point to.
   */
  readonly hasExcludedVehicles: boolean
  /** The vehicles' names by their IDs, empty until the fleet register is read. */
  readonly vehicleNames: ReadonlyMap<string, string>
}

/** Why an order was dropped: the reason's name in bold, then the fact behind it (FR-144). */
export function DropReasonText({
  reason,
  date,
  hasExcludedVehicles,
  vehicleNames,
}: DropReasonTextProps) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const { key, values } = dropReasonWords(reason, { t, language, date, hasExcludedVehicles })
  const pinnedVehicle =
    reason.kind === 'PIN_NOT_HONOURED' && reason.pin.kind === 'TO_VEHICLE'
      ? vehicleNames.get(reason.pin.vehicleId)
      : undefined

  return (
    <Trans
      t={t}
      i18nKey={key}
      values={values}
      components={{
        reason: <strong className={classes.reason} />,
        // An element rather than a value: a name keeps its own direction (NFR-136), and its brackets
        // go with it when it isn't known.
        vehicle: <NameInBrackets name={pinnedVehicle} />,
      }}
    />
  )
}

/** A name after what it names, in brackets and in its own direction, or nothing without one. */
function NameInBrackets({ name }: { readonly name: string | undefined }) {
  return (
    name !== undefined && (
      <>
        {' ('}
        <bdi>{name}</bdi>)
      </>
    )
  )
}
