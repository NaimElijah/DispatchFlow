package com.dispatchflow.orders.adapter.out.persistence.converter;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.FieldRefusal;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.OrdersError.AmbiguousAddress;
import com.dispatchflow.orders.domain.OrdersError.BlankAddress;
import com.dispatchflow.orders.domain.OrdersError.BlankContactName;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.OrdersError.FieldMissing;
import com.dispatchflow.orders.domain.OrdersError.FieldRefused;
import com.dispatchflow.orders.domain.OrdersError.FieldUnreadable;
import com.dispatchflow.orders.domain.OrdersError.NewCustomerNeedsNameAndPhone;
import com.dispatchflow.orders.domain.OrdersError.NoServiceTime;
import com.dispatchflow.orders.domain.OrdersError.NonPositiveServiceTime;
import com.dispatchflow.orders.domain.OrdersError.RowRefused;
import com.dispatchflow.orders.domain.OrdersError.RowWidthMismatch;
import com.dispatchflow.orders.domain.OrdersError.ServiceTimeTooLong;
import com.dispatchflow.orders.domain.OrdersError.WindowNotOnDate;
import com.dispatchflow.orders.domain.RowErrors;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.SharedKernelError.DateOutOfRange;
import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.dispatchflow.shared.SharedKernelError.InvalidTimeWindow;
import com.dispatchflow.shared.SharedKernelError.Measure;
import com.dispatchflow.shared.SharedKernelError.NonPositiveQuantity;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.SharedKernelError.PriorityOutOfRange;
import com.dispatchflow.shared.SharedKernelError.QuantityOutOfRange;
import com.dispatchflow.shared.SharedKernelError.TextHasForbiddenCharacters;
import com.dispatchflow.shared.SharedKernelError.TextTooLong;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TextKind;
import com.dispatchflow.shared.TimeWindow;
import jakarta.persistence.Converter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.example.foreign.ForeignError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The JSON column of an import row's errors and of a rejected row's reasons (ADR-127 decision 7,
 * ADR-172): every error a preview can keep comes back as it was stored, and from the form it was
 * stored in, an error the reader would refuse is never stored, and a stored text that names a type
 * the allow-list refuses, or that isn't the converter's form, is damaged state.
 */
class RowErrorsConverterTest {

    private static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2027, 6, 16));
    private static final TimeWindow WINDOW = TimeWindow.on(DATE, LocalTime.of(10, 0), LocalTime.of(12, 0));
    private static final String TYPE_REFUSED = "a stored error names a type that is not a DomainError record";
    private static final String NOT_WELL_FORMED = "a stored error list is not well formed";

    private final RowErrorsConverter converter = new RowErrorsConverter();

    /**
     * Every error a preview can keep with a row: what {@code ImportBatch.checkRows} finds, and what
     * the row's values refuse when the reader builds them from a file's fields.
     */
    static Stream<Arguments> previewErrors() {
        return Stream.<DomainError>of(
                        new NewCustomerNeedsNameAndPhone(),
                        new AmbiguousAddress(List.of(customerId(2), customerId(1))),
                        new DateInPast(DATE),
                        new DateTooFarAhead(DATE, DeliveryDate.of(LocalDate.of(2027, 6, 15))),
                        new WindowNotOnDate(WINDOW, DATE),
                        new NonexistentLocalTime(LocalDateTime.of(2027, 3, 26, 2, 30)),
                        new NoServiceTime(),
                        new DuplicateOrderReference(DATE),
                        new DateFull(DATE, 200),
                        new TextTooLong(TextKind.ADDRESS, 200),
                        new TextHasForbiddenCharacters(TextKind.NOTE),
                        new BlankAddress(),
                        new BlankContactName(),
                        new InvalidPhoneNumber(),
                        new DateOutOfRange(LocalDate.of(10_000, 1, 1)),
                        new InvalidTimeWindow(WINDOW.end(), WINDOW.start()),
                        new NonPositiveQuantity(Measure.WEIGHT),
                        new QuantityOutOfRange(Measure.VOLUME),
                        new PriorityOutOfRange(9),
                        new NonPositiveServiceTime(0),
                        new ServiceTimeTooLong(86_401),
                        new FieldMissing(ImportColumn.ADDRESS),
                        new FieldUnreadable(ImportColumn.DATE),
                        new FieldRefused(ImportColumn.WEIGHT_KG, FieldRefusal.QUANTITY_OUT_OF_RANGE),
                        new RowWidthMismatch(3, 12))
                .map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("previewErrors")
    void GivenAnErrorAPreviewKeeps_WhenStoredAndReadBack_ThenItIsTheSameError(DomainError error) {
        String stored = converter.convertToDatabaseColumn(new RowErrors(List.of(error)));

        assertThat(converter.convertToEntityAttribute(stored)).isEqualTo(new RowErrors(List.of(error)));
    }

    /**
     * The stored form of each error in {@link #previewErrors()}, as the converter writes it today.
     * Each names its error's binary class name and components, and these texts now live in {@code
     * orders.import_row}'s {@code errors} and {@code field_errors} while a preview is open, and for
     * good in a confirmed import's {@code orders.import_rejected_row.errors} (ADR-127 decision 7,
     * ADR-172). Renaming or moving an error record, its enclosing interface or a component changes
     * the form, so a stored batch would never load again while every round trip stays green: such a
     * change needs a migration rewriting all three columns (core {@code CLAUDE.md}), and then this
     * table changes with it.
     */
    private static final Map<Class<? extends DomainError>, String> STORED_FORMS = Map.ofEntries(
            entry(
                    NewCustomerNeedsNameAndPhone.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$NewCustomerNeedsNameAndPhone\",\"value\":"
                            + "{}}]"),
            entry(
                    AmbiguousAddress.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$AmbiguousAddress\",\"value\":"
                            + "{\"customers\":[{\"value\":\"0190a5e2-6f72-6465-0000-000000000001\"},"
                            + "{\"value\":\"0190a5e2-6f72-6465-0000-000000000002\"}]}}]"),
            entry(
                    DateInPast.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateInPast\",\"value\":"
                            + "{\"date\":{\"value\":\"2027-06-16\"}}}]"),
            entry(
                    DateTooFarAhead.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateTooFarAhead\",\"value\":"
                            + "{\"date\":{\"value\":\"2027-06-16\"},\"latest\":{\"value\":\"2027-06-15\"}}}]"),
            entry(
                    WindowNotOnDate.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$WindowNotOnDate\",\"value\":"
                            + "{\"window\":{\"start\":{\"localDateTime\":\"2027-06-16T10:00:00\"},"
                            + "\"end\":{\"localDateTime\":\"2027-06-16T12:00:00\"}},\"date\":{\"value\":\"2027-06-16\"}}}]"),
            entry(
                    NonexistentLocalTime.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$NonexistentLocalTime\",\"value\":"
                            + "{\"localTime\":\"2027-03-26T02:30:00\"}}]"),
            entry(
                    NoServiceTime.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$NoServiceTime\",\"value\":{}}]"),
            entry(
                    DuplicateOrderReference.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DuplicateOrderReference\",\"value\":"
                            + "{\"date\":{\"value\":\"2027-06-16\"}}}]"),
            entry(
                    DateFull.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateFull\",\"value\":"
                            + "{\"date\":{\"value\":\"2027-06-16\"},\"limit\":200}}]"),
            entry(
                    TextTooLong.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$TextTooLong\",\"value\":"
                            + "{\"kind\":\"ADDRESS\",\"maxLength\":200}}]"),
            entry(
                    TextHasForbiddenCharacters.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$TextHasForbiddenCharacters\",\"value\":"
                            + "{\"kind\":\"NOTE\"}}]"),
            entry(
                    BlankAddress.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$BlankAddress\",\"value\":{}}]"),
            entry(
                    BlankContactName.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$BlankContactName\",\"value\":{}}]"),
            entry(
                    InvalidPhoneNumber.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$InvalidPhoneNumber\",\"value\":{}}]"),
            entry(
                    DateOutOfRange.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$DateOutOfRange\",\"value\":"
                            + "{\"date\":\"+10000-01-01\"}}]"),
            entry(
                    InvalidTimeWindow.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$InvalidTimeWindow\",\"value\":"
                            + "{\"start\":{\"localDateTime\":\"2027-06-16T12:00:00\"},"
                            + "\"end\":{\"localDateTime\":\"2027-06-16T10:00:00\"}}}]"),
            entry(
                    NonPositiveQuantity.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$NonPositiveQuantity\",\"value\":"
                            + "{\"measure\":\"WEIGHT\"}}]"),
            entry(
                    QuantityOutOfRange.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$QuantityOutOfRange\",\"value\":"
                            + "{\"measure\":\"VOLUME\"}}]"),
            entry(
                    PriorityOutOfRange.class,
                    "[{\"type\":\"com.dispatchflow.shared.SharedKernelError$PriorityOutOfRange\",\"value\":"
                            + "{\"priority\":9}}]"),
            entry(
                    NonPositiveServiceTime.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$NonPositiveServiceTime\",\"value\":"
                            + "{\"seconds\":0}}]"),
            entry(
                    ServiceTimeTooLong.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$ServiceTimeTooLong\",\"value\":"
                            + "{\"seconds\":86401}}]"),
            entry(
                    FieldMissing.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$FieldMissing\",\"value\":"
                            + "{\"column\":\"ADDRESS\"}}]"),
            entry(
                    FieldUnreadable.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$FieldUnreadable\",\"value\":"
                            + "{\"column\":\"DATE\"}}]"),
            entry(
                    FieldRefused.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$FieldRefused\",\"value\":"
                            + "{\"column\":\"WEIGHT_KG\",\"refusal\":\"QUANTITY_OUT_OF_RANGE\"}}]"),
            entry(
                    RowWidthMismatch.class,
                    "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$RowWidthMismatch\",\"value\":"
                            + "{\"cells\":3,\"expected\":12}}]"));

    /**
     * Each error in {@link #previewErrors()} beside its pinned stored form.
     *
     * @throws AssertionError when an error there has no pinned form in {@link #STORED_FORMS}
     */
    static Stream<Arguments> storedForms() {
        return previewErrors().map(arguments -> {
            DomainError error = (DomainError) arguments.get()[0];
            String stored = STORED_FORMS.get(error.getClass());
            if (stored == null) {
                throw new AssertionError(
                        "no pinned stored form for " + error.getClass().getName());
            }
            return Arguments.of(error.getClass().getSimpleName(), stored, error);
        });
    }

    /** A form written before a rename or move would no longer load, so the forms are pinned. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("storedForms")
    void GivenTheStoredFormOfAnErrorAnImportKeeps_WhenRead_ThenItIsThatError(
            String name, String stored, DomainError error) {
        assertThat(converter.convertToEntityAttribute(stored)).isEqualTo(new RowErrors(List.of(error)));
    }

    @Test
    void GivenSeveralErrors_WhenStoredAndReadBack_ThenTheyKeepTheirOrder() {
        RowErrors errors = new RowErrors(List.of(new DateInPast(DATE), new NoServiceTime(), new DateFull(DATE, 200)));

        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn(errors)))
                .isEqualTo(errors);
    }

    @Test
    void GivenNoError_WhenStored_ThenTheColumnIsAnEmptyListThatReadsBackAsNone() {
        assertThat(converter.convertToDatabaseColumn(RowErrors.NONE)).isEqualTo("[]");
        assertThat(converter.convertToEntityAttribute("[]")).isEqualTo(RowErrors.NONE);
    }

    @Test
    void GivenAnError_WhenStored_ThenEachErrorIsItsBinaryClassNameAndItsComponents() {
        assertThat(converter.convertToDatabaseColumn(new RowErrors(List.of(new DateInPast(DATE)))))
                .isEqualTo("[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateInPast\","
                        + "\"value\":{\"date\":{\"value\":\"2027-06-16\"}}}]");
    }

    /** A {@link DomainError} that is no record, so the reader could not rebuild it by its components. */
    private static final class NotARecord implements DomainError {}

    static Stream<Arguments> errorsTheReaderRefuses() {
        return Stream.of(
                Arguments.of("a DomainError that is no record", new NotARecord()),
                Arguments.of("a DomainError record outside com.dispatchflow", new ForeignError()));
    }

    /** Storing one is the caller's bug, never a refusal, so nothing is written that can't be read back. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("errorsTheReaderRefuses")
    void GivenAnErrorTheReaderRefuses_WhenStored_ThenAssertionError(String kind, DomainError error) {
        RowErrors errors = new RowErrors(List.of(new NoServiceTime(), error));

        assertThatThrownBy(() -> converter.convertToDatabaseColumn(errors))
                .isInstanceOf(AssertionError.class)
                .hasMessage("an import row's error must be a DomainError record under com.dispatchflow,"
                        + " so it can be read back");
    }

    /**
     * An admitted record whose component is an interface: Jackson writes its fields, but can't tell
     * which record to read back, so the row would never load again (ADR-127 decision 7).
     */
    @Test
    void GivenAnErrorWithAComponentTheReaderCanNotRebuild_WhenStored_ThenAssertionError() {
        RowErrors errors = new RowErrors(List.of(new RowRefused(RowNumber.of(3), new NoServiceTime())));

        assertThatThrownBy(() -> converter.convertToDatabaseColumn(errors))
                .isInstanceOf(AssertionError.class)
                .hasMessage("an import row's errors must read back as they were written: RowRefused")
                .hasCauseInstanceOf(StoredStateInvalid.class);
    }

    /**
     * An admitted record that reads back, but not as itself: a record compares an array component
     * by reference, so the array Jackson rebuilds makes another error.
     */
    private record HoldsAnArray(int[] rows) implements DomainError {}

    @Test
    void GivenAnErrorThatReadsBackAsAnotherOne_WhenStored_ThenAssertionError() {
        RowErrors errors = new RowErrors(List.of(new HoldsAnArray(new int[] {3, 4})));

        assertThatThrownBy(() -> converter.convertToDatabaseColumn(errors))
                .isInstanceOf(AssertionError.class)
                .hasMessage("an import row's errors must read back as they were written: HoldsAnArray")
                .hasNoCause();
    }

    @Test
    void GivenANullAttributeOrColumn_WhenConverted_ThenItStaysNull() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                // A class outside com.dispatchflow, which the reader never loads.
                "java.lang.ProcessBuilder",
                "org.example.dispatchflow.Gadget",
                // A name that only starts like the package.
                "com.dispatchflowevil.Gadget",
                // A record under com.dispatchflow that is not an error.
                "com.dispatchflow.shared.DeliveryDate",
                // A class under com.dispatchflow that is no record.
                "com.dispatchflow.shared.PlainText",
                // An error type that is no record: the sealed interface itself.
                "com.dispatchflow.orders.domain.OrdersError",
                // No such class.
                "com.dispatchflow.orders.domain.OrdersError$NoSuchError"
            })
    void GivenAStoredTypeTheAllowListRefuses_WhenReadBack_ThenStoredStateInvalid(String type) {
        String stored = "[{\"type\":\"" + type + "\",\"value\":{}}]";

        assertThatThrownBy(() -> converter.convertToEntityAttribute(stored))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo("RowErrors");
                    assertThat(invalid.detail()).isEqualTo(TYPE_REFUSED);
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not json",
                "{}",
                "[1]",
                "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$NoServiceTime\"}]",
                "[{\"value\":{}}]",
                "[{\"type\":7,\"value\":{}}]",
                "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateFull\",\"value\":{\"limit\":200}}]",
                "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateFull\","
                        + "\"value\":{\"date\":{\"value\":\"2027-06-16\"},\"limit\":200,\"extra\":1}}]",
                "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateFull\","
                        + "\"value\":{\"date\":{\"value\":\"June\"},\"limit\":200}}]",
                // A RowWidthMismatch whose counts are equal: the compact constructor refuses it, so
                // a damaged stored form never loads as a valid reason (ADR-172).
                "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$RowWidthMismatch\","
                        + "\"value\":{\"cells\":12,\"expected\":12}}]",
                "[] []"
            })
    void GivenAStoredTextNotInTheConvertersForm_WhenReadBack_ThenStoredStateInvalid(String stored) {
        assertThatThrownBy(() -> converter.convertToEntityAttribute(stored))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo("RowErrors");
                    assertThat(invalid.detail()).isEqualTo(NOT_WELL_FORMED);
                    assertThat(invalid).hasNoCause();
                });
    }

    @Test
    void GivenAStoredErrorItsOwnTypeNowRefuses_WhenReadBack_ThenStoredStateInvalidNamesTheRule() {
        String stored = "[{\"type\":\"com.dispatchflow.orders.domain.OrdersError$DateInPast\","
                + "\"value\":{\"date\":{\"value\":\"+10000-01-01\"}}}]";

        assertThatThrownBy(() -> converter.convertToEntityAttribute(stored))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo("RowErrors");
                    assertThat(invalid.detail()).isEqualTo("a stored value is refused with DATE_OUT_OF_RANGE");
                });
    }

    @Test
    void GivenTheConverter_WhenItsDeclarationIsRead_ThenItIsAutoApplied() {
        Converter declared = RowErrorsConverter.class.getAnnotation(Converter.class);

        assertThat(declared).isNotNull();
        assertThat(declared.autoApply()).isTrue();
    }

    /**
     * Every {@link ImportColumn}'s stored name, pinned. A {@code FieldMissing}, {@code
     * FieldUnreadable} or {@code FieldRefused} stores its column by this name in {@code
     * orders.import_rejected_row.errors} for good, so renaming a constant, for example to change
     * the header name {@link ImportColumn#columnName} makes from it, would stop every kept row that
     * holds it from loading. An open preview stores it too, in {@code orders.import_row}'s {@code
     * errors} and {@code field_errors} and as a key of its {@code cell_texts}, so the rename's
     * migration covers all four columns (ADR-228). The map's keys are checked against {@code
     * values()}, so a new column with no pinned name fails here (ADR-172, Consequences).
     */
    private static final Map<ImportColumn, String> COLUMN_NAMES = Map.ofEntries(
            entry(ImportColumn.CUSTOMER_NAME, "CUSTOMER_NAME"),
            entry(ImportColumn.ADDRESS, "ADDRESS"),
            entry(ImportColumn.PHONE, "PHONE"),
            entry(ImportColumn.DATE, "DATE"),
            entry(ImportColumn.WINDOW_START, "WINDOW_START"),
            entry(ImportColumn.WINDOW_END, "WINDOW_END"),
            entry(ImportColumn.WEIGHT_KG, "WEIGHT_KG"),
            entry(ImportColumn.VOLUME_L, "VOLUME_L"),
            entry(ImportColumn.SERVICE_MIN, "SERVICE_MIN"),
            entry(ImportColumn.PRIORITY, "PRIORITY"),
            entry(ImportColumn.LEAVE_AT_DOOR, "LEAVE_AT_DOOR"),
            entry(ImportColumn.REFERENCE, "REFERENCE"),
            entry(ImportColumn.DELIVERY_NOTE, "DELIVERY_NOTE"),
            entry(ImportColumn.FLOOR, "FLOOR"),
            entry(ImportColumn.APARTMENT, "APARTMENT"),
            entry(ImportColumn.ENTRANCE_CODE, "ENTRANCE_CODE"),
            entry(ImportColumn.RECIPIENT_NAME, "RECIPIENT_NAME"),
            entry(ImportColumn.RECIPIENT_PHONE, "RECIPIENT_PHONE"));

    /** Every {@link FieldRefusal}'s stored name, pinned for the same reason as {@link #COLUMN_NAMES}. */
    private static final Map<FieldRefusal, String> REFUSAL_NAMES = Map.ofEntries(
            entry(FieldRefusal.BLANK_ADDRESS, "BLANK_ADDRESS"),
            entry(FieldRefusal.BLANK_CONTACT_NAME, "BLANK_CONTACT_NAME"),
            entry(FieldRefusal.INVALID_PHONE_NUMBER, "INVALID_PHONE_NUMBER"),
            entry(FieldRefusal.TEXT_TOO_LONG, "TEXT_TOO_LONG"),
            entry(FieldRefusal.TEXT_HAS_FORBIDDEN_CHARACTERS, "TEXT_HAS_FORBIDDEN_CHARACTERS"),
            entry(FieldRefusal.DATE_OUT_OF_RANGE, "DATE_OUT_OF_RANGE"),
            entry(FieldRefusal.INVALID_TIME_WINDOW, "INVALID_TIME_WINDOW"),
            entry(FieldRefusal.NONEXISTENT_LOCAL_TIME, "NONEXISTENT_LOCAL_TIME"),
            entry(FieldRefusal.NON_POSITIVE_QUANTITY, "NON_POSITIVE_QUANTITY"),
            entry(FieldRefusal.QUANTITY_OUT_OF_RANGE, "QUANTITY_OUT_OF_RANGE"),
            entry(FieldRefusal.PRIORITY_OUT_OF_RANGE, "PRIORITY_OUT_OF_RANGE"),
            entry(FieldRefusal.NON_POSITIVE_SERVICE_TIME, "NON_POSITIVE_SERVICE_TIME"),
            entry(FieldRefusal.SERVICE_TIME_TOO_LONG, "SERVICE_TIME_TOO_LONG"));

    @Test
    void GivenEveryImportColumn_WhenStoredInAFieldMissing_ThenItsPinnedNameRoundTrips() {
        assertThat(COLUMN_NAMES.keySet()).containsExactlyInAnyOrder(ImportColumn.values());
        for (ImportColumn column : ImportColumn.values()) {
            RowErrors errors = new RowErrors(List.of(new FieldMissing(column)));
            String stored = converter.convertToDatabaseColumn(errors);
            assertThat(stored).contains("\"column\":\"" + COLUMN_NAMES.get(column) + "\"");
            assertThat(converter.convertToEntityAttribute(stored)).isEqualTo(errors);
        }
    }

    @Test
    void GivenEveryFieldRefusal_WhenStoredInAFieldRefused_ThenItsPinnedNameRoundTrips() {
        assertThat(REFUSAL_NAMES.keySet()).containsExactlyInAnyOrder(FieldRefusal.values());
        for (FieldRefusal refusal : FieldRefusal.values()) {
            RowErrors errors = new RowErrors(List.of(new FieldRefused(ImportColumn.WEIGHT_KG, refusal)));
            String stored = converter.convertToDatabaseColumn(errors);
            assertThat(stored).contains("\"refusal\":\"" + REFUSAL_NAMES.get(refusal) + "\"");
            assertThat(converter.convertToEntityAttribute(stored)).isEqualTo(errors);
        }
    }

    private static CustomerId customerId(int n) {
        return CustomerId.of(new UUID(0x0190a5e2_6f72_6465L, n));
    }
}
