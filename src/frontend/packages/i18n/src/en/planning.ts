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
 *
 * `dropped.reasons` says why an order was dropped, by the contract's `DropReason` kind, with the
 * fact behind it (FR-144, FR-223). In each, `<reason>` marks the reason's name, which the screen
 * sets in bold. In a pin's, `<vehicle/>` stands where the pinned vehicle's name follows in
 * brackets, when it is known. `excluded.causes` says why the solve left a vehicle out, keyed as the
 * contract's `ExcludedVehicle.cause` names it; a cause with no entry shows `excluded.unknownCause`.
 */
export const planning = {
  heading: 'Plan for <date>{{date}}</date>',
  title: 'Plan for {{date}}',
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
  timeOnDate: '{{time}} on {{date}}',
  leftOut: {
    title: 'What the plan leaves out',
    loadingName: 'Loading its details…',
  },
  dropped: {
    title: 'Dropped orders',
    none: 'Every order in this plan is served.',
    unnamedOrder: 'An order whose details could not be found',
    reasons: {
      MISSING_LOCATION: "<reason>No location:</reason> its customer's address has no location yet",
      NO_VEHICLE_AVAILABLE: {
        alone: '<reason>No vehicle:</reason> no vehicle can drive a route on this date',
        withExcluded:
          '<reason>No vehicle:</reason> no vehicle can drive a route on this date; see the vehicles left out below',
      },
      UNREACHABLE_LOCATION:
        '<reason>Unreachable:</reason> no vehicle can reach it by road and return to its depot',
      REMOVED_BY_DISPATCHER: '<reason>Removed:</reason> a dispatcher took it off its route',
      PIN_NOT_HONOURED: {
        vehicleOut:
          '<reason>Pin:</reason> the vehicle it is pinned to<vehicle/> drives no route in this plan',
        vehicleUnable:
          '<reason>Pin:</reason> the vehicle it is pinned to<vehicle/> cannot serve it',
        driverOut: '<reason>Pin:</reason> the driver it is pinned to drives no route in this plan',
        driverUnable: '<reason>Pin:</reason> the driver it is pinned to cannot serve it',
      },
      CAPACITY: {
        weight:
          '<reason>Capacity:</reason> {{weight}}; the largest vehicle holds {{largestWeight}}',
        volume:
          '<reason>Capacity:</reason> {{volume}}; the largest vehicle holds {{largestVolume}}',
        weightAndVolume:
          '<reason>Capacity:</reason> {{weight}} and {{volume}}; the largest vehicles hold {{largestWeight}} and {{largestVolume}}',
        noOneVehicle:
          '<reason>Capacity:</reason> {{weight}} and {{volume}}; no one vehicle holds both, though the largest hold {{largestWeight}} and {{largestVolume}}',
      },
      TIME_WINDOW:
        '<reason>Time window:</reason> it ends at {{windowEnd}}; the earliest arrival is at {{earliestArrival}}',
      SHIFT:
        '<reason>Shift:</reason> the latest return the shift allows is at {{latestReturn}}; the earliest return is at {{earliestReturn}}',
      DEPOT_HOURS:
        '<reason>Depot hours:</reason> the depot closes at {{depotCloses}}; the earliest return is at {{earliestReturn}}',
      VEHICLE_LIMIT: '<reason>Vehicle limit:</reason> a limit on the vehicles prevents serving it',
      DISPLACED: '<reason>No room:</reason> it would fit alone, but other orders took its place',
    },
  },
  excluded: {
    title: 'Vehicles left out',
    unnamedVehicle: 'A vehicle whose details could not be found',
    causes: {
      DEPOT_WITHOUT_LOCATION: 'Its start or end depot has no location.',
      NO_ROAD_BETWEEN_DEPOTS: 'No road leads from its start depot to its end depot.',
      VEHICLE_UNAVAILABLE: 'It was marked unavailable before it made a stop.',
      NO_DRIVER: 'It was left without a driver before it made a stop.',
      SHIFT_RAN_OUT: "Its driver's shift ran out before it made a stop.",
      ROUTE_FINISHED: 'Its driver finished its route.',
      WITHDRAWN: 'It was withdrawn from its route after it had made stops.',
    },
    unknownCause: 'The solve left this vehicle out.',
  },
} as const
