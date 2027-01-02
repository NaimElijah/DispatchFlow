package com.dispatchflow.web;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.json.JsonWriter.MemberPath;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/**
 * Masks the value of every member of a JSON log line whose name is on {@link #NAMES} or ends in one
 * of {@link #STEMS}, the ECS formatter's own service and thread names aside, so a personal value
 * logged under such a name, as an SLF4J key-value pair or in the MDC, never reaches a log (NFR-19,
 * NFR-156, ADR-164). {@code META-INF/spring.factories} registers it for the console
 * and the file alike, so no customizer setting can replace it. Configuration can still go around it:
 * a console set back to Spring's text pattern, or a {@code logging.config} of one's own, writes no
 * JSON for it to see (ADR-165). It also writes a NaN or an infinity as text: Spring writes a number
 * by its {@code toString()}, and JSON has neither.
 *
 * <p>It is a backstop, not the rule. It matches a member's name ignoring case, {@code _} and {@code
 * -}, so {@code phone_number} and {@code PhoneNumber} are both caught. ECS nests a dotted key, so
 * each of its parts is a member of its own; a flat format such as Logstash or GELF writes it as one
 * member, masked when any part is personal, as ECS masks the object under that part. So {@code
 * customer.phone} and {@code phone.number} are caught in every format. A name is masked when it is
 * on the list, or when it ends in a stem, so
 * {@code ipAddress} and {@code sessionToken} are caught too; {@code name} is no stem, so {@code
 * solverName} and {@code hostname} stay. It can't read a message's text or an exception's message,
 * so no personal value goes into either. A list or an object under a masked name is replaced whole.
 */
final class LogScrubber implements StructuredLoggingJsonMembersCustomizer<Object> {

    /** What a masked value reads, as a {@code PersonalData} value's own {@code toString()} does. */
    static final String MASK = "[redacted]";

    // The kinds of value NFR-19 names, the core's PersonalData types hold and the contracts' fields
    // carry. A new personal field adds its name here (core's CLAUDE.md), even where a stem
    // already catches it: LogScrubberInventoryTest checks the list against the data inventory name
    // by name (ADR-181).
    // Bare reason, detail and subject stay off it: error handlers and adapters log under them, and
    // what they put there holds no personal value.
    // So do the generic words the code also gives a personal value, such as at, from, to, text,
    // point, number and next: masking them would hide every key so named, so the rule that no
    // personal value goes into a log covers them alone (ADR-165).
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
                    "recipients",
                    "names",
                    "newName",
                    "otherName",
                    // Contact
                    "phone",
                    "phoneNumber",
                    "mobile",
                    "recipientPhone",
                    "customerPhone",
                    "dispatchPhone",
                    "newPhone",
                    "email",
                    "emailAddress",
                    "newEmail",
                    "emailSetBy",
                    "emailSetAt",
                    "emailSetByAnother",
                    "requestedBy",
                    "driverContact",
                    "customerContact",
                    "orderRecipient",
                    "contact",
                    "contacts",
                    "newContact",
                    // Places
                    "address",
                    "addressLine",
                    "normalizedAddress",
                    "addressNorm",
                    "matchQuality",
                    "locationKind",
                    "addressFlags",
                    "newAddress",
                    "street",
                    "houseNumber",
                    "apartment",
                    "floor",
                    "entranceCode",
                    "accessDetails",
                    "access",
                    "location",
                    "locations",
                    "coordinates",
                    "latitude",
                    "longitude",
                    "lat",
                    "lng",
                    "lon",
                    "geoPoint",
                    "position",
                    "positions",
                    "positionFix",
                    "lastPositions",
                    "fixes",
                    "contactTimes",
                    "locationPoint",
                    "newLocation",
                    "waypoints",
                    // Credentials
                    "password",
                    "newPassword",
                    "passwordHash",
                    "token",
                    "accessToken",
                    "refreshToken",
                    "pushToken",
                    "linkToken",
                    "tokenHash",
                    "newTokenHash",
                    "newHash",
                    "phoneHash",
                    "secret",
                    "apiKey",
                    "authorization",
                    "cookie",
                    // Free text and proofs
                    "note",
                    "driverNote",
                    "proofNote",
                    "proofFile",
                    "comment",
                    "comments",
                    "commentDue",
                    "failureReason",
                    "correctionReason",
                    "failureText",
                    "replyText",
                    "messageText",
                    "reply",
                    "externalReference",
                    "cellTexts",
                    "signature",
                    "signatures",
                    "photo",
                    "photos")
            .map(LogScrubber::normalized)
            .collect(Collectors.toUnmodifiableSet());

    // A name ending in one of these is masked whatever comes before it: a new field such as
    // backupPhone is caught before anyone adds it to the list. Name is not one, since solverName and
    // hostname hold no person's name.
    private static final List<String> STEMS = List.of(
            "phone",
            "phones",
            "email",
            "emails",
            "address",
            "addresses",
            "password",
            "passwords",
            "token",
            "tokens",
            "secret",
            "secrets",
            "note",
            "notes");

    // The ECS formatter's own members whose name is on the list. Only these exact nested paths are
    // spared: sparing the formatter's whole objects would let a dotted key such as error.phone
    // through, and a flat format's caller key that is literally named service.name is no nesting.
    private static final Set<String> FORMATTERS_OWN =
            Set.of("service.name", "service.node.name", "process.thread.name");

    // What separates the parts of a dotted key that a flat format writes as one member's name.
    private static final Pattern KEY_PARTS = Pattern.compile(Pattern.quote("."));

    @Override
    public void customize(JsonWriter.Members<Object> members) {
        // A lambda, not a named class: Spring checks a named ValueProcessor's type argument against
        // the member's path rather than its value, and would skip a ValueProcessor<String>.
        members.applyingValueProcessor((path, value) -> needsMasking(path) ? MASK : toJsonSafeValue(value));
    }

    private static @Nullable Object toJsonSafeValue(@Nullable Object value) {
        if (value instanceof Double number && !Double.isFinite(number)) {
            return number.toString();
        }
        if (value instanceof Float number && !Float.isFinite(number)) {
            return number.toString();
        }
        return value;
    }

    private static boolean needsMasking(MemberPath path) {
        String name = path.name();
        // An array element has no name of its own; a list under a masked name was masked whole.
        if (name == null || isWrittenByFormatter(path)) {
            return false;
        }
        // A flat format such as Logstash writes a dotted key as one member, named phone.number.
        return Arrays.stream(KEY_PARTS.split(name)).map(LogScrubber::normalized).anyMatch(LogScrubber::isPersonal);
    }

    /**
     * Whether a field's name is on the list itself, not only caught by a stem. The data inventory's
     * test holds every personal field to this (ADR-181).
     *
     * @param fieldName a field's name, in any case and with or without {@code _} and {@code -}
     * @return true when the list holds the name
     */
    static boolean isListed(String fieldName) {
        return NAMES.contains(normalized(fieldName));
    }

    private static boolean isPersonal(String name) {
        return NAMES.contains(name) || STEMS.stream().anyMatch(name::endsWith);
    }

    private static boolean isWrittenByFormatter(MemberPath path) {
        // A top-level member's parent is the root, the one path with no parent of its own.
        MemberPath parent = path.parent();
        boolean nested = parent != null && parent.parent() != null;
        return nested && FORMATTERS_OWN.contains(path.toUnescapedString());
    }

    private static String normalized(String name) {
        return name.replace("_", "").replace("-", "").toLowerCase(Locale.ROOT);
    }
}
