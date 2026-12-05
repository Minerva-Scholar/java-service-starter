package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = ObservabilityContextFilterTest.SampleController.class)
@Import(ObservabilityContextFilterTest.SampleController.class)
class ObservabilityContextFilterTest {

    private static final String ENDPOINT = "/test/observability";
    private static final String REQUEST_ID = "req-abc-123";
    private static final String USER_ID = "usr-xyz-999";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void populatesMdcAndEchoesRequestIdForAuthenticatedRequests() throws Exception {
        mockMvc.perform(get(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID)
                        .header(RequestContextExtractor.HEADER_USER_ID, USER_ID))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(jsonPath("$.requestId", is(REQUEST_ID)))
                .andExpect(jsonPath("$.userId", is(USER_ID)));

        assertThat(MDC.get(ObservabilityContextFilter.MDC_REQUEST_ID)).isNull();
        assertThat(MDC.get(ObservabilityContextFilter.MDC_USER_ID)).isNull();
    }

    @Test
    void populatesOnlyRequestIdWhenUserIdIsAbsent() throws Exception {
        mockMvc.perform(get(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(jsonPath("$.requestId", is(REQUEST_ID)))
                .andExpect(jsonPath("$.userId").doesNotExist());

        assertThat(MDC.get(ObservabilityContextFilter.MDC_REQUEST_ID)).isNull();
        assertThat(MDC.get(ObservabilityContextFilter.MDC_USER_ID)).isNull();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    static class SampleController {

        @GetMapping(ENDPOINT)
        Map<String, String> inspectMdc() {
            Map<String, String> values = new LinkedHashMap<>();
            String requestId = MDC.get(ObservabilityContextFilter.MDC_REQUEST_ID);
            String userId = MDC.get(ObservabilityContextFilter.MDC_USER_ID);
            if (requestId != null) {
                values.put(ObservabilityContextFilter.MDC_REQUEST_ID, requestId);
            }
            if (userId != null) {
                values.put(ObservabilityContextFilter.MDC_USER_ID, userId);
            }
            return values;
        }
    }
}
