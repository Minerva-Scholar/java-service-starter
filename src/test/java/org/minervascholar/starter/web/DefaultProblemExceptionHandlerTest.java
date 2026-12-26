package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(OutputCaptureExtension.class)
@WebMvcTest(DefaultProblemExceptionHandlerTest.FaultyController.class)
@Import(DefaultProblemExceptionHandlerTest.FaultyController.class)
class DefaultProblemExceptionHandlerTest {

    private static final String BASE_PATH = "/test";
    private static final String VALIDATE_ENDPOINT = BASE_PATH + "/validate";
    private static final String ILLEGAL_ARGUMENT_ENDPOINT = BASE_PATH + "/illegal-argument";
    private static final String UNEXPECTED_ENDPOINT = BASE_PATH + "/unexpected";
    private static final String ITEM_BY_ID_ENDPOINT = BASE_PATH + "/items/{id}";
    private static final String SEARCH_ENDPOINT = BASE_PATH + "/search";
    private static final String UNKNOWN_ENDPOINT = BASE_PATH + "/does-not-exist";
    private static final String DOMAIN_ENDPOINT = BASE_PATH + "/domain";
    private static final String DATA_INTEGRITY_ENDPOINT = BASE_PATH + "/data-integrity";
    private static final String SERVICE_UNAVAILABLE_ENDPOINT = BASE_PATH + "/service-unavailable";

    private static final String TYPE_VALIDATION_ERROR = "validation-error";
    private static final String TYPE_INVALID_ARGUMENT = "invalid-argument";
    private static final String TYPE_INTERNAL_ERROR = "internal-error";
    private static final String TYPE_NOT_FOUND = "not-found";
    private static final String TYPE_METHOD_NOT_ALLOWED = "method-not-allowed";
    private static final String TYPE_BAD_REQUEST = "bad-request";
    private static final String TYPE_UNSUPPORTED_MEDIA_TYPE = "unsupported-media-type";
    private static final String TYPE_CONFLICT = "conflict";
    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String TYPE_ENROLLMENT_CLOSED = "enrollment-closed";
    private static final String TITLE_ENROLLMENT_CLOSED = "Enrollment Closed";
    private static final String DETAIL_ENROLLMENT_CLOSED = "Enrollment for class 42 is closed.";

    private static final String INVALID_IDENTIFIER = "id-42";
    private static final String INVALID_LONG_PATH_VAR = "not-a-number";
    private static final String REQUIRED_QUERY_PARAM = "q";
    private static final String SENSITIVE_INTERNAL_DETAIL = "sensitive-internal-detail";
    private static final String INTERNAL_CONSTRAINT_NAME = "uk_enrollment_student_class";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsProblemDetailOnValidationError() throws Exception {
        mockMvc.perform(post(VALIDATE_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_VALIDATION_ERROR))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())))
                .andExpect(jsonPath("$.errors.name").exists());
    }

    @Test
    void returnsProblemDetailOnIllegalArgument() throws Exception {
        mockMvc.perform(get(ILLEGAL_ARGUMENT_ENDPOINT))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_INVALID_ARGUMENT))
                .andExpect(jsonPath("$.detail", containsString(INVALID_IDENTIFIER)));
    }

    @Test
    void returnsNotFoundForUnknownRoute() throws Exception {
        mockMvc.perform(get(UNKNOWN_ENDPOINT))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_NOT_FOUND))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())));
    }

    @Test
    void returnsMethodNotAllowedForUnsupportedHttpMethod() throws Exception {
        mockMvc.perform(delete(VALIDATE_ENDPOINT))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_METHOD_NOT_ALLOWED))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())));
    }

    @Test
    void returnsBadRequestOnPathVariableTypeMismatch() throws Exception {
        mockMvc.perform(get(ITEM_BY_ID_ENDPOINT, INVALID_LONG_PATH_VAR))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_BAD_REQUEST))
                .andExpect(jsonPath("$.detail", containsString("id")));
    }

    @Test
    void returnsBadRequestOnMissingQueryParameter() throws Exception {
        mockMvc.perform(get(SEARCH_ENDPOINT))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_BAD_REQUEST))
                .andExpect(jsonPath("$.detail", containsString(REQUIRED_QUERY_PARAM)));
    }

    @Test
    void returnsBadRequestOnMalformedJsonBody() throws Exception {
        mockMvc.perform(post(VALIDATE_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_BAD_REQUEST))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())));
    }

    @Test
    void returnsUnsupportedMediaTypeForInvalidContentType() throws Exception {
        mockMvc.perform(post(VALIDATE_ENDPOINT)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_UNSUPPORTED_MEDIA_TYPE))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())));
    }

    @Test
    void hidesInternalDetailsOnUnexpectedError() throws Exception {
        mockMvc.perform(get(UNEXPECTED_ENDPOINT))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_INTERNAL_ERROR))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())))
                .andExpect(content().string(not(containsString(SENSITIVE_INTERNAL_DETAIL))));
    }

    @Test
    void mapsDomainExceptionToItsOwnProblemDetail() throws Exception {
        mockMvc.perform(get(DOMAIN_ENDPOINT))
                .andExpect(status().is(HttpStatus.UNPROCESSABLE_CONTENT.value()))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_ENROLLMENT_CLOSED))
                .andExpect(jsonPath("$.title").value(TITLE_ENROLLMENT_CLOSED))
                .andExpect(jsonPath("$.detail").value(DETAIL_ENROLLMENT_CLOSED));
    }

    @Test
    void mapsDataIntegrityViolationToConflictWithoutLeakingConstraint() throws Exception {
        mockMvc.perform(get(DATA_INTEGRITY_ENDPOINT))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_CONFLICT))
                .andExpect(content().string(not(containsString(INTERNAL_CONSTRAINT_NAME))));
    }

    @Test
    void mapsServiceUnavailableExceptionWithoutLeakingCauseAndLogsIt(CapturedOutput output) throws Exception {
        mockMvc.perform(get(SERVICE_UNAVAILABLE_ENDPOINT))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_SERVICE_UNAVAILABLE))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())))
                .andExpect(content().string(not(containsString(SENSITIVE_INTERNAL_DETAIL))));

        assertThat(output).contains(ServiceUnavailableException.class.getName(), SENSITIVE_INTERNAL_DETAIL);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    record SamplePayload(@NotBlank String name) {
    }

    static class EnrollmentClosedException extends DomainException {

        EnrollmentClosedException() {
            super(HttpStatus.UNPROCESSABLE_CONTENT, TYPE_ENROLLMENT_CLOSED, TITLE_ENROLLMENT_CLOSED, DETAIL_ENROLLMENT_CLOSED);
        }
    }

    @RestController
    @RequestMapping(BASE_PATH)
    static class FaultyController {

        @PostMapping("/validate")
        void validate(@Valid @RequestBody SamplePayload payload) {
        }

        @GetMapping("/items/{id}")
        Long item(@PathVariable Long id) {
            return id;
        }

        @GetMapping("/search")
        String search(@RequestParam(REQUIRED_QUERY_PARAM) String query) {
            return query;
        }

        @GetMapping("/illegal-argument")
        void illegalArgument() {
            throw new IllegalArgumentException("Invalid identifier: " + INVALID_IDENTIFIER);
        }

        @GetMapping("/domain")
        void domain() {
            throw new EnrollmentClosedException();
        }

        @GetMapping("/data-integrity")
        void dataIntegrity() {
            throw new DataIntegrityViolationException("duplicate key violates " + INTERNAL_CONSTRAINT_NAME);
        }

        @GetMapping("/service-unavailable")
        void serviceUnavailable() {
            throw new ServiceUnavailableException(new IllegalStateException(SENSITIVE_INTERNAL_DETAIL));
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException(SENSITIVE_INTERNAL_DETAIL);
        }
    }
}
