package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TopicDeclarationTest {

    private static final TopicDeclaration DECLARATION = TopicDeclaration.of(MessageTopic.events("people.affiliation.v1"));
    private static final int PARALLELISM = 5;
    private static final Duration RETENTION = Duration.ofHours(24);

    @Test
    void usesTheDefaults() {
        assertThat(DECLARATION.parallelism()).isEqualTo(3);
        assertThat(DECLARATION.retention()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    void changesOneValueAndKeepsTheOther() {
        TopicDeclaration changed = DECLARATION.withParallelism(PARALLELISM).withRetention(RETENTION);

        assertThat(changed.topic()).isEqualTo(DECLARATION.topic());
        assertThat(changed.parallelism()).isEqualTo(PARALLELISM);
        assertThat(changed.retention()).isEqualTo(RETENTION);
    }

    @Test
    void refusesInvalidValues() {
        assertThatIllegalArgumentException().isThrownBy(() -> DECLARATION.withParallelism(0));
        assertThatIllegalArgumentException().isThrownBy(() -> DECLARATION.withRetention(Duration.ZERO));
    }
}
