package com.dispatchflow.planning.adapter.out.optimizer;

/**
 * The optimizer's answers to {@link DailyRequests#ordinaryDay()}, in the contract's own shapes, that
 * the adapter's tests stub the optimizer with (#198). A test changes one part of one with {@code
 * String.replace}, so each part's text is unique where a test replaces it.
 */
final class OptimizerAnswers {

    /**
     * A solved answer: O1 on V1, which D2 drives, V2 idle with D1, O2 and O3 dropped. Each cost term
     * is distinct and non-zero, though a daily solve's last three are 0, so a term read from another's
     * field fails a test.
     */
    static final String SOLVED = """
            {"kind": "SOLVED",
             "routes": [
               {"vehicleIndex": 0, "driverIndex": 1,
                "stops": [{"orderIndex": 0, "arrival": 36420, "start": 36420, "departure": 36720,
                           "legIn": {"seconds": 420, "metres": 3500}}],
                "leavesAt": 36000, "returnsAt": 37130, "legToEnd": {"seconds": 410, "metres": 3400}},
               {"vehicleIndex": 1, "driverIndex": 0, "stops": [], "leavesAt": null, "returnsAt": null, "legToEnd": null}
             ],
             "drops": [
               {"orderIndex": 1, "reason": {"kind": "PIN_NOT_HONOURED", "pin": {"kind": "TARGET_NOT_SENT"}, "targetOut": true}},
               {"orderIndex": 2, "reason": {"kind": "MISSING_LOCATION"}}
             ],
             "excludedVehicles": [],
             "cost": {"travel": 830, "drops": 7200.5, "doorWindow": 15.25, "fixedVehicles": 1800, "lateness": 3,
                      "orphanedStops": 4, "movedStops": 5, "total": 9857.75},
             "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                       "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 44.25, "reached": {"kind": "SOLUTION_LIMIT", "solutions": 17}}}
            """;

    /** The solved answer's drop of O3, which a test replaces with another reason. */
    static final String O3_DROP = """
            {"orderIndex": 2, "reason": {"kind": "MISSING_LOCATION"}}""";

    private OptimizerAnswers() {}

    /**
     * A failed answer.
     *
     * @param reason its failure reason, as the optimizer sends it
     * @return the answer
     */
    static String failedAnswer(String reason) {
        return """
                {"kind": "FAILED", "failureReason": "%s", "message": "ortools found nothing",
                 "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                           "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 45}}
                """.replace("%s", reason);
    }

    /**
     * A rejected answer, with its replay count.
     *
     * @param violations the JSON of the violations list's elements
     * @return the answer
     */
    static String rejectedAnswer(String violations) {
        return """
                {"kind": "REJECTED",
                 "violations": [%s],
                 "stats": {"solver": "ortools", "version": "9.15.6755", "seed": 4242,
                           "budget": {"kind": "TIME_LIMIT", "seconds": 45}, "searchSeconds": 45,
                           "reached": {"kind": "ITERATION_LIMIT", "iterations": 1200}}}
                """.replace("%s", violations);
    }
}
