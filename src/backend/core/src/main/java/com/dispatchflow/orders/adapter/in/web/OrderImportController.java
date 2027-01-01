package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.orders.adapter.in.web.importfile.ImportRowParser;
import com.dispatchflow.orders.adapter.in.web.importfile.OrderFileReadResult;
import com.dispatchflow.orders.adapter.in.web.importfile.OrderFileReader;
import com.dispatchflow.orders.application.port.out.CustomerSummary;
import com.dispatchflow.orders.application.port.out.ImportPreviewView;
import com.dispatchflow.orders.application.port.out.ImportRejectedRowsView;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport.ImportOutcome;
import com.dispatchflow.orders.application.service.importbatch.DiscardOrderImport;
import com.dispatchflow.orders.application.service.importbatch.ImportQueries;
import com.dispatchflow.orders.application.service.importbatch.PreviewOrderImport;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Apartment;
import com.dispatchflow.orders.domain.CellTexts;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.EntranceCode;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.Floor;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.AmbiguousAddress;
import com.dispatchflow.orders.domain.PreviewRow;
import com.dispatchflow.orders.domain.RejectedRow;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.api.OrdersImportsApi;
import com.dispatchflow.shared.adapter.in.web.model.ConfirmOrderImportRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.ConfirmedOrderImportDto;
import com.dispatchflow.shared.adapter.in.web.model.ImportAddressMatchDto;
import com.dispatchflow.shared.adapter.in.web.model.ImportRowReasonDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportFieldsDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportOutcomeDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportPreviewDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportRowDto;
import com.dispatchflow.shared.adapter.in.web.model.OrderImportRowErrorDto;
import com.dispatchflow.shared.adapter.in.web.model.RejectedImportRowDto;
import com.dispatchflow.shared.application.Clock;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's order imports, the generated {@code OrdersImportsApi}: its one controller
 * (ApplicationRules rule 22), so every operation of the {@code orders-imports} tag lands here. It
 * previews an uploaded file, reads an import again, and confirms or discards a preview (FR-10,
 * FR-203, FR-204, FR-399, FR-414, ADR-086, ADR-172). It maps the contract's types to the use cases'
 * and back, and decides nothing.
 *
 * <p>An upload with any part besides the one {@code file} is refused first, 400 {@code
 * INVALID_REQUEST} (see {@code UploadParts}). Then the {@code file} part goes to the file reader,
 * which refuses the whole file if it can't read it; each row goes to the parser, then to {@link
 * PreviewOrderImport}, and the answer is the preview {@link ImportQueries#getPreview} reads back
 * (ADR-086). Neither refusal reaches a use case, so this writes its audit record itself, with the
 * refusal's code and naming no record, since none was made (NFR-23), and then throws it for {@link
 * OrdersErrorHandler} to answer. The reader and the parser hold no state, so this holds one of
 * each.
 *
 * <p>Each row's errors go out as the {@code code} and {@code params} a problem carries, through the
 * kernel's own mapping (ADR-043), and an {@code AmbiguousAddress} also carries each matching
 * customer by ID, name and address, which the preview read with the rows (FR-312); one anonymized
 * since the upload is left out. An import's version
 * travels as a strong entity tag, {@code "<version>"} (ADR-057, ADR-157): the upload and the read of
 * a preview send it, and confirming or discarding sends it back as {@code If-Match}, which the
 * contract's pattern has already checked. A confirmed import never changes, so its read sends none.
 *
 * <p>Every operation declares the client headers {@code X-App} and {@code X-App-Version}, which the
 * access interceptor has already read into the call's context for its audit record (ADR-082), so
 * the parameters go unused here.
 */
@RestController
class OrderImportController implements OrdersImportsApi {

    private static final String IMPORT_PATH = ClientApi.BASE_PATH + "/order-imports/{importId}";
    private static final String QUOTE = "\"";

    private final OrderFileReader reader = new OrderFileReader();
    private final ImportRowParser parser = new ImportRowParser();
    private final PreviewOrderImport previewOrderImport;
    private final ConfirmOrderImport confirmOrderImport;
    private final DiscardOrderImport discardOrderImport;
    private final ImportQueries importQueries;
    private final AuditLog auditLog;
    private final Clock clock;

    OrderImportController(
            PreviewOrderImport previewOrderImport,
            ConfirmOrderImport confirmOrderImport,
            DiscardOrderImport discardOrderImport,
            ImportQueries importQueries,
            AuditLog auditLog,
            Clock clock) {
        this.previewOrderImport = previewOrderImport;
        this.confirmOrderImport = confirmOrderImport;
        this.discardOrderImport = discardOrderImport;
        this.importQueries = importQueries;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<OrderImportPreviewDto> previewOrderImport(
            MultipartFile file, @Nullable String xApp, @Nullable String xAppVersion) {
        Actor actor = CurrentActor.get();
        Optional<ProblemItem> extra = UploadParts.extraPart(currentRequest());
        if (extra.isPresent()) {
            auditLog.recordRefusal(actor.callContext(), clock.now(), List.of(), Problems.INVALID_REQUEST);
            throw new UploadPartsRefused(extra.get());
        }
        OrderFileReadResult.Read read = switch (reader.read(bytesOf(file))) {
            case OrderFileReadResult.Read readable -> readable;
            case OrderFileReadResult.Refused refused -> {
                auditLog.recordRefusal(
                        actor.callContext(),
                        clock.now(),
                        List.of(),
                        refused.refusal().code());
                throw new ImportFileRefused(refused.refusal());
            }
        };
        List<ImportRow> rows = read.rows().stream().map(parser::parse).toList();
        ImportBatchId batch = previewOrderImport.preview(actor, read.hash(), read.encoding(), rows);
        ImportPreviewView preview = importQueries.getPreview(actor, batch);
        return ResponseEntity.created(toImportUri(batch.value()))
                .eTag(toEntityTag(preview.version()))
                .body(toDto(preview));
    }

    @Override
    public ResponseEntity<OrderImportDto> getOrderImport(
            UUID importId, @Nullable String xApp, @Nullable String xAppVersion) {
        return switch (importQueries.getPreviewOrRejectedRows(CurrentActor.get(), ImportBatchId.of(importId))) {
            case ImportPreviewView preview ->
                ResponseEntity.ok().eTag(toEntityTag(preview.version())).body(toDto(preview));
            case ImportRejectedRowsView confirmed -> ResponseEntity.ok(toDto(confirmed));
        };
    }

    @Override
    public ResponseEntity<OrderImportOutcomeDto> confirmOrderImport(
            UUID importId,
            String ifMatch,
            ConfirmOrderImportRequestDto confirmOrderImportRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        ImportOutcome outcome = confirmOrderImport.confirm(
                CurrentActor.get(),
                ImportBatchId.of(importId),
                Boolean.TRUE.equals(confirmOrderImportRequestDto.encodingConfirmed()),
                parseVersion(ifMatch));
        return ResponseEntity.ok(new OrderImportOutcomeDto(
                outcome.orders().stream().map(OrderId::value).toList(),
                outcome.newCustomers().stream().map(CustomerId::value).toList(),
                outcome.rejected().stream().map(OrderImportController::toDto).toList()));
    }

    @Override
    public ResponseEntity<Void> discardOrderImport(
            UUID importId, String ifMatch, @Nullable String xApp, @Nullable String xAppVersion) {
        discardOrderImport.discard(CurrentActor.get(), ImportBatchId.of(importId), parseVersion(ifMatch));
        return ResponseEntity.noContent().build();
    }

    /** The servlet request of the call this thread serves, which Spring binds for every handler. */
    private static HttpServletRequest currentRequest() {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
    }

    /**
     * The upload's bytes. The multipart cap kept them under its limit, and the threshold keeps them
     * in memory, so a read that fails is a server fault, never the caller's.
     */
    private static byte[] bytesOf(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException unreadable) {
            throw new UncheckedIOException("the uploaded file could not be read", unreadable);
        }
    }

    private static OrderImportPreviewDto toDto(ImportPreviewView preview) {
        Map<CustomerId, CustomerSummary> matches =
                preview.matches().stream().collect(Collectors.toMap(CustomerSummary::customer, Function.identity()));
        return new OrderImportPreviewDto(
                OrderImportPreviewDto.KindEnum.PREVIEWED,
                preview.batch().value(),
                preview.encoding().name(),
                toUtc(preview.expiresAt()),
                preview.rejectedRowCount(),
                preview.rows().stream().map(row -> toDto(row, matches)).toList());
    }

    private static OrderImportRowDto toDto(PreviewRow previewed, Map<CustomerId, CustomerSummary> matches) {
        ImportRow row = previewed.row();
        int number = row.number().value();
        List<OrderImportRowErrorDto> errors =
                previewed.errors().stream().map(error -> toDto(error, matches)).toList();
        return switch (row) {
            case ImportRow.Parsed parsed -> new OrderImportRowDto(number, toDto(parsed.line()), Map.of(), errors);
            case ImportRow.Unreadable unreadable ->
                new OrderImportRowDto(number, null, toTextsByColumnKey(unreadable.cellTexts()), errors);
        };
    }

    /** Each cell's text by its column's key, as a row's error names it. */
    private static Map<String, String> toTextsByColumnKey(CellTexts cellTexts) {
        Map<String, String> byKey = new LinkedHashMap<>();
        cellTexts.byColumn().forEach((column, text) -> byKey.put(column.name(), text));
        return byKey;
    }

    private static OrderImportRowErrorDto toDto(DomainError error, Map<CustomerId, CustomerSummary> matches) {
        ProblemItem refusal = ProblemItem.ofRefusal(error);
        List<ImportAddressMatchDto> found = error instanceof AmbiguousAddress ambiguous
                ? ambiguous.customers().stream()
                        .filter(matches::containsKey)
                        .map(customer -> toAddressMatchDto(matches.get(customer)))
                        .toList()
                : List.of();
        return new OrderImportRowErrorDto(refusal.code(), refusal.params(), found);
    }

    private static ImportAddressMatchDto toAddressMatchDto(CustomerSummary customer) {
        return new ImportAddressMatchDto(
                customer.customer().value(),
                customer.name().text(),
                customer.address().text());
    }

    private static OrderImportFieldsDto toDto(ImportLine line) {
        OrderDetails order = line.order();
        AccessDetails access = order.access();
        return new OrderImportFieldsDto(
                line.address().text(),
                line.name().map(ContactName::text).orElse(null),
                line.phone().map(PhoneNumber::e164).orElse(null),
                line.date().value(),
                order.window().map(OrderWindowMapper::toDto).orElse(null),
                order.weight().kilograms(),
                order.volume().litres(),
                order.serviceTime().map(time -> Math.toIntExact(time.seconds())).orElse(null),
                order.priority().level(),
                order.leaveAtDoor(),
                order.reference().map(ExternalReference::text).orElse(null),
                order.recipient().name().map(ContactName::text).orElse(null),
                order.recipient().phone().map(PhoneNumber::e164).orElse(null),
                order.note().map(DriverNote::text).orElse(null),
                access.floor().map(Floor::text).orElse(null),
                access.apartment().map(Apartment::text).orElse(null),
                access.entranceCode().map(EntranceCode::text).orElse(null));
    }

    private static ConfirmedOrderImportDto toDto(ImportRejectedRowsView confirmed) {
        return new ConfirmedOrderImportDto(
                ConfirmedOrderImportDto.KindEnum.CONFIRMED,
                confirmed.batch().value(),
                toUtc(confirmed.confirmedAt()),
                confirmed.rejected().stream().map(OrderImportController::toDto).toList());
    }

    private static RejectedImportRowDto toDto(RejectedRow rejected) {
        return new RejectedImportRowDto(
                rejected.rowNumber().value(),
                rejected.errors().errors().stream()
                        .map(ProblemItem::ofRefusal)
                        .map(refusal -> new ImportRowReasonDto(refusal.code(), refusal.params()))
                        .toList());
    }

    private static OffsetDateTime toUtc(Instant moment) {
        return moment.atOffset(ZoneOffset.UTC);
    }

    /** An import's path under the client API, as a relative reference, never with a host. */
    private static URI toImportUri(UUID batch) {
        return UriComponentsBuilder.fromPath(IMPORT_PATH).buildAndExpand(batch).toUri();
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} carries, its one strong tag already checked by the contract. */
    private static Version parseVersion(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
