import { useState } from 'react'
import { hasEnded, usePlan, useSolveProgress, type SolveProgress } from '../planQueries.ts'

/** The plan version a solve's end was first seen at: what the screen says of that end is about it. */
interface SeenEnd {
  readonly jobId: string
  readonly etag: string
}

/**
 * Follows a plan and its solves: the plan's own state, as the core last gave it, the progress of the
 * solve that runs, and what there is to say of the last one.
 *
 * The plan doesn't keep why its last solve failed, so this remembers the last job it followed.
 * `lastEnd` and `planChanged` are each true of one version of the plan, and go once the plan is
 * read at another, so a failed solve's reason doesn't stay beside a plan that another dispatcher
 * has solved since. One case escapes it: a solve fails, and another dispatcher solves the plan
 * before this screen reads it again, as in a hidden tab. The API doesn't say which version the
 * failed solve left, so its reason shows beside the newer plan.
 *
 * @param planId the plan to follow, or `undefined` while the date has none
 */
export function useFollowedSolve(planId: string | undefined) {
  const [followedPlanId, setFollowedPlanId] = useState(planId)
  const [followedJobId, setFollowedJobId] = useState<string>()
  const [seenEnd, setSeenEnd] = useState<SeenEnd>()
  const [refusedEtag, setRefusedEtag] = useState<string>()
  const [changedEtag, setChangedEtag] = useState<string>()

  // Another plan took this one's place, as when one is opened after a cancelled one: nothing of the
  // last plan's solves is about it, though its versions count from 0 again and may look the same.
  if (planId !== followedPlanId) {
    setFollowedPlanId(planId)
    setFollowedJobId(undefined)
    setSeenEnd(undefined)
    setRefusedEtag(undefined)
    setChangedEtag(undefined)
  }

  const progress = useSolveProgress(followedJobId)
  const endedJobId = progress.data && hasEnded(progress.data) ? progress.data.jobId : undefined
  const planRead = usePlan(planId, endedJobId)
  const status = planRead.data?.plan.status
  const etag = planRead.data?.etag

  // A solve this screen didn't request: it was running when the page opened, or another dispatcher
  // requested it since.
  if (status?.kind === 'SOLVING' && status.jobId !== followedJobId) {
    setFollowedJobId(status.jobId)
  }
  // The plan has taken the end of the solve.
  if (
    endedJobId !== undefined &&
    endedJobId !== seenEnd?.jobId &&
    etag !== undefined &&
    status?.kind !== 'SOLVING'
  ) {
    setSeenEnd({ jobId: endedJobId, etag })
  }
  // The plan has been read again since a solve was refused for its version.
  if (refusedEtag !== undefined && etag !== undefined && etag !== refusedEtag) {
    setRefusedEtag(undefined)
    setChangedEtag(etag)
  }

  const lastEnd: SolveProgress['phase'] | undefined =
    seenEnd !== undefined && seenEnd.jobId === endedJobId && seenEnd.etag === etag
      ? progress.data?.phase
      : undefined

  return {
    planRead,
    progress,
    /** How the last solve ended, while the plan is still as that solve left it. */
    lastEnd,
    /** Whether the plan on the screen is the one that made a solve request out of date. */
    planChanged: changedEtag !== undefined && changedEtag === etag,
    /** Follows the solve just requested. */
    follow: setFollowedJobId,
    /** Takes away the word of a changed plan, as another request is sent. */
    hidePlanChangedNotice: () => setChangedEtag(undefined),
    /** Reads the plan again after a solve was refused because the plan had changed. */
    readChangedPlan: () => {
      setRefusedEtag(etag)
      void planRead.refetch()
    },
  }
}
