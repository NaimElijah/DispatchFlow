package com.dispatchflow.shared.adapter.in.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.EventPublication.Status;

/**
 * Which publications the job resubmits (ADR-064, ADR-166 decision 9): a failed one, at most 5
 * times. Spring Modulith counts the first delivery as attempt 1 and each resubmission as one more,
 * so a failed publication is resubmitted while it has made 5 attempts or fewer.
 */
class EventPublicationRetriesTest {

    private static final Instant PUBLISHED_AT = Instant.parse("2027-07-13T05:00:00Z");

    /** A stored publication with only the state the rule reads. */
    private record Publication(Status status, int attempts) implements EventPublication {

        @Override
        public UUID getIdentifier() {
            return new UUID(0, 1);
        }

        @Override
        public Object getEvent() {
            return "an event";
        }

        @Override
        public Instant getPublicationDate() {
            return PUBLISHED_AT;
        }

        @Override
        public Optional<Instant> getCompletionDate() {
            return Optional.empty();
        }

        @Override
        public Status getStatus() {
            return status;
        }

        @Override
        public @Nullable Instant getLastResubmissionDate() {
            return null;
        }

        @Override
        public int getCompletionAttempts() {
            return attempts;
        }
    }

    @ParameterizedTest
    @CsvSource({"FAILED, 1", "FAILED, 5"})
    void GivenAFailedPublicationWithAResubmissionLeft_WhenTheRuleReadsIt_ThenItIsResubmitted(
            Status status, int attempts) {
        assertThat(EventPublicationRetries.RESUBMITTABLE.test(new Publication(status, attempts)))
                .isTrue();
    }

    @ParameterizedTest
    @CsvSource({"FAILED, 6", "FAILED, 7", "PUBLISHED, 1", "PROCESSING, 1", "RESUBMITTED, 2", "COMPLETED, 1"})
    void GivenAPublicationPastTheLimitOrNotFailed_WhenTheRuleReadsIt_ThenItIsLeftAlone(Status status, int attempts) {
        assertThat(EventPublicationRetries.RESUBMITTABLE.test(new Publication(status, attempts)))
                .isFalse();
    }
}
