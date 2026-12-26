package org.minervascholar.starter.web;

import org.springframework.http.HttpStatus;

public class ServiceUnavailableException extends DomainException {

    static final String TYPE = "service-unavailable";
    static final String TITLE = "Service Unavailable";
    static final String DETAIL = "The service is temporarily unavailable. Try again later.";

    public ServiceUnavailableException() {
        this(null);
    }

    public ServiceUnavailableException(Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, TYPE, TITLE, DETAIL);
        initCause(cause);
    }
}
