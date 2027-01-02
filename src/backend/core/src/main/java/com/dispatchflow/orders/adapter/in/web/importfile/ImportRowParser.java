package com.dispatchflow.orders.adapter.in.web.importfile;

import static com.dispatchflow.orders.domain.ImportColumn.ADDRESS;
import static com.dispatchflow.orders.domain.ImportColumn.APARTMENT;
import static com.dispatchflow.orders.domain.ImportColumn.CUSTOMER_NAME;
import static com.dispatchflow.orders.domain.ImportColumn.DATE;
import static com.dispatchflow.orders.domain.ImportColumn.DELIVERY_NOTE;
import static com.dispatchflow.orders.domain.ImportColumn.ENTRANCE_CODE;
import static com.dispatchflow.orders.domain.ImportColumn.FLOOR;
import static com.dispatchflow.orders.domain.ImportColumn.LEAVE_AT_DOOR;
import static com.dispatchflow.orders.domain.ImportColumn.PHONE;
import static com.dispatchflow.orders.domain.ImportColumn.PRIORITY;
import static com.dispatchflow.orders.domain.ImportColumn.RECIPIENT_NAME;
import static com.dispatchflow.orders.domain.ImportColumn.RECIPIENT_PHONE;
import static com.dispatchflow.orders.domain.ImportColumn.SERVICE_MIN;
import static com.dispatchflow.orders.domain.ImportColumn.VOLUME_L;
import static com.dispatchflow.orders.domain.ImportColumn.WEIGHT_KG;
import static com.dispatchflow.orders.domain.ImportColumn.WINDOW_END;
import static com.dispatchflow.orders.domain.ImportColumn.WINDOW_START;

import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.Apartment;
import com.dispatchflow.orders.domain.CellTexts;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.EntranceCode;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.FieldRefusal;
import com.dispatchflow.orders.domain.Floor;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.FieldMissing;
import com.dispatchflow.orders.domain.OrdersError.FieldRefused;
import com.dispatchflow.orders.domain.OrdersError.FieldUnreadable;
import com.dispatchflow.orders.domain.OrdersError.RowWidthMismatch;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Turns one {@link RawRow} the file reader read into an {@link ImportRow} (FR-203, FR-205, ADR-086):
 * each field goes through its domain factory, and every field's refusal is kept with its column
 * instead of stopping at the first. A row with no error becomes {@link ImportRow.Parsed} with an
 * {@link ImportLine}; any error makes it {@link ImportRow.Unreadable}, with every error in column
 * order and its cells' text to show (FR-420, ADR-228). The batch then adds the rules that need the
 * customers, the dates and the other rows.
 *
 * <p>A row whose cells don't line up with the header is not parsed at all: it is {@code Unreadable}
 * with one {@code RowWidthMismatch} and no cell text (ADR-172 decision 11).
 *
 * <p>A blank required field is a {@link FieldMissing}; text that is not the number, date, time or
 * yes-or-no it needs is a {@link FieldUnreadable}; a value its own rule refuses is a {@link
 * FieldRefused} naming the column and the {@link FieldRefusal}, so no error carries a cell's text
 * (ADR-043, ADR-106).
 */
public class ImportRowParser {

    /** Table A.1's date format, {@code 10/11/2026} (NFR-68), parsed strictly so no day rolls over. */
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /** Table A.1's time format, {@code 08:00}, parsed strictly so {@code 24:00} is not read as midnight. */
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("H:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static final BigDecimal SECONDS_IN_A_MINUTE = BigDecimal.valueOf(60);

    /**
     * The most characters a weight, volume or service-time cell may hold. {@code new
     * BigDecimal(String)} is quadratic in the length, so a multi-megabyte cell would hold a core
     * for minutes; a value longer than this is refused as unreadable before parsing.
     * {@code Quantities} bounds a parsed number's decimals for the same reason (ADR-061, ADR-106).
     * It sits well above the longest weight, volume or service time anyone types.
     */
    private static final int MAX_NUMBER_LENGTH = 128;

    /** How a field's value is built from its text; it may throw a {@link RuleViolation} or a parse error. */
    @FunctionalInterface
    private interface Factory<T> {
        T build(String text);
    }

    /**
     * Parses the row.
     *
     * @param row the row the file reader read
     * @return the parsed row; or the unreadable row with every field's refusal in column order, or
     *     with the one refusal of a row whose cells don't line up with the header
     */
    public ImportRow parse(RawRow row) {
        // A row whose cells don't line up with the header may have shifted, so parse none of them and
        // show none of them under a column: reject it by its number with one error (ADR-172 decision 11).
        if (!row.widthMatchesHeader()) {
            return new ImportRow.Unreadable(
                    row.number(), List.of(new RowWidthMismatch(row.cellCount(), row.headerWidth())));
        }
        List<DomainError> errors = new ArrayList<>();

        Optional<ContactName> name = parseOptional(row, CUSTOMER_NAME, errors, ContactName::of);
        Optional<Address> address = parseRequired(row, ADDRESS, errors, Address::of);
        Optional<PhoneNumber> phone = parseOptional(row, PHONE, errors, PhoneNumber::parse);
        Optional<DeliveryDate> date =
                parseRequired(row, DATE, errors, text -> DeliveryDate.of(LocalDate.parse(text, DATE_FORMAT)));
        Optional<TimeWindow> window = parseWindow(row, date, errors);
        Optional<Weight> weight = parseRequired(row, WEIGHT_KG, errors, text -> Weight.kilograms(parseDecimal(text)));
        Optional<Volume> volume = parseRequired(row, VOLUME_L, errors, text -> Volume.litres(parseDecimal(text)));
        Optional<ServiceTime> serviceTime = parseOptional(row, SERVICE_MIN, errors, ImportRowParser::parseServiceTime);
        Priority priority = parsePriorityOrDefault(row, errors);
        boolean leaveAtDoor = parseLeaveAtDoor(row, errors);
        Optional<ExternalReference> reference =
                parseOptionalFreeText(row, ImportColumn.REFERENCE, errors, ExternalReference::of);
        Optional<DriverNote> note = parseOptionalFreeText(row, DELIVERY_NOTE, errors, DriverNote::of);
        AccessDetails access = parseAccessDetails(row, errors);
        Recipient recipient = new Recipient(
                parseOptional(row, RECIPIENT_NAME, errors, ContactName::of),
                parseOptional(row, RECIPIENT_PHONE, errors, PhoneNumber::parse));

        if (!errors.isEmpty()) {
            return new ImportRow.Unreadable(row.number(), errors, new CellTexts(row.values()));
        }
        OrderDetails details = new OrderDetails(
                window,
                weight.orElseThrow(),
                volume.orElseThrow(),
                serviceTime,
                priority,
                leaveAtDoor,
                reference,
                recipient,
                note,
                access);
        return new ImportRow.Parsed(
                row.number(), new ImportLine(address.orElseThrow(), name, phone, date.orElseThrow(), details));
    }

    /**
     * The window from its two columns: both or neither. Each present time is parsed on its own
     * column, so no field's refusal is lost when the other is missing, and each is put on the date
     * on its own column, so a skipped-hour time is refused on the column it is in, not both on the
     * start (ADR-088). A window that doesn't end after it starts is refused on the start's column.
     */
    private static Optional<TimeWindow> parseWindow(RawRow row, Optional<DeliveryDate> date, List<DomainError> errors) {
        String startText = cellText(row, WINDOW_START);
        String endText = cellText(row, WINDOW_END);
        boolean hasStart = !startText.isBlank();
        boolean hasEnd = !endText.isBlank();
        if (!hasStart && !hasEnd) {
            return Optional.empty();
        }
        Optional<LocalTime> start = hasStart ? parseTime(WINDOW_START, startText, errors) : Optional.empty();
        Optional<LocalTime> end = hasEnd ? parseTime(WINDOW_END, endText, errors) : Optional.empty();
        if (!hasStart) {
            errors.add(new FieldMissing(WINDOW_START));
        }
        if (!hasEnd) {
            errors.add(new FieldMissing(WINDOW_END));
        }
        if (start.isEmpty() || end.isEmpty() || date.isEmpty()) {
            return Optional.empty();
        }
        DeliveryDate onDate = date.orElseThrow();
        Optional<IsraelDateTime> startAt = toIsraelDateTime(WINDOW_START, onDate, start.orElseThrow(), errors);
        Optional<IsraelDateTime> endAt = toIsraelDateTime(WINDOW_END, onDate, end.orElseThrow(), errors);
        if (startAt.isEmpty() || endAt.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new TimeWindow(startAt.orElseThrow(), endAt.orElseThrow()));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(WINDOW_START, FieldRefusal.of(refusal.error())));
            return Optional.empty();
        }
    }

    private static Optional<LocalTime> parseTime(ImportColumn column, String text, List<DomainError> errors) {
        try {
            return Optional.of(LocalTime.parse(text, TIME_FORMAT));
        } catch (DateTimeParseException unreadable) {
            errors.add(new FieldUnreadable(column));
            return Optional.empty();
        }
    }

    /** Puts a wall-clock time on the date, keeping a skipped-hour refusal on the time's own column. */
    private static Optional<IsraelDateTime> toIsraelDateTime(
            ImportColumn column, DeliveryDate date, LocalTime time, List<DomainError> errors) {
        try {
            return Optional.of(IsraelDateTime.of(date, time));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(column, FieldRefusal.of(refusal.error())));
            return Optional.empty();
        }
    }

    /** The priority, three for a blank (BR-53). */
    private static Priority parsePriorityOrDefault(RawRow row, List<DomainError> errors) {
        String text = cellText(row, PRIORITY);
        if (text.isBlank()) {
            return Priority.byDefault();
        }
        return buildOrAddError(PRIORITY, text, errors, parsed -> Priority.of(Integer.parseInt(parsed)))
                .orElse(Priority.byDefault());
    }

    private static ServiceTime parseServiceTime(String minutes) {
        return ServiceTime.ofSeconds(
                parseDecimal(minutes).multiply(SECONDS_IN_A_MINUTE).longValueExact());
    }

    /**
     * A decimal from a number cell, refusing one longer than {@link #MAX_NUMBER_LENGTH} before
     * {@code new BigDecimal} spends quadratic time on it. The refusal is a {@link
     * NumberFormatException}, which {@link #buildOrAddError} keeps as a {@link FieldUnreadable};
     * its message holds only a length.
     */
    private static BigDecimal parseDecimal(String text) {
        if (text.length() > MAX_NUMBER_LENGTH) {
            throw new NumberFormatException("number cell of " + text.length() + " characters is too long");
        }
        return new BigDecimal(text);
    }

    /** The access details, each part built on its own column so a refusal names that column. */
    private static AccessDetails parseAccessDetails(RawRow row, List<DomainError> errors) {
        Optional<Floor> floor = parseOptionalFreeText(row, FLOOR, errors, Floor::of);
        Optional<Apartment> apartment = parseOptionalFreeText(row, APARTMENT, errors, Apartment::of);
        Optional<EntranceCode> entranceCode = parseOptionalFreeText(row, ENTRANCE_CODE, errors, EntranceCode::of);
        return new AccessDetails(floor, apartment, entranceCode);
    }

    /** Table A.1's leave-at-door values (FR-364): yes or no in either language. */
    private static final Set<String> DOOR_YES = Set.of("yes", "כן");

    private static final Set<String> DOOR_NO = Set.of("no", "לא");

    /**
     * Whether the order is left at the door (FR-364): {@code yes}/{@code כן} is true, {@code
     * no}/{@code לא} and a blank are false, and any other text is a {@link FieldUnreadable} rather
     * than a silent false (FR-203).
     */
    private static boolean parseLeaveAtDoor(RawRow row, List<DomainError> errors) {
        String text = cellText(row, LEAVE_AT_DOOR).toLowerCase(Locale.ROOT);
        if (text.isBlank() || DOOR_NO.contains(text)) {
            return false;
        }
        if (DOOR_YES.contains(text)) {
            return true;
        }
        errors.add(new FieldUnreadable(LEAVE_AT_DOOR));
        return false;
    }

    /** A required field: blank is {@link FieldMissing}, otherwise built with its factory. */
    private static <T> Optional<T> parseRequired(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<T> factory) {
        String text = cellText(row, column);
        if (text.isBlank()) {
            errors.add(new FieldMissing(column));
            return Optional.empty();
        }
        return buildOrAddError(column, text, errors, factory);
    }

    /** An optional field whose factory refuses a blank: blank is absent, otherwise built. */
    private static <T> Optional<T> parseOptional(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<T> factory) {
        String text = cellText(row, column);
        if (text.isBlank()) {
            return Optional.empty();
        }
        return buildOrAddError(column, text, errors, factory);
    }

    /** An optional field whose factory already answers empty for a blank, such as {@code DriverNote.of}. */
    private static <T> Optional<T> parseOptionalFreeText(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<Optional<T>> factory) {
        try {
            return factory.build(cellText(row, column));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(column, FieldRefusal.of(refusal.error())));
            return Optional.empty();
        }
    }

    /** Builds a non-blank value, keeping a rule's refusal or an unreadable number, date or time. */
    private static <T> Optional<T> buildOrAddError(
            ImportColumn column, String text, List<DomainError> errors, Factory<T> factory) {
        try {
            return Optional.of(factory.build(text));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(column, FieldRefusal.of(refusal.error())));
        } catch (NumberFormatException | DateTimeParseException | ArithmeticException unreadable) {
            errors.add(new FieldUnreadable(column));
        }
        return Optional.empty();
    }

    /** A column's text, trimmed of the spaces {@code CSVFormat.DEFAULT} keeps, or empty when absent. */
    private static String cellText(RawRow row, ImportColumn column) {
        return row.value(column).map(String::strip).orElse("");
    }
}
