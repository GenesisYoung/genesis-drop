package com.genesis_young.genesis_drop.user.webauthn;

/** The relying party id and the exact browser origin a ceremony is bound to. */
public record CeremonyContext(String rpId, String origin) {
}
