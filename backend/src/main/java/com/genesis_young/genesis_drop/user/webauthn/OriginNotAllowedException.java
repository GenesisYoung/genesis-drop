package com.genesis_young.genesis_drop.user.webauthn;

/** The request came from an origin that is not in genesis-drop.webauthn.origins. Maps to 403. */
public class OriginNotAllowedException extends RuntimeException {
    public OriginNotAllowedException(String origin) {
        super("Origin not allowed: " + origin);
    }
}
