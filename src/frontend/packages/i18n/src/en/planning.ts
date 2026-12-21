/** A failure that trying again may pass, and the administrator hears of if it doesn't. */
const solveAgain = 'Solve again. If it keeps happening, tell your administrator.'

/**
 * The English strings of the Planning area. The source of the namespace's shape, which
 * `he/planning.ts` must match.
 *
 * In `heading`, `<date>` marks where the screen puts the date's own element, so each language keeps
 * its own word order around it; `title` is the same words as plain text, for the browser tab.
 * `requestedAt` does the same with `<time>`.
 *
 * `status` names each state of a plan by the contract's `PlanStatus` kind, and `phase` what a solve
 * is doing by its `SolvePhase` kind: one that has ended is finishing until the plan takes its end.
 * `solveFailures` holds the text and next step of each reason a solve fails with (FR-65, NFR-69),
 * keyed as the contract's `SolveFailed.failureReason` names it; a reason with no entry shows
 * `unknownSolveFailure`.
 */
export const planning = {
  heading: 'Plan for <date>{{date}}</date>',
  title: 'Plan for {{date}}',
  deliveryDate: 'Delivery date',
  loading: 'Loading the plan',
  noPlan: 'There is no plan for this date.',
  openPlan: 'Open a plan',
  planStatus: 'Plan status: {{status}}',
  status: {
    DRAFT: 'draft',
    SOLVING: 'solving',
    READY: 'ready',
    PUBLISHED: 'published',
    COMPLETED: 'completed',
    CANCELLED: 'cancelled',
    ABANDONED: 'abandoned, never published',
  },
  solve: {
    title: 'Solve',
    limit: 'Time limit',
    limitHint: 'From {{min}} to {{max}} seconds',
    submit: 'Solve',
    requestedAt: 'Requested at <time>{{time}}</time>',
    phase: {
      QUEUED: 'Waiting in the queue',
      BUILDING_MATRIX: 'Working out the travel times',
      RUNNING: 'Searching for the best routes',
      SUCCEEDED: 'Finishing',
      FAILED: 'Finishing',
    },
    searchTime: 'Search time',
    elapsed: '{{elapsed}} of {{limit}}',
    overrun: 'Past its limit of {{limit}} by {{overrun}}',
    succeeded: {
      text: 'The solve has finished.',
      nextStep: 'The plan is ready.',
    },
    planChanged: {
      text: 'The plan changed after it was opened here, so this request was not accepted.',
      nextStep: 'The screen now shows the plan as it is. Check it before you solve again.',
    },
  },
  solveFailures: {
    QUEUED_TOO_LONG: {
      text: 'The solve waited in the queue for too long, so it was stopped.',
      nextStep: 'Wait a few minutes, then solve again.',
    },
    MATRIX_TOO_LONG: {
      text: 'Working out the travel times took too long, so the solve was stopped.',
      nextStep: solveAgain,
    },
    OVERRAN: {
      text: 'The search ran too far past its time limit, so it was stopped.',
      nextStep: solveAgain,
    },
    OPTIMIZER_UNAVAILABLE: {
      text: 'The service that works out the routes could not be reached.',
      nextStep: solveAgain,
    },
    ROAD_NETWORK_UNAVAILABLE: {
      text: 'The travel times could not be worked out, because the road service could not be reached.',
      nextStep: solveAgain,
    },
    INTERRUPTED: {
      text: 'The solve was interrupted before it finished.',
      nextStep: solveAgain,
    },
    DATE_PASSED: {
      text: 'The delivery date passed before the solve finished.',
      nextStep: 'Choose today or a later date.',
    },
    NO_ORDERS: {
      text: 'There are no orders to deliver on this date.',
      nextStep: 'Add or import orders for this date, then solve again.',
    },
    VALIDATOR_REJECTED: {
      text: 'The routes that were found broke a planning rule, so they were not used.',
      nextStep: solveAgain,
    },
    LOCK_NOT_HONOURED: {
      text: 'A locked route could not be kept as it is.',
      nextStep: 'Unlock the route or change its stops, then solve again.',
    },
    SOLVER_FAILED: {
      text: 'The search for routes failed before it finished.',
      nextStep: solveAgain,
    },
    NO_SOLUTION_WITHIN_BUDGET: {
      text: 'No routes were found within the time limit.',
      nextStep: 'Solve again with a longer time limit.',
    },
    REQUEST_REFUSED: {
      text: 'The service that works out the routes refused the request. This is a fault in the system, not in your data.',
      nextStep: 'Tell your administrator.',
    },
  },
  unknownSolveFailure: {
    text: 'The solve failed.',
    nextStep: solveAgain,
  },
} as const
