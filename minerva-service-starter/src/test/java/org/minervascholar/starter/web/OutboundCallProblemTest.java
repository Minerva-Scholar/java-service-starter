package org.minervascholar.starter.web;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@WebMvcTest(OutboundCallProblemTest.CallingController.class)
@Import({OutboundCallProblemTest.CallingController.class, OutboundCallProblemTest.FunctionalRoutes.class})
class OutboundCallProblemTest {

    private static final String CONTROLLER_ENDPOINT = "/outbound/controller";
    private static final String FUNCTIONAL_ENDPOINT = "/outbound/functional";
    private static final String CLIENT_PARAM = "client";
    private static final String URL_PARAM = "url";

    private static final Duration CONNECT_TIMEOUT = Duration.ofMillis(300);
    // No cliente do JDK, o tempo de leitura conta desde o início da conexão, então precisa ser maior que o de conexão.
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(1);

    private static final String LOOPBACK = "127.0.0.1";
    private static final String UNKNOWN_HOST = "missing-service.invalid";
    // Faixa reservada para documentação (RFC 5737): nenhum servidor responde nela.
    private static final String UNREACHABLE_HOST = "192.0.2.1";

    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String TYPE_GATEWAY_TIMEOUT = "gateway-timeout";
    private static final String TYPE_BAD_GATEWAY = "bad-gateway";
    private static final String DETAIL_TRY_AGAIN_LATER = "Try again later";
    private static final String DETAIL_MAY_HAVE_BEEN_COMPLETED = "may have been completed";

    private static final String NO_RESPONSE = "";
    private static final String INCOMPLETE_RESPONSE =
            "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: 100\r\n\r\npartial";
    private static final String ERROR_RESPONSE =
            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @EnumSource(Client.class)
    void respondsServiceUnavailableWhenConnectionIsRefused(Client client) throws Exception {
        int closedPort = closedPort();

        assertServiceUnavailable(CONTROLLER_ENDPOINT, client, LOOPBACK, closedPort);
    }

    @ParameterizedTest
    @EnumSource(Client.class)
    void respondsServiceUnavailableWhenHostIsUnknown(Client client) throws Exception {
        assertServiceUnavailable(CONTROLLER_ENDPOINT, client, UNKNOWN_HOST, 80);
    }

    @ParameterizedTest
    @EnumSource(Client.class)
    void respondsServiceUnavailableWhenConnectTimeoutExpires(Client client) throws Exception {
        assertServiceUnavailable(CONTROLLER_ENDPOINT, client, UNREACHABLE_HOST, 80);
    }

    @ParameterizedTest
    @EnumSource(Client.class)
    void respondsGatewayTimeoutWhenServerDoesNotRespond(Client client) throws Exception {
        try (StubServer server = new StubServer(NO_RESPONSE)) {
            assertGatewayTimeout(CONTROLLER_ENDPOINT, client, server.port());
        }
    }

    // O cliente do JDK encerra o corpo com uma IOException sem indicação de tempo esgotado, e a resposta é 502.
    @Test
    void respondsGatewayTimeoutWhenResponseBodyStalls() throws Exception {
        try (StubServer server = new StubServer(INCOMPLETE_RESPONSE)) {
            assertGatewayTimeout(CONTROLLER_ENDPOINT, Client.SIMPLE, server.port());
        }
    }

    @ParameterizedTest
    @EnumSource(Client.class)
    void respondsBadGatewayWhenServerRespondsWithError(Client client) throws Exception {
        try (StubServer server = new StubServer(ERROR_RESPONSE)) {
            call(CONTROLLER_ENDPOINT, client, LOOPBACK, server.port())
                    .andExpect(problem(HttpStatus.BAD_GATEWAY, TYPE_BAD_GATEWAY));
        }
    }

    @ParameterizedTest
    @EnumSource(Client.class)
    void convertsFailuresOfFunctionalRoutes(Client client) throws Exception {
        assertServiceUnavailable(FUNCTIONAL_ENDPOINT, client, LOOPBACK, closedPort());
        try (StubServer server = new StubServer(NO_RESPONSE)) {
            assertGatewayTimeout(FUNCTIONAL_ENDPOINT, client, server.port());
        }
    }

    private void assertServiceUnavailable(String endpoint, Client client, String host, int port) throws Exception {
        call(endpoint, client, host, port)
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE, DETAIL_TRY_AGAIN_LATER))
                .andExpect(content().string(hidesFailure(host, port)));
    }

    private void assertGatewayTimeout(String endpoint, Client client, int port) throws Exception {
        call(endpoint, client, LOOPBACK, port)
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT, DETAIL_MAY_HAVE_BEEN_COMPLETED))
                .andExpect(content().string(hidesFailure(LOOPBACK, port)));
    }

    private ResultActions call(String endpoint, Client client, String host, int port) throws Exception {
        return mockMvc.perform(get(endpoint)
                .param(CLIENT_PARAM, client.name())
                .param(URL_PARAM, "http://" + host + ":" + port + "/"));
    }

    private static Matcher<String> hidesFailure(String host, int port) {
        return allOf(
                not(containsString(host)),
                not(containsString(":" + port)),
                not(containsString("I/O error")),
                not(stringContainsInOrder("java", "Exception"))
        );
    }

    private static int closedPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK))) {
            return socket.getLocalPort();
        }
    }

    enum Client {

        JDK {
            @Override
            ClientHttpRequestFactory requestFactory() {
                JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
                factory.setReadTimeout(READ_TIMEOUT);
                return factory;
            }
        },
        SIMPLE {
            @Override
            ClientHttpRequestFactory requestFactory() {
                SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
                factory.setConnectTimeout(CONNECT_TIMEOUT);
                factory.setReadTimeout(READ_TIMEOUT);
                return factory;
            }
        };

        abstract ClientHttpRequestFactory requestFactory();

        String call(String url) {
            return RestClient.builder()
                    .requestFactory(requestFactory())
                    .build()
                    .get()
                    .uri(URI.create(url))
                    .retrieve()
                    .body(String.class);
        }
    }

    static class StubServer implements AutoCloseable {

        private final ServerSocket socket;

        StubServer(String response) throws IOException {
            socket = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK));
            Thread.ofVirtual().start(() -> respondAndWait(response));
        }

        int port() {
            return socket.getLocalPort();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }

        private void respondAndWait(String response) {
            try (Socket connection = socket.accept()) {
                connection.getInputStream().read();
                connection.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
                connection.getOutputStream().flush();
                connection.getInputStream().transferTo(OutputStream.nullOutputStream());
            } catch (IOException ignored) {
                // O cliente encerra a conexão quando o tempo de leitura acaba.
            }
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    static class CallingController {

        @GetMapping(CONTROLLER_ENDPOINT)
        String call(@RequestParam(CLIENT_PARAM) Client client, @RequestParam(URL_PARAM) String url) {
            return client.call(url);
        }
    }

    static class FunctionalRoutes {

        @Bean
        RouterFunction<ServerResponse> outboundRoute() {
            return RouterFunctions.route()
                    .GET(FUNCTIONAL_ENDPOINT, request -> ServerResponse.ok().body(
                            Client.valueOf(request.param(CLIENT_PARAM).orElseThrow())
                                    .call(request.param(URL_PARAM).orElseThrow())))
                    .build();
        }
    }
}
