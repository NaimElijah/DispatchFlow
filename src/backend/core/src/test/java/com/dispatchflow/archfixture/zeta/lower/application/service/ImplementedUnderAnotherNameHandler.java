package com.dispatchflow.archfixture.zeta.lower.application.service;

import com.dispatchflow.archfixture.zeta.lower.application.api.ImplementedUnderAnotherName;

/**
 * Rule 4: the one implementation of {@code ImplementedUnderAnotherName}. Its name is not the
 * interface's name followed by {@code Service}.
 */
public final class ImplementedUnderAnotherNameHandler implements ImplementedUnderAnotherName {

    @Override
    public void act() {}
}
