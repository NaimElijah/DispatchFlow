/** The next step for a solve failure that a retry may fix, and who to tell if it keeps failing. */
const solveAgain = 'Plan the routes again. If it keeps happening, tell your administrator.'

/**
 * The English strings of the Planning area. The source of the namespace's shape, which
 * `he/planning.ts` must match.
 *
 * In `heading`, `<date>` marks where the screen puts the date's own element, so each language keeps
 * its own word order around it; `title` is the same words as plain text, for the browser tab.
 * `requestedAt` does the same with `<time>`. `<word>` marks a word that only a screen reader needs,
 * beside a badge, a number or a sign that already says it to the eye. `routes.driver` is for a screen
 * reader alone too, before a driver's name, but it is a string of its own and carries no mark.
 *
 * `status` names each state of a plan by the contract's `PlanStatus` kind, and `phase` what a solve
 * is doing by its `SolvePhase` kind: one that has ended is finishing until the plan takes its end.
 * `solveFailures` holds the text and next step of each reason a solve fails with (FR-65, NFR-69),
 * keyed as the contract's `SolveFailed.failureReason` names it; a reason with no entry shows
 * `unknownSolveFailure`.
 *
 * `dropped.reasons` says why an order was dropped, by the contract's `DropReason` kind, with the
 * fact behind it (FR-144, FR-223). In each, `<reason>` marks the reason's name, which the screen
 * sets in bold. In a vehicle pin's, `<vehicle/>` stands where the pinned vehicle's name follows in
 * brackets, when it is known. `excluded.causes` says why the solve left a vehicle out, keyed as the
 * contract's `ExcludedVehicle.cause` names it; a cause with no entry shows `excluded.unknownCause`.
 *
 * `ruleCheck` says what the validator says of the plan, by the contract's `RuleCheck`. The endings
 * `_one`, `_two` and `_other` are i18next's plural forms: Hebrew has one for two, so both files do.
 */
export const planning = {
  heading: 'Plan for <date>{{date}}</date>',
  title: 'Plan for {{date}}',
  loading: 'Loading the plan',
  noPlan: 'There is no plan for this date.',
  openPlan: 'Open a plan',
  details: 'Plan details',
  planStatus: '<word>Plan status:</word> {{status}}',
  status: {
    DRAFT: 'Draft',
    SOLVING: 'Planning routes',
    READY: 'Ready',
    PUBLISHED: 'Published',
    COMPLETED: 'Completed',
    CANCELLED: 'Cancelled',
    ABANDONED: 'Abandoned, never published',
  },
  ruleCheck: {
    EVERY_RULE_KEPT: {
      text: 'Validator: every rule kept',
      detail: 'Time windows · capacity · shifts · depots',
    },
    RULES_BROKEN: {
      text: 'Validator: a rule is broken',
      detail: 'At least one route breaks a planning rule.',
    },
    NOT_YET_CHECKED: {
      text: 'Validator: not checked yet',
      detail: 'A route changed after the last check.',
    },
  },
  numbers: {
    orders: 'Orders',
    planned: 'Planned',
    dropped: 'Dropped',
    vehicles: 'Vehicles',
    distance: 'Distance',
    driving: 'Driving',
    notKnown: 'Not known yet',
  },
  routes: {
    title: 'Routes',
    none: 'No vehicle drives in this plan.',
    number: '<word>Route</word> {{index}}',
    stops_one: '1 stop',
    stops_two: 'Two stops',
    stops_other: '{{count}} stops',
    load: '{{load}} / {{capacity}}',
    loadNotKnown: 'Load not known',
    vehicleNotKnown: 'Vehicle not known',
    driver: 'Driver:',
    driverNotKnown: 'Driver not known',
    withdrawn: 'Withdrawn',
    selected: 'Selected:',
    choose: 'Choose a route to see its stops.',
  },
  stops: {
    title: 'Stops of route {{index}}',
    ofChosenRoute: 'Stops of the chosen route',
    none: 'This route has no stops.',
    select: 'Stop {{number}}',
    notTimed: 'Not timed',
    columns: {
      number: '#',
      arrival: 'Arrival',
      order: 'Order',
      customer: 'Customer',
      address: 'Address',
      window: 'Window',
      weight: 'Kg',
      loadAfter: 'Load after (kg)',
    },
  },
  map: {
    legend: 'Map legend',
    depot: 'Depot',
    dropped: 'Dropped order',
    routesNotDrawn_one: 'Not drawn on the map: route {{routes}}.',
    routesNotDrawn_two: 'Not drawn on the map: routes {{routes}}.',
    routesNotDrawn_other: 'Not drawn on the map: routes {{routes}}.',
    noRouteDrawn: 'No route is drawn on the map.',
    noStopsShown: "The day's orders could not be read, so the map shows no stops.",
  },
  solve: {
    title: 'Plan routes',
    submit: 'Plan routes',
    submitAgain: 'Plan routes again',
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
      text: 'The routes are planned.',
      nextStep: 'The plan is ready.',
    },
    planChanged: {
      text: 'The plan changed after it was opened here, so this request was not accepted.',
      nextStep:
        'The screen now shows the plan as it is. Check it before you plan the routes again.',
    },
  },
  solveFailures: {
    QUEUED_TOO_LONG: {
      text: 'The request waited in the queue for too long, so it was stopped.',
      nextStep: 'Wait a few minutes, then plan the routes again.',
    },
    MATRIX_TOO_LONG: {
      text: 'Working out the travel times took too long, so route planning was stopped.',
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
      text: 'Route planning was interrupted before it finished.',
      nextStep: solveAgain,
    },
    DATE_PASSED: {
      text: 'The delivery date passed before the routes were planned.',
      nextStep: 'Choose today or a later date.',
    },
    NO_ORDERS: {
      text: 'There are no orders to deliver on this date.',
      nextStep: 'Add or import orders for this date, then plan the routes again.',
    },
    VALIDATOR_REJECTED: {
      text: 'The routes that were found broke a planning rule, so they were not used.',
      nextStep: solveAgain,
    },
    LOCK_NOT_HONOURED: {
      text: 'A locked route could not be kept as it is.',
      nextStep: 'Unlock the route or change its stops, then plan the routes again.',
    },
    SOLVER_FAILED: {
      text: 'The search for routes failed before it finished.',
      nextStep: solveAgain,
    },
    NO_SOLUTION_WITHIN_BUDGET: {
      text: 'No routes were found within the time limit.',
      nextStep: solveAgain,
    },
    REQUEST_REFUSED: {
      text: 'The service that works out the routes refused the request. This is a fault in the system, not in your data.',
      nextStep: 'Tell your administrator.',
    },
  },
  unknownSolveFailure: {
    text: 'The routes could not be planned.',
    nextStep: solveAgain,
  },
  timeOnDate: '{{time}} on {{date}}',
  loadingName: 'Loading its details…',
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
    unknownCause: 'It was left out when the routes were planned.',
  },
} as const
