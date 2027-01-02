import type { components } from '@dispatchflow/api-client'
import { skipToken, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  requireAnswer,
  requireBody,
  isBug,
  isRefused,
  isRefusedWith,
  type Answer,
  type ReadOptions,
} from '../../lib/coreCalls.ts'
import { coreClient } from '../../lib/coreClient.ts'
import { RequestError } from '../../lib/problems.ts'
import { useVersionedSave } from '../../lib/versionedSave.ts'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'

type Schemas = components['schemas']

/**
 * A plan as the planning screen reads it: its state, routes, drops, excluded vehicles, and what the
 * validator says of its routes.
 */
export type PlanWorkspace = Schemas['PlanWorkspace']

/** One vehicle's route in a plan, with its stops in planned order. */
export type Route = Schemas['Route']

/** One order's place on a route. */
export type Stop = Schemas['Stop']

/** The name of a plan's state, as the contract's `PlanStatus` gives it. */
export type PlanStatusKind = PlanWorkspace['status']['kind']

/** Where a solve job is, as the server last said. */
export type SolveProgress = Schemas['SolveProgress']

/** A plan, and the version it was read at, which its next change sends back (ADR-057). */
export interface VersionedPlan {
  readonly plan: PlanWorkspace
  readonly etag: string
}

/**
 * The wait between two reads of a running solve, and of a plan about to take a solve's result:
 * short enough to follow a search of 5 to 60 seconds. Once the event stream is built (#193), it
 * replaces the polling (ADR-202).
 */
export const SOLVE_READ_INTERVAL_MS = 2000

const plansOnDateKey = (date: DeliveryDate) => ['plans', 'onDate', date] as const
const planKey = (planId: string) => ['plans', 'byId', planId] as const
const solveProgressKey = (jobId: string) => ['solveJobs', jobId] as const

/**
 * Reads a date's plans, oldest first: at most one that isn't cancelled, after the cancelled ones
 * (BR-34).
 */
export function usePlansOnDate(date: DeliveryDate, { enabled = true }: ReadOptions = {}) {
  return useQuery({
    enabled,
    queryKey: plansOnDateKey(date),
    queryFn: async ({ signal }) =>
      requireBody(
        requireAnswer(await coreClient.GET('/plans', { params: { query: { date } }, signal })),
      ).plans,
    throwOnError: isBug,
  })
}

/**
 * Reads a date's plans, and picks the one the screen is about: the date's one plan that isn't
 * cancelled (BR-34), or none.
 *
 * @param date the delivery date
 * @param options `enabled: false` sends nothing, and gives what another part of the screen reads
 */
export function usePlanOnDate(date: DeliveryDate, options?: ReadOptions) {
  const plans = usePlansOnDate(date, options)
  return { plans, plan: plans.data?.find(({ status }) => status.kind !== 'CANCELLED') }
}

/**
 * Reads a date's plans again, when one may have been opened since.
 *
 * @param date the delivery date
 * @returns what starts the read; its promise settles once the read has
 */
export function useReadPlansAgain(date: DeliveryDate): () => Promise<void> {
  const queryClient = useQueryClient()
  return () => queryClient.invalidateQueries({ queryKey: plansOnDateKey(date) })
}

/**
 * Opens a date's plan (FR-15), and then reads the date's plans again, so the screen shows it. When
 * another dispatcher opened one first, the core refuses a second, and the same read shows theirs.
 * The plans are also read again after a failure that may have stored this one: the core failed, or
 * the connection was lost.
 *
 * @param date the delivery date
 */
export function useOpenPlan(date: DeliveryDate) {
  const readPlansAgain = useReadPlansAgain(date)

  return useMutation<Answer<Schemas['OpenedPlan']>, Error, void>({
    mutationFn: async () => requireAnswer(await coreClient.POST('/plans', { body: { date } })),
    // A returned promise keeps the button busy until the plan shows in its place.
    onSuccess: readPlansAgain,
    onError: (error) => {
      if (isRefusedWith(error, 'PLAN_ALREADY_EXISTS')) {
        return readPlansAgain()
      }
      if (mayBeStored(error)) {
        void readPlansAgain()
      }
    },
    retry: false,
    networkMode: 'always',
    throwOnError: isBug,
  })
}

/**
 * Whether a write that failed may have been stored all the same: no answer came, which can happen
 * after the request arrived, or an unexpected one, such as when the core failed. What it would have
 * changed is then read again.
 */
function mayBeStored(error: Error): boolean {
  return (
    error instanceof RequestError &&
    (error.failure.kind === 'unexpected' || error.failure.kind === 'network')
  )
}

/**
 * Reads a plan with its version.
 *
 * A plan takes its solve's result a moment after the job ends, so one read then can still find it
 * solving. While that lasts, the plan is read again at every interval, unless the core refuses the
 * read.
 *
 * @param planId the plan's ID, or `undefined` for none, which reads nothing
 * @param endedJobId the solve job the screen knows has ended, if any
 * @param options `enabled: false` sends nothing, and gives what another part of the screen reads
 */
export function usePlan(
  planId: string | undefined,
  endedJobId?: string,
  { enabled = true }: ReadOptions = {},
) {
  return useQuery({
    enabled,
    queryKey: planKey(planId ?? ''),
    queryFn:
      planId === undefined
        ? skipToken
        : async ({ signal }): Promise<VersionedPlan> => {
            const answer = requireAnswer(
              await coreClient.GET('/plans/{planId}', { params: { path: { planId } }, signal }),
            )
            if (answer.etag === null) {
              throw new Error('The core answered a plan with no ETag')
            }
            return { plan: requireBody(answer), etag: answer.etag }
          },
    refetchInterval: ({ state }) => {
      const status = state.data?.plan.status
      const awaitsResult = status?.kind === 'SOLVING' && status.jobId === endedJobId
      return awaitsResult && !isRefused(state.error) ? SOLVE_READ_INTERVAL_MS : false
    },
    throwOnError: isBug,
  })
}

/** Whether a solve job is over, with a result or without one. */
export function hasEnded({ phase }: SolveProgress): boolean {
  return phase.kind === 'SUCCEEDED' || phase.kind === 'FAILED'
}

/**
 * Follows a solve job: reads its progress at every interval until it ends or the core refuses the
 * read (FR-222, ADR-202), and once it ends has its plan read again, so the screen shows what the
 * solve left. TanStack Query pauses the reads while the browser's tab is hidden, and reads at once
 * when it shows again.
 *
 * Until a first answer it isn't read at intervals: each try would take the failure's message away
 * and bring it back. A first read that failed is sent again when the dispatcher tries again, comes
 * back to the tab, or is online again.
 *
 * @param jobId the job to follow, or `undefined` for none
 */
export function useSolveProgress(jobId: string | undefined) {
  return useQuery({
    queryKey: solveProgressKey(jobId ?? ''),
    queryFn:
      jobId === undefined
        ? skipToken
        : async ({ signal, client }): Promise<SolveProgress> => {
            const progress = requireBody(
              requireAnswer(
                await coreClient.GET('/solve-jobs/{jobId}', {
                  params: { path: { jobId } },
                  signal,
                }),
              ),
            )
            if (hasEnded(progress)) {
              void client.invalidateQueries({ queryKey: planKey(progress.planId) })
            }
            return progress
          },
    refetchInterval: ({ state }) =>
      state.data === undefined || hasEnded(state.data) || isRefused(state.error)
        ? false
        : SOLVE_READ_INTERVAL_MS,
    // An ended job never changes again.
    staleTime: ({ state }) => (state.data !== undefined && hasEnded(state.data) ? Infinity : 0),
    throwOnError: isBug,
  })
}

/**
 * Requests a plan's solve (FR-15, FR-19) at the version the plan was read at (BR-76).
 *
 * The answer says the plan is solving, with its job, so the plan shows so at once. It is also read
 * again, since its version moved, which drops any read of it still on its way too. `onRequested`
 * hears of the job from the answer itself: a solve can fail so soon that the plan is never read as
 * solving.
 *
 * @param planId the plan's ID
 * @param onRequested called with the new solve job's ID
 */
export function useRequestSolve(planId: string, onRequested: (jobId: string) => void) {
  const queryClient = useQueryClient()

  return useVersionedSave<Schemas['RequestSolveRequest'], Schemas['RequestedSolve'], string>({
    send: (body, header) =>
      coreClient.POST('/plans/{planId}/solves', { params: { path: { planId }, header }, body }),
    onSaved: ({ data }) => {
      if (data !== undefined) {
        const { jobId } = data
        queryClient.setQueryData<VersionedPlan>(
          planKey(planId),
          (read) => read && { ...read, plan: { ...read.plan, status: { kind: 'SOLVING', jobId } } },
        )
        onRequested(jobId)
      }
      void queryClient.invalidateQueries({ queryKey: planKey(planId) })
    },
  })
}
