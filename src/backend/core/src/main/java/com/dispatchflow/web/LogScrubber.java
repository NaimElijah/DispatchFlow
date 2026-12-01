package com.dispatchflow.web;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.json.JsonWriter.MemberPath;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/**
 * Masks the value of every member of a JSON log line whose name is on {@link #NAMES}, so a personal
 * value put into an SLF4J key-value pair or the MDC never reaches a log (NFR-19, NFR-156, ADR-164).
 * {@code logging.structured.json.customizer} turns it on for the console and the file alike.
 *
 * <p>It is a backstop, not the rule. It matches a member by its own name, the last part of a dotted
 * key, ignoring case, {@code _} and {@code -}, so {@code phone_number}, {@code PhoneNumber} and
 * {@code customer.phone} are all caught. It can't read a message's text or an exception's message,
 * so no personal value goes into either. A list or an object under a listed name is replaced whole.
 */
final class LogScrubber implements StructuredLoggingJsonMembersCustomizer<Object> {

    /** What a masked value reads, as a {@code PersonalData} value's own {@code toString()} does. */
    static final String MASK = "[redacted]";

    // The kinds of value NFR-19 names and the core's PersonalData types hold. A new personal field
    // adds its name here (src/backend/CLAUDE.md); #251 checks the list against the data inventory.
    // Bare reason, detail and subject stay off it: the error handlers log them as value-free codes.
    private static final Set<String> NAMES = Stream.of(
                    // People
                    "name",
                    "fullName",
                    "firstName",
                    "lastName",
                    "customerName",
                    "contactName",
                    "driverName",
                    "recipientName",
                    "recipient",
                    // Contact
                    "phone",
                    "phoneNumber",
                    "mobile",
                    "recipientPhone",
                    "email",
                    "emailAddress",
                    // Places
                    "address",
                    "addressLine",
                    "normalizedAddress",
                    "street",
                    "houseNumber",
                    "apartment",
                    "floor",
                    "entranceCode",
                    "accessDetails",
                    "location",
                    "coordinates",
                    "latitude",
                    "longitude",
                    "lat",
                    "lng",
                    "lon",
                    "geoPoint",
                    "position",
                    // Credentials
                    "password",
                    "newPassword",
                    "token",
                    "accessToken",
                    "refreshToken",
                    "pushToken",
                    "linkToken",
                    "secret",
                    "authorization",
                    "cookie",
                    // Free text and proofs
                    "note",
                    "driverNote",
                    "proofNote",
                    "comment",
                    "failureReason",
                    "correctionReason",
                    "messageText",
                    "externalReference",
                    "signature",
                    "photo")
            .map(LogScrubber::normalized)
            .collect(Collectors.toUnmodifiableSet());

    // The ECS formatter's own members whose name is on the list. Only these exact paths are spared:
    // sparing the formatter's whole objects would let a dotted key such as error.phone through.
    private static final Set<String> FORMATTERS_OWN =
            Set.of("service.name", "service.node.name", "process.thread.name");

    @Override
    public void customize(JsonWriter.Members<Object> members) {
        // A lambda, not a named class: Spring checks a named ValueProcessor's type argument against
        // the member's path rather than its value, and would skip a ValueProcessor<String>.
        members.applyingValueProcessor((path, value) -> masks(path) ? MASK : value);
    }

    private static boolean masks(MemberPath path) {
        String name = path.name();
        // An array element has no name of its own; a list under a listed name was masked whole.
        return name != null && NAMES.contains(normalized(name)) && !FORMATTERS_OWN.contains(path.toUnescapedString());
    }

    private static String normalized(String name) {
        return name.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }
}
