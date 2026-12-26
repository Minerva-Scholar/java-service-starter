package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MessageTopicTest {

    private static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1");

    @ParameterizedTest
    @ValueSource(strings = {"people.affiliation", "people.v1", "people.affiliation.v0", "people.affiliation.1",
            "People.affiliation.v1", "people.affiliation.activated.v1", "people..v1", "people_x.affiliation.v1", ""})
    void refusesNamesOutsideTheConvention(String name) {
        assertThatIllegalArgumentException().isThrownBy(() -> MessageTopic.events(name));
    }

    @Test
    void acceptsHyphenatedNamesAndLaterVersions() {
        assertThat(MessageTopic.events("academic-schedule.class-group.v12").name())
                .isEqualTo("academic-schedule.class-group.v12");
    }

    @ParameterizedTest
    @ValueSource(strings = {"notification.email.send", "notification.email.send-as"})
    void acceptsEventTypesOfItsEntity(String eventType) {
        assertThat(TOPIC.accepts(eventType)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"notification.email", "notification.email.", "notification.email.Send",
            "notification.sms.send", "notification.email.send.now", "notification.emails.send"})
    void refusesOtherEventTypes(String eventType) {
        assertThat(TOPIC.accepts(eventType)).isFalse();
    }
}
