package com.dispatchflow.access.domain.account;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * What a credential link lets its holder do, and nothing else (FR-294, FR-345, FR-388). Only an
 * email-change link carries an address, the one it confirms, and the account that asked for it.
 */
public sealed interface LinkPurpose {

    /**
     * The kind of link this purpose is sent as.
     *
     * @return the kind, which sets the lifetime and which older links a new one voids
     */
    LinkKind kind();

    /** Sets a new user's first password (FR-294). */
    record SetPassword() implements LinkPurpose {
        @Override
        public LinkKind kind() {
            return LinkKind.SET_PASSWORD;
        }
    }

    /** Sets a password for a user who forgot theirs or never set one (FR-386, FR-426, FR-345). */
    record Recovery() implements LinkPurpose {
        @Override
        public LinkKind kind() {
            return LinkKind.RECOVERY;
        }
    }

    /**
     * Confirms a new email address, which takes effect only when the link is used (FR-388). It holds
     * a person's address, so it is {@link PersonalData} and prints redacted (ADR-106).
     *
     * <p>It keeps who asked, because an Admin's email changes only at that Admin's own request
     * (FR-387, ADR-116): an account that holds the Admin role refuses another account's request,
     * both when it sends the link and when the link is used, since it may have become an Admin in
     * between.
     *
     * @param newEmail the address the link was sent to
     * @param requestedBy the account that asked for the change: the account itself, or an Admin
     */
    record EmailChange(EmailAddress newEmail, AccountId requestedBy) implements LinkPurpose, PersonalData {

        /** Checks both parts are present. */
        public EmailChange {
            Objects.requireNonNull(newEmail, "newEmail");
            Objects.requireNonNull(requestedBy, "requestedBy");
        }

        @Override
        public LinkKind kind() {
            return LinkKind.EMAIL_CHANGE;
        }

        /**
         * A form that hides the address.
         *
         * @return {@code EmailChange[redacted]}
         */
        @Override
        public String toString() {
            return "EmailChange[redacted]";
        }
    }
}
