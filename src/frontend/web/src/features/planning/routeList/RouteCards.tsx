import {
  formatDistance,
  formatInstantTimeOn,
  formatNumber,
  formatQuantity,
  formatTimeRange,
} from '@dispatchflow/formatters'
import { routeColour } from '@dispatchflow/map-style'
import { Text, Title, VisuallyHidden } from '@mantine/core'
import { useId, type CSSProperties } from 'react'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { Route } from '../planQueries.ts'
import { selectionIn, usePlanSelection } from '../selectionStore.ts'
import type { PlanDetails } from '../usePlanDetails.ts'
import classes from './RouteCards.module.css'
import { routeLoadOf } from './routeLoads.ts'
import { RouteName } from './RouteName.tsx'

/** A plan's routes, and what the orders, the register and the drivers say of them. */
export interface RouteCardsProps {
  readonly routes: readonly Route[]
  readonly date: DeliveryDate
  readonly details: PlanDetails
}

/**
 * A card for each route of a plan, in the plan's order (FR-17, FR-148): its name, when it leaves and
 * returns, its driver, its stops, its distance (FR-232) and its load against what its vehicle carries
 * (FR-143). Pressing a card chooses its route for the whole screen, and pressing it again chooses none
 * (FR-150).
 */
export function RouteCards({ routes, date, details }: RouteCardsProps) {
  const { t } = useTranslation('planning')
  const titleId = useId()
  const selection = usePlanSelection()
  const { route: selected } = selectionIn(routes, selection)

  return (
    <section aria-labelledby={titleId}>
      <Title id={titleId} order={2} size="h4" className={classes.title}>
        {t('routes.title')}
      </Title>
      {routes.length === 0 ? (
        <Text size="sm">{t('routes.none')}</Text>
      ) : (
        <ul className={classes.cards}>
          {routes.map((route) => (
            <RouteCard
              key={route.routeId}
              route={route}
              date={date}
              details={details}
              isSelected={route === selected}
              onPress={() =>
                route === selected ? selection.clear() : selection.selectRoute(route.routeId)
              }
            />
          ))}
        </ul>
      )}
    </section>
  )
}

interface RouteCardProps {
  readonly route: Route
  readonly date: DeliveryDate
  readonly details: PlanDetails
  readonly isSelected: boolean
  readonly onPress: () => void
}

function RouteCard({ route, date, details, isSelected, onPress }: RouteCardProps) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const colour = routeColour(route.index)

  return (
    <li className={classes.item}>
      <Card outlineColour={isSelected ? colour : undefined}>
        <div className={classes.heading}>
          {/* Its click area is the whole card (RouteCards.module.css). */}
          <button
            type="button"
            className={classes.button}
            aria-pressed={isSelected}
            onClick={onPress}
          >
            <RouteName route={route} details={details} />
          </button>
          {route.withdrawn && <StatusBadge tone="warning">{t('routes.withdrawn')}</StatusBadge>}
          <RouteTimes route={route} date={date} />
        </div>
        <RouteDriver driverId={route.driverId} details={details} />
        <div className={classes.facts}>
          <span>{t('routes.stops', { count: route.stops.length })}</span>
          {route.distanceMetres !== undefined && (
            <bdi>{formatDistance(route.distanceMetres, language)}</bdi>
          )}
          <RouteLoad route={route} details={details} colour={colour} />
        </div>
      </Card>
    </li>
  )
}

/** When a route leaves and returns, with the return's date when it is past the plan's (ADR-112). */
function RouteTimes({
  route: { leavesAt, returnsAt },
  date,
}: {
  readonly route: Route
  readonly date: DeliveryDate
}) {
  if (leavesAt === undefined || returnsAt === undefined) {
    return null
  }
  const leaves = formatInstantTimeOn(new Date(leavesAt), date)
  const returns = formatInstantTimeOn(new Date(returnsAt), date)
  return (
    <span className={classes.times}>
      <bdi>{formatTimeRange(leaves.time, returns.time)}</bdi>
      {returns.date !== undefined && (
        // The space is outside, where it parts the two in either direction (NFR-136).
        <>
          {' '}
          <bdi>({returns.date})</bdi>
        </>
      )}
    </span>
  )
}

/**
 * Who drives a route, by their name in its own direction (NFR-136). A driver nobody knows, or whose
 * name was removed, says so once nothing more is on its way.
 */
function RouteDriver({
  driverId,
  details: { driverNames, driversAreRead },
}: {
  readonly driverId: string
  readonly details: PlanDetails
}) {
  const { t } = useTranslation('planning')
  const name = driverNames.get(driverId)
  return (
    <p className={classes.driver}>
      {name === undefined ? (
        driversAreRead && t('routes.driverNotKnown')
      ) : (
        <>
          <VisuallyHidden component="span">{t('routes.driver')}</VisuallyHidden> <bdi>{name}</bdi>
        </>
      )}
    </p>
  )
}

/**
 * What a route carries out of what its vehicle can, in words, and the same as a bar in the route's
 * colour. The bar is for the eye alone: the words beside it say all it does (NFR-46). A load or a
 * capacity that isn't known shows no figure, and says so once nothing more is on its way.
 */
function RouteLoad({
  route: { stops, vehicleId },
  details: { orders, vehicles, ordersAreRead, registerIsRead },
  colour,
}: {
  readonly route: Route
  readonly details: PlanDetails
  readonly colour: string
}) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const load = routeLoadOf(stops, orders)
  const capacityKg = vehicles.get(vehicleId)?.capacityKg

  if (load === undefined || capacityKg === undefined) {
    return ordersAreRead && registerIsRead ? <span>{t('routes.loadNotKnown')}</span> : null
  }
  const share = Math.min(load.totalKg / capacityKg, 1)
  return (
    <>
      <bdi>
        {t('routes.load', {
          load: formatNumber(load.totalKg, language),
          capacity: formatQuantity(capacityKg, 'kg', language),
        })}
      </bdi>
      <span
        aria-hidden
        className={classes.bar}
        style={{ '--load-share': share, '--route-colour': colour } as CSSProperties}
      />
    </>
  )
}
