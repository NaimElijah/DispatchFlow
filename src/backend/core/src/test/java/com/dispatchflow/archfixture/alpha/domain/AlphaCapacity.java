package com.dispatchflow.archfixture.alpha.domain;

/**
 * A snapshot read under a lock, whose factory only persistence may call; again() shows it may call
 * its own.
 */
public final class AlphaCapacity {

    private AlphaCapacity() {}

    /**
     * Creates a snapshot as a lock-read factory. Rule 6 lets only a persistence adapter call it
     * from outside this class.
     *
     * @return a new snapshot
     */
    public static AlphaCapacity readUnderLock() {
        return new AlphaCapacity();
    }

    static AlphaCapacity again() {
        return readUnderLock();
    }
}
