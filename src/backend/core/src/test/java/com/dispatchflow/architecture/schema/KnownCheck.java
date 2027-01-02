package com.dispatchflow.architecture.schema;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One {@code *_known} CHECK, read back from PostgreSQL's own print of it: the values it allows in
 * each column it names. A migration writes {@code status IN ('OPEN', 'CLOSED')}, and {@code
 * pg_get_constraintdef} prints it as {@code CHECK ((status = ANY (ARRAY['OPEN'::text,
 * 'CLOSED'::text])))}, a single value as {@code (status = 'OPEN'::text)}, and several columns joined
 * by {@code AND}. A CHECK added {@code NOT VALID}, which a large table takes before a later migration
 * validates it (ADR-180), still refuses every new write, so it is read the same way.
 *
 * <p>Any other shape is refused rather than read in part, so a CHECK that also allows something
 * else, such as an {@code OR}, never passes for a list it isn't.
 *
 * @param name the constraint's name
 * @param table the schema-qualified table it is on
 * @param allowedValues the values allowed in each column it names
 */
record KnownCheck(String name, String table, Map<String, Set<String>> allowedValues) {

    /** A column compared with a list of text values, or with one. */
    private static final Pattern COLUMN_ALLOWS =
            Pattern.compile("\"?([a-z_][a-z0-9_]*)\"? = (?:ANY \\(ARRAY\\[([^\\]]*)\\]\\)|('(?:[^']|'')*'::text))");

    /** One text value as PostgreSQL prints it, a quote inside it doubled. */
    private static final Pattern TEXT_VALUE = Pattern.compile("'((?:[^']|'')*)'::text");

    /** What may stand between the comparisons: brackets and {@code AND}. */
    private static final Pattern BETWEEN_COMPARISONS = Pattern.compile("[()\\s]+|AND");

    /** What may stand between a list's values. */
    private static final Pattern BETWEEN_VALUES = Pattern.compile("[,\\s]+");

    private static final String PREFIX = "CHECK (";
    private static final String SUFFIX = ")";
    private static final String NOT_VALID = " NOT VALID";
    private static final String CONJUNCTION = "AND";

    /** The shape this reads, named when a CHECK has another. */
    private static final String EXPECTED_SHAPE = "a *_known CHECK lists each text column's allowed values,"
            + " as col IN ('A', 'B'), one column or several joined by AND";

    /**
     * Holds a CHECK that names at least one column and allows at least one value in each.
     *
     * @throws IllegalArgumentException when it names no column, or a column with no value
     */
    KnownCheck {
        if (allowedValues.isEmpty() || allowedValues.values().stream().anyMatch(Set::isEmpty)) {
            throw new IllegalArgumentException(
                    name + " on " + table + " allows no value in some column: " + allowedValues);
        }
        allowedValues = allowedValues.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
    }

    /**
     * Reads a CHECK from PostgreSQL's print of it.
     *
     * @param name the constraint's name
     * @param table the schema-qualified table it is on
     * @param definition what {@code pg_get_constraintdef} prints for it
     * @return the values it allows in each column
     * @throws IllegalArgumentException when the definition has any other shape, names a column twice
     *     or names none
     */
    static KnownCheck parse(String name, String table, String definition) {
        String check = definition.endsWith(NOT_VALID)
                ? definition.substring(0, definition.length() - NOT_VALID.length())
                : definition;
        if (!check.startsWith(PREFIX) || !check.endsWith(SUFFIX)) {
            throw notAKnownCheckError(name, table, definition);
        }
        String body = check.substring(PREFIX.length(), check.length() - SUFFIX.length());
        Map<String, Set<String>> allowed = new LinkedHashMap<>();
        Matcher comparison = COLUMN_ALLOWS.matcher(body);
        StringBuilder between = new StringBuilder();
        int end = 0;
        while (comparison.find()) {
            between.append(body, end, comparison.start()).append(' ');
            end = comparison.end();
            String list = comparison.group(2) != null ? comparison.group(2) : comparison.group(3);
            if (allowed.put(comparison.group(1), parseValues(list, name, table, definition)) != null) {
                throw notAKnownCheckError(name, table, definition);
            }
        }
        between.append(body, end, body.length());
        String conjunctions = BETWEEN_COMPARISONS
                .matcher(between)
                .replaceAll(match -> match.group().equals(CONJUNCTION) ? CONJUNCTION : "");
        if (allowed.isEmpty() || !conjunctions.equals(CONJUNCTION.repeat(allowed.size() - 1))) {
            throw notAKnownCheckError(name, table, definition);
        }
        return new KnownCheck(name, table, allowed);
    }

    private static Set<String> parseValues(String list, String name, String table, String definition) {
        Set<String> values = new LinkedHashSet<>();
        Matcher value = TEXT_VALUE.matcher(list);
        StringBuilder between = new StringBuilder();
        int end = 0;
        while (value.find()) {
            between.append(list, end, value.start());
            end = value.end();
            values.add(value.group(1).replace("''", "'"));
        }
        between.append(list, end, list.length());
        if (values.isEmpty() || !BETWEEN_VALUES.matcher(between).replaceAll("").isEmpty()) {
            throw notAKnownCheckError(name, table, definition);
        }
        return values;
    }

    private static IllegalArgumentException notAKnownCheckError(String name, String table, String definition) {
        return new IllegalArgumentException(
                name + " on " + table + " is not a shape this test reads (" + EXPECTED_SHAPE + "): " + definition);
    }
}
