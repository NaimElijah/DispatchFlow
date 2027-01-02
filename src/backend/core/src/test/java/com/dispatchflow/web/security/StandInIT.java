package com.dispatchflow.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * The whole core, under the {@code test} profile, holds the stand-in session, the guard that
 * refuses it elsewhere and the access check, so none can drop out of the component scan unseen.
 * {@code StandInGuardTest} names the session and the guard itself, and would pass without the scan
 * (ADR-140 decision 4, ADR-147).
 */
@IntegrationTest
class StandInIT {

    @Autowired
    private ApplicationContext context;

    @Test
    void GivenTheTestProfile_WhenTheCoreStarts_ThenTheStandInItsGuardAndTheAccessInterceptorAreBeans() {
        assertThat(context.getBeanNamesForType(StandInGuard.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(StandInSession.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(AccessInterceptor.class)).hasSize(1);
        assertThat(context.getBeanNamesForType(AccessInterceptorRegistration.class))
                .hasSize(1);
        assertThat(context.getBeanNamesForType(NotSignedInHandler.class)).hasSize(1);
    }
}
