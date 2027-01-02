package com.dispatchflow.audit.application.port.out;

import com.dispatchflow.audit.domain.AuditRecord;

/**
 * Where audit records are kept: appended, never changed, and deleted only by the database function
 * a year after they were made (NFR-23, NFR-258, ADR-075, ADR-110). The core's role may only insert
 * and select records, and execute that function (TS §6.3).
 *
 * <p>{@link #purgeExpired} is not built yet: it comes with the nightly retention run (ADR-121
 * decision 9).
 */
public interface AuditRecords {

    /**
     * Appends a record, in the caller's transaction, which must be open and read-write: outside one
     * the record would never be written, so the call fails instead (ADR-149 decision 3).
     *
     * @param record the record
     * @throws RuntimeException when no read-write transaction is open
     */
    void append(AuditRecord record);

    /**
     * Calls the database function that deletes every record older than a year. The function
     * computes its own cutoff, which matches {@link AuditRecord#retentionCutoff} (ADR-075, ADR-110
     * point 2, ADR-149).
     *
     * <p>To Be Implemented.
     *
     * @return how many records were deleted
     */
    int purgeExpired();
}
