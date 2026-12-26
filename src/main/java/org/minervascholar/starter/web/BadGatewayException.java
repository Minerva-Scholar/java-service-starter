package org.minervascholar.starter.web;

import org.springframework.http.HttpStatus;

public class BadGatewayException extends DomainException {

    static final String TYPE = "bad-gateway";
    static final String TITLE = "Bad Gateway";
    static final String DETAIL = "The operation could not be completed because of an unexpected response from another service.";

    public BadGatewayException(Throwable cause) {
        super(HttpStatus.BAD_GATEWAY, TYPE, TITLE, DETAIL);
        initCause(cause);
    }
}
