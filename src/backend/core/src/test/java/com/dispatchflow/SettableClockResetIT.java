package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.shared.application.SettableClock;
import java.time.Duration;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@link SettableClockReset} puts the shared clock back before every test method (#460 review T8):
 * each repetition finds it at {@link SettableClock#START}, though the one before moved it a day on.
 */
@IntegrationTest
class SettableClockResetIT {

    @Autowired
    private SettableClock clock;

    @RepeatedTest(2)
    void GivenAnEarlierTestThatMovedTheClock_WhenATestStarts_ThenTheClockIsBackAtItsStart() {
        assertThat(clock.now()).isEqualTo(SettableClock.START);

        clock.advanceBy(Duration.ofDays(1));
    }
}
