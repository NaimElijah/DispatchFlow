package com.dispatchflow.architecture.schema;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text values an expression compares some of its columns with, read back from PostgreSQL's own
 * print of it: a CHECK, a partial index's condition, or a default written as {@code column = default}.
 * A {@code *_known} CHECK lists an enum column's every value, and {@link KnownCheck} reads it; a CHECK
 * on the shape of a row names a few, such as {@code (reason = 'PIN_NOT_HONOURED') = (pin_target IS NOT
 * NULL)}, and a renamed constant leaves the old name behind in it (ADR-183).
 *
 * <p>PostgreSQL prints {@code IN} as {@code = ANY (ARRAY[…])}, {@code NOT IN} as {@code <> ALL
 * (ARRAY[…])}, and {@code IS NOT DISTINCT FROM} as {@code NOT (… IS DISTINCT FROM …)}. Each place a
 * column asked for appears must be a comparison with text values ({@code =}, {@code <>}, {@code IS
 * [NOT] DISTINCT FROM}, {@code = ANY} or {@code <> ALL}), or a test for null: {@code IS NULL},
 * {@code IS NOT NULL}, or an argument of {@code num_nulls} or {@code num_nonnulls}, which count the
 * nulls or non-nulls among them, as an anonymization's CHECK does for the columns it clears. Any
 * other use, such as a {@code CASE} on the column or a value written before it, is refused rather
 * than skipped, so no value a CHECK names goes unread.
 */
final class CheckedValues {

    /** A text value as PostgreSQL prints it, a quote inside it doubled. */
    private static final String TEXT_VALUE = "'(?:[^']|'')*'::text";

    /** A list of text values, the right side of {@code = ANY} and {@code <> ALL}. */
    private static final String TEXT_VALUES = "\\(ARRAY\\[" + TEXT_VALUE + "(?:, " + TEXT_VALUE + ")*\\]\\)";

    /**
     * What may follow a column's name where it appears: a comparison with one text value or a list
     * of them, or a test for null, which names no value.
     */
    private static final Pattern READABLE_USE =
            Pattern.compile("\"?\\s+(?:(?:=|<>|IS DISTINCT FROM|IS NOT DISTINCT FROM) " + "(?<one>" + TEXT_VALUE
                    + ")|(?:= ANY|<> ALL) (?<list>" + TEXT_VALUES + ")|IS (?:NOT )?NULL\\b)");

    /** One text value, its quotes and type left out. */
    private static final Pattern ONE_VALUE = Pattern.compile("'((?:[^']|'')*)'::text");

    /** A quoted text, which may hold a column's name without naming the column. */
    private static final Pattern ANY_TEXT = Pattern.compile("'(?:[^']|'')*'");

    /** A count of the nulls or non-nulls among plain arguments, naming none of their values. */
    private static final Pattern NULL_COUNT = Pattern.compile("\\bnum_(?:non)?nulls\\((?<arguments>[^()]*)\\)");

    private CheckedValues() {}

    /**
     * Reads the values an expression compares each of the given columns with.
     *
     * @param name what the expression is, named in a refusal, such as {@code CHECK
     *     plan_drop_pin_has_one_target}
     * @param table the schema-qualified table it is on
     * @param definition what PostgreSQL prints for it, through {@code pg_get_constraintdef} or {@code
     *     pg_get_expr}
     * @param columns the columns to read, by their unquoted lower-case names
     * @return each given column the expression names, with the values it compares it with, which may be
     *     none when it only tests the column for null; a column it doesn't name is left out
     * @throws IllegalArgumentException when a given column appears other than in a comparison with
     *     text values or a test for null
     */
    static Map<String, Set<String>> parse(String name, String table, String definition, Set<String> columns) {
        String outsideTexts = blankTexts(definition);
        Map<String, Set<String>> valuesByColumn = new LinkedHashMap<>();
        Matcher nullCount = NULL_COUNT.matcher(outsideTexts);
        while (nullCount.find()) {
            for (String column : columns) {
                if (columnUsePattern(column)
                        .matcher(nullCount.group("arguments"))
                        .find()) {
                    valuesByColumn.computeIfAbsent(column, unused -> new LinkedHashSet<>());
                }
            }
        }
        String outsideNullCounts = blankArgumentsOfNullCounts(outsideTexts);
        for (String column : columns) {
            Matcher use = columnUsePattern(column).matcher(outsideNullCounts);
            while (use.find()) {
                Matcher readable = READABLE_USE.matcher(definition).region(use.end(), definition.length());
                if (!readable.lookingAt()) {
                    throw new IllegalArgumentException(name + " on " + table + " uses " + column
                            + " other than in a comparison with text values or a test for null, so its"
                            + " values can't be read: " + definition);
                }
                Set<String> values = valuesByColumn.computeIfAbsent(column, unused -> new LinkedHashSet<>());
                String named = readable.group("one") != null ? readable.group("one") : readable.group("list");
                if (named != null) {
                    Matcher value = ONE_VALUE.matcher(named);
                    while (value.find()) {
                        values.add(value.group(1).replace("''", "'"));
                    }
                }
            }
        }
        return valuesByColumn;
    }

    /**
     * Returns the pattern that finds a column's name where it stands for the column, not as part of
     * a longer name or as a cast's type. A name PostgreSQL has to quote, such as {@code "order"},
     * is printed in quotes; the closing one is the first thing {@link #READABLE_USE} reads.
     */
    private static Pattern columnUsePattern(String column) {
        return Pattern.compile("(?<![\\w\":])\"?" + Pattern.quote(column) + "(?!\\w)");
    }

    /** The definition with each null count's arguments blanked, every other position left as it was. */
    private static String blankArgumentsOfNullCounts(String definition) {
        StringBuilder blanked = new StringBuilder(definition);
        Matcher nullCount = NULL_COUNT.matcher(definition);
        while (nullCount.find()) {
            for (int position = nullCount.start("arguments"); position < nullCount.end("arguments"); position++) {
                blanked.setCharAt(position, ' ');
            }
        }
        return blanked.toString();
    }

    /** The definition with every quoted text's content blanked, so a name inside one isn't a use. */
    private static String blankTexts(String definition) {
        return ANY_TEXT.matcher(definition)
                .replaceAll(text -> "'" + " ".repeat(text.group().length() - 2) + "'");
    }
}
