import { Button, Group, Stack, Text } from '@mantine/core'
import { useQueryClient } from '@tanstack/react-query'
import { getRouteApi, useNavigate } from '@tanstack/react-router'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import { Layer, Source, type MapRef } from 'react-map-gl/maplibre'
import { Card } from '../../../components/Card.tsx'
import { BaseMap } from '../../../components/map/BaseMap.tsx'
import { CENTRAL_BEER_SHEVA_VIEW } from '../../../components/map/mapViews.ts'
import { themeColour } from '../../../components/map/themeColour.ts'
import { PageHeader } from '../../../components/PageHeader.tsx'
import { ProblemMessage } from '../../../components/ProblemMessage.tsx'
import { StatusBadge } from '../../../components/StatusBadge.tsx'
import { TextLink } from '../../../components/TextLink.tsx'
import { useNotifySaved } from '../../../components/useNotifySaved.ts'
import { usePageTitle } from '../../../components/usePageTitle.ts'
import { RequestError, type RequestFailure } from '../../../lib/problems.ts'
import { FlagFilterControl } from '../flagged/FlagFilterControl.tsx'
import { isShownBy, OPENING_FILTER, type FlagFilter } from '../flagged/flagFilter.ts'
import {
  flaggedCustomersQueryKey,
  useFlaggedCustomers,
  type FlaggedCustomer,
} from '../flagged/flaggedQueries.ts'
import {
  ChooseOnMapToggle,
  ChosenAnnouncement,
  MapCentreCrosshair,
  UseMapCentreButton,
} from './ChooseOnMapControls.tsx'
import { LocationMarker, OldLocationMarker } from './LocationMarker.tsx'
import classes from './PlaceLocationPage.module.css'
import { toPlacement, usePlaceLocation, type Placement } from './usePlaceLocation.ts'

const routeApi = getRouteApi('/_shell/customers/$customerId/location')

/** How close the map opens on a customer's location: close enough to tell one entrance from the next. */
const CUSTOMER_ZOOM = 17

/**
 * The refusals after which saving again can't succeed: the customer can no longer change, or is
 * gone. Such a refusal stays, with the way back to the list beside it, until the dispatcher leaves
 * this customer's page, or the flagged list is read again without the customer, as on coming back to
 * the browser's tab: the card that says they are not on it then takes its place. Until then the
 * marker can't be moved nor the location saved, so *Choose on the map* is off; *Cancel* only puts
 * the marker back.
 */
const FINAL_REFUSALS: readonly string[] = ['CUSTOMER_RETIRED', 'CUSTOMER_ANONYMIZED', 'NOT_FOUND']

/**
 * The page where a dispatcher places a flagged customer's location by hand (FR-14, FR-218), as
 * `docs/design/address-fix.png` draws it: the flagged customers as cards beside a map, the chosen
 * one outlined, and its location as a marker. The marker moves by a drag or, once *Choose on the
 * map* is on, by a click on the map, or by *Use the map's centre*, with which the keyboard alone
 * can place it (WCAG 2.2 SC 2.5.7 and 2.1.1, ADR-070). Wherever it goes is only a candidate until
 * *Save location* sends it, at the version the flagged list gave (BR-76); the stored location is
 * hand-placed, wins over every later geocoding answer (BR-13), and clears the flags, so the
 * customer leaves the list (FR-217).
 *
 * A save someone else's change made stale (412) reads the list again and keeps the candidate, so the
 * dispatcher saves it again at the new version: the geocoding job may save a customer moments after
 * it was registered, which moves its version. A refusal for the point leaves the marker where it
 * was dropped, and goes with the next move or *Cancel*; one after which no save can succeed offers
 * the way back instead, and stays while the customer is open and on the list.
 *
 * The customer is read from the flagged list, under the list's cache key: the Alpha has no read of
 * one customer. One who isn't on it, placed or retired since, gets a message and the way back.
 * Names, addresses and points are personal data, held only in memory and never logged (NFR-19,
 * NFR-230); the address bar carries the customer's ID alone (ADR-076).
 */
export function PlaceLocationPage() {
  const { customerId } = routeApi.useParams()
  const { t } = useTranslation('orders')
  const { t: tShell } = useTranslation('shell')
  const title = t('placeLocation.title')
  usePageTitle(title)
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const notifySaved = useNotifySaved()
  const flagged = useFlaggedCustomers()
  const [filter, setFilter] = useState<FlagFilter>(OPENING_FILTER)
  const [draft, setDraft] = useState<Draft>()
  // The customer the mode is on for, so another one's opens with it off.
  const [choosingFor, setChoosingFor] = useState<string>()
  if (choosingFor !== undefined && choosingFor !== customerId) {
    // Off for good, also when this customer is opened again.
    setChoosingFor(undefined)
  }
  // State, not a ref, so the centre button waits for the map to load.
  const [map, setMap] = useState<MapRef | null>(null)
  // The notice shows, and the list is read again, even when the answer comes once the dispatcher
  // has left: the location is stored.
  const save = usePlaceLocation(() => {
    notifySaved({ text: t('placeLocation.saved') })
    // The placed customer has no flag left, so the list reads again without it.
    void queryClient.invalidateQueries({ queryKey: flaggedCustomersQueryKey })
  })
  const resetSave = save.reset
  // Another customer starts afresh: an earlier customer's refusal is not this one's. The reset also
  // drops what `mutate` was told to do with that save's answer, so a late one moves nobody.
  useEffect(() => {
    resetSave()
  }, [customerId, resetSave])
  const header = <PageHeader title={title} path={[tShell('navigation.customers'), title]} />

  if (flagged.isPending) {
    return (
      <Layout
        cards={
          <>
            {header}
            <Text>{t('flagged.loading')}</Text>
          </>
        }
        map={null}
      />
    )
  }
  if (flagged.error !== null && !(flagged.error instanceof RequestError)) {
    // Only a call's failure is shown here; anything else is a bug, for the error page.
    throw flagged.error
  }
  const failedRead = flagged.error !== null && (
    <ProblemMessage
      operation="read"
      failure={flagged.error.failure}
      onRetry={() => void flagged.refetch()}
    />
  )
  if (flagged.data === undefined) {
    return (
      <Layout
        cards={
          <>
            {header}
            {failedRead}
          </>
        }
        map={null}
      />
    )
  }

  const customers = flagged.data
  // The chosen customer stays in sight whatever the filter hides.
  const shown = customers.filter(
    (listed) => isShownBy(listed, filter) || listed.customerId === customerId,
  )
  // Drawn outside what changes with the customer, so choosing one keeps the focus on its card.
  const cards = (
    <Stack gap="sm">
      <Text size="sm" className={classes.secondary}>
        {t('placeLocation.count', { shown: shown.length, total: customers.length })}
      </Text>
      <FlagFilterControl value={filter} onChange={setFilter} />
      <CustomerCards customers={shown} chosen={customerId} isLocked={save.isPending} />
    </Stack>
  )
  const customer = customers.find((listed) => listed.customerId === customerId)
  if (customer === undefined) {
    return (
      <Layout
        cards={
          <>
            {header}
            {failedRead}
            {cards}
            <Card tone="warning">
              <Stack gap="xs">
                <Text>{t('placeLocation.notListed')}</Text>
                <BackToList />
              </Stack>
            </Card>
          </>
        }
        map={<BaseMap />}
      />
    )
  }

  const ownDraft = draft?.customerId === customerId ? draft : undefined
  const candidate = ownDraft?.point
  if (save.error !== null && !(save.error instanceof RequestError)) {
    // Only a call's failure is shown here; anything else is a bug, for the error page.
    throw save.error
  }
  const failure = save.error?.failure
  const final = failure !== undefined && isFinal(failure)
  const current = customer.location
  const centre = current ?? CENTRAL_BEER_SHEVA_VIEW
  const rereadFlaggedCustomers = () => void flagged.refetch()
  // Until the customer is read again after a 412, a save would send the version just refused.
  const isRereading = ownDraft?.isStale === true && flagged.isFetching
  const isChoosing = choosingFor === customerId && !final
  const canMove = !save.isPending && !final
  /**
   * Makes a point the candidate, whichever way the dispatcher gave it: not while the point it would
   * replace is being saved, when a drag begun before may still end, nor once no save can succeed.
   */
  const moveCandidate = (point: Placement) => {
    if (!canMove) {
      return
    }
    // A refusal was for the point it replaces.
    save.reset()
    const moves = (ownDraft?.moves ?? 0) + 1
    // Until the read after a 412 ends, the only version known is the refused one.
    setDraft(
      isRereading
        ? { customerId, point, moves, isStale: true }
        : { customerId, point, moves, etag: ownDraft?.etag ?? customer.etag },
    )
  }

  return (
    <Layout
      cards={
        <>
          {header}
          {failedRead}
          {cards}
        </>
      }
      boxStart={
        <Stack gap="sm">
          <h2 className={classes.boxHeading}>
            <Trans
              t={t}
              i18nKey="placeLocation.heading"
              values={{ name: customer.name }}
              components={{ name: <bdi /> }}
            />
          </h2>
          {/* A final refusal leaves nothing to move or save, so neither text asks for it. */}
          {current === undefined && !final && <Text size="sm">{t('placeLocation.missing')}</Text>}
          {/* One how-to text at a time, this one or the toggle's hint, and neither beside a
              refusal, or the box would leave the cards no room on a laptop's screen. */}
          {!isChoosing && failure === undefined && (
            <Text size="sm">{t('placeLocation.instructions')}</Text>
          )}
          {ownDraft?.isStale === true && !final && (
            <Text size="sm" role="status">
              {t('placeLocation.changed')}
            </Text>
          )}
          {failure !== undefined && (
            <ProblemMessage
              operation="write"
              failure={failure}
              onReload={() => {
                save.reset()
                rereadFlaggedCustomers()
              }}
            />
          )}
          {final && <BackToList />}
          <ChooseOnMapToggle
            isOn={isChoosing}
            isDisabled={final}
            isHintShown={isChoosing && failure === undefined}
            onChange={(isOn) => setChoosingFor(isOn ? customerId : undefined)}
          />
        </Stack>
      }
      boxEnd={
        <Stack gap="sm" align="flex-start">
          <UseMapCentreButton
            isDisabled={!isChoosing || !canMove || map === null}
            onUse={() => {
              if (map !== null) {
                moveCandidate(toPlacement(map.getCenter()))
              }
            }}
          />
          <Group gap="sm">
            <Button
              disabled={candidate === undefined || final}
              loading={save.isPending || isRereading}
              onClick={() => {
                if (ownDraft !== undefined) {
                  save.mutate(
                    {
                      body: { customerId, point: ownDraft.point },
                      etag: ownDraft.etag ?? customer.etag,
                    },
                    {
                      onSuccess: () => void navigate({ to: '/customers/flagged' }),
                      onError: (error) => {
                        if (error instanceof RequestError && error.failure.kind === 'stale') {
                          // The page reads the customer again by itself and says so in its
                          // own words: the core's asks for a reload the page has done. The
                          // version the point was chosen at is gone: the next save sends the
                          // one read now.
                          save.reset()
                          setDraft({ ...ownDraft, etag: undefined, isStale: true })
                          rereadFlaggedCustomers()
                        }
                      },
                    },
                  )
                }
              }}
            >
              {t('placeLocation.save')}
            </Button>
            <Button
              variant="default"
              disabled={candidate === undefined || save.isPending}
              onClick={() => {
                if (!final) {
                  save.reset()
                }
                setDraft(undefined)
              }}
            >
              {t('placeLocation.cancel')}
            </Button>
          </Group>
          <ChosenAnnouncement moves={ownDraft?.moves ?? 0} />
        </Stack>
      }
      map={
        <BaseMap
          // Each customer's map opens afresh, at its own location.
          key={customerId}
          ref={setMap}
          onClick={({ lngLat }) => {
            if (isChoosing) {
              moveCandidate(toPlacement(lngLat))
            }
          }}
          // While choosing, a double click places the location, as a click does, and doesn't zoom.
          doubleClickZoom={!isChoosing}
          cursor={isChoosing ? 'crosshair' : undefined}
          initialView={{
            latitude: centre.latitude,
            longitude: centre.longitude,
            zoom: current === undefined ? CENTRAL_BEER_SHEVA_VIEW.zoom : CUSTOMER_ZOOM,
          }}
        >
          {candidate !== undefined && current !== undefined && (
            <>
              <MoveLine from={current} to={candidate} />
              <OldLocationMarker at={current} />
            </>
          )}
          <LocationMarker
            name={customer.name}
            at={candidate ?? { latitude: centre.latitude, longitude: centre.longitude }}
            onDropped={moveCandidate}
            isDraggable={canMove}
          />
          {isChoosing && <MapCentreCrosshair />}
        </BaseMap>
      }
    />
  )
}

/**
 * The point the marker was last moved to, until it is saved or cancelled, with the customer it
 * belongs to: it is a candidate for that customer alone. `moves` counts how often it moved, so that
 * each move is announced.
 *
 * `etag` is the customer's version when the marker was first moved, which the save sends: the
 * point was placed for the customer as it was then, not as a later read in the background has it
 * (BR-76, ADR-121 P22). After a 412 it is left out, and the save sends the version read again;
 * `isStale` says the page is reading the customer again, or has, for that save.
 */
interface Draft {
  readonly customerId: string
  readonly point: Placement
  readonly moves: number
  readonly etag?: string
  readonly isStale?: boolean
}

/**
 * The panel on the start side, its cards above the box that places the chosen customer, and the map
 * filling the rest of the page. The box is in two parts, which look like one: the map comes between
 * them for the Tab key and a screen reader, so a location is chosen on the map before it is saved.
 */
function Layout({
  cards,
  boxStart,
  map,
  boxEnd,
}: {
  cards: ReactNode
  boxStart?: ReactNode
  map: ReactNode
  boxEnd?: ReactNode
}) {
  return (
    <div className={classes.page}>
      <div className={classes.cardsArea}>
        <div className={classes.cardsContent}>{cards}</div>
      </div>
      {boxStart !== undefined && <div className={classes.boxStart}>{boxStart}</div>}
      <div className={classes.mapArea}>{map}</div>
      {boxEnd !== undefined && <div className={classes.boxEnd}>{boxEnd}</div>}
    </div>
  )
}

/**
 * The flagged customers as cards, the chosen one outlined; each opens that customer's location,
 * except while a save runs, when none does: its refusal would otherwise show on a customer the
 * dispatcher had left. The chosen one is scrolled into sight, since only its card gives the address.
 */
function CustomerCards({
  customers,
  chosen,
  isLocked,
}: {
  customers: readonly FlaggedCustomer[]
  chosen: string
  isLocked: boolean
}) {
  const { t } = useTranslation('orders')
  const chosenCard = useRef<HTMLLIElement>(null)
  useEffect(() => {
    chosenCard.current?.scrollIntoView({ block: 'nearest' })
  }, [chosen])
  return (
    <ul aria-label={t('placeLocation.cards')} className={classes.cards}>
      {customers.map((customer) => {
        const isChosen = customer.customerId === chosen
        return (
          <li
            key={customer.customerId}
            ref={isChosen ? chosenCard : undefined}
            className={classes.card}
          >
            <Card outlineColour={isChosen ? 'var(--app-color-warning)' : undefined}>
              <Stack gap={4}>
                <Group gap="sm">
                  <StatusBadge tone="warning">{t('placeLocation.check')}</StatusBadge>
                  {isLocked ? (
                    <Text className={classes.name}>
                      <bdi>{customer.name}</bdi>
                    </Text>
                  ) : (
                    <TextLink
                      to="/customers/$customerId/location"
                      params={{ customerId: customer.customerId }}
                      aria-current={isChosen ? 'page' : undefined}
                      // In a low window, where the page scrolls, choosing a card keeps the scroll.
                      resetScroll={false}
                      className={`${classes.name} ${classes.cardLink}`}
                    >
                      <bdi>{customer.name}</bdi>
                    </TextLink>
                  )}
                </Group>
                {/* A block around the address, so it aligns with the page's direction, not its own. */}
                <Text className={classes.address}>
                  <bdi>{customer.address}</bdi>
                </Text>
                {/* Each reason in words, never by colour alone (NFR-46). */}
                <Text size="sm" className={classes.secondary}>
                  {customer.flags.map((flag) => t(`addressFlags.${flag}`)).join(' · ')}
                </Text>
              </Stack>
            </Card>
          </li>
        )
      })}
    </ul>
  )
}

/** The link back to the flagged list. */
function BackToList() {
  const { t } = useTranslation('orders')
  return <TextLink to="/customers/flagged">{t('placeLocation.backToList')}</TextLink>
}

/** Whether no save of this customer can succeed after this failure. */
function isFinal(failure: RequestFailure): boolean {
  return failure.kind === 'refused' && FINAL_REFUSALS.includes(failure.problem.code)
}

/** The dashed line from where the location was to where the dispatcher moved it. */
function MoveLine({ from, to }: { from: Placement; to: Placement }) {
  return (
    <Source
      type="geojson"
      data={{
        type: 'Feature',
        properties: {},
        // GeoJSON puts the longitude first.
        geometry: {
          type: 'LineString',
          coordinates: [
            [from.longitude, from.latitude],
            [to.longitude, to.latitude],
          ],
        },
      }}
    >
      <Layer
        id="moved-location"
        type="line"
        paint={{
          'line-color': themeColour('--app-color-brand'),
          'line-width': 2,
          'line-dasharray': [2, 2],
        }}
      />
    </Source>
  )
}
