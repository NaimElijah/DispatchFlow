package com.dispatchflow.access.application.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.dispatchflow.shared.AccountId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A Driver account as the driver form lists it, which holds a sign-in address (NFR-19). */
class DriverAccountTest {

    private static final AccountId ACCOUNT = AccountId.of(UUID.fromString("0193b0c0-5eed-7000-8000-000000000001"));
    private static final String ADDRESS = "driver-1@dispatchflow.test";

    @Test
    void GivenADriverAccount_WhenPrinted_ThenItsAddressIsRedacted() {
        assertThat(new DriverAccount(ACCOUNT, ADDRESS))
                .hasToString("DriverAccount[redacted]")
                .asString()
                .doesNotContain(ADDRESS);
    }

    @Test
    void GivenAMissingPart_WhenADriverAccountIsMade_ThenItIsRefused() {
        assertThatNullPointerException()
                .isThrownBy(() -> new DriverAccount(null, ADDRESS))
                .withMessage("account");
        assertThatNullPointerException()
                .isThrownBy(() -> new DriverAccount(ACCOUNT, null))
                .withMessage("address");
    }
}
