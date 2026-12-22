import { Text, Title } from '@mantine/core'
import { useId, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import type { Tone } from '../../../components/tone.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { useOrdersOnDate, type DateOrder } from '../map/useOrdersOnDate.ts'
import { usePlan, type PlanWorkspace } from '../planQueries.ts'
import { ReadFailure } from '../ReadFailure.tsx'
import { useFleetRegister } from '../useFleetRegister.ts'
import { useKeptFocus } from '../useKeptFocus.ts'
import { DropReasonText } from './DropReasonText.tsx'
import { exclusionCauseText } from './exclusionCauseText.ts'
import classes from './LeftOutOfPlan.module.css'

/**
 * Whether a plan holds a solve's result, and so something to say of what it leaves out. One that was
 * abandoned may never have been solved, so only what it holds tells.
 */
function holdsAResult({ status, routes, dropped, excluded }: PlanWorkspace): boolean {
  switch (status.kind) {
    case 'DRAFT':
    case 'SOLVING':
    case 'CANCELLED':
      return false
    case 'READY':
    case 'PUBLISHED':
    case 'COMPLETED':
      return true
    case 'ABANDONED':
      return routes.length > 0 || dropped.length > 0 || excluded.length > 0
  }
}

/** The plan whose drops and excluded vehicles show. */
export interface LeftOutOfPlanProps {
  readonly planId: string
  readonly date: DeliveryDate
}

/**
 * What a solved plan leaves out: every dropped order with its reason and the fact behind it (FR-18,
 * FR-144, FR-223), and every vehicle its last solve left out, with the cause (FR-197). Nothing while
 * the plan has no result.
 */
export function LeftOutOfPlan({ planId, date }: LeftOutOfPlanProps) {
  const { data } = usePlan(planId, undefined)
  if (data === undefined || !holdsAResult(data.plan)) {
    return null
  }
  // A new one for each version of the plan, so the orders are read again with it: a solve may drop
  // one that was placed since they were last read.
  return <DropsAndExclusions key={data.etag} plan={data.plan} date={date} />
}

/**
 * The two lists, and the reads that name what is in them. The reasons and causes come with the plan,
 * so they show at once and never wait for a name.
 */
function DropsAndExclusions({
  plan: { dropped, excluded },
  date,
}: {
  readonly plan: PlanWorkspace
  readonly date: DeliveryDate
}) {
  const { t } = useTranslation('planning')
  const keptFocus = useKeptFocus<HTMLElement>()
  const orders = useOrdersOnDate(date, { enabled: dropped.length > 0 })
  const register = useFleetRegister({
    enabled:
      excluded.length > 0 ||
      dropped.some(
        ({ reason }) => reason.kind === 'PIN_NOT_HONOURED' && reason.pin.kind === 'TO_VEHICLE',
      ),
  })
  const ordersById = new Map(orders.data?.map((order) => [order.orderId, order]))
  const vehicleNames = new Map(
    register.data?.vehicles.map(({ vehicleId, name }) => [vehicleId, name]),
  )

  return (
    <section {...keptFocus} tabIndex={-1} aria-label={t('leftOut.title')} className={classes.parts}>
      <ReadFailure
        error={orders.error ?? register.error}
        onRetry={() => {
          for (const failed of [orders, register].filter(({ error }) => error !== null)) {
            void failed.refetch()
          }
        }}
      />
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
                  <OrderName order={ordersById.get(orderId)} isRead={orders.isFetchedAfterMount} />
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
                  <VehicleName
                    name={vehicleNames.get(vehicleId)}
                    isRead={register.isFetchedAfterMount}
                  />
                  <p className={classes.explanation}>{exclusionCauseText(t, cause)}</p>
                </Card>
              </li>
            ))}
          </ul>
        </CardsWithCount>
      )}
    </section>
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

/** What names a card, and whether the read that gives it has ended since the list showed. */
interface NameProps {
  /** Once `true`, a name still missing is one nobody knows; before, it may be on its way. */
  readonly isRead: boolean
}

/**
 * An order by its reference and its customer's address, each in its own direction (NFR-136), or by
 * the one it has. An order the date no longer has, or whose read failed, has neither.
 */
function OrderName({ order, isRead }: NameProps & { readonly order: DateOrder | undefined }) {
  const { t } = useTranslation('planning')
  if (order?.reference === undefined && order?.address === undefined) {
    return (
      <p className={classes.name}>
        {isRead ? t('dropped.unnamedOrder') : t('leftOut.loadingName')}
      </p>
    )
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
function VehicleName({ name, isRead }: NameProps & { readonly name: string | undefined }) {
  const { t } = useTranslation('planning')
  return (
    <p className={classes.name}>
      {name === undefined ? (
        isRead ? (
          t('excluded.unnamedVehicle')
        ) : (
          t('leftOut.loadingName')
        )
      ) : (
        <bdi>{name}</bdi>
      )}
    </p>
  )
}
