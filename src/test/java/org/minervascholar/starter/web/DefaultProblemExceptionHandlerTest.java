package org.minervascholar.starter.web;

import static org.hamcrest.Matchers.blankOrNullString;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(DefaultProblemExceptionHandlerTest.FaultyController.class)
@Import(DefaultProblemExceptionHandlerTest.FaultyController.class)
class DefaultProblemExceptionHandlerTest {

    private static final String BASE_PATH = "/test";
    private static final String VALIDATE_ENDPOINT = BASE_PATH + "/validate";
    private static final String ILLEGAL_ARGUMENT_ENDPOINT = BASE_PATH + "/illegal-argument";
    private static final String UNEXPECTED_ENDPOINT = BASE_PATH + "/unexpected";

    private static final String TYPE_VALIDATION_ERROR = "validation-error";
    private static final String TYPE_INVALID_ARGUMENT = "invalid-argument";
    private static final String TYPE_INTERNAL_ERROR = "internal-error";

    private static final String INVALID_IDENTIFIER = "id-42";
    private static final String SENSITIVE_INTERNAL_DETAIL = "sensitive-internal-detail";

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
    void hidesInternalDetailsOnUnexpectedError() throws Exception {
        mockMvc.perform(get(UNEXPECTED_ENDPOINT))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value(TYPE_INTERNAL_ERROR))
                .andExpect(jsonPath("$.detail", not(blankOrNullString())))
                .andExpect(content().string(not(containsString(SENSITIVE_INTERNAL_DETAIL))));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    record SamplePayload(@NotBlank String name) {
    }

    @RestController
    @RequestMapping(BASE_PATH)
    static class FaultyController {

        @PostMapping("/validate")
        void validate(@Valid @RequestBody SamplePayload payload) {
        }

        @GetMapping("/illegal-argument")
        void illegalArgument() {
            throw new IllegalArgumentException("Invalid identifier: " + INVALID_IDENTIFIER);
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException(SENSITIVE_INTERNAL_DETAIL);
        }
    }
}
