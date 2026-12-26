package org.minervascholar.starter.web;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

final class RedactedThrowable extends Throwable {

    static final int MAX_MESSAGE_LENGTH = 1000;

    private static final int MAX_CAUSES = 10;
    private static final String MASK = "***";
    private static final String SENSITIVE_NAME = "(?:token|password|passwd|pwd|passphrase|senha|secret|authorization"
            + "|credential|api[-_]?key|private[-_]?key|assertion|cookie)";

    // Os limites de repetição evitam que um corpo hostil torne a busca lenta.
    private static final List<Pattern> SENSITIVE_VALUES = List.of(
            Pattern.compile("(?is)((?:" + SENSITIVE_NAME + "[^\"\\\\]{0,200}|\"value|\"rejected_?value)"
                    + "\\\\?\"\\s{0,20}:\\s{0,20})(?:[\\[{].*|\\\\?\"(?:[^\"\\\\]|\\\\.)*+\"?|[^\\s,}\\]]+)"),
            Pattern.compile("(?i)((?:authorization|cookie)\\s{0,20}[:=])[^\\r\\n]+"),
            Pattern.compile("(?i)\\b((?:Bearer|Basic) )[\\w.~+/=\\-]+"),
            Pattern.compile("(?is)(?<!</[^<>]{0,40})(" + SENSITIVE_NAME + "[^<>]{0,200}>).*?"
                    + "(?=</[^<>]{0,40}" + SENSITIVE_NAME + "|$)"),
            Pattern.compile("(?i)(" + SENSITIVE_NAME + "[\\w.\\-]{0,200}'?\\s{0,20}(?:[:=]|%3D)\\s{0,20})"
                    + "(?:\"[^\"]*\"?|'[^']*'?|[^&\"'<\\r\\n]+)"),
            Pattern.compile("(?i)(\\bvalue\\s{0,20}=\\s{0,20})(?:\"[^\"]*\"?|'[^']*'?)"),
            Pattern.compile("()eyJ[\\w\\-]+(?:\\.[\\w\\-]*)*")
    );
    private static final Pattern UNPRINTABLE = Pattern.compile("[\\p{C}\\p{Zl}\\p{Zp}]+");

    private RedactedThrowable(Throwable original, int remainingCauses) {
        super(
                original.getClass().getName() + ": " + describe(original),
                original.getCause() == null || remainingCauses == 0
                        ? null
                        : new RedactedThrowable(original.getCause(), remainingCauses - 1)
        );
        setStackTrace(original.getStackTrace());
    }

    static Throwable forLog(Throwable original) {
        boolean carriesResponse = Stream.iterate(original, cause -> cause != null, Throwable::getCause)
                .limit(MAX_CAUSES)
                .anyMatch(RestClientException.class::isInstance);
        return carriesResponse ? new RedactedThrowable(original, MAX_CAUSES) : original;
    }

    static String redact(String message) {
        if (message == null) {
            return null;
        }
        String text = message.length() > MAX_MESSAGE_LENGTH
                ? message.substring(0, MAX_MESSAGE_LENGTH) + "..."
                : message;
        for (Pattern pattern : SENSITIVE_VALUES) {
            text = pattern.matcher(text).replaceAll("$1" + MASK);
        }
        return UNPRINTABLE.matcher(text).replaceAll(" ");
    }

    private static String describe(Throwable original) {
        if (!(original instanceof RestClientResponseException response)) {
            return redact(original.getMessage());
        }
        String body = response.getResponseBodyAsString();
        String message = response.getMessage();
        if (message == null || !body.isEmpty() && message.contains(body)) {
            message = String.valueOf(response.getStatusCode().value());
        }
        return redact(message) + ", body: " + redact(body);
    }
}
