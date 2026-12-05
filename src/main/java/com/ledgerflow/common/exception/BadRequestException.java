package com.ledgerflow.common.exception;

/**
 * Thrown when client-supplied request parameters or query options are invalid.
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }

    public BadRequestException(String message, Throwable cause) {
        super(message, cause);
    }
}
