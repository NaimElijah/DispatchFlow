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

/**
 * Turns one {@link RawRow} the file reader read into an {@link ImportRow} (FR-203, FR-205, ADR-086):
 * each field goes through its domain factory, and every field's refusal is kept with its column
 * instead of stopping at the first. A row with no error becomes {@link ImportRow.Parsed} with an
 * {@link ImportLine}; any error makes it {@link ImportRow.Unreadable}, with every error in column
 * order. The batch then adds the rules that need the customers, the dates and the other rows.
 *
 * <p>A blank required field is a {@link FieldMissing}; text that is not the number, date or time it
 * needs is a {@link FieldUnreadable}; a value its own rule refuses is a {@link FieldRefused} naming
 * the column and the {@link FieldRefusal}, so no error carries a cell's text (ADR-043, ADR-106).
 */
public class ImportRowParser {

    /** Table A.1's date format, {@code 10/11/2026} (NFR-68), parsed strictly so no day rolls over. */
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /** Table A.1's time format, {@code 08:00}. */
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm", Locale.ROOT);

    private static final BigDecimal SECONDS_IN_A_MINUTE = BigDecimal.valueOf(60);

    /** How a field's value is built from its text; it may throw a {@link RuleViolation} or a parse error. */
    @FunctionalInterface
    private interface Factory<T> {
        T build(String text);
    }

    /**
     * Parses the row.
     *
     * @param row the row the file reader read
     * @return the parsed row, or the row with every field's refusal in column order
     */
    public ImportRow parse(RawRow row) {
        // A row whose cells don't line up with the header may have shifted, so parse none of them:
        // reject it by its number with one error (ADR-172 decision 11).
        if (!row.widthMatchesHeader()) {
            return new ImportRow.Unreadable(
                    row.number(), List.of(new RowWidthMismatch(row.cells(), row.headerWidth())));
        }
        List<DomainError> errors = new ArrayList<>();

        Optional<ContactName> name = optional(row, CUSTOMER_NAME, errors, ContactName::of);
        Optional<Address> address = required(row, ADDRESS, errors, Address::of);
        Optional<PhoneNumber> phone = optional(row, PHONE, errors, PhoneNumber::parse);
        Optional<DeliveryDate> date =
                required(row, DATE, errors, text -> DeliveryDate.of(LocalDate.parse(text, DATE_FORMAT)));
        Optional<TimeWindow> window = window(row, date, errors);
        Optional<Weight> weight = required(row, WEIGHT_KG, errors, text -> Weight.kilograms(new BigDecimal(text)));
        Optional<Volume> volume = required(row, VOLUME_L, errors, text -> Volume.litres(new BigDecimal(text)));
        Optional<ServiceTime> serviceTime = optional(row, SERVICE_MIN, errors, ImportRowParser::serviceTimeOf);
        Priority priority = priority(row, errors);
        boolean leaveAtDoor = isYes(cell(row, LEAVE_AT_DOOR));
        Optional<ExternalReference> reference =
                optionalValue(row, ImportColumn.REFERENCE, errors, ExternalReference::of);
        Optional<DriverNote> note = optionalValue(row, DELIVERY_NOTE, errors, DriverNote::of);
        AccessDetails access = access(row, errors);
        Recipient recipient = new Recipient(
                optional(row, RECIPIENT_NAME, errors, ContactName::of),
                optional(row, RECIPIENT_PHONE, errors, PhoneNumber::parse));

        if (!errors.isEmpty()) {
            return new ImportRow.Unreadable(row.number(), errors);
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

    /** The window from its two columns: both or neither, and refused only once its times and date are read. */
    private static Optional<TimeWindow> window(RawRow row, Optional<DeliveryDate> date, List<DomainError> errors) {
        String startText = cell(row, WINDOW_START);
        String endText = cell(row, WINDOW_END);
        boolean hasStart = !startText.isBlank();
        boolean hasEnd = !endText.isBlank();
        if (!hasStart && !hasEnd) {
            return Optional.empty();
        }
        if (!hasEnd) {
            errors.add(new FieldMissing(WINDOW_END));
            return Optional.empty();
        }
        if (!hasStart) {
            errors.add(new FieldMissing(WINDOW_START));
            return Optional.empty();
        }
        Optional<LocalTime> start = time(WINDOW_START, startText, errors);
        Optional<LocalTime> end = time(WINDOW_END, endText, errors);
        if (start.isEmpty() || end.isEmpty() || date.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(TimeWindow.on(date.orElseThrow(), start.orElseThrow(), end.orElseThrow()));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(WINDOW_START, FieldRefusal.of(refusal.error())));
            return Optional.empty();
        }
    }

    private static Optional<LocalTime> time(ImportColumn column, String text, List<DomainError> errors) {
        try {
            return Optional.of(LocalTime.parse(text, TIME_FORMAT));
        } catch (DateTimeParseException unreadable) {
            errors.add(new FieldUnreadable(column));
            return Optional.empty();
        }
    }

    /** The priority, three for a blank (BR-53). */
    private static Priority priority(RawRow row, List<DomainError> errors) {
        String text = cell(row, PRIORITY);
        if (text.isBlank()) {
            return Priority.byDefault();
        }
        return build(PRIORITY, text, errors, parsed -> Priority.of(Integer.parseInt(parsed)))
                .orElse(Priority.byDefault());
    }

    private static ServiceTime serviceTimeOf(String minutes) {
        return ServiceTime.ofSeconds(
                new BigDecimal(minutes).multiply(SECONDS_IN_A_MINUTE).longValueExact());
    }

    /** The access details, each part built on its own column so a refusal names that column. */
    private static AccessDetails access(RawRow row, List<DomainError> errors) {
        Optional<Floor> floor = optionalValue(row, FLOOR, errors, Floor::of);
        Optional<Apartment> apartment = optionalValue(row, APARTMENT, errors, Apartment::of);
        Optional<EntranceCode> entranceCode = optionalValue(row, ENTRANCE_CODE, errors, EntranceCode::of);
        return new AccessDetails(floor, apartment, entranceCode);
    }

    private static boolean isYes(String text) {
        String yesNo = text.strip();
        return yesNo.equalsIgnoreCase("yes") || yesNo.equals("כן");
    }

    /** A required field: blank is {@link FieldMissing}, otherwise built with its factory. */
    private static <T> Optional<T> required(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<T> factory) {
        String text = cell(row, column);
        if (text.isBlank()) {
            errors.add(new FieldMissing(column));
            return Optional.empty();
        }
        return build(column, text, errors, factory);
    }

    /** An optional field whose factory refuses a blank: blank is absent, otherwise built. */
    private static <T> Optional<T> optional(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<T> factory) {
        String text = cell(row, column);
        if (text.isBlank()) {
            return Optional.empty();
        }
        return build(column, text, errors, factory);
    }

    /** An optional field whose factory already answers empty for a blank, such as {@code DriverNote.of}. */
    private static <T> Optional<T> optionalValue(
            RawRow row, ImportColumn column, List<DomainError> errors, Factory<Optional<T>> factory) {
        try {
            return factory.build(cell(row, column));
        } catch (RuleViolation refusal) {
            errors.add(new FieldRefused(column, FieldRefusal.of(refusal.error())));
            return Optional.empty();
        }
    }

    /** Builds a non-blank value, keeping a rule's refusal or an unreadable number, date or time. */
    private static <T> Optional<T> build(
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

    private static String cell(RawRow row, ImportColumn column) {
        return row.value(column).orElse("");
    }
}
