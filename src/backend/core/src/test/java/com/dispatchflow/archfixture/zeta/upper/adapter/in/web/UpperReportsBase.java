package com.dispatchflow.archfixture.zeta.upper.adapter.in.web;

import com.dispatchflow.archfixture.zeta.shared.clientapi.api.LowerReportsApi;

/**
 * Rule 22: an abstract base of upper's that implements another module's interface, so that each of
 * its subclasses implements it too.
 */
public abstract class UpperReportsBase implements LowerReportsApi {

    @Override
    public String report(String day) {
        return day;
    }
}
