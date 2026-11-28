package com.s2.saga.common.messaging;

/** Poison message (e.g. unparseable JSON). Sent straight to the dead-letter topic without retries. */
public class NonRetryableMessageException extends RuntimeException {
    public NonRetryableMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
