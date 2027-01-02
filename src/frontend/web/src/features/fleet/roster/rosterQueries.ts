import type { components } from '@dispatchflow/api-client'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { preconditionHeaders } from '../../../lib/versionedSave.ts'
import { driversQueryKey } from '../../../lib/useDrivers.ts'
import { fleetRegisterQueryKey } from '../../../lib/useFleetRegister.ts'
import type { RosterChange } from './row/rosterChanges.ts'
import type { RosterEditing } from './rosterEditing.ts'
import { useTellOfFailureAfterLeaving } from './useTellOfFailureAfterLeaving.ts'

type Schemas = components['schemas']

/** One date's roster: who works, when, and with which vehicle. */
export type DayRoster = Schemas['DayRoster']

/** One driver on a date's roster. */
export type RosterEntry = Schemas['RosterEntryView']

/** What a fill did: the drivers it gave a value, and those it skipped with the reason. */
export type FilledRoster = Schemas['FilledRoster']

/** A fill the core answered, and which read of the roster it is newer than. */
export interface StoredFill extends FilledRoster {
  /** When the roster was last read as the fill was answered: a roster read then is from before it. */
  readonly lastReadAt: number | undefined
}

const rosterQueryKey = (date: DeliveryDate) => ['fleet', 'rosters', date] as const

/**
 * Reads a date's roster (FR-54) with its `ETag`, which a change of a driver's shift or vehicle
 * sends back (BR-76); a fill sends none. A date nobody rostered has no entry and no version, and a
 * past date's roster still reads.
 */
export function useDayRoster(date: DeliveryDate) {
  return useQuery({
    queryKey: rosterQueryKey(date),
    queryFn: async ({ signal }): Promise<Answer<DayRoster>> =>
      requireAnswer(
        await coreClient.GET('/fleet/rosters/{date}', { params: { path: { date } }, signal }),
      ),
    throwOnError: isBug,
  })
}

/**
 * Returns a function that has the roster, the drivers and the register read again. Its promise
 * settles once those reads have ended, whether or not they worked.
 */
function useRereadRoster(date: DeliveryDate) {
  const queryClient = useQueryClient()
  return () =>
    Promise.all(
      [rosterQueryKey(date), driversQueryKey, fleetRegisterQueryKey].map((queryKey) =>
        queryClient.invalidateQueries({ queryKey }),
      ),
    )
}

/**
 * Keeps a date's changes in line: its fill and its rows' saves are sent one at a time. The next
 * waits until the last one worked and the roster was read again, or that read failed, so two rows
 * saved one after the other don't make each other stale. After one that failed, the next is sent at
 * once, without waiting for the roster.
 */
const rosterChangeQueue = (date: DeliveryDate) => ({ id: `roster-${date}` })

/**
 * Fills what nobody set on a date's roster from the drivers' defaults (FR-189). It sends no version,
 * because it never replaces a value someone chose, and a second fill changes nothing unless the
 * drivers, the vehicles or the roster changed in between (ADR-103).
 *
 * Once the core has answered, it stays pending until the roster, the drivers and the register are
 * read again, since a fill can roster a driver, or give a vehicle, that was added after this screen
 * read them. After a failure they are read again too, since a fill whose answer was lost may be
 * stored, but the failure doesn't wait for them.
 *
 * A failure that comes after the dispatcher left the date is told in a notice.
 */
export function useFillRoster(date: DeliveryDate) {
  const queryClient = useQueryClient()
  const reread = useRereadRoster(date)
  const tellOfFailureAfterLeaving = useTellOfFailureAfterLeaving(date)
  return useMutation({
    scope: rosterChangeQueue(date),
    networkMode: 'always',
    mutationFn: async (): Promise<StoredFill> => {
      const filled = requireBody(
        requireAnswer(
          await coreClient.POST('/fleet/rosters/{date}/fill', { params: { path: { date } } }),
        ),
      )
      // Not the time of the press: the fill may have waited for a save, whose own read came after
      // the press.
      return {
        ...filled,
        lastReadAt: queryClient.getQueryState(rosterQueryKey(date))?.dataUpdatedAt,
      }
    },
    onSuccess: reread,
    onError: () => {
      tellOfFailureAfterLeaving()
      // Not waited for: the page shows the failure at once.
      void reread()
    },
    throwOnError: isBug,
  })
}

/**
 * Sends one change of a driver on a date's roster at this version, and returns the version made.
 */
async function sendChange(
  date: DeliveryDate,
  accountId: string,
  change: RosterChange,
  etag: string | null,
): Promise<string> {
  const params = { path: { date, accountId }, header: preconditionHeaders(etag) }
  const send = () => {
    switch (change.kind) {
      case 'SHIFT':
        return coreClient.PUT('/fleet/rosters/{date}/drivers/{accountId}/shift', {
          params,
          body: change.shift,
        })
      case 'TAKE_VEHICLE_OFF':
        return coreClient.DELETE('/fleet/rosters/{date}/drivers/{accountId}/vehicle', { params })
      case 'GIVE_VEHICLE':
        return coreClient.PUT('/fleet/rosters/{date}/drivers/{accountId}/vehicle', {
          params,
          body: { vehicleId: change.vehicleId },
        })
    }
  }
  const { etag: next } = requireAnswer<unknown>(await send())
  if (next === null) {
    throw new Error('The core changed a roster and answered no ETag, where the contract has one')
  }
  return next
}

/** One save of a driver on a date's roster. */
export interface RosterRowSave {
  readonly accountId: string
  /** The changes to send, in their order. */
  readonly changes: readonly RosterChange[]
  /**
   * The version the driver's values are at: the one they were read with, or the one the row's last
   * save answered. `null` for a date with no roster yet.
   */
  readonly etag: string | null
  /**
   * Called as each change is stored, since a later change of the same save may still fail. It gets
   * the change, the version it made, and the roster as last read, which may not have the change
   * yet.
   */
  readonly onStored?: (
    change: RosterChange,
    etag: string,
    latestRead: Answer<DayRoster> | undefined,
  ) => void
}

/**
 * Saves one driver on a date's roster (FR-54, BR-76): each change is a request of its own, sent at
 * the version the last one answered. The first goes at the driver's own version, moved on by the
 * changes this screen made from there (ADR-227). Nothing is sent again by itself.
 *
 * Once all are stored it stays pending until the roster, the drivers and the register have been
 * read again, whether or not that worked. After a failure they are read again too, since what
 * failed may be stored, but the failure doesn't wait for them. A failure that comes after the
 * dispatcher left the date is told in a notice.
 */
export function useSaveRosterRow({ date, versions }: Pick<RosterEditing, 'date' | 'versions'>) {
  const queryClient = useQueryClient()
  const reread = useRereadRoster(date)
  const tellOfFailureAfterLeaving = useTellOfFailureAfterLeaving(date)
  return useMutation<void, Error, RosterRowSave>({
    scope: rosterChangeQueue(date),
    networkMode: 'always',
    retry: false,
    mutationFn: async ({ accountId, changes, etag, onStored }) => {
      let version = versions.latestFrom(etag)
      for (const change of changes) {
        const next = await sendChange(date, accountId, change, version)
        versions.recordNextVersion(version, next)
        version = next
        onStored?.(change, next, queryClient.getQueryData(rosterQueryKey(date)))
      }
    },
    onSuccess: reread,
    onError: () => {
      tellOfFailureAfterLeaving()
      // Not waited for: the row shows the failure at once.
      void reread()
    },
    throwOnError: isBug,
  })
}
