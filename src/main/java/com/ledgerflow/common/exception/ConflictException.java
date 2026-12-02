package com.ledgerflow.common.exception;

/**
 * Thrown when an operation conflicts with the current state or uniqueness constraints of a resource.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
