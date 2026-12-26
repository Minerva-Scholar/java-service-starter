package org.minervascholar.starter.messaging.kafka;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(properties = {
        "spring.application.name=auth",
        "spring.kafka.bootstrap-servers=" + MessagingUnavailableProblemTest.UNKNOWN_HOST + ":9092"
})
@AutoConfigureMockMvc
class MessagingUnavailableProblemTest {

    static final String UNKNOWN_HOST = "kafka.invalid";
    private static final String PUBLISH_PATH = "/auth/v1/publish";
    private static final String CHECK_PATH = "/auth/v1/check";

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @ValueSource(strings = {PUBLISH_PATH, CHECK_PATH})
    void answersServiceUnavailableWithoutTheAddress(String path) throws Exception {
        mockMvc.perform(post(path))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, "service-unavailable"))
                .andExpect(content().string(not(containsString(UNKNOWN_HOST))));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(RequestController.class)
    static class ServiceConfiguration {

        @Bean
        TopicDeclaration requestTopic() {
            return TopicDeclaration.of(RequestController.TOPIC);
        }
    }

    @RestController
    static class RequestController {

        private static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1");

        private final MessagePublisher publisher;
        private final MessagingAvailability availability;

        RequestController(MessagePublisher publisher, MessagingAvailability availability) {
            this.publisher = publisher;
            this.availability = availability;
        }

        @PostMapping(PUBLISH_PATH)
        void publish() {
            publisher.publish(TOPIC, Message.of("notification.email.send", "7", Map.of("template", "password")));
        }

        @PostMapping(CHECK_PATH)
        void check() {
            availability.requireAvailable(TOPIC);
        }
    }
}
