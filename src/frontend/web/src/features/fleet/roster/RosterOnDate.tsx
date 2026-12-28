import { formatLocalDate } from '@dispatchflow/formatters'
import { Alert, Button, Loader, Stack, Text } from '@mantine/core'
import { useRouteContext } from '@tanstack/react-router'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import { DeliveryDateText } from '../../../components/DeliveryDateText.tsx'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { todayInIsrael, type DeliveryDate } from '../../../lib/deliveryDate.ts'
import { isRefusedWith } from '../../../lib/coreCalls.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useDrivers } from '../../../lib/useDrivers.ts'
import { useFleetRegister } from '../../../lib/useFleetRegister.ts'
import { FillOutcome } from './FillOutcome.tsx'
import classes from './RosterOnDate.module.css'
import { useDayRoster, useFillRoster, type FilledRoster } from './rosterQueries.ts'
import { figuresOf, joinRoster, namesUnknown } from './rosterRows.ts'
import { RosterTable } from './RosterTable.tsx'
import { RosterTiles } from './RosterTiles.tsx'
import { UnrosteredDrivers } from './UnrosteredDrivers.tsx'

/**
 * One date's roster: the drivers who work, their figures, the drivers who aren't on it yet, and the
 * button that fills it from the drivers' defaults (FR-54, FR-189).
 *
 * A past date is shown read-only, with a line that says why (BR-142). Today is read once, as the date
 * opens, so when midnight passes meanwhile the core's refusal makes the page read-only, and the focus
 * goes from the button that is gone to that line.
 *
 * It joins three reads, which don't end together. A roster that names a driver or a vehicle the others
 * don't have yet stays hidden while one of the three is on its way or has failed.
 */
export function RosterOnDate({ date }: { readonly date: DeliveryDate }) {
  const { t } = useTranslation('fleet')
  const { t: tShell } = useTranslation('shell')
  const { now } = useRouteContext({ from: '__root__' })
  const [today] = useState(() => todayInIsrael(now()))
  const roster = useDayRoster(date)
  const drivers = useDrivers()
  const register = useFleetRegister()
  const filling = useFillRoster(date)
  const [lastFill, setLastFill] = useState<FilledRoster>()
  // What the last fill did stays while another is on its way, so the page doesn't jump twice.
  const fillOutcome = filling.isPending ? lastFill : filling.data
  const fillButton = useRef<HTMLButtonElement>(null)
  const pastNotice = useRef<HTMLDivElement>(null)
  const rosterCard = useRef<HTMLElement>(null)

  const passedMeanwhile = isRefusedWith(filling.error, 'DATE_IN_PAST')
  const isPast = date < today || passedMeanwhile
  useEffect(() => {
    if (passedMeanwhile) {
      pastNotice.current?.focus()
    }
  }, [passedMeanwhile])

  // A roster whose drivers and vehicles aren't read yet would say that it names unknown ones.
  const joinedAsRead = useMemo(
    () =>
      roster.data && drivers.data && register.data
        ? joinRoster(roster.data, drivers.data, register.data)
        : undefined,
    [roster.data, drivers.data, register.data],
  )
  const reads = [roster, drivers, register]
  const isReading = reads.some(({ isFetching }) => isFetching)
  const failedRead = reads.find(({ error }) => error !== null)
  const areReadsCurrent = !isReading && failedRead === undefined
  // A fill is stored, but the roster couldn't be read again since.
  const isFromBeforeFill = filling.isSuccess && roster.dataUpdatedAt < filling.submittedAt
  const isShown =
    joinedAsRead !== undefined &&
    !isFromBeforeFill &&
    (areReadsCurrent || !namesUnknown(joinedAsRead))
  const joined = isShown ? joinedAsRead : undefined
  const figures = useMemo(() => joined && figuresOf(joined.rows), [joined])

  const fillFailure =
    filling.error instanceof RequestError && !isPast ? filling.error.failure : undefined
  // A fill reads all three again and shows its own failure, so theirs shows beside it only when it is
  // why there is no table.
  const isFillInFront = filling.isPending || fillFailure !== undefined
  const readError = isShown && isFillInFront ? undefined : failedRead?.error

  // All three, not only what failed: the roster may name what was added since the others were read.
  const readAgain = () => {
    for (const read of reads) {
      void read.refetch()
    }
  }

  const fill = () => {
    // The failure's own button goes away as the fill starts, so the focus moves to the one that stays.
    fillButton.current?.focus()
    if (!filling.isPending) {
      filling.mutate(undefined, {
        onSuccess: setLastFill,
        onError: () => setLastFill(undefined),
      })
    }
  }

  return (
    <Stack>
      <PageHeader
        path={[tShell('navigation.fleet'), tShell('navigation.roster')]}
        title={
          <Trans
            t={t}
            i18nKey="roster.heading"
            values={{ date: formatLocalDate(date) }}
            components={{ date: <DeliveryDateText date={date} /> }}
          />
        }
        badge={
          figures && (
            <StatusBadge>
              {t('roster.onShift', {
                drivers: figures.driversOnShift,
                vehicles: figures.vehicles,
              })}
            </StatusBadge>
          )
        }
      >
        {!isPast && (
          <Button
            ref={fillButton}
            disabled={joinedAsRead === undefined}
            aria-busy={filling.isPending}
            leftSection={filling.isPending ? <Loader size="xs" color="white" /> : undefined}
            onClick={fill}
          >
            {t('roster.fill')}
          </Button>
        )}
      </PageHeader>
      {isPast && (
        <Alert ref={pastNotice} tabIndex={-1} color="yellow" role="status">
          {t('roster.pastDate')}
        </Alert>
      )}
      {fillFailure !== undefined && (
        <ProblemMessage
          operation="write"
          failure={fillFailure}
          onRetry={fill}
          onReload={() => {
            fillButton.current?.focus()
            filling.reset()
            readAgain()
          }}
        />
      )}
      {/* Always there, so a screen reader announces what each fill did. */}
      <div aria-live="polite" className={classes.outcome}>
        {fillOutcome !== undefined && drivers.data && register.data && (
          <FillOutcome
            outcome={fillOutcome}
            drivers={drivers.data.drivers}
            vehicles={register.data.vehicles}
            areRecordsCurrent={areReadsCurrent}
          />
        )}
      </div>
      <Card ref={rosterCard} tabIndex={-1} aria-label={tShell('navigation.roster')}>
        <Stack>
          {readError instanceof RequestError && (
            <ProblemMessage
              operation="read"
              failure={readError.failure}
              onRetry={() => {
                // The button goes away with the failure, so the focus moves to what stays.
                rosterCard.current?.focus()
                readAgain()
              }}
            />
          )}
          {!isShown && isReading && <Text>{t('roster.loading')}</Text>}
          {joined !== undefined && <RosterTable rows={joined.rows} isPast={isPast} />}
        </Stack>
      </Card>
      {figures !== undefined && figures.driversOnShift > 0 && <RosterTiles figures={figures} />}
      {joined !== undefined && !isPast && joined.unrostered.length > 0 && (
        <Card>
          <UnrosteredDrivers unrostered={joined.unrostered} />
        </Card>
      )}
    </Stack>
  )
}
