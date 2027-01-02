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
import { requireBody, isRefusedWith, type Answer } from '../../../lib/coreCalls.ts'
import { RequestError } from '../../../lib/problems.ts'
import { useDrivers } from '../../../lib/useDrivers.ts'
import { useFleetRegister } from '../../../lib/useFleetRegister.ts'
import { FillOutcome } from './FillOutcome.tsx'
import classes from './RosterOnDate.module.css'
import { useDayRoster, useFillRoster, type DayRoster, type FilledRoster } from './rosterQueries.ts'
import type { RosterEditing } from './rosterEditing.ts'
import { calculateRosterFigures, joinRoster, hasUnknownDriverOrVehicle } from './rosterRows.ts'
import { RosterTable } from './RosterTable.tsx'
import { RosterTiles } from './RosterTiles.tsx'
import { createRosterVersions } from './rosterVersions.ts'
import { UnrosteredDrivers } from './UnrosteredDrivers.tsx'

/**
 * One date's roster: the drivers on it, with their shifts and vehicles, and their figures. While
 * the date hasn't passed, it also lists the drivers whose record is active and who aren't on it,
 * and has a button that fills it from the drivers' defaults (FR-54, FR-189).
 *
 * A past date is shown read-only, with a line that says why (BR-142). Today is read once, as the
 * date opens. So if midnight passes while the page is open, it turns read-only only when the core
 * refuses a change. The focus then goes to that line, since the button that was pressed is gone.
 *
 * It joins three reads, of the roster, the drivers and the fleet register, which don't end
 * together. The roster shows once all three are read, but stays hidden in two cases:
 *
 * - one of them names a driver or a vehicle that the others don't have, while one of the three is
 *   on its way or has failed;
 * - a fill was answered, and the roster couldn't be read again since.
 *
 * What was shown last stays mounted meanwhile, hidden, so what was typed in it is still there when
 * the roster shows.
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
  const unrosteredCard = useRef<HTMLElement>(null)
  const [versions] = useState(createRosterVersions)
  const [added, setAdded] = useState<string>()
  const [passedOnSave, setPassedOnSave] = useState(false)

  const passedMeanwhile = passedOnSave || isRefusedWith(filling.error, 'DATE_IN_PAST')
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
        ? {
            ...joinRoster(requireBody(roster.data), drivers.data, register.data),
            read: roster.data,
            register: register.data,
          }
        : undefined,
    [roster.data, drivers.data, register.data],
  )
  const reads = [roster, drivers, register]
  const isReading = reads.some(({ isFetching }) => isFetching)
  const failedRead = reads.find(({ error }) => error !== null)
  const areReadsCurrent = !isReading && failedRead === undefined
  // The fill was answered, but the roster couldn't be read again since.
  const isFromBeforeFill = filling.isSuccess && roster.dataUpdatedAt === filling.data.lastReadAt
  const isShown =
    joinedAsRead !== undefined &&
    !isFromBeforeFill &&
    (areReadsCurrent || !hasUnknownDriverOrVehicle(joinedAsRead))
  const joined = isShown ? joinedAsRead : undefined
  const [lastShown, setLastShown] = useState(joined)
  if (joined !== undefined && joined !== lastShown) {
    setLastShown(joined)
  }
  const figures = useMemo(() => joined && calculateRosterFigures(joined.rows), [joined])

  const fillFailure =
    filling.error instanceof RequestError && !isPast ? filling.error.failure : undefined
  // A fill reads all three again and shows its own failure. So while a fill is on its way or its
  // failure shows, a failed read's message shows only when there is no table.
  const isFillInFront = filling.isPending || fillFailure !== undefined
  const readError = isShown && isFillInFront ? undefined : failedRead?.error

  // All three, not only what failed: the roster may name what was added since the others were read.
  const startRereading = () => {
    for (const read of reads) {
      void read.refetch()
    }
  }

  const reread = async (): Promise<Answer<DayRoster> | undefined> => {
    const [rosterRead, driversRead, registerRead] = await Promise.all([
      roster.refetch(),
      drivers.refetch(),
      register.refetch(),
    ])
    return rosterRead.isSuccess && driversRead.isSuccess && registerRead.isSuccess
      ? rosterRead.data
      : undefined
  }
  const editing: RosterEditing | undefined = lastShown && {
    date,
    isPast,
    read: lastShown.read,
    register: lastShown.register,
    versions,
    reread,
    onDatePassed: () => setPassedOnSave(true),
  }

  const fillRoster = () => {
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
          <>
            <Button
              ref={fillButton}
              variant="default"
              disabled={joinedAsRead === undefined}
              aria-busy={filling.isPending}
              leftSection={filling.isPending ? <Loader size="xs" color="brand" /> : undefined}
              onClick={fillRoster}
            >
              {t('roster.fill')}
            </Button>
            <Button disabled={joined === undefined} onClick={() => unrosteredCard.current?.focus()}>
              {t('roster.addDriver')}
            </Button>
          </>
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
          onRetry={fillRoster}
          onReload={() => {
            fillButton.current?.focus()
            filling.reset()
            startRereading()
          }}
        />
      )}
      {/* Always there, so a screen reader announces what a fill did. */}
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
                startRereading()
              }}
            />
          )}
          {!isShown && isReading && <Text>{t('roster.loading')}</Text>}
          {lastShown !== undefined && editing !== undefined && (
            // The fields stand outside their `<form>`, so the browser is asked here what `SchemaForm`
            // asks it on its own.
            <div hidden={!isShown} spellCheck={false} writingsuggestions="false">
              <RosterTable
                rows={lastShown.rows}
                editing={editing}
                added={added}
                onNothingLeft={() => rosterCard.current?.focus()}
              />
            </div>
          )}
        </Stack>
      </Card>
      {figures !== undefined && figures.driversOnShift > 0 && <RosterTiles figures={figures} />}
      {lastShown !== undefined && editing !== undefined && !isPast && (
        <Card
          ref={unrosteredCard}
          tabIndex={-1}
          aria-label={t('roster.notOnDate')}
          hidden={!isShown}
          spellCheck={false}
          writingsuggestions="false"
        >
          <UnrosteredDrivers
            unrostered={lastShown.unrostered}
            editing={editing}
            onRostered={(accountId) => {
              // Their row takes it from here, unless the roster couldn't be read again.
              rosterCard.current?.focus()
              setAdded(accountId)
            }}
          />
        </Card>
      )}
    </Stack>
  )
}
