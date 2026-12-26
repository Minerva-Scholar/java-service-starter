package org.minervascholar.starter.messaging.testing;

import org.junit.jupiter.api.BeforeEach;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Import(MessagingTestConfiguration.class)
public abstract class AbstractPostgresMessagingIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    protected MessagingTestClient messaging;

    @DynamicPropertySource
    static void registerMessagingProperties(DynamicPropertyRegistry registry) {
        MessagingTestEnvironment.register(registry);
    }

    @BeforeEach
    void startMessagingTest() {
        messaging.startTest();
    }
}
