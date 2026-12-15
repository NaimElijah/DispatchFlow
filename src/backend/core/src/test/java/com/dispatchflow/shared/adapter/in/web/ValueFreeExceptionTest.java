package com.dispatchflow.shared.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ValueFreeExceptionTest {

    // A value that occurs in no exception's type or frame.
    private static final String VALUE = "zq7ValueFreeSentinel";

    /** The stand-in's chain, one exception per level, following each cause. */
    private static List<Throwable> chainOf(Throwable thrown) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable level = thrown; level != null; level = level.getCause()) {
            chain.add(level);
        }
        return chain;
    }

    private static List<String> messagesOf(Throwable thrown) {
        List<String> messages = new ArrayList<>();
        for (Throwable level : chainOf(thrown)) {
            messages.add(level.getMessage());
            for (Throwable suppressed : level.getSuppressed()) {
                messages.addAll(messagesOf(suppressed));
            }
        }
        return messages;
    }

    @Test
    void GivenAChainOfExceptions_WhenMirrored_ThenEachLevelNamesItsOriginalTypeInOrder() {
        IllegalArgumentException root = new IllegalArgumentException("for value [" + VALUE + "]");
        IllegalStateException middle = new IllegalStateException("cannot read " + VALUE, root);
        RuntimeException top = new RuntimeException("failed on " + VALUE, middle);

        ValueFreeException standIn = ValueFreeException.of(top);

        assertThat(chainOf(standIn))
                .extracting(Throwable::getMessage)
                .containsExactly(
                        RuntimeException.class.getName(),
                        IllegalStateException.class.getName(),
                        IllegalArgumentException.class.getName());
    }

    @Test
    void GivenAChainOfExceptions_WhenMirrored_ThenEachLevelKeepsItsOriginalsStackTrace() {
        IllegalStateException cause = thrownElsewhere();
        RuntimeException top = new RuntimeException("failed on " + VALUE, cause);

        ValueFreeException standIn = ValueFreeException.of(top);

        assertThat(standIn.getStackTrace()).isNotEmpty().containsExactly(top.getStackTrace());
        assertThat(standIn.getCause()).isNotNull();
        assertThat(standIn.getCause().getStackTrace()).isNotEmpty().containsExactly(cause.getStackTrace());
    }

    @Test
    void GivenSuppressedExceptionsWithMessages_WhenMirrored_ThenTheyAreKeptByTypeAndNoMessageQuotesTheValue() {
        RuntimeException top = new RuntimeException("failed on " + VALUE, new IllegalStateException(VALUE));
        IllegalArgumentException suppressed =
                new IllegalArgumentException("also " + VALUE, new UnsupportedOperationException(VALUE));
        top.addSuppressed(suppressed);

        ValueFreeException standIn = ValueFreeException.of(top);

        assertThat(standIn.getSuppressed()).singleElement().satisfies(kept -> {
            assertThat(kept.getMessage()).isEqualTo(IllegalArgumentException.class.getName());
            assertThat(kept.getStackTrace()).containsExactly(suppressed.getStackTrace());
            assertThat(kept.getCause()).isNotNull();
            assertThat(kept.getCause().getMessage()).isEqualTo(UnsupportedOperationException.class.getName());
        });
        assertThat(messagesOf(standIn)).hasSize(4).noneMatch(message -> message.contains(VALUE));
        assertThat(standIn.toString()).doesNotContain(VALUE);
    }

    @Test
    void GivenACauseThatLoopsBackToItsException_WhenMirrored_ThenTheChainEndsWhereItWouldRepeat() {
        IllegalStateException first = new IllegalStateException(VALUE);
        IllegalArgumentException second = new IllegalArgumentException(VALUE, first);
        first.initCause(second);

        ValueFreeException standIn = ValueFreeException.of(first);

        assertThat(chainOf(standIn))
                .extracting(Throwable::getMessage)
                .containsExactly(IllegalStateException.class.getName(), IllegalArgumentException.class.getName());
    }

    @Test
    void GivenASuppressedExceptionCausedByTheOneSuppressingIt_WhenMirrored_ThenTheLoopEnds() {
        RuntimeException top = new RuntimeException(VALUE);
        IllegalStateException inner = new IllegalStateException(VALUE, top);
        top.addSuppressed(inner);

        ValueFreeException standIn = ValueFreeException.of(top);

        assertThat(standIn.getSuppressed())
                .singleElement()
                .satisfies(kept -> assertThat(kept.getCause()).isNull());
    }

    /** A cause the chain and a suppressed exception share is mirrored once, where the chain meets it first. */
    @Test
    void GivenACauseSharedByTheChainAndASuppressedException_WhenMirrored_ThenItsStandInAppearsOnce() {
        IllegalArgumentException shared = new IllegalArgumentException(VALUE);
        RuntimeException top = new RuntimeException(VALUE, shared);
        top.addSuppressed(new IllegalStateException(VALUE, shared));

        ValueFreeException standIn = ValueFreeException.of(top);

        assertThat(standIn.getCause()).isNotNull().hasMessage(IllegalArgumentException.class.getName());
        assertThat(standIn.getSuppressed()).singleElement().satisfies(kept -> {
            assertThat(kept).hasMessage(IllegalStateException.class.getName());
            assertThat(kept.getCause()).isNull();
        });
    }

    @Test
    void GivenAnErrorWithNoMessage_WhenMirrored_ThenItsStandInNamesItsType() {
        StackOverflowError error = new StackOverflowError();

        ValueFreeException standIn = ValueFreeException.of(error);

        assertThat(standIn.getMessage()).isEqualTo(StackOverflowError.class.getName());
        assertThat(standIn.getCause()).isNull();
        assertThat(standIn.getStackTrace()).containsExactly(error.getStackTrace());
    }

    private static IllegalStateException thrownElsewhere() {
        return new IllegalStateException("cannot read " + VALUE);
    }
}
