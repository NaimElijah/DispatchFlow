package com.dispatchflow.archfixture.zeta.upper.adapter.in.web;

import com.dispatchflow.archfixture.zeta.shared.clientapi.api.UpperPlainsApi;

/**
 * Rule 22: the one implementation of upper's interface is in upper's web adapter, where it belongs,
 * but is no controller, so Spring would map nothing and its operation would answer 404.
 */
public final class UpperPlainsWithoutController implements UpperPlainsApi {

    @Override
    public String plain(String field) {
        return field;
    }
}
