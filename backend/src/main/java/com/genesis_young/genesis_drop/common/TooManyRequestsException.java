package com.genesis_young.genesis_drop.common;

/** Maps to HTTP 429. */
public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException() {
        super("Too many attempts. Wait a few minutes and try again.");
    }
}
