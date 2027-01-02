import { Text, Title } from '@mantine/core'
import { useId, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import type { Tone } from '../../../components/tone.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { DateOrder } from '../useOrdersOnDate.ts'
import type { PlanWorkspace } from '../planQueries.ts'
import type { PlanDetails } from '../usePlanDetails.ts'
import { DropReasonText } from './DropReasonText.tsx'
import { exclusionCauseText } from './exclusionCauseText.ts'
import classes from './LeftOutOfPlan.module.css'

/** A solved plan, and what the orders and the register say of what it leaves out. */
export interface LeftOutOfPlanProps {
  readonly plan: PlanWorkspace
  readonly date: DeliveryDate
  readonly details: PlanDetails
}

/**
 * What a solved plan leaves out: every dropped order with its reason and the fact behind it (FR-18,
 * FR-144, FR-223), and every vehicle its last solve left out, with the cause (FR-197). The reasons and
 * causes come with the plan, so they show at once and never wait for a name.
 */
export function LeftOutOfPlan({
  plan: { dropped, excluded },
  date,
  details: { orders, vehicles, ordersAreRead, registerIsRead },
}: LeftOutOfPlanProps) {
  const { t } = useTranslation('planning')
  const vehicleNames = new Map(
    [...vehicles.values()].map(({ vehicleId, name }) => [vehicleId, name]),
  )

  return (
    <>
      <CardsWithCount
        title={t('dropped.title')}
        count={dropped.length}
        tone={dropped.length > 0 ? 'refused' : 'good'}
      >
        {dropped.length === 0 ? (
          <Text size="sm">{t('dropped.none')}</Text>
        ) : (
          <ul className={classes.cards}>
            {dropped.map(({ orderId, attempt, reason }) => (
              <li key={`${orderId}/${attempt}`}>
                <Card tone="refused">
                  <OrderName order={orders.get(orderId)} isRead={ordersAreRead} />
                  <p className={classes.explanation}>
                    <DropReasonText
                      reason={reason}
                      date={date}
                      hasExcludedVehicles={excluded.length > 0}
                      vehicleNames={vehicleNames}
                    />
                  </p>
                </Card>
              </li>
            ))}
          </ul>
        )}
      </CardsWithCount>
      {excluded.length > 0 && (
        <CardsWithCount title={t('excluded.title')} count={excluded.length} tone="warning">
          <ul className={classes.cards}>
            {excluded.map(({ vehicleId, cause }) => (
              <li key={vehicleId}>
                <Card tone="warning">
                  <VehicleName name={vehicleNames.get(vehicleId)} isRead={registerIsRead} />
                  <p className={classes.explanation}>{exclusionCauseText(t, cause)}</p>
                </Card>
              </li>
            ))}
          </ul>
        </CardsWithCount>
      )}
    </>
  )
}

/** A named part of the page, with how many cards it holds beside its heading. */
function CardsWithCount({
  title,
  count,
  tone,
  children,
}: {
  readonly title: string
  readonly count: number
  readonly tone: Tone
  readonly children: ReactNode
}) {
  const titleId = useId()
  return (
    <section aria-labelledby={titleId}>
      <div className={classes.heading}>
        <Title id={titleId} order={2} size="h4">
          {title}
        </Title>
        <StatusBadge tone={tone}>{count}</StatusBadge>
      </div>
      {children}
    </section>
  )
}

/**
 * An order by its reference and its customer's address, each in its own direction (NFR-136), or by
 * the one it has. An order with neither, such as one the date's list doesn't hold, shows that its
 * details could not be found, or, before the orders are read, that they are loading.
 */
function OrderName({
  order,
  isRead,
}: {
  readonly order: DateOrder | undefined
  /** Once `true`, an order still missing is one nobody knows; before, it may be on its way. */
  readonly isRead: boolean
}) {
  const { t } = useTranslation('planning')
  if (order?.reference === undefined && order?.address === undefined) {
    return <p className={classes.name}>{isRead ? t('dropped.unnamedOrder') : t('loadingName')}</p>
  }
  return (
    <p className={classes.name}>
      {order.reference !== undefined && <bdi>{order.reference}</bdi>}
      {order.reference !== undefined && order.address !== undefined && ' '}
      {order.address !== undefined && (
        <bdi className={order.reference === undefined ? undefined : classes.address}>
          {order.address}
        </bdi>
      )}
    </p>
  )
}

/** A vehicle by its name in the fleet register, in its own direction (NFR-136). */
function VehicleName({
  name,
  isRead,
}: {
  readonly name: string | undefined
  /** Once `true`, a name still missing is one nobody knows; before, it may be on its way. */
  readonly isRead: boolean
}) {
  const { t } = useTranslation('planning')
  return (
    <p className={classes.name}>
      {name === undefined ? (
        isRead ? (
          t('excluded.unnamedVehicle')
        ) : (
          t('loadingName')
        )
      ) : (
        <bdi>{name}</bdi>
      )}
    </p>
  )
}
