package com.ledgerflow.common.exception;

/**
 * Thrown when a requested domain resource does not exist or is not visible in the current scope.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public ResourceNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
