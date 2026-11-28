package com.dispatchflow.archfixture.zeta.shared.clientapi.api;

/**
 * Rule 22: a generated interface of lower's tag, implemented by upper's controllers alone, one of
 * them through an abstract base.
 */
public interface LowerReportsApi {

    /** An operation of the tag. */
    String report(String day);
}
