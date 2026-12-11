package com.genesis_young.genesis_drop.user.service;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Human-typable random codes in Crockford Base32 (no I, L, O, U), so they survive
 * being read aloud or retyped. Input is normalized: case-insensitive, separators
 * ignored, O read as 0 and I/L as 1.
 */
final class OneTimeCodes {
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private OneTimeCodes() {
    }

    /** {@code groups} groups of {@code groupLength} characters joined by '-'; 5 bits of entropy each. */
    static String generate(int groups, int groupLength) {
        StringBuilder out = new StringBuilder();
        for (int g = 0; g < groups; g++) {
            if (g > 0) {
                out.append('-');
            }
            for (int i = 0; i < groupLength; i++) {
                out.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
            }
        }
        return out.toString();
    }

    static String normalize(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (char c : input.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == 'O') {
                out.append('0');
            } else if (c == 'I' || c == 'L') {
                out.append('1');
            } else if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z')) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
