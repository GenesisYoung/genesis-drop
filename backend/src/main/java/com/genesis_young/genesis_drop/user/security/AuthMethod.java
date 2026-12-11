package com.genesis_young.genesis_drop.user.security;

/** How a session was authenticated (the JWT "amr" claim). */
public enum AuthMethod {
    PASSWORD("pwd"),
    PASSKEY("passkey"),
    PAIRING("pairing"),
    RECOVERY("recovery");

    private final String claim;

    AuthMethod(String claim) {
        this.claim = claim;
    }

    public String claim() {
        return claim;
    }

    public static AuthMethod fromClaim(String value) {
        for (AuthMethod method : values()) {
            if (method.claim.equals(value)) {
                return method;
            }
        }
        // Tokens issued before the claim existed came from password or passkey login;
        // treat them as the weaker of the two.
        return PASSWORD;
    }
}
