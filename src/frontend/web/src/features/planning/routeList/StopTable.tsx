import { formatInstantTimeOn, formatNumber, formatTimeRange } from '@dispatchflow/formatters'
import type { Language } from '@dispatchflow/i18n'
import { routeColour } from '@dispatchflow/map-style'
import type { TFunction } from 'i18next'
import { useEffect, useMemo, useRef, type CSSProperties } from 'react'
import { useTranslation } from 'react-i18next'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { useLanguage } from '../../../components/useLanguage.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { DateOrder } from '../useOrdersOnDate.ts'
import type { PlanWorkspace, Route, Stop } from '../planQueries.ts'
import { selectionIn, usePlanSelection } from '../selectionStore.ts'
import { useSolvedPlan } from '../solvedPlan.ts'
import { usePlanDetails, type PlanDetails } from '../usePlanDetails.ts'
import { routeLoadOf } from './routeLoads.ts'
import classes from './StopTable.module.css'

/** One stop of the chosen route, with what its row shows of its order. */
interface StopRow {
  readonly stop: Stop
  /** Its place on the route, from 1. */
  readonly number: number
  readonly isSelected: boolean
  readonly routeIndex: number
  /** Its order, or `undefined` while nobody has given it. */
  readonly order: DateOrder | undefined
  readonly ordersAreRead: boolean
  readonly loadAfterKg: number | undefined
}

const helper = createDataTableColumns<StopRow>()

/** The table's columns, as ARD Appendix A's Table A.2 lists them. */
function columnsFor(t: TFunction<'planning'>, language: Language, date: DeliveryDate) {
  return helper.columns([
    helper.accessor('number', {
      header: t('stops.columns.number'),
      cell: ({ getValue, row: { original } }) => (
        // The row takes its click, by pointer or by key (DataTable's onRowClick).
        <button
          type="button"
          className={classes.number}
          style={{ '--route-colour': routeColour(original.routeIndex) } as CSSProperties}
          aria-label={t('stops.select', { number: getValue() })}
          aria-pressed={original.isSelected}
        >
          {getValue()}
        </button>
      ),
    }),
    // A function where a value can be missing: TanStack Table warns of a path that leads to none.
    helper.accessor(({ stop }) => stop.plannedArrival, {
      id: 'arrival',
      header: t('stops.columns.arrival'),
      cell: ({ getValue }) => <PlannedArrival at={getValue()} date={date} />,
    }),
    helper.accessor(({ order }) => order?.reference, {
      id: 'order',
      header: t('stops.columns.order'),
      cell: ({ getValue, row: { original } }) =>
        original.order === undefined ? (
          <span className={classes.missing}>
            {original.ordersAreRead ? t('dropped.unnamedOrder') : t('loadingName')}
          </span>
        ) : (
          <bdi>{getValue()}</bdi>
        ),
    }),
    helper.accessor(({ order }) => order?.customerName, {
      id: 'customer',
      header: t('stops.columns.customer'),
    }),
    helper.accessor(({ order }) => order?.address, {
      id: 'address',
      header: t('stops.columns.address'),
    }),
    helper.accessor(({ order }) => order && formatTimeRange(order.window.start, order.window.end), {
      id: 'window',
      header: t('stops.columns.window'),
    }),
    helper.accessor(({ order }) => order && formatNumber(order.weight, language), {
      id: 'weight',
      header: t('stops.columns.weight'),
    }),
    helper.accessor(
      ({ loadAfterKg }) =>
        loadAfterKg === undefined ? undefined : formatNumber(loadAfterKg, language),
      { id: 'loadAfter', header: t('stops.columns.loadAfter') },
    ),
  ])
}

/** When the vehicle reaches a stop, with the date when it is past the plan's own (ADR-112). */
function PlannedArrival({
  at,
  date,
}: {
  readonly at: string | undefined
  readonly date: DeliveryDate
}) {
  const { t } = useTranslation('planning')
  if (at === undefined) {
    return <span className={classes.missing}>{t('stops.notTimed')}</span>
  }
  const arrival = formatInstantTimeOn(new Date(at), date)
  return (
    <time dateTime={at} className={classes.arrival}>
      {arrival.date === undefined
        ? arrival.time
        : t('timeOnDate', { time: arrival.time, date: arrival.date })}
    </time>
  )
}

function rowsOf(
  { index, stops }: Route,
  selectedStopId: string | undefined,
  { orders, ordersAreRead }: Pick<PlanDetails, 'orders' | 'ordersAreRead'>,
): StopRow[] {
  const load = routeLoadOf(stops, orders)
  return stops.map((stop, position) => ({
    stop,
    number: position + 1,
    isSelected: stop.stopId === selectedStopId,
    routeIndex: index,
    order: orders.get(stop.orderId),
    ordersAreRead,
    loadAfterKg: load?.afterStopKg[position],
  }))
}

/**
 * The stops of the chosen route, in planned order, each with its planned arrival (FR-17, FR-24): the
 * table under the map. Nothing while no route is chosen, or the plan holds no result.
 */
export function StopTable({ date }: { readonly date: DeliveryDate }) {
  const solved = useSolvedPlan(date)
  // A new one for each version of the plan, so an order that was placed since the last is looked for
  // before it is called one nobody knows.
  return solved && <ChosenRouteStops key={solved.etag} plan={solved.plan} date={date} />
}

function ChosenRouteStops({
  plan,
  date,
}: {
  readonly plan: PlanWorkspace
  readonly date: DeliveryDate
}) {
  const { t } = useTranslation('planning')
  const language = useLanguage()
  const { orders, ordersAreRead } = usePlanDetails(plan, date)
  const selection = usePlanSelection()
  const { route, stopId } = selectionIn(plan.routes, selection)
  const columns = useMemo(() => columnsFor(t, language, date), [t, language, date])
  const rows = useMemo(
    () => (route === undefined ? [] : rowsOf(route, stopId, { orders, ordersAreRead })),
    [route, stopId, orders, ordersAreRead],
  )
  const table = useRef<HTMLDivElement>(null)
  const stopChosenHere = useRef<string>(undefined)

  // A stop chosen on the map can be on a row that is scrolled out of sight. One chosen in this table is
  // under the pointer or holds the focus, and to move it would put another stop under a double click's
  // second press. It is kept by its ID: a press on the chosen stop changes nothing, so no effect clears it.
  useEffect(() => {
    const isChosenHere = stopChosenHere.current === stopId
    stopChosenHere.current = undefined
    if (stopId !== undefined && !isChosenHere) {
      table.current?.querySelector('[aria-current]')?.scrollIntoView({ block: 'nearest' })
    }
  }, [stopId])

  if (route === undefined) {
    return null
  }
  return (
    <div ref={table} className={classes.table}>
      <DataTable
        caption={t('stops.title', { index: route.index })}
        columns={columns}
        rows={rows}
        getRowId={({ stop }) => stop.stopId}
        emptyText={t('stops.none')}
        markOf={({ isSelected }) => (isSelected ? 'selected' : undefined)}
        onRowClick={({ stop }) => {
          stopChosenHere.current = stop.stopId
          selection.selectStop(stop.stopId)
        }}
      />
    </div>
  )
}
