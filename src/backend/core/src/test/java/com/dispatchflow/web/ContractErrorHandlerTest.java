package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.orders.domain.OrdersError;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.beans.PropertyEditorSupport;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.SimpleTypeConverter;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.format.support.FormattingConversionService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.AbstractNamedValueMethodArgumentResolver;
import org.springframework.web.method.annotation.MethodArgumentConversionNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class ContractErrorHandlerTest {

    private static final String PERSONAL_NAME = "Dana Levi";
    private static final String VALID_ORDER = "{\"name\":\"Dana\",\"items\":[\"box\"]}";
    private static final UUID PLAN_ID = UUID.fromString("0190a5e2-7c3b-7def-8a12-3456789abcde");
    private static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2026, 3, 15));
    private static final String ORDERS = "/contract-error-handler-test/orders";
    private static final String BATCHES = "/contract-error-handler-test/batches";
    private static final String LINES = "/contract-error-handler-test/lines";
    private static final String UNDECODABLE = "/contract-error-handler-test/undecodable";
    private static final String FORM_TOO_LARGE = "/contract-error-handler-test/form-too-large";
    private static final String LINES_BY_KEY = "/contract-error-handler-test/lines-by-key";
    private static final String COMMITTED_THEN_UNDECODABLE = "/contract-error-handler-test/committed-then-undecodable";
    private static final String UNCONVERTIBLE = "/contract-error-handler-test/unconvertible/{value}";
    private static final String UNWRITABLE = "/contract-error-handler-test/unwritable";
    private static final String COMMITTED_THEN_UNCONVERTIBLE =
            "/contract-error-handler-test/committed-then-unconvertible";
    private static final String GONE_QUOTING = "/contract-error-handler-test/gone-quoting";
    private static final String COMMITTED_THEN_GONE_QUOTING =
            "/contract-error-handler-test/committed-then-gone-quoting";
    private static final String UNDEFINED_ANSWER = "/contract-error-handler-test/undefined-answer";
    private static final String WRAPPED_CONVERSION_FAILURE = "/contract-error-handler-test/wrapped-conversion-failure";
    // The start of the line Spring's base handler writes for a response already committed.
    private static final String SPRINGS_COMMITTED_LINE = "Response already committed. Ignoring: ";
    // A value that occurs in no other line.
    private static final String SENTINEL = "zq7ContractSentinel";
    private static final String REFUSAL_LINE = "Refused a request that breaks the contract";

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(ContractErrorHandler.class);

    @RegisterExtension
    final CapturedLogs everyLine = CapturedLogs.ofEveryLogger();

    private final MockMvcTester mvc = MockMvcTester.create(MockMvcBuilders.standaloneSetup(new ContractController())
            .setMessageConverters(new JacksonJsonHttpMessageConverter(
                    ServedJson.toStrictBuilder(JsonMapper.builder().build())))
            .setConversionService(converterRefusingDays())
            .setControllerAdvice(
                    new ContractErrorHandler(new NeverWrittenAuditLog(), CallRetryTest.fixedClock()),
                    new BodySizeLimit(),
                    new KernelErrorHandler(),
                    new UnexpectedErrorHandler())
            .addFilters(new TraceIdFilter())
            .build());

    /** A converter that refuses every day as a domain factory would, with a rule's refusal. */
    private static FormattingConversionService converterRefusingDays() {
        FormattingConversionService conversion = new DefaultFormattingConversionService();
        conversion.addConverter(String.class, Day.class, text -> {
            throw new RuleViolation(new OrdersError.DateInPast(DATE));
        });
        return conversion;
    }

    private static String batchOf(int lines) {
        return IntStream.range(0, lines)
                .mapToObj(line -> "{\"name\":\"\"}")
                .collect(Collectors.joining(",", "{\"lines\":[", "]}"));
    }

    /** The handler's one line, a refusal at WARN. */
    private ILoggingEvent theRefusalLine() {
        assertThat(logs.events()).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).isEqualTo(REFUSAL_LINE);
        });
        return logs.events().getFirst();
    }

    private void assertNoLineCarries(String value) {
        assertThat(everyLine.events())
                .isNotEmpty()
                .allSatisfy(event -> assertThat(CapturedLogs.textsOf(event)).noneMatch(text -> text.contains(value)));
    }

    /** The classes of a logged exception's frames, top first. */
    private static List<String> framesOf(IThrowableProxy thrown) {
        return Stream.of(thrown.getStackTraceElementProxyArray())
                .map(frame -> frame.getStackTraceElement().getClassName())
                .toList();
    }

    private MvcTestResult postOrder(String body) {
        return mvc.post()
                .uri(ORDERS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static void assertInvalidRequest(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(Problems.INVALID_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.traceId").asString().hasSize(32);
    }

    @Test
    void GivenABodyWithTwoInvalidFields_WhenValidated_ThenBothAreListedAtOnce() throws Exception {
        MvcTestResult result = postOrder("{\"name\":\"" + PERSONAL_NAME + "\",\"items\":[]}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[*].pointer")
                .asArray()
                .containsExactlyInAnyOrder("/name", "/items");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[?(@.pointer == '/name')].code")
                .asArray()
                .containsExactly(WebCodes.WRONG_SIZE);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[?(@.pointer == '/name')].params.max")
                .asArray()
                .containsExactly(4);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[?(@.pointer == '/items')].code")
                .asArray()
                .containsExactly(WebCodes.REQUIRED);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(PERSONAL_NAME);
    }

    @Test
    void GivenAnUnknownProperty_WhenTheBodyIsRead_Then400NamingItsPointerAlone() {
        MvcTestResult result = postOrder(
                "{\"name\":\"Dana\",\"items\":[\"box\"],\"address\":{\"city\":\"Haifa\",\"zip\":\"1\",\"floor\":\"2\"}}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors.length()")
                .asNumber()
                .isEqualTo(1);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.UNKNOWN_PROPERTY);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/address/zip");
    }

    @Test
    void GivenADuplicateKey_WhenTheBodyIsRead_Then400() {
        MvcTestResult result = postOrder("{\"name\":\"Dana\",\"name\":\"Noa\",\"items\":[\"box\"]}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.DUPLICATE_PROPERTY);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/name");
    }

    @Test
    void GivenAValueOfTheWrongType_WhenTheBodyIsRead_Then400NamingItsPointer() {
        MvcTestResult result = postOrder("{\"name\":\"Dana\",\"items\":\"box\"}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.WRONG_TYPE);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/items");
    }

    @Test
    void GivenABodyThatIsNoJson_WhenItIsRead_Then400WithAnUnreadableBodyAtTheWholeBody() {
        MvcTestResult result = postOrder("{\"name\":");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.UNREADABLE_BODY);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEmpty();
    }

    @Test
    void GivenNoBody_WhenOneIsRequired_Then400WithAnUnreadableBody() {
        MvcTestResult result = mvc.post()
                .uri("/contract-error-handler-test/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.UNREADABLE_BODY);
    }

    @Test
    void GivenAMissingIfMatch_WhenTheRequestArrives_Then400NamingTheHeader() {
        MvcTestResult result = mvc.put()
                .uri("/contract-error-handler-test/plans/{id}", PLAN_ID)
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.MISSING_PARAMETER);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo(HttpHeaders.IF_MATCH);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.in")
                .asString()
                .isEqualTo("header");
    }

    @Test
    void GivenAPathParameterOfTheWrongType_WhenTheRequestArrives_Then400NamingItsPlaceAndNotTheValue()
            throws Exception {
        String refused = "not-a-uuid";

        MvcTestResult result = mvc.put()
                .uri("/contract-error-handler-test/plans/{id}", refused)
                .header(HttpHeaders.IF_MATCH, "\"3\"")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.WRONG_TYPE);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo("id");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.in")
                .asString()
                .isEqualTo("path");
        // The problem's instance is the request's own path, as the contract defines it; the item
        // that names the failure never repeats the value.
        assertThat(result).bodyJson().extractingPath("$.errors[0]").asMap().doesNotContainValue(refused);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].params")
                .asMap()
                .isEmpty();
    }

    @Test
    void GivenABodyOverItsLimit_WhenItIsRead_Then413WithItsOwnCode() {
        MvcTestResult result =
                postOrder("{\"name\":\"" + "a".repeat(BodySizeLimit.MAX_BODY_BYTES) + "\",\"items\":[\"box\"]}");

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.BODY_TOO_LARGE);
    }

    @Test
    void GivenAnUnknownPropertyWithALongNameInANestedObject_WhenTheBodyIsRead_ThenItsPointerIsCutToThatObject() {
        String longName = "p".repeat(Problems.MAX_POINTER_LENGTH * 2);

        MvcTestResult result =
                postOrder("{\"name\":\"Dana\",\"items\":[\"box\"],\"address\":{\"" + longName + "\":1}}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/address");
    }

    @Test
    void GivenAnUnknownPropertyWithASlashInItsName_WhenRead_ThenThePointerEscapesIt() {
        MvcTestResult result = postOrder("{\"name\":\"Dana\",\"items\":[\"box\"],\"a/b~c\":1}");

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/a~1b~0c");
    }

    @Test
    void GivenAPathValueWhoseConverterRefusesItWithARuleViolation_WhenTheRequestArrives_Then400NotTheKernels422() {
        MvcTestResult result = mvc.get()
                .uri("/contract-error-handler-test/days/{day}", "2026-03-15")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.WRONG_TYPE);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo("day");
    }

    @Test
    void GivenAMissingPart_WhenTheRequestArrives_Then400RequiringItAtItsEscapedPointer() {
        MvcTestResult result = mvc.post()
                .uri("/contract-error-handler-test/proofs")
                .multipart()
                .part(new MockPart("note", "left at the door".getBytes(StandardCharsets.UTF_8)))
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.REQUIRED);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/proof~1image");
    }

    @Test
    void GivenAnUnsatisfiedParameterCondition_WhenTheRequestArrives_Then400WithAnInvalidValueAtTheWholeRequest() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/reports").exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.INVALID_VALUE);
        assertThat(result).bodyJson().doesNotHavePath("$.errors[0].pointer").doesNotHavePath("$.errors[0].parameter");
    }

    @Test
    void GivenAStatusTheContractDoesNotList_WhenSpringAnswersIt_Then500LoggedAtErrorAsABug() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/gone").exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.UNEXPECTED_ERROR);
        assertThat(logs.events()).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(CapturedLogs.keyValues(event)).containsEntry("status", HttpStatus.GONE.value());
            assertThat(event.getThrowableProxy()).isNotNull();
        });
    }

    @Test
    void
            GivenAStatusTheContractDoesNotListWithAReasonQuotingAValue_WhenSpringAnswersIt_ThenTheErrorLineQuotesNoValue() {
        MvcTestResult result = mvc.get().uri(GONE_QUOTING).exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(logs.events()).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(CapturedLogs.keyValues(event))
                    .containsEntry("exception", ResponseStatusException.class.getSimpleName());
            IThrowableProxy thrown = event.getThrowableProxy();
            assertThat(thrown).isNotNull();
            assertThat(thrown.getMessage()).isEqualTo(ResponseStatusException.class.getName());
            assertThat(framesOf(thrown)).first().isEqualTo(ContractController.class.getName());
        });
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void GivenAConversionThatSpringCantPerform_WhenItAnswers500_ThenNoLineQuotesTheValue() {
        MvcTestResult result = mvc.get().uri(UNCONVERTIBLE, SENTINEL).exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.UNEXPECTED_ERROR);
        assertThat(logs.at(Level.ERROR)).hasSize(1);
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void GivenSpringsOwnServerError_WhenLogged_ThenTheLineKeepsItsStackTraceAndExceptionTypes() {
        mvc.get().uri(UNCONVERTIBLE, SENTINEL).exchange();

        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(event -> {
            assertThat(CapturedLogs.keyValues(event))
                    .containsEntry("exception", MethodArgumentConversionNotSupportedException.class.getSimpleName());
            IThrowableProxy thrown = event.getThrowableProxy();
            assertThat(thrown).isNotNull();
            assertThat(thrown.getMessage()).isEqualTo(MethodArgumentConversionNotSupportedException.class.getName());
            assertThat(framesOf(thrown)).contains(AbstractNamedValueMethodArgumentResolver.class.getName());
            IThrowableProxy cause = thrown.getCause();
            assertThat(cause).isNotNull();
            assertThat(cause.getMessage()).isEqualTo(IllegalStateException.class.getName());
            // The frame that threw is the bug's place, so the cause keeps its own trace.
            assertThat(framesOf(cause).getFirst()).isEqualTo(UnreadableEditor.class.getName());
            assertThat(cause.getCause()).isNull();
        });
    }

    @Test
    void GivenAnAnswerThatCannotBeWritten_WhenItFails_ThenNoLineQuotesTheValue() {
        MvcTestResult result =
                mvc.get().uri(UNWRITABLE).accept(MediaType.APPLICATION_JSON).exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(event -> assertThat(CapturedLogs.keyValues(event))
                        .containsEntry("exception", HttpMessageNotWritableException.class.getSimpleName()));
        assertNoLineCarries(SENTINEL);
    }

    /**
     * Jackson's type definition error reaches Spring as neither an unreadable body nor an unwritable
     * answer, and its message names the answer's reference chain, a map's keys included.
     */
    @Test
    void GivenAnAnswerWhoseTypeJacksonCannotWrite_WhenItFails_ThenItAnswers500AndNoLineQuotesTheMapKey() {
        MvcTestResult result = mvc.get()
                .uri(UNDEFINED_ANSWER)
                .accept(MediaType.APPLICATION_JSON)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(event -> assertThat(CapturedLogs.keyValues(event))
                        .containsEntry("exception", HttpMessageConversionException.class.getSimpleName()));
        assertNoLineCarries(SENTINEL);
    }

    /**
     * Spring matches a handler by the exception's causes too, and binds the exception thrown, so a
     * wrapper of a converter's own failure, one Spring's handler leaves out, is answered 500 here and
     * named by its own type.
     */
    @Test
    void
            GivenAnExceptionWrappingAConvertersOwnFailure_WhenItEscapesTheHandler_ThenItAnswers500AndTheLineNamesTheWrapper() {
        MvcTestResult result = mvc.get().uri(WRAPPED_CONVERSION_FAILURE).exchange();

        assertThat(result).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.UNEXPECTED_ERROR);
        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(event -> {
            assertThat(CapturedLogs.keyValues(event))
                    .containsEntry("exception", ConversionWrapper.class.getSimpleName());
            IThrowableProxy thrown = event.getThrowableProxy();
            assertThat(thrown).isNotNull();
            assertThat(thrown.getMessage()).isEqualTo(ConversionWrapper.class.getName());
            assertThat(framesOf(thrown)).first().isEqualTo(ContractController.class.getName());
            assertThat(thrown.getCause()).isNotNull();
            assertThat(thrown.getCause().getMessage()).isEqualTo(HttpMessageConversionException.class.getName());
        });
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void GivenAnAnswerAlreadyCommitted_WhenSpringCannotConvertAValue_ThenSpringsWarningNamesTheTypeAndQuotesNoValue() {
        mvc.get().uri(COMMITTED_THEN_UNCONVERTIBLE).exchange();

        assertThat(logs.at(Level.WARN)).anySatisfy(event -> {
            assertThat(event.getFormattedMessage())
                    .startsWith(SPRINGS_COMMITTED_LINE)
                    .contains(ValueFreeException.class.getName())
                    .contains(ConversionNotSupportedException.class.getName());
            assertThat(event.getThrowableProxy()).isNull();
        });
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void
            GivenAnAnswerAlreadyCommitted_WhenSpringChoosesAStatusTheContractDoesNotList_ThenSpringsWarningNamesTheTypeAndQuotesNoValue() {
        mvc.get().uri(COMMITTED_THEN_GONE_QUOTING).exchange();

        assertThat(logs.at(Level.WARN)).anySatisfy(event -> {
            assertThat(event.getFormattedMessage())
                    .startsWith(SPRINGS_COMMITTED_LINE)
                    .contains(ValueFreeException.class.getName())
                    .contains(ResponseStatusException.class.getName());
            assertThat(event.getThrowableProxy()).isNull();
        });
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void GivenAQueryParameterBelowItsMinimum_WhenValidated_Then400NamingItInQuery() {
        MvcTestResult result = mvc.get()
                .uri("/contract-error-handler-test/stops")
                .queryParam("page", "0")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.TOO_SMALL);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo("page");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.in")
                .asString()
                .isEqualTo("query");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].params.value")
                .asNumber()
                .isEqualTo(1);
    }

    @Test
    void GivenAnInvalidFieldInAListElement_WhenValidated_ThenItsPointerHasTheIndex() {
        MvcTestResult result = mvc.post()
                .uri(BATCHES)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lines\":[{\"name\":\"a\"},{\"name\":\"b\"},{\"name\":\"\"}]}")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[*].pointer")
                .asArray()
                .containsExactly("/lines/2/name");
    }

    @Test
    void GivenMoreFailingItemsThanTheCap_WhenValidated_ThenTheBodyAndTheLogListTheFirstHundred() throws Exception {
        int lines = Problems.MAX_ITEMS + 50;

        MvcTestResult result = mvc.post()
                .uri(BATCHES)
                .contentType(MediaType.APPLICATION_JSON)
                .content(batchOf(lines))
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors.length()")
                .asNumber()
                .isEqualTo(Problems.MAX_ITEMS);
        List<String> answered = JsonPath.read(result.getResponse().getContentAsString(), "$.errors[*].pointer");
        Map<String, Object> logged = CapturedLogs.keyValues(theRefusalLine());
        assertThat(logged).containsEntry("itemCount", lines);
        assertThat(logged.get("items"))
                .isEqualTo(answered.stream()
                        .map(pointer -> "REQUIRED at " + pointer)
                        .toList());
    }

    @Test
    void GivenATooLongValueInTheBody_WhenItIsRefused_ThenTheLogLineNeverCarriesIt() {
        MvcTestResult result = postOrder("{\"name\":\"" + PERSONAL_NAME + "\",\"items\":[\"box\"]}");

        assertInvalidRequest(result);
        assertThat(CapturedLogs.keyValues(theRefusalLine())).containsEntry("items", List.of("WRONG_SIZE at /name"));
        assertNoLineCarries(PERSONAL_NAME);
    }

    @Test
    void GivenAnUnknownPropertyTheClientNamed_WhenItIsRefused_ThenTheLogLineNamesItsObjectAndNotTheKey() {
        MvcTestResult result =
                postOrder("{\"name\":\"Dana\",\"items\":[\"box\"],\"address\":{\"" + PERSONAL_NAME + "\":1}}");

        assertInvalidRequest(result);
        assertThat(CapturedLogs.keyValues(theRefusalLine()))
                .containsEntry("items", List.of("UNKNOWN_PROPERTY at a key within /address"));
        assertNoLineCarries(PERSONAL_NAME);
        // The answer goes back to the sender, so it keeps the whole pointer.
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEqualTo("/address/" + PERSONAL_NAME);
    }

    @Test
    void GivenADuplicateKey_WhenItIsRefused_ThenTheLogLineNamesItsObjectAndNotTheKey() {
        MvcTestResult result = postOrder("{\"name\":\"Dana\",\"name\":\"Noa\",\"items\":[\"box\"]}");

        assertInvalidRequest(result);
        assertThat(CapturedLogs.keyValues(theRefusalLine()))
                .containsEntry("items", List.of("DUPLICATE_PROPERTY at a key within the body"));
    }

    @Test
    void GivenTomcatsRefusalOfAnUndecodableParameter_WhenAHandlerThrowsIt_Then400ForTheWholeRequestAndNoValueAnywhere()
            throws Exception {
        MvcTestResult result = mvc.get().uri(UNDECODABLE).exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.INVALID_VALUE);
        assertThat(result).bodyJson().doesNotHavePath("$.errors[0].pointer").doesNotHavePath("$.errors[0].parameter");
        assertThat(CapturedLogs.keyValues(theRefusalLine()))
                .containsEntry("exception", InvalidParameterException.class.getSimpleName())
                .containsEntry("items", List.of("INVALID_VALUE at the whole request"));
        assertThat(result.getResponse().getContentAsString()).doesNotContain(PERSONAL_NAME);
        assertNoLineCarries(PERSONAL_NAME);
    }

    @Test
    void GivenAFormBodyOverTomcatsCap_WhenAHandlerReadsItsParameters_Then413WithItsOwnCodeLoggedAtWarn() {
        MvcTestResult result = mvc.post().uri(FORM_TOO_LARGE).exchange();

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.BODY_TOO_LARGE);
        assertThat(CapturedLogs.keyValues(theRefusalLine()))
                .containsEntry("status", HttpStatus.CONTENT_TOO_LARGE.value())
                .containsEntry("exception", InvalidParameterException.class.getSimpleName());
    }

    @Test
    void GivenATopLevelListBodyWithTwoInvalidElements_WhenValidated_ThenEachPointerStartsWithItsIndex() {
        MvcTestResult result = mvc.post()
                .uri(LINES)
                .contentType(MediaType.APPLICATION_JSON)
                .content("[{\"name\":\"a\"},{\"name\":\"\"},{\"name\":\"\"}]")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[*].pointer")
                .asArray()
                .containsExactlyInAnyOrder("/1/name", "/2/name");
    }

    @Test
    void GivenAMapBodyWhoseKeyHasASlash_WhenAnElementFailsValidation_ThenThePointerEscapesTheKey() {
        MvcTestResult result = mvc.post()
                .uri(LINES_BY_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"a/b\":{\"name\":\"\"}}")
                .exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[*].pointer")
                .asArray()
                .containsExactly("/a~1b/name");
    }

    @Test
    void GivenTomcatsRefusalAfterTheResponseIsCommitted_WhenSpringIgnoresIt_ThenNoLineCarriesTheValue() {
        mvc.get().uri(COMMITTED_THEN_UNDECODABLE).exchange();

        assertThat(logs.events())
                .anySatisfy(event -> assertThat(CapturedLogs.keyValues(event))
                        .containsEntry("exception", InvalidParameterException.class.getSimpleName()));
        assertNoLineCarries(SENTINEL);
    }

    @Test
    void GivenAnUploadOverItsLimit_WhenTheMultipartResolverRefusesIt_Then413WithItsOwnCode() {
        MvcTestResult result =
                mvc.post().uri("/contract-error-handler-test/upload-too-large").exchange();

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.BODY_TOO_LARGE);
    }

    @Test
    void GivenAMultipartBodyThatCannotBeParsed_WhenItIsRead_Then400WithAnUnreadableBody() {
        MvcTestResult result =
                mvc.post().uri("/contract-error-handler-test/unreadable-upload").exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.UNREADABLE_BODY);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].pointer")
                .asString()
                .isEmpty();
    }

    @Test
    void GivenAMissingRequiredQueryParameter_WhenTheRequestArrives_Then400NamingItInQuery() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/search").exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.MISSING_PARAMETER);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo("q");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.in")
                .asString()
                .isEqualTo("query");
    }

    @Test
    void GivenAMissingRequiredCookie_WhenTheRequestArrives_Then400NamingItInCookie() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/session").exchange();

        assertInvalidRequest(result);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .asString()
                .isEqualTo(WebCodes.MISSING_PARAMETER);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.name")
                .asString()
                .isEqualTo("refresh");
        assertThat(result)
                .bodyJson()
                .extractingPath("$.errors[0].parameter.in")
                .asString()
                .isEqualTo("cookie");
    }

    @Test
    void GivenASpringMvcErrorOf401_WhenAnswered_ThenTheOne401CodeAndExactlyTheBearerChallenge() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/unauthorized").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.ACCESS_TOKEN_REFUSED);
        assertThat(result).bodyJson().extractingPath("$.params").asMap().isEmpty();
        assertThat(result.getResponse().getHeaders(HttpHeaders.WWW_AUTHENTICATE))
                .containsExactly("Bearer");
    }

    @Test
    void GivenAnAsynchronousRequestThatTimedOut_WhenSpringAnswersIt_Then503WithRetryAfter() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/timed-out").exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.TRY_AGAIN_LATER);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, String.valueOf(Race.RETRY_AFTER_SECONDS));
    }

    @Test
    void GivenA400_WhenItIsLogged_ThenItsOneLineIsAtWarnNeverError() {
        assertInvalidRequest(postOrder("{\"name\":"));

        assertThat(CapturedLogs.keyValues(theRefusalLine())).containsEntry("status", HttpStatus.BAD_REQUEST.value());
    }

    @Test
    void GivenA413_WhenItIsLogged_ThenItsOneLineIsAtWarnNeverError() {
        MvcTestResult result =
                postOrder("{\"name\":\"" + "a".repeat(BodySizeLimit.MAX_BODY_BYTES) + "\",\"items\":[\"box\"]}");

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(CapturedLogs.keyValues(theRefusalLine()))
                .containsEntry("status", HttpStatus.CONTENT_TOO_LARGE.value());
    }

    @Test
    void GivenAChunkedBodyOverItsLimit_WhenItIsRead_Then413WithItsOwnCode() {
        AtomicLong bytesRead = new AtomicLong();
        byte[] body = ("{\"name\":\"" + "a".repeat(BodySizeLimit.MAX_BODY_BYTES) + "\",\"items\":[\"box\"]}")
                .getBytes(StandardCharsets.UTF_8);

        MvcTestResult result = mvc.perform(context -> {
            MockHttpServletRequest chunked = new MockHttpServletRequest(context, "POST", ORDERS) {
                @Override
                public int getContentLength() {
                    return -1;
                }

                @Override
                public long getContentLengthLong() {
                    return -1;
                }

                @Override
                public ServletInputStream getInputStream() {
                    // DelegatingServletInputStream reads its source a byte at a time.
                    return new DelegatingServletInputStream(new ByteArrayInputStream(body) {
                        @Override
                        public synchronized int read() {
                            int read = super.read();
                            if (read >= 0) {
                                bytesRead.incrementAndGet();
                            }
                            return read;
                        }
                    });
                }
            };
            chunked.setContentType(MediaType.APPLICATION_JSON_VALUE);
            chunked.addHeader(HttpHeaders.TRANSFER_ENCODING, "chunked");
            return chunked;
        });

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.BODY_TOO_LARGE);
        assertThat(bytesRead.get()).isGreaterThan(BodySizeLimit.MAX_BODY_BYTES);
    }

    @Test
    void GivenAPathNoOperationHas_WhenTheRequestArrives_Then404NoSuchOperation() {
        MvcTestResult result =
                mvc.get().uri("/contract-error-handler-test/nowhere").exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.NO_SUCH_OPERATION);
    }

    @Test
    void GivenAMethodTheOperationDoesNotTake_WhenTheRequestArrives_Then405WithAllow() {
        MvcTestResult result =
                mvc.delete().uri("/contract-error-handler-test/orders").exchange();

        assertThat(result).hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.METHOD_NOT_ALLOWED);
        assertThat(result).headers().containsHeader(HttpHeaders.ALLOW);
    }

    @Test
    void GivenAnAcceptTheOperationCannotAnswer_WhenTheRequestArrives_Then406() {
        MvcTestResult result = mvc.get()
                .uri("/contract-error-handler-test/plans")
                .accept(MediaType.APPLICATION_XML)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_ACCEPTABLE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.NOT_ACCEPTABLE);
    }

    @Test
    void GivenAContentTypeTheOperationDoesNotRead_WhenTheRequestArrives_Then415WithAccept() {
        MvcTestResult result = mvc.post()
                .uri("/contract-error-handler-test/orders")
                .contentType(MediaType.TEXT_PLAIN)
                .content(VALID_ORDER)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(result).bodyJson().extractingPath("$.code").asString().isEqualTo(WebCodes.UNSUPPORTED_MEDIA_TYPE);
        assertThat(result).headers().containsHeader(HttpHeaders.ACCEPT);
    }

    @Test
    void GivenAValidRequest_WhenItArrives_ThenTheHandlerAnswers() {
        assertThat(postOrder(VALID_ORDER)).hasStatusOk();
    }

    @RestController
    static class ContractController {

        @InitBinder
        void readUnconvertibles(WebDataBinder binder) {
            binder.registerCustomEditor(Unconvertible.class, new UnreadableEditor());
        }

        @PostMapping(ORDERS)
        String create(@Valid @RequestBody NewOrder order) {
            return order.name();
        }

        @PutMapping("/contract-error-handler-test/plans/{id}")
        String update(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
            return id.toString();
        }

        @GetMapping(value = "/contract-error-handler-test/plans", produces = MediaType.APPLICATION_JSON_VALUE)
        List<String> plans() {
            return List.of();
        }

        @GetMapping("/contract-error-handler-test/days/{day}")
        String day(@PathVariable Day day) {
            return day.toString();
        }

        @PostMapping("/contract-error-handler-test/proofs")
        String proof(@RequestPart("proof/image") MultipartFile image) {
            return image.getName();
        }

        @GetMapping(value = "/contract-error-handler-test/reports", params = "day")
        String report() {
            return "report";
        }

        @GetMapping("/contract-error-handler-test/gone")
        String gone() {
            throw new ResponseStatusException(HttpStatus.GONE);
        }

        @GetMapping("/contract-error-handler-test/unauthorized")
        String unauthorized() {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        @GetMapping("/contract-error-handler-test/stops")
        String stops(@RequestParam("page") @Min(1) int page) {
            return String.valueOf(page);
        }

        @PostMapping(BATCHES)
        String batch(@Valid @RequestBody Batch batch) {
            return String.valueOf(batch.lines().size());
        }

        @PostMapping(LINES)
        String lines(@Valid @RequestBody List<@Valid Line> lines) {
            return String.valueOf(lines.size());
        }

        /** Tomcat's refusal of a parameter it can't decode, whose message quotes the value. */
        @GetMapping(UNDECODABLE)
        String undecodable() {
            throw new InvalidParameterException(
                    "Character decoding failed. Parameter [name] with value [" + PERSONAL_NAME + "] has been ignored.");
        }

        /** Tomcat's refusal of a form body over its cap. */
        @PostMapping(FORM_TOO_LARGE)
        String formTooLarge() {
            throw new InvalidParameterException(
                    "Parameters were not parsed because the size of the posted data was too big.",
                    HttpStatus.CONTENT_TOO_LARGE.value());
        }

        @PostMapping("/contract-error-handler-test/upload-too-large")
        String uploadTooLarge() {
            throw new MaxUploadSizeExceededException(BodySizeLimit.MAX_BODY_BYTES);
        }

        @PostMapping("/contract-error-handler-test/unreadable-upload")
        String unreadableUpload() {
            throw new MultipartException("Failed to parse multipart servlet request");
        }

        @GetMapping("/contract-error-handler-test/search")
        String search(@RequestParam("q") String query) {
            return query;
        }

        @GetMapping("/contract-error-handler-test/session")
        String session(@CookieValue("refresh") String refresh) {
            return refresh;
        }

        @PostMapping(LINES_BY_KEY)
        String linesByKey(@Valid @RequestBody Map<String, @Valid Line> lines) {
            return String.valueOf(lines.size());
        }

        /** Tomcat's refusal once the response is committed, when Spring can only ignore it. */
        @GetMapping(COMMITTED_THEN_UNDECODABLE)
        void committedThenUndecodable(HttpServletResponse response) throws IOException {
            response.getWriter().write("begun");
            response.flushBuffer();
            throw new InvalidParameterException(
                    "Character decoding failed. Parameter [name] with value [" + SENTINEL + "] has been ignored.");
        }

        @GetMapping("/contract-error-handler-test/timed-out")
        String timedOut() {
            throw new AsyncRequestTimeoutException();
        }

        @GetMapping(UNCONVERTIBLE)
        String unconvertible(@PathVariable("value") Unconvertible value) {
            return value.text();
        }

        @GetMapping(value = UNWRITABLE, produces = MediaType.APPLICATION_JSON_VALUE)
        Unwritable unwritable() {
            return new Unwritable();
        }

        /** An answer keyed by a value, holding a type Jackson refuses to write. */
        @GetMapping(value = UNDEFINED_ANSWER, produces = MediaType.APPLICATION_JSON_VALUE)
        Map<String, Undefined> undefinedAnswer() {
            return Map.of(SENTINEL, new Undefined());
        }

        /** A converter's own failure that quotes a value, wrapped in an exception of no handler's own type. */
        @GetMapping(WRAPPED_CONVERSION_FAILURE)
        String wrappedConversionFailure() {
            throw new ConversionWrapper(new HttpMessageConversionException("Type definition error: " + SENTINEL));
        }

        /** A conversion Spring can't perform, once the response is committed. */
        @GetMapping(COMMITTED_THEN_UNCONVERTIBLE)
        void committedThenUnconvertible(HttpServletResponse response) throws IOException {
            response.getWriter().write("begun");
            response.flushBuffer();
            SimpleTypeConverter converter = new SimpleTypeConverter();
            converter.registerCustomEditor(Unconvertible.class, new UnreadableEditor());
            converter.convertIfNecessary(SENTINEL, Unconvertible.class);
        }

        /** A status the contract doesn't list, whose reason quotes a value. */
        @GetMapping(GONE_QUOTING)
        String goneQuoting() {
            throw new ResponseStatusException(HttpStatus.GONE, "No plan is named " + SENTINEL);
        }

        /** The same status, once the response is committed. */
        @GetMapping(COMMITTED_THEN_GONE_QUOTING)
        void committedThenGoneQuoting(HttpServletResponse response) throws IOException {
            response.getWriter().write("begun");
            response.flushBuffer();
            throw new ResponseStatusException(HttpStatus.GONE, "No plan is named " + SENTINEL);
        }
    }

    /** A path value only an editor reads. */
    record Unconvertible(String text) {}

    /**
     * Refuses every text, and quotes it, as an editor or a converter may: Spring copies the message
     * into its own exception's, which it answers with 500.
     */
    static final class UnreadableEditor extends PropertyEditorSupport {

        @Override
        public void setAsText(String text) {
            throw new IllegalStateException("Cannot read [" + text + "]");
        }
    }

    /** An exception no handler maps by its own type, which wraps a converter's own failure. */
    static final class ConversionWrapper extends RuntimeException {

        ConversionWrapper(Throwable cause) {
            super("The answer couldn't be converted", cause);
        }
    }

    /** A type that refers to itself, which Jackson refuses to write as a bad type definition. */
    static final class Undefined {

        public Undefined getSelf() {
            return this;
        }
    }

    /** An answer that fails while it is written, with a message that quotes what it held. */
    static final class Unwritable {

        public String getName() {
            throw new IllegalStateException("Cannot write the name " + SENTINEL);
        }
    }

    record NewOrder(@Size(max = 4) String name, @NotEmpty List<String> items, Address address) {}

    /** A path value that a converter makes, as a domain factory would. */
    record Day(LocalDate value) {}

    record Batch(List<@Valid Line> lines) {}

    record Line(@NotBlank String name) {}

    record Address(String city) {}
}
