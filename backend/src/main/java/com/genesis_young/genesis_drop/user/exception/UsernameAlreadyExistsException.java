package com.genesis_young.genesis_drop.user.exception;

/** Thrown when registering a username that is taken. Maps to 409. */
public class UsernameAlreadyExistsException extends RuntimeException {
    public UsernameAlreadyExistsException(String username) {
        super("Username '" + username + "' is already taken");
    }
}
