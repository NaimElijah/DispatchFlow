import type { components } from '@dispatchflow/api-client'
import { skipToken, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { answerOf, bodyOf, type Answer } from '../../lib/coreCalls.ts'
import { coreClient } from '../../lib/coreClient.ts'
import { RequestError } from '../../lib/problems.ts'
import { useVersionedSave } from '../../lib/versionedSave.ts'
import type { DeliveryDate } from '../../lib/deliveryDate.ts'

type Schemas = components['schemas']

/** A plan as the planning screen reads it: its state, routes, drops and excluded vehicles. */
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
 * short enough to follow a search of 5 to 60 seconds. The event stream (#193) ends the polling
 * (ADR-202).
 */
export const SOLVE_READ_INTERVAL_MS = 2000

const plansOnDateKey = (date: DeliveryDate) => ['plans', 'onDate', date] as const
const planKey = (planId: string) => ['plans', 'byId', planId] as const
const solveProgressKey = (jobId: string) => ['solveJobs', jobId] as const

/** Whether a screen has a use for a read now. */
export interface ReadOptions {
  /** Leave it out to read at once; `false` waits, and sends nothing. */
  readonly enabled?: boolean
}

/** A failed call shows on the screen; anything else a read throws is a bug, for the error page. */
export const isBug = (error: Error) => !(error instanceof RequestError)

/**
 * Reads a date's plans, oldest first: at most one that isn't cancelled, after the cancelled ones
 * (BR-34).
 */
export function usePlansOnDate(date: DeliveryDate) {
  return useQuery({
    queryKey: plansOnDateKey(date),
    queryFn: async ({ signal }) =>
      bodyOf(answerOf(await coreClient.GET('/plans', { params: { query: { date } }, signal })))
        .plans,
    throwOnError: isBug,
  })
}

/**
 * Reads a date's plans, and picks the one the screen is about: the date's one plan that isn't
 * cancelled (BR-34), or none.
 */
export function usePlanOnDate(date: DeliveryDate) {
  const plans = usePlansOnDate(date)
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
 *
 * @param date the delivery date
 */
export function useOpenPlan(date: DeliveryDate) {
  const readPlansAgain = useReadPlansAgain(date)

  return useMutation<Answer<Schemas['OpenedPlan']>, Error, void>({
    mutationFn: async () => answerOf(await coreClient.POST('/plans', { body: { date } })),
    // A returned promise keeps the button busy until the plan shows in its place.
    onSuccess: readPlansAgain,
    onError: (error) => {
      if (hasCode(error, 'PLAN_ALREADY_EXISTS')) {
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
 * Whether a write that failed may have been stored all the same: the core failed, or the connection
 * was lost, which can happen after the request arrived. What it would have changed is then read again.
 */
function mayBeStored(error: Error): boolean {
  return (
    error instanceof RequestError &&
    (error.failure.kind === 'unexpected' || error.failure.kind === 'network')
  )
}

function hasCode(error: Error, code: string): boolean {
  return (
    error instanceof RequestError &&
    error.failure.kind === 'refused' &&
    error.failure.problem.code === code
  )
}

/**
 * Reads a plan with its version.
 *
 * A plan takes its solve's result a moment after the job ends, so one read then can still find it
 * solving. While that lasts, the plan is read again at every interval.
 *
 * @param planId the plan's ID, or `undefined` for none, which reads nothing
 * @param endedJobId the solve job the screen knows has ended, if any
 */
export function usePlan(planId: string | undefined, endedJobId?: string) {
  return useQuery({
    queryKey: planKey(planId ?? ''),
    queryFn:
      planId === undefined
        ? skipToken
        : async ({ signal }): Promise<VersionedPlan> => {
            const answer = answerOf(
              await coreClient.GET('/plans/{planId}', { params: { path: { planId } }, signal }),
            )
            if (answer.etag === null) {
              throw new Error('The core answered a plan with no ETag')
            }
            return { plan: bodyOf(answer), etag: answer.etag }
          },
    refetchInterval: ({ state }) => {
      const status = state.data?.plan.status
      const awaitsResult = status?.kind === 'SOLVING' && status.jobId === endedJobId
      return awaitsResult && !isRefused(state.error) ? SOLVE_READ_INTERVAL_MS : false
    },
    throwOnError: isBug,
  })
}

/** Whether the core itself refused a read, so asking it the same again changes nothing. */
function isRefused(error: Error | null): boolean {
  return error instanceof RequestError && error.failure.kind === 'refused'
}

/** Whether a solve job is over, with a result or without one. */
export function hasEnded({ phase }: SolveProgress): boolean {
  return phase.kind === 'SUCCEEDED' || phase.kind === 'FAILED'
}

/**
 * Follows a solve job: reads its progress at every interval until it ends (FR-222, ADR-202), and
 * then has its plan read again, so the screen shows what the solve left. TanStack Query pauses the
 * reads while the browser's tab is hidden, and reads at once when it shows again.
 *
 * Until a first answer there is nothing to follow, so a first read that failed waits for the
 * dispatcher to try again: each new try would take its message away and bring it back.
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
            const progress = bodyOf(
              answerOf(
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
