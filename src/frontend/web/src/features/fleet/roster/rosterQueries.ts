import type { components } from '@dispatchflow/api-client'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug, type Answer } from '../../../lib/coreCalls.ts'
import { coreClient } from '../../../lib/coreClient.ts'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { driversQueryKey } from '../../../lib/useDrivers.ts'
import { fleetRegisterQueryKey } from '../../../lib/useFleetRegister.ts'
import { useTellOfFailureAfterLeaving } from './useTellOfFailureAfterLeaving.ts'

type Schemas = components['schemas']

/** One date's roster: who works, when, and with which vehicle. */
export type DayRoster = Schemas['DayRoster']

/** One driver on a date's roster. */
export type RosterEntry = Schemas['RosterEntryView']

/** What a fill did: the drivers it gave a value, and those it skipped with the reason. */
export type FilledRoster = Schemas['FilledRoster']

const rosterQueryKey = (date: DeliveryDate) => ['fleet', 'rosters', date] as const

/**
 * Reads a date's roster (FR-54). A date nobody rostered has no entry, and a past date's still reads.
 * The cache holds the whole answer, as every query does (`answerOf`).
 */
export function useDayRoster(date: DeliveryDate) {
  return useQuery({
    queryKey: rosterQueryKey(date),
    queryFn: async ({ signal }): Promise<Answer<DayRoster>> =>
      answerOf(
        await coreClient.GET('/fleet/rosters/{date}', { params: { path: { date } }, signal }),
      ),
    select: bodyOf,
    throwOnError: isBug,
  })
}

/**
 * Fills what nobody set on a date's roster from the drivers' defaults (FR-189). It sends no version,
 * because it never replaces a value someone chose, and filling twice changes nothing (ADR-103).
 *
 * Once it is stored it stays pending until the roster is read again. After a failure the roster is read
 * again too, since a fill whose answer was lost may be stored, but the failure doesn't wait for it. The
 * drivers and the register are read again with it: a fill can roster a driver, or give a vehicle, that
 * was added after this screen read them.
 *
 * A failure that comes after the dispatcher left the date is told in a notice.
 */
export function useFillRoster(date: DeliveryDate) {
  const queryClient = useQueryClient()
  const tellOfFailureAfterLeaving = useTellOfFailureAfterLeaving(date)
  const reread = () =>
    Promise.all(
      [rosterQueryKey(date), driversQueryKey, fleetRegisterQueryKey].map((queryKey) =>
        queryClient.invalidateQueries({ queryKey }),
      ),
    )
  return useMutation({
    networkMode: 'always',
    mutationFn: async (): Promise<FilledRoster> =>
      bodyOf(
        answerOf(
          await coreClient.POST('/fleet/rosters/{date}/fill', { params: { path: { date } } }),
        ),
      ),
    onSuccess: reread,
    onError: () => {
      tellOfFailureAfterLeaving()
      // Not waited for: the page shows the failure at once.
      void reread()
    },
    throwOnError: isBug,
  })
}
