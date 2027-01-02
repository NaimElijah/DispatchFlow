import { formatLocalDate, formatNumber, formatTimeRange } from '@dispatchflow/formatters'
import { Button, Checkbox, Group, List, Stack, Text, TextInput } from '@mantine/core'
import { useDebouncedCallback, useDidUpdate } from '@mantine/hooks'
import { useRouteContext } from '@tanstack/react-router'
import type { TFunction } from 'i18next'
import { useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CalendarDateInput } from '../../../components/CalendarDateInput.tsx'
import { Card } from '../../../components/Card.tsx'
import { DataTable } from '../../../components/DataTable.tsx'
import { createDataTableColumns } from '../../../components/dataTableColumns.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { useLanguage } from '../../../components/useLanguage.ts'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { todayInIsrael, tomorrowInIsrael } from '../../../lib/deliveryDate.ts'
import { RequestError } from '../../../lib/problems.ts'
import type { Language } from '@dispatchflow/i18n'
import { PagedListEnd } from '../PagedListEnd.tsx'
import { SEARCH_DELAY_MS, toSearchText } from '../searchText.ts'
import { isFiltered, useOrderPages, type ListedOrder, type OrderFilters } from './listOrders.ts'
import classes from './AllOrdersPage.module.css'

const columnHelper = createDataTableColumns<ListedOrder>()

/** A figure's cell, or its heading, aligned to the column's end. */
function Figure({ children }: { readonly children: string }) {
  return <div className={classes.figure}>{children}</div>
}

/**
 * Under an order's address: that its customer has no location yet, each flag of its address in
 * words, never by colour alone (NFR-46), and the link to place its location. The location page finds
 * only customers on the flagged list, so the link shows only beside a flag. An anonymized customer,
 * who has no name, gets nothing here.
 */
function AddressState({
  order,
  t,
}: {
  readonly order: ListedOrder
  readonly t: TFunction<'orders'>
}) {
  const hasNothingToSay = order.hasLocation && order.flags.length === 0
  if (order.customerName === undefined || hasNothingToSay) {
    return null
  }
  return (
    <Stack gap={4} align="flex-start">
      {!order.hasLocation && <StatusBadge tone="warning">{t('orderList.noLocation')}</StatusBadge>}
      {order.flags.length > 0 && (
        <>
          <List size="sm">
            {order.flags.map((flag) => (
              <List.Item key={flag}>{t(`addressFlags.${flag}`)}</List.Item>
            ))}
          </List>
          <TextLink
            to="/customers/$customerId/location"
            params={{ customerId: order.customerId }}
            size="sm"
          >
            {t('flagged.placeLink')}
          </TextLink>
        </>
      )}
    </Stack>
  )
}

/**
 * The table's columns. Names, addresses and references mix Hebrew with Latin, so each sits in
 * `<bdi>`; the figures are written for the language and aligned to the end.
 */
function columnsFor(t: TFunction<'orders'>, language: Language) {
  return columnHelper.columns([
    columnHelper.accessor('date', {
      header: t('orderList.columns.date'),
      cell: ({ row }) => (
        <Stack gap={4} align="flex-start">
          <span className={classes.oneLine}>{formatLocalDate(row.original.date)}</span>
          {row.original.cancelled && (
            <StatusBadge tone="refused">{t('orderList.cancelled')}</StatusBadge>
          )}
        </Stack>
      ),
    }),
    columnHelper.accessor('window', {
      header: t('orderList.columns.window'),
      cell: ({ getValue }) => (
        <bdi dir="ltr" className={classes.oneLine}>
          {formatTimeRange(getValue().start, getValue().end)}
        </bdi>
      ),
    }),
    columnHelper.accessor('customerName', {
      header: t('orderList.columns.customer'),
      cell: ({ getValue }) => {
        const name = getValue()
        return name === undefined ? (
          <Text size="sm" c="dimmed">
            {t('orderList.customerDeleted')}
          </Text>
        ) : (
          <div className={classes.longText}>
            <bdi>{name}</bdi>
          </div>
        )
      },
    }),
    columnHelper.accessor('address', {
      header: t('orderList.columns.address'),
      cell: ({ row }) => (
        <Stack gap={4} align="flex-start">
          {row.original.address !== undefined && (
            <div className={classes.longText}>
              <bdi>{row.original.address}</bdi>
            </div>
          )}
          <AddressState order={row.original} t={t} />
        </Stack>
      ),
    }),
    columnHelper.accessor('reference', {
      header: t('orderList.columns.reference'),
      cell: ({ getValue }) => {
        const reference = getValue()
        return (
          reference !== undefined && (
            <div className={classes.longText}>
              <bdi>{reference}</bdi>
            </div>
          )
        )
      },
    }),
    columnHelper.accessor('priority', {
      header: () => <Figure>{t('orderList.columns.priority')}</Figure>,
      cell: ({ getValue }) => <Figure>{formatNumber(getValue(), language)}</Figure>,
    }),
    columnHelper.accessor('weight', {
      header: () => <Figure>{t('orderList.columns.weight')}</Figure>,
      cell: ({ getValue }) => <Figure>{formatNumber(getValue(), language)}</Figure>,
    }),
    columnHelper.accessor('volume', {
      header: () => <Figure>{t('orderList.columns.volume')}</Figure>,
      cell: ({ getValue }) => <Figure>{formatNumber(getValue(), language)}</Figure>,
    }),
  ])
}

/** A first and a last delivery date, `YYYY-MM-DD` each, or empty for none. */
interface DateRange {
  readonly fromDate: string
  readonly toDate: string
}

/**
 * Every order of the company, of every delivery date, the latest first (FR-421): the page the menu's
 * *Orders* opens. The dispatcher finds an order by its customer's name, phone or address or by its
 * reference (FR-259), and narrows the list by delivery dates and to the orders whose address needs
 * checking. The filters combine, and each change reads the list again from its start, through
 * `searchOrders`, while the last list stays in sight. *Show more* adds the next 50.
 *
 * The filters live in the page alone, never in its address: the text is personal data, and dates
 * restored without it would show another list than the one left (ADR-076). Today and tomorrow are
 * Israel's, from the router's clock, read anew each time, since the page may stay open past midnight.
 * The orders stay in TanStack Query's memory only while the page shows them (NFR-230).
 */
export function AllOrdersPage() {
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const language = useLanguage()
  const { now } = useRouteContext({ from: '__root__' })
  const title = t('orderList.title')
  usePageTitle(title)

  const [typed, setTyped] = useState('')
  const [searched, setSearched] = useState('')
  const searchSoon = useDebouncedCallback(setSearched, SEARCH_DELAY_MS)
  const [{ fromDate, toDate }, setRange] = useState<DateRange>({ fromDate: '', toDate: '' })
  const [onlyAddressToCheck, setOnlyAddressToCheck] = useState(false)
  const filters: OrderFilters = useMemo(
    () => ({ text: searched, fromDate, toDate, onlyAddressToCheck }),
    [searched, fromDate, toDate, onlyAddressToCheck],
  )
  const pages = useOrderPages(filters)
  const columns = useMemo(() => columnsFor(t, language), [t, language])

  const searchBox = useRef<HTMLInputElement>(null)
  const fromButton = useRef<HTMLButtonElement>(null)
  const toButton = useRef<HTMLButtonElement>(null)
  const status = useRef<HTMLParagraphElement>(null)
  const failureMessage = useRef<HTMLDivElement>(null)

  // A first date after the last, or a last before the first, takes the other along with it, so the
  // range is never upside down.
  const chooseFromDate = (date: string) =>
    setRange((range) => ({
      fromDate: date,
      toDate: date !== '' && range.toDate !== '' && date > range.toDate ? date : range.toDate,
    }))
  const chooseToDate = (date: string) =>
    setRange((range) => ({
      fromDate:
        date !== '' && range.fromDate !== '' && date < range.fromDate ? date : range.fromDate,
      toDate: date,
    }))
  // The month an empty date's calendar opens on, which would otherwise be the computer's own.
  const today = todayInIsrael(now())
  const isOnlyDayInRange = (day: string) => fromDate === day && toDate === day
  const isAnyFilterOn = isFiltered({
    text: toSearchText(typed),
    fromDate,
    toDate,
    onlyAddressToCheck,
  })
  const clearFilters = () => {
    // The text goes with the other filters, not after its delay, so one read answers them all.
    searchSoon.cancel()
    setSearched('')
    setTyped('')
    setRange({ fromDate: '', toDate: '' })
    setOnlyAddressToCheck(false)
    searchBox.current?.focus()
  }

  const rows = pages.data
  const isUpdating = pages.isPlaceholderData
  const isReadFiltered = isFiltered(filters)
  // The whole list's failure: its first read, changed filters' read, or a read made again, as on
  // return to the browser tab, whose rows stay. A later page's shows at the list's end instead. It
  // waits for the read to end, since the error of the one before, a later page's too, stands till then.
  const listFailure =
    !pages.isFetching && !pages.isFetchNextPageError && pages.error instanceof RequestError
      ? pages.error.failure
      : undefined
  const isReadAgainAfterFailure = pages.isFetching && pages.isRefetchError

  // The list's end goes while a failed re-read stands, and Try again goes once pressed. Focus that
  // either one leaves behind goes to the message, or to the status line while there is none, never
  // to the page's body (WCAG 2.4.3); it doesn't scroll, since the rows in sight stay.
  useDidUpdate(() => {
    const focused = document.activeElement
    if ((pages.isRefetchError && focused === document.body) || focused === status.current) {
      const target = failureMessage.current ?? status.current
      target?.focus({ preventScroll: true })
    }
  }, [pages.isRefetchError, listFailure !== undefined])
  const statusText = (() => {
    if (rows === undefined) {
      return pages.isPending && pages.error === null ? t('orderList.loading') : ''
    }
    if (isUpdating || isReadAgainAfterFailure) {
      return t('orderList.updating')
    }
    if (!isReadFiltered) {
      return ''
    }
    return t(pages.hasNextPage ? 'orderList.foundMore' : 'orderList.found', { count: rows.length })
  })()

  // While the list is updated, no row means only that the last filters matched none, not that there
  // are no orders. Left out while there are rows, so that a changed filter doesn't draw them again.
  const emptyText =
    rows?.length === 0 ? t(isReadFiltered || isUpdating ? 'orderList.none' : 'orderList.empty') : ''
  // Kept between two keys of a search, which would otherwise draw every row again.
  const table = useMemo(
    () =>
      rows !== undefined && (
        <DataTable
          caption={t('orderList.caption')}
          columns={columns}
          rows={rows}
          getRowId={(order) => order.orderId}
          emptyText={emptyText}
        />
      ),
    [rows, columns, emptyText, t],
  )

  return (
    <Stack>
      <PageHeader title={title} path={[tShell('navigation.orders'), title]} />
      <Card>
        <Stack>
          <Text size="sm" c="dimmed">
            {t('orderList.intro')}
          </Text>
          <div className={classes.filters}>
            <TextInput
              ref={searchBox}
              className={classes.search}
              label={t('orderList.search')}
              description={t('orderList.searchHint')}
              value={typed}
              onChange={(event) => {
                setTyped(event.currentTarget.value)
                searchSoon(toSearchText(event.currentTarget.value))
              }}
              autoComplete="off"
              spellCheck={false}
            />
            <CalendarDateInput
              ref={fromButton}
              label={t('orderList.from')}
              placeholder={t('orderList.anyDate')}
              value={fromDate}
              onChange={chooseFromDate}
              defaultDate={today}
              clearable
              clearButtonProps={{
                'aria-label': t('orderList.clearFrom'),
                className: classes.clearDate,
                onClick: () => {
                  chooseFromDate('')
                  fromButton.current?.focus()
                },
              }}
            />
            <CalendarDateInput
              ref={toButton}
              label={t('orderList.to')}
              placeholder={t('orderList.anyDate')}
              value={toDate}
              onChange={chooseToDate}
              defaultDate={today}
              clearable
              clearButtonProps={{
                'aria-label': t('orderList.clearTo'),
                className: classes.clearDate,
                onClick: () => {
                  chooseToDate('')
                  toButton.current?.focus()
                },
              }}
            />
            <Group gap="xs">
              {[
                { dayAt: todayInIsrael, label: t('orderList.today') },
                { dayAt: tomorrowInIsrael, label: t('orderList.tomorrow') },
              ].map(({ dayAt, label }) => {
                const isPressed = isOnlyDayInRange(dayAt(now()))
                return (
                  <Button
                    key={label}
                    variant={isPressed ? 'filled' : 'default'}
                    aria-pressed={isPressed}
                    onClick={() => {
                      const day = dayAt(now())
                      setRange({ fromDate: day, toDate: day })
                    }}
                  >
                    {label}
                  </Button>
                )
              })}
            </Group>
          </div>
          <Group justify="space-between" className={classes.checkboxRow}>
            <Checkbox
              label={t('orderList.toCheckOnly')}
              checked={onlyAddressToCheck}
              onChange={(event) => setOnlyAddressToCheck(event.currentTarget.checked)}
            />
            {isAnyFilterOn && (
              <Button variant="subtle" onClick={clearFilters}>
                {t('orderList.clearFilters')}
              </Button>
            )}
          </Group>
          {listFailure !== undefined && (
            <ProblemMessage
              ref={failureMessage}
              operation="read"
              failure={listFailure}
              onRetry={() => {
                // The message goes as the read starts, so the focus moves to the line that stays.
                status.current?.focus()
                void pages.refetch()
              }}
            />
          )}
          <Text ref={status} tabIndex={-1} role="status" size="sm" className={classes.status}>
            {statusText}
          </Text>
          {table}
          {/* Not while a failed re-read stands: Show more would clear the failure, and read no old row. */}
          {rows !== undefined && rows.length > 0 && !isUpdating && !pages.isRefetchError && (
            <PagedListEnd
              pages={pages}
              countText={t(
                pages.hasNextPage
                  ? 'orderList.listedSoFar'
                  : isReadFiltered
                    ? 'orderList.allMatchingListed'
                    : 'orderList.allListed',
                { count: rows.length },
              )}
            />
          )}
        </Stack>
      </Card>
    </Stack>
  )
}
