package com.dispatchflow.archfixture.alpha.domain.shape;

/** A lock-read snapshot shaped as a record, whose canonical constructor anyone may call. */
public record SnapshotRecordWithReadUnderLock(int count) {

    /**
     * Creates a snapshot as a lock-read factory, which any caller can skip by calling the record's
     * constructor.
     *
     * @param count the number the snapshot holds
     * @return a new snapshot
     */
    public static SnapshotRecordWithReadUnderLock readUnderLock(int count) {
        return new SnapshotRecordWithReadUnderLock(count);
    }
}
