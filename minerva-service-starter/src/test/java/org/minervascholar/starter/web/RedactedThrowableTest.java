package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;

class RedactedThrowableTest {

    private static final String SECRET = "hunter2";
    private static final String HARMLESS_TEXT = "invalid_grant";
    private static final Duration HOSTILE_INPUT_LIMIT = Duration.ofMillis(500);

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"access_token\":\"%s\"}",
            "{\"clientSecret\" : \"%s\"}",
            "{\"password\":\"a\\\"%s\"}",
            "{\\\"password\\\":\\\"%s\\\"}",
            "{\"credentials\":[{\"id\":\"%s\"}]}",
            "{\"password\":\"%s",
            "{\"type\":\"password\",\"value\":\"%s\"}",
            "{\"field\":\"password\",\"rejectedValue\":\"%s\"}",
            "{'password': '%s'}",
            "grant_type=password&client_secret=%s&scope=openid",
            "password: a %s",
            "pwd=%s",
            "password=a,%s",
            "password=a;%s",
            "client_secret%%3D%s",
            "{\"http://schemas.example.com/ws/2008/06/identity/claims/password\":\"%s\"}",
            "<field name=\"password\" value=\"%s\"/>",
            "Authorization: Bearer %s",
            "Authorization: ApiKey %s",
            "Authorization: Digest username=\"ada\", response=\"%s\"",
            "Cookie: a=1; SID=%s",
            "Basic %s",
            "<password>%s</password>",
            "<password><![CDATA[%s]]></password>",
            "<password><v>%s</v></password>"
    })
    void masksSensitiveValues(String template) {
        assertThat(RedactedThrowable.redact(template.formatted(SECRET))).doesNotContain(SECRET);
    }

    @Test
    void masksJsonWebToken() {
        assertThat(RedactedThrowable.redact("received eyJhbGciOi.eyJzdWIi.c2ln here")).isEqualTo("received *** here");
    }

    @Test
    void keepsHarmlessText() {
        String message = "{\"error\":\"" + HARMLESS_TEXT + "\"}";

        assertThat(RedactedThrowable.redact(message)).isEqualTo(message);
    }

    @Test
    void replacesUnprintableCharacters() {
        assertThat(RedactedThrowable.redact("a\r\nb\u0085c\u2028d\u202Ee")).isEqualTo("a b c d e");
    }

    @Test
    void limitsMessageLength() {
        assertThat(RedactedThrowable.redact("a".repeat(2 * RedactedThrowable.MAX_MESSAGE_LENGTH)))
                .hasSizeLessThanOrEqualTo(RedactedThrowable.MAX_MESSAGE_LENGTH + 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"token", "\"token", "<token", "<token>", "token ", "\"token\" ", "eyJ", "\\\"", "authorization"})
    void redactsHostileInputQuickly(String fragment) {
        String message = fragment.repeat(RedactedThrowable.MAX_MESSAGE_LENGTH / fragment.length());

        assertTimeoutPreemptively(HOSTILE_INPUT_LIMIT, () -> RedactedThrowable.redact(message));
    }

    @Test
    void redactsResponseAnywhereInTheCauses() {
        Throwable response = HttpClientErrorException.create(HttpStatus.CONFLICT, "", new HttpHeaders(),
                ("{\"error\":\"" + HARMLESS_TEXT + "\",\"password\":\"" + SECRET + "\"}").getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        Throwable original = new CompletionException(response);

        Throwable logged = RedactedThrowable.forLog(original);

        assertThat(logged.getMessage()).contains(CompletionException.class.getName()).doesNotContain(SECRET);
        assertThat(logged.getStackTrace()).isEqualTo(original.getStackTrace());
        assertThat(logged.getCause().getMessage())
                .contains(String.valueOf(HttpStatus.CONFLICT.value()), HARMLESS_TEXT)
                .doesNotContain(SECRET);
    }

    @Test
    void describesResponseWithoutMessageByItsStatus() {
        Throwable response = new RestClientResponseException(null, HttpStatus.CONFLICT, "", new HttpHeaders(),
                HARMLESS_TEXT.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        assertThat(RedactedThrowable.forLog(response).getMessage())
                .contains(String.valueOf(HttpStatus.CONFLICT.value()), HARMLESS_TEXT);
    }

    @Test
    void keepsExceptionThatDoesNotCarryResponse() {
        Throwable original = new IllegalStateException(HARMLESS_TEXT, new IOException());

        assertThat(RedactedThrowable.forLog(original)).isSameAs(original);
    }
}
