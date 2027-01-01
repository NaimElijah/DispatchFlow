package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.planning.application.service.solvejob.SolveQueries;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.adapter.in.web.api.PlanningSolveJobsApi;
import com.dispatchflow.shared.adapter.in.web.model.SolveProgressDto;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves a solve job's progress (FR-16, FR-65, FR-142). It maps the contract's types to the use
 * case's and back, and decides nothing. The client headers go unused here, as in {@link
 * PlanController}.
 */
@RestController
class SolveJobController implements PlanningSolveJobsApi {

    private final SolveQueries solveQueries;

    SolveJobController(SolveQueries solveQueries) {
        this.solveQueries = solveQueries;
    }

    @Override
    public ResponseEntity<SolveProgressDto> getSolveProgress(
            UUID jobId, @Nullable String xApp, @Nullable String xAppVersion) {
        return ResponseEntity.ok(
                SolveProgressMapper.toDto(solveQueries.getProgress(CurrentActor.get(), JobId.of(jobId))));
    }
}
