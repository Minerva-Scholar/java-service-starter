package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextNormalizerTest {

    private static final String VALUE = "Campus Paulista";
    private static final String PADDED_VALUE = "  Campus Paulista \t";
    private static final String BLANK_VALUE = " \t ";
    private static final String EMPTY_VALUE = "";

    @Test
    void trimRemovesSurroundingWhitespace() {
        assertThat(TextNormalizer.trim(PADDED_VALUE)).isEqualTo(VALUE);
    }

    @Test
    void trimKeepsBlankAsEmptySoValidationRejectsIt() {
        assertThat(TextNormalizer.trim(BLANK_VALUE)).isEqualTo(EMPTY_VALUE);
    }

    @Test
    void trimKeepsNull() {
        assertThat(TextNormalizer.trim(null)).isNull();
    }

    @Test
    void trimToNullRemovesSurroundingWhitespace() {
        assertThat(TextNormalizer.trimToNull(PADDED_VALUE)).isEqualTo(VALUE);
    }

    @Test
    void trimToNullTurnsBlankAndEmptyIntoNull() {
        assertThat(TextNormalizer.trimToNull(BLANK_VALUE)).isNull();
        assertThat(TextNormalizer.trimToNull(EMPTY_VALUE)).isNull();
    }

    @Test
    void trimToNullKeepsNull() {
        assertThat(TextNormalizer.trimToNull(null)).isNull();
    }
}
