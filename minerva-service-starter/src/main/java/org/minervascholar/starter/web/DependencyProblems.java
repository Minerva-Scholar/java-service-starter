package org.minervascholar.starter.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

final class DependencyProblems {

    private static final Logger log = LoggerFactory.getLogger(DependencyProblems.class);

    private DependencyProblems() {
    }

    static ProblemDetail serviceUnavailable(Exception exception) {
        log.error("Dependency unavailable during request processing", RedactedThrowable.forLog(exception));
        return ProblemDetails.of(
                HttpStatus.SERVICE_UNAVAILABLE,
                ServiceUnavailableException.TYPE,
                ServiceUnavailableException.TITLE,
                ServiceUnavailableException.DETAIL
        );
    }

    static ProblemDetail badGateway(Exception exception) {
        log.error("Unexpected response from another service", RedactedThrowable.forLog(exception));
        return ProblemDetails.of(
                HttpStatus.BAD_GATEWAY,
                BadGatewayException.TYPE,
                BadGatewayException.TITLE,
                BadGatewayException.DETAIL
        );
    }

    static ProblemDetail propagated(InternalServiceException exception, ProblemDetail problem) {
        if (exception.getStatusCode().is5xxServerError()) {
            log.error("Failure propagated from an internal service", RedactedThrowable.forLog(exception));
        }
        return problem;
    }

    static ProblemDetail gatewayTimeout(Exception exception) {
        log.error("Dependency did not respond in time during request processing", RedactedThrowable.forLog(exception));
        return ProblemDetails.of(
                HttpStatus.GATEWAY_TIMEOUT,
                "gateway-timeout",
                "Gateway Timeout",
                "The operation did not finish in time and may have been completed. Check the result before trying again."
        );
    }
}
