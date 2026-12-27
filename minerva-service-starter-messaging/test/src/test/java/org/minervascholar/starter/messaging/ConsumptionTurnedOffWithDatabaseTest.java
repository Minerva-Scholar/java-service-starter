package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.testing.AbstractPostgresMessagingIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@TestPropertySource(properties = {
        "spring.application.name=spaces",
        "spring.flyway.locations=classpath:db/effect",
        "spring.flyway.default-schema=" + ConsumptionTurnedOffWithDatabaseTest.SCHEMA,
        "spring.datasource.hikari.schema=" + ConsumptionTurnedOffWithDatabaseTest.SCHEMA,
        "minerva.messaging.consumer.enabled=false",
        "minerva.messaging.processed-messages.enabled=true",
        "minerva.messaging.outbox.enabled=true"
})
class ConsumptionTurnedOffWithDatabaseTest extends AbstractPostgresMessagingIntegrationTest {

    static final String SCHEMA = "without_consumption";

    private static final MessageTopic TOPIC = MessageTopic.events("spaces.room.v1");
    private static final String EVENT = "spaces.room.changed";
    private static final String KEY = "7";

    @Autowired
    private OutboxPublisher outbox;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void createsTheTablesAndPublishesWhatIsStored() {
        transactions.executeWithoutResult(transaction -> outbox.publish(TOPIC, Message.of(EVENT, KEY, Map.of())));

        assertThat(messaging.messages(TOPIC)).hasSize(1);
        assertThat(jdbcTemplate.queryForList("SELECT tablename FROM pg_tables WHERE schemaname = ?", String.class, SCHEMA))
                .contains("tb_outbox", "tb_mensagem_processada");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        TopicDeclaration topic() {
            return TopicDeclaration.of(TOPIC);
        }

        @Bean
        MessageConsumer consumer() {
            return MessageConsumer.of(TOPIC).on(EVENT, Map.class, message -> { });
        }
    }
}
