package com.dispatchflow.archfixture.zeta.upper.adapter.in.web;

import com.dispatchflow.archfixture.zeta.shared.clientapi.api.LowerReportsApi;

/** Rule 22: a class of upper's web adapter implements another module's interface. */
public final class UpperServesLowerReports implements LowerReportsApi {

    @Override
    public String report(String day) {
        return day;
    }
}
