package com.dispatchflow;

import com.dispatchflow.shared.application.SettableClock;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

/**
 * Puts the shared {@link SettableClock} back at its start before each test of an {@code *IT} under
 * {@link IntegrationTest}, so a test that moved it never moves the next one's: the tests that share
 * a context share its one clock.
 */
public final class SettableClockReset implements TestExecutionListener {

    @Override
    public void beforeTestMethod(TestContext testContext) {
        testContext.getApplicationContext().getBean(SettableClock.class).reset();
    }
}
