package com.dispatchflow.architecture.schema;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The personal columns the data inventory lists, read from {@code docs/operations/data-inventory.md}
 * (NFR-72, ADR-181). The file is for people first, so this reads only its tables of personal
 * columns, each under the header {@value #HEADER}, and refuses a row it can't read rather than skip
 * it. It is public because the log scrubber's test in {@code web} reads the same list.
 */
public final class DataInventory {

    /** The header of each table of personal columns, one table for each module that has them. */
    public static final String HEADER = "| Column | Field | Kind of data | Why kept | Kept until | Who can read |";

    /**
     * How a table of personal columns starts, in lower case with its spaces and quote marks left
     * out, so one under a changed, padded, indented or quoted header is refused, not skipped.
     */
    private static final String HEADER_START = "|column|field|";

    /** White space, and the {@code >} that quotes a line, left out of a line to read how it starts. */
    private static final Pattern WHITE_SPACE_AND_QUOTE_MARKS = Pattern.compile("[\\s>]+");

    /** What may come before a table's first bar: indentation, and the {@code >} of a quote. */
    private static final Pattern BEFORE_A_TABLE = Pattern.compile("^[\\s>]*");

    private static final Path INVENTORY = Path.of("docs", "operations", "data-inventory.md");

    private static final int CELLS = 6;

    /** The line under a header, one {@code ---} cell per column. */
    private static final Pattern SEPARATOR = Pattern.compile("\\|(?:\\s*:?-{3,}:?\\s*\\|){" + CELLS + "}");

    /** A column cell: one schema-qualified column, in code quotes. */
    private static final Pattern COLUMN = Pattern.compile("`([a-z_]+\\.[a-z_]+\\.[a-z0-9_]+)`");

    /** A field cell: the entity's simple name, then each attribute down to the column, in code quotes. */
    private static final Pattern FIELD = Pattern.compile("`([A-Z][A-Za-z0-9]*(?:\\.[a-z][A-Za-z0-9]*)+)`");

    private DataInventory() {}

    /**
     * One personal column the inventory lists.
     *
     * @param column the schema-qualified column, such as {@code orders.customer.phone}
     * @param field the path of the attribute that maps it, such as {@code Customer.phone}
     */
    public record PersonalColumnEntry(String column, String field) {

        /**
         * The name of the field that holds the column's value: the field path's last part.
         *
         * @return the field's own name, such as {@code phone}
         */
        public String fieldName() {
            return field.substring(field.lastIndexOf('.') + 1);
        }
    }

    /**
     * Reads the inventory's personal columns from the repository's copy of the file.
     *
     * @return each listed column, in the file's order
     * @throws IllegalStateException when neither the working folder nor one above it holds the
     *     file, or {@link #parse} refuses its lines
     * @throws UncheckedIOException when the file is found but can't be read
     */
    public static List<PersonalColumnEntry> readPersonalColumns() {
        try {
            return parse(Files.readAllLines(findInventory(), StandardCharsets.UTF_8));
        } catch (IOException cannotRead) {
            throw new UncheckedIOException("data-inventory.md can't be read", cannotRead);
        }
    }

    /**
     * Reads the personal columns from the inventory's lines.
     *
     * @param lines the file's lines
     * @return each listed column, in the order the lines list them
     * @throws IllegalStateException when the lines hold no table of personal columns; a table under
     *     a header other than {@link #HEADER}, padded, indented or quoted, or without its separator; a
     *     row indented inside a table, or a column's row outside one; a row with another number of
     *     cells, whose first two don't read as a column and its field, or with an empty cell; or a
     *     column twice
     */
    static List<PersonalColumnEntry> parse(List<String> lines) {
        for (int line = 0; line < lines.size(); line++) {
            if (normalizeLine(lines.get(line)).startsWith(HEADER_START)
                    && !lines.get(line).equals(HEADER)) {
                throw new IllegalStateException("data-inventory.md line " + (line + 1)
                        + " starts a table of personal columns under another header than " + HEADER
                        + ", or indents or quotes it");
            }
        }
        List<PersonalColumnEntry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<Integer> rowsRead = new HashSet<>();
        for (int header = lines.indexOf(HEADER); header >= 0; header = indexOfHeader(lines, header + 1)) {
            requireSeparator(lines, header);
            int row = header + 2;
            for (; row < lines.size() && lines.get(row).startsWith("|"); row++) {
                PersonalColumnEntry entry = parseRow(lines.get(row), row + 1);
                if (!seen.add(entry.column())) {
                    throw new IllegalStateException("data-inventory.md lists " + entry.column()
                            + " twice, the second time on line " + (row + 1));
                }
                entries.add(entry);
                rowsRead.add(row);
            }
            // The first line that doesn't start with a bar ends the table; an indented row would end
            // it early, and every row after it would go unread.
            if (row < lines.size() && lines.get(row).strip().startsWith("|")) {
                throw unreadableRowError(lines.get(row), row + 1, "it is indented inside a table");
            }
        }
        // A column's row cut off from its table, by a blank line or text, would go unread too.
        for (int line = 0; line < lines.size(); line++) {
            if (listsAColumn(lines.get(line)) && !rowsRead.contains(line)) {
                throw unreadableRowError(
                        lines.get(line), line + 1, "it lists a column outside a table of personal columns");
            }
        }
        if (entries.isEmpty()) {
            throw new IllegalStateException("data-inventory.md has no table of personal columns under " + HEADER);
        }
        return List.copyOf(entries);
    }

    /** A line in lower case, with its white space and quote marks left out. */
    private static String normalizeLine(String line) {
        return WHITE_SPACE_AND_QUOTE_MARKS.matcher(line).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** Whether a line is a table row whose first cell is a schema-qualified column, indented or not. */
    private static boolean listsAColumn(String line) {
        String row = BEFORE_A_TABLE.matcher(line).replaceFirst("");
        String[] cells = row.split("\\|", -1);
        return row.startsWith("|")
                && cells.length > 1
                && COLUMN.matcher(cells[1].strip()).matches();
    }

    /**
     * Refuses a header with no {@code |---|} line under it: rows are read from two lines below the
     * header, so a row in the separator's place would be lost.
     */
    private static void requireSeparator(List<String> lines, int header) {
        if (header + 1 >= lines.size()
                || !SEPARATOR.matcher(lines.get(header + 1).strip()).matches()) {
            throw new IllegalStateException("data-inventory.md line " + (header + 2)
                    + " is not the separator under the header on line " + (header + 1));
        }
    }

    private static int indexOfHeader(List<String> lines, int from) {
        int found = lines.subList(from, lines.size()).indexOf(HEADER);
        return found < 0 ? -1 : from + found;
    }

    private static PersonalColumnEntry parseRow(String line, int lineNumber) {
        String[] cells = line.strip().split("\\|", -1);
        // A row "| a | b |" splits into an empty cell before the first bar and after the last.
        if (cells.length != CELLS + 2) {
            throw unreadableRowError(line, lineNumber, "it has " + (cells.length - 2) + " cells, not " + CELLS);
        }
        Matcher column = COLUMN.matcher(cells[1].strip());
        Matcher field = FIELD.matcher(cells[2].strip());
        if (!column.matches() || !field.matches()) {
            throw unreadableRowError(
                    line, lineNumber, "its first two cells are not a column and a field in code quotes");
        }
        for (int cell = 3; cell <= CELLS; cell++) {
            if (cells[cell].isBlank()) {
                throw unreadableRowError(line, lineNumber, "cell " + cell + " is empty");
            }
        }
        return new PersonalColumnEntry(column.group(1), field.group(1));
    }

    private static IllegalStateException unreadableRowError(String line, int lineNumber, String why) {
        return new IllegalStateException("data-inventory.md line " + lineNumber
                + " is not a personal column's row, because " + why + ": " + line);
    }

    private static Path findInventory() {
        for (Path folder = Path.of("").toAbsolutePath(); folder != null; folder = folder.getParent()) {
            Path candidate = folder.resolve(INVENTORY);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException(
                "data-inventory.md is not in any folder above " + Path.of("").toAbsolutePath());
    }
}
