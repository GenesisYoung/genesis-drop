package com.genesis_young.genesis_drop.user.exception;

/** Thrown when credentials or a token are invalid. Maps to 401. */
public class AuthenticationException extends RuntimeException {
    public AuthenticationException(String message) {
        super(message);
    }
}
