package org.minervascholar.starter.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.web.BadGatewayException;
import org.minervascholar.starter.web.InternalServiceException;
import org.minervascholar.starter.web.RequestContextExtractor;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;

@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "spring.application.name=client",
        "minerva.http-client.read-timeout=" + RestClientFactoryTest.READ_TIMEOUT_MILLIS + "ms"
})
@AutoConfigureMockMvc
class RestClientFactoryTest {

    static final int READ_TIMEOUT_MILLIS = 1000;

    private static final String CALL_ENDPOINT = "/client/call";
    private static final String ANONYMOUS_ENDPOINT = "/client/anonymous";
    private static final String AUTHENTICATION_ENDPOINT = "/client/authentication";
    private static final int GATEWAY_AUTHENTICATION_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;
    private static final String CLIENT_PARAM = "client";
    private static final String URL_PARAM = "url";

    private static final String FAST_PATH = "/fast";
    private static final String SLOW_PATH = "/slow";
    private static final String FAILURE_PATH = "/failure";
    private static final String REDIRECT_PATH = "/redirect";
    private static final int SLOW_RESPONSE_MILLIS = 2 * READ_TIMEOUT_MILLIS;

    private static final String HEADER_TRACEPARENT = "traceparent";
    private static final String TRACE_ID = "0af7651916cd43dd8448eb211c80319c";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-b7ad6b7169203331-01";
    private static final String REQUEST_ID = "request-42";
    private static final String USER_ID = "00000000-0000-0000-0000-000000000042";
    private static final String OTHER_USER_ID = "00000000-0000-0000-0000-000000000043";
    private static final String USER_EMAIL = "ada@minerva.test";
    private static final String ACCOUNT_TYPE = "STAFF";
    private static final String PROFILES = "profile:student profile:academic:monitor";
    private static final List<String> CONTEXT_HEADERS = List.of(
            RequestContextExtractor.HEADER_REQUEST_ID,
            RequestContextExtractor.HEADER_USER_ID,
            RequestContextExtractor.HEADER_USER_EMAIL,
            RequestContextExtractor.HEADER_ACCOUNT_TYPE,
            RequestContextExtractor.HEADER_USER_PROFILES);

    private static final String TYPE_ROOM = "room-problem";
    private static final String TITLE_ROOM = "Room Problem";
    private static final String DETAIL_ROOM = "Room 42 has a problem.";
    private static final String INTERNAL_ROUTE = "/spaces/v1/internal/rooms/42";
    private static final String FIELD_ERROR = "must not be blank";
    private static final String TYPE_BAD_GATEWAY = "bad-gateway";
    private static final String TYPE_GATEWAY_TIMEOUT = "gateway-timeout";
    private static final String INVALID_CONTENT_TYPE = "invalid";
    private static final String UPSTREAM_CONTENT = "upstream-content";
    private static final String REQUEST_BODY = "client_secret=hunter2";
    private static final String UPSTREAM_SECRET = "hunter2";
    private static final String ACCENTED_CONTENT = "requisição inválida";
    private static final String LATIN_JSON_CONTENT_TYPE = "application/json;charset=ISO-8859-1";
    private static final byte[] NO_BODY = {};

    private final AtomicReference<Headers> receivedHeaders = new AtomicReference<>();
    private final AtomicInteger receivedRequests = new AtomicInteger();
    private final List<String> receivedBodies = new CopyOnWriteArrayList<>();

    private volatile int failureStatus;
    private volatile String failureContentType;
    private volatile byte[] failureBody;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RestClientFactory restClientFactory;

    @Autowired
    private RestClient.Builder springBuilder;

    @Autowired
    private RecordedSpans recordedSpans;

    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        recordedSpans.clear();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        handle(FAST_PATH, () -> new Reply(HttpStatus.NO_CONTENT.value(), null, null, NO_BODY));
        handle(SLOW_PATH, () -> {
            pause();
            return new Reply(HttpStatus.NO_CONTENT.value(), null, null, NO_BODY);
        });
        handle(FAILURE_PATH, () -> new Reply(failureStatus, HttpHeaders.CONTENT_TYPE, failureContentType, failureBody));
        handle(REDIRECT_PATH, () -> new Reply(HttpStatus.TEMPORARY_REDIRECT.value(), HttpHeaders.LOCATION, FAST_PATH, NO_BODY));
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void internalClientForwardsContextOfTheCurrentRequest() throws Exception {
        mockMvc.perform(withContext(call(Client.INTERNAL, FAST_PATH), PROFILES)).andExpect(status().isOk());

        assertReceived(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID);
        assertReceived(RequestContextExtractor.HEADER_USER_ID, USER_ID);
        assertReceived(RequestContextExtractor.HEADER_USER_EMAIL, USER_EMAIL);
        assertReceived(RequestContextExtractor.HEADER_ACCOUNT_TYPE, ACCOUNT_TYPE);
        assertReceived(RequestContextExtractor.HEADER_USER_PROFILES, PROFILES);
        assertContinuedTrace();
    }

    @Test
    void internalClientForwardsEmptyProfilesAsEmpty() throws Exception {
        mockMvc.perform(withContext(call(Client.INTERNAL, FAST_PATH), "")).andExpect(status().isOk());

        assertReceived(RequestContextExtractor.HEADER_USER_PROFILES, "");
    }

    @Test
    void internalClientOmitsMissingHeaders() throws Exception {
        mockMvc.perform(call(Client.INTERNAL, FAST_PATH)).andExpect(status().isOk());

        assertNoContextHeaders();
    }

    @Test
    void internalClientOmitsContextOutsideRequest() {
        callOutsideRequest();

        assertNoContextHeaders();
        assertThat(receivedHeaders.get().getFirst(HEADER_TRACEPARENT)).isNotBlank();
    }

    @Test
    void internalClientForwardsRequestIdOfTheLogContextOutsideRequest() {
        try (MDC.MDCCloseable ignored = MDC.putCloseable(RequestIdFilter.MDC_REQUEST_ID, REQUEST_ID)) {
            callOutsideRequest();
        }

        assertReceived(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID);
        assertThat(receivedHeaders.get().get(RequestContextExtractor.HEADER_USER_ID)).isNull();
    }

    @Test
    void internalClientForwardsRequestIdDuringGatewayAuthentication() throws Exception {
        mockMvc.perform(get(AUTHENTICATION_ENDPOINT)
                        .param(URL_PARAM, serverUrl() + FAST_PATH)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(status().isOk());

        assertReceived(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID);
    }

    @Test
    void externalClientSendsNoContext() throws Exception {
        mockMvc.perform(withContext(call(Client.EXTERNAL, FAST_PATH), PROFILES)).andExpect(status().isOk());

        assertNoContextHeaders();
        assertContinuedTrace();
    }

    @Test
    void springBuilderStaysUnchanged() throws Exception {
        mockMvc.perform(withContext(call(Client.SPRING, FAST_PATH), PROFILES)).andExpect(status().isOk());
        assertNoContextHeaders();

        springBuilder.baseUrl(serverUrl()).build().get().uri(SLOW_PATH).retrieve().toBodilessEntity();
        receivedRequests.set(0);
        mockMvc.perform(call(Client.SPRING, REDIRECT_PATH)).andExpect(status().isOk());
        assertThat(receivedRequests).hasValue(2);
    }

    @ParameterizedTest
    @EnumSource(names = {"INTERNAL", "EXTERNAL"})
    void convertsReadTimeoutToGatewayTimeoutWithoutRetrying(Client client) throws Exception {
        mockMvc.perform(call(client, SLOW_PATH))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT));

        assertThat(receivedRequests).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404, 409, 422, 500, 503})
    void propagatesProblemOfInternalService(int status) throws Exception {
        replyWith(status, MediaType.APPLICATION_PROBLEM_JSON_VALUE, problemBody(status, ""));

        mockMvc.perform(call(Client.INTERNAL, FAILURE_PATH))
                .andExpect(problem(HttpStatus.valueOf(status), TYPE_ROOM, DETAIL_ROOM))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.title").value(TITLE_ROOM))
                .andExpect(jsonPath("$.instance").value(CALL_ENDPOINT))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(content().string(not(containsString(INTERNAL_ROUTE))));
    }

    @Test
    void propagatesFieldErrorsOfInternalService() throws Exception {
        replyWith(400, MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                problemBody(400, ",\"errors\":{\"name\":\"" + FIELD_ERROR + "\"},\"trace\":\"" + UPSTREAM_CONTENT + "\""));

        mockMvc.perform(call(Client.INTERNAL, FAILURE_PATH))
                .andExpect(problem(HttpStatus.BAD_REQUEST, TYPE_ROOM, DETAIL_ROOM))
                .andExpect(jsonPath("$.errors.name").value(FIELD_ERROR))
                .andExpect(jsonPath("$.instance").value(CALL_ENDPOINT))
                .andExpect(content().string(not(containsString(UPSTREAM_CONTENT))));
    }

    @ParameterizedTest
    @CsvSource({
            "404, text/html, <html>upstream-content</html>",
            "500, application/json, '{\"message\":\"upstream-content\"}'",
            "400, application/problem+json, upstream-content",
            "400, application/problem+json, '{\"type\":\"not a uri\",\"detail\":\"upstream-content\"}'",
            "400, invalid, upstream-content",
            "200, invalid, upstream-content"
    })
    void hidesInternalResponseOutsideTheStandard(
            int status,
            String contentType,
            String body,
            CapturedOutput output
    ) throws Exception {
        replyWith(status, contentType, body);

        assertBadGateway(call(Client.INTERNAL, FAILURE_PATH));

        if (status != HttpStatus.OK.value()) {
            assertThat(output).contains(status + " from ", "GET " + FAILURE_PATH, UPSTREAM_CONTENT);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 404, 500, 503})
    void hidesUntreatedExternalFailureAndRedactsTheLog(int status, CapturedOutput output) throws Exception {
        replyWith(status, MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                "{\"detail\":\"" + UPSTREAM_CONTENT + "\",\"password\":\"" + UPSTREAM_SECRET + "\"}");

        assertBadGateway(call(Client.EXTERNAL, FAILURE_PATH));

        assertThat(output).contains(String.valueOf(status), UPSTREAM_CONTENT).doesNotContain(UPSTREAM_SECRET);
    }

    @Test
    void anonymizesInternalFailureChosenByTheService(CapturedOutput output) throws Exception {
        replyWith(409, MediaType.APPLICATION_PROBLEM_JSON_VALUE, problemBody(409, ""));

        assertBadGateway(get(ANONYMOUS_ENDPOINT).param(URL_PARAM, serverUrl() + FAILURE_PATH))
                .andExpect(content().string(not(containsString(TYPE_ROOM))));

        assertThat(output).contains(DETAIL_ROOM);
    }

    @ParameterizedTest
    @EnumSource(names = {"INTERNAL", "EXTERNAL"})
    void keepsResponseBodyOutOfTheTrace(Client client) throws Exception {
        replyWith(409, MediaType.APPLICATION_PROBLEM_JSON_VALUE, "{\"detail\":\"" + UPSTREAM_CONTENT + "\"}");

        mockMvc.perform(withContext(call(client, FAILURE_PATH), PROFILES));

        assertThat(recordedSpans.exceptionMessages())
                .isNotEmpty()
                .noneMatch(message -> message.contains(UPSTREAM_CONTENT));
    }

    @ParameterizedTest
    @EnumSource(names = {"INTERNAL", "EXTERNAL"})
    void prefersStatusHandlerOfTheService(Client client) {
        replyWith(404, MediaType.APPLICATION_PROBLEM_JSON_VALUE, problemBody(404, ""));
        Consumer<RestClient.Builder> customizer = builder -> builder
                .baseUrl(serverUrl())
                .defaultStatusHandler(HttpStatusCode::is4xxClientError, (request, response) -> {
                    throw new ServiceFailure();
                });
        RestClient restClient = client == Client.INTERNAL
                ? restClientFactory.internal(customizer)
                : restClientFactory.external(customizer);

        assertThatThrownBy(() -> restClient.get().uri(FAILURE_PATH).retrieve().toBodilessEntity())
                .isInstanceOf(ServiceFailure.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 404, 500})
    void externalResponseWithInvalidContentTypeIsNotAnErrorOfTheUser(int status) throws Exception {
        replyWith(status, INVALID_CONTENT_TYPE, UPSTREAM_CONTENT);

        assertBadGateway(call(Client.EXTERNAL, FAILURE_PATH));
    }

    @Test
    void externalFailureWithoutBodyIsReadAsNull() {
        replyWith(401, MediaType.APPLICATION_JSON_VALUE, "");
        RestClient restClient = restClientFactory.external(builder -> builder.baseUrl(serverUrl()));

        assertThatThrownBy(() -> restClient.get().uri(FAILURE_PATH).retrieve().toBodilessEntity())
                .isInstanceOfSatisfying(HttpClientErrorException.Unauthorized.class, exception ->
                        assertThat(exception.getResponseBodyAs(UpstreamError.class)).isNull());
    }

    @Test
    void externalFailureKeepsSpringTypeAndReadableBody() {
        replyWith(404, MediaType.APPLICATION_JSON_VALUE, "{\"error\":\"" + UPSTREAM_CONTENT + "\"}");
        RestClient restClient = restClientFactory.external(builder -> builder.baseUrl(serverUrl()));

        assertThatThrownBy(() -> restClient.get().uri(FAILURE_PATH).retrieve().toBodilessEntity())
                .isInstanceOfSatisfying(HttpClientErrorException.NotFound.class, exception ->
                        assertThat(exception.getResponseBodyAs(UpstreamError.class))
                                .isEqualTo(new UpstreamError(UPSTREAM_CONTENT)));
    }

    @Test
    void externalFailureIsReadWithTheCharsetOfTheResponse() {
        replyWith(400, LATIN_JSON_CONTENT_TYPE,
                ("{\"error\":\"" + ACCENTED_CONTENT + "\"}").getBytes(StandardCharsets.ISO_8859_1));
        RestClient restClient = restClientFactory.external(builder -> builder.baseUrl(serverUrl()));

        assertThatThrownBy(() -> restClient.get().uri(FAILURE_PATH).retrieve().toBodilessEntity())
                .isInstanceOfSatisfying(HttpClientErrorException.BadRequest.class, exception ->
                        assertThat(exception.getResponseBodyAs(UpstreamError.class))
                                .isEqualTo(new UpstreamError(ACCENTED_CONTENT)));
    }

    @Test
    void identityOfTheRequestReplacesHeaderSetByTheService() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_ID, USER_ID);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            restClientFactory.internal(builder -> builder.baseUrl(serverUrl()))
                    .get()
                    .uri(FAST_PATH)
                    .header(RequestContextExtractor.HEADER_USER_ID, OTHER_USER_ID)
                    .retrieve()
                    .toBodilessEntity();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }

        assertReceived(RequestContextExtractor.HEADER_USER_ID, USER_ID);
    }

    @ParameterizedTest
    @EnumSource(names = {"INTERNAL", "EXTERNAL"})
    void doesNotFollowRedirect(Client client) throws Exception {
        assertBadGateway(withContext(call(client, REDIRECT_PATH), PROFILES));

        assertThat(receivedRequests).hasValue(1);
    }

    @Test
    void externalClientDoesNotResendBodyOnRedirect() {
        RestClient restClient = restClientFactory.external(builder -> builder.baseUrl(serverUrl()));

        assertThatThrownBy(() -> restClient.post().uri(REDIRECT_PATH).body(REQUEST_BODY).retrieve().toBodilessEntity())
                .isInstanceOfSatisfying(RestClientResponseException.class, exception ->
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.TEMPORARY_REDIRECT));
        assertThat(receivedBodies).containsExactly(REQUEST_BODY);
    }

    @Test
    void externalClientFollowsRedirectWhenTheServiceAsksForIt() {
        RestClient restClient = restClientFactory.external(builder -> builder
                .baseUrl(serverUrl())
                .requestFactory(ClientHttpRequestFactoryBuilder.detect()
                        .build(HttpClientSettings.defaults().withRedirects(HttpRedirects.FOLLOW))));

        restClient.post().uri(REDIRECT_PATH).body(REQUEST_BODY).retrieve().toBodilessEntity();

        assertThat(receivedBodies).containsExactly(REQUEST_BODY, REQUEST_BODY);
    }

    private ResultActions assertBadGateway(MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request)
                .andExpect(problem(HttpStatus.BAD_GATEWAY, TYPE_BAD_GATEWAY))
                .andExpect(content().string(not(containsString(UPSTREAM_CONTENT))));
    }

    private void assertReceived(String header, String value) {
        assertThat(receivedHeaders.get().get(header)).containsExactly(value);
    }

    private void assertNoContextHeaders() {
        CONTEXT_HEADERS.forEach(header -> assertThat(receivedHeaders.get().get(header)).as(header).isNull());
    }

    private void assertContinuedTrace() {
        assertThat(receivedHeaders.get().getFirst(HEADER_TRACEPARENT)).contains(TRACE_ID).isNotEqualTo(TRACEPARENT);
    }

    private void callOutsideRequest() {
        restClientFactory.internal(builder -> builder.baseUrl(serverUrl()))
                .get().uri(FAST_PATH).retrieve().toBodilessEntity();
    }

    private MockHttpServletRequestBuilder call(Client client, String path) {
        return get(CALL_ENDPOINT).param(CLIENT_PARAM, client.name()).param(URL_PARAM, serverUrl() + path);
    }

    private static MockHttpServletRequestBuilder withContext(MockHttpServletRequestBuilder request, String profiles) {
        return request
                .header(HEADER_TRACEPARENT, TRACEPARENT)
                .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID)
                .header(RequestContextExtractor.HEADER_USER_ID, USER_ID)
                .header(RequestContextExtractor.HEADER_USER_EMAIL, USER_EMAIL)
                .header(RequestContextExtractor.HEADER_ACCOUNT_TYPE, ACCOUNT_TYPE)
                .header(RequestContextExtractor.HEADER_USER_PROFILES, profiles);
    }

    private void replyWith(int status, String contentType, String body) {
        replyWith(status, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    private void replyWith(int status, String contentType, byte[] body) {
        failureStatus = status;
        failureContentType = contentType;
        failureBody = body;
    }

    private static String problemBody(int status, String extraFields) {
        return """
                {"type":"%s","title":"%s","status":%d,"detail":"%s","instance":"%s"%s}
                """.formatted(TYPE_ROOM, TITLE_ROOM, status, DETAIL_ROOM, INTERNAL_ROUTE, extraFields);
    }

    private String serverUrl() {
        return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
    }

    private void handle(String path, Supplier<Reply> reply) {
        server.createContext(path, exchange -> {
            receivedRequests.incrementAndGet();
            receivedHeaders.set(exchange.getRequestHeaders());
            receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Reply answer = reply.get();
            byte[] body = answer.body();
            if (answer.headerName() != null) {
                exchange.getResponseHeaders().add(answer.headerName(), answer.headerValue());
            }
            exchange.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private static void pause() {
        try {
            Thread.sleep(SLOW_RESPONSE_MILLIS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private record Reply(int status, String headerName, String headerValue, byte[] body) {
    }

    private record UpstreamError(String error) {
    }

    private static class ServiceFailure extends RuntimeException {
    }

    static class RecordedSpans implements SpanProcessor {

        private final List<ReadableSpan> spans = new CopyOnWriteArrayList<>();

        List<String> exceptionMessages() {
            return spans.stream()
                    .flatMap(span -> span.toSpanData().getEvents().stream())
                    .map(event -> event.getAttributes().get(AttributeKey.stringKey("exception.message")))
                    .filter(Objects::nonNull)
                    .toList();
        }

        void clear() {
            spans.clear();
        }

        @Override
        public void onStart(Context parentContext, ReadWriteSpan span) {
        }

        @Override
        public boolean isStartRequired() {
            return false;
        }

        @Override
        public void onEnd(ReadableSpan span) {
            spans.add(span);
        }

        @Override
        public boolean isEndRequired() {
            return true;
        }
    }

    enum Client {
        INTERNAL,
        EXTERNAL,
        SPRING
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({CallingController.class, AuthenticationFilter.class, RecordedSpans.class})
    static class TestApplication {
    }

    @Order(GATEWAY_AUTHENTICATION_ORDER)
    static class AuthenticationFilter extends OncePerRequestFilter {

        private final RestClientFactory restClientFactory;

        AuthenticationFilter(RestClientFactory restClientFactory) {
            this.restClientFactory = restClientFactory;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !AUTHENTICATION_ENDPOINT.equals(request.getRequestURI());
        }

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain
        ) {
            restClientFactory.internal(builder -> { }).get()
                    .uri(request.getParameter(URL_PARAM)).retrieve().toBodilessEntity();
        }
    }

    @RestController
    static class CallingController {

        private final RestClientFactory restClientFactory;
        private final RestClient.Builder springBuilder;

        CallingController(RestClientFactory restClientFactory, RestClient.Builder springBuilder) {
            this.restClientFactory = restClientFactory;
            this.springBuilder = springBuilder;
        }

        @GetMapping(CALL_ENDPOINT)
        void call(@RequestParam(CLIENT_PARAM) Client client, @RequestParam(URL_PARAM) String url) {
            RestClient restClient = switch (client) {
                case INTERNAL -> restClientFactory.internal(builder -> { });
                case EXTERNAL -> restClientFactory.external(builder -> { });
                case SPRING -> springBuilder.build();
            };
            restClient.get().uri(url).retrieve().toEntity(UpstreamError.class);
        }

        @GetMapping(ANONYMOUS_ENDPOINT)
        void callAnonymously(@RequestParam(URL_PARAM) String url) {
            try {
                restClientFactory.internal(builder -> { }).get().uri(url).retrieve().toBodilessEntity();
            } catch (InternalServiceException exception) {
                throw new BadGatewayException(exception);
            }
        }
    }
}
