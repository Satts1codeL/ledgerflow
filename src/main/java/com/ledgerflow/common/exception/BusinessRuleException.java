package com.ledgerflow.common.exception;

/**
 * Thrown when a request is syntactically valid but violates a domain business rule.
 */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }

    public BusinessRuleException(String message, Throwable cause) {
        super(message, cause);
    }
}
