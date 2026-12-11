package org.minervascholar.starter.web;

public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
