package com.credi.iam.infrastructure.security;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Cryptographic generator for one-time temporary passwords complying with Credi credential policy.
 *
 * <p>Every generated password contains at least 12 characters including uppercase letters,
 * lowercase letters, digits, and non-alphanumeric symbols required by the login screen.</p>
 */
@Component
public class PasswordGenerator {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%&*";
    private static final String ALL = UPPER + LOWER + DIGITS + SYMBOLS;
    private static final int DEFAULT_LENGTH = 12;

    private final SecureRandom random = new SecureRandom();

    /**
     * Constructs a cryptographic temporary password generator.
     */
    public PasswordGenerator() {
    }

    /**
     * Generates a random policy-compliant temporary password.
     *
     * @return plaintext temporary password ready to be shown once and BCrypt-hashed
     */
    public String generateTemporaryPassword() {
        List<Character> chars = new ArrayList<>(DEFAULT_LENGTH);
        chars.add(randomChar(UPPER));
        chars.add(randomChar(UPPER));
        chars.add(randomChar(LOWER));
        chars.add(randomChar(LOWER));
        chars.add(randomChar(DIGITS));
        chars.add(randomChar(DIGITS));
        chars.add(randomChar(SYMBOLS));
        chars.add(randomChar(SYMBOLS));

        while (chars.size() < DEFAULT_LENGTH) {
            chars.add(randomChar(ALL));
        }
        Collections.shuffle(chars, random);

        StringBuilder builder = new StringBuilder(DEFAULT_LENGTH);
        for (Character ch : chars) {
            builder.append(ch);
        }
        return builder.toString();
    }

    private char randomChar(String alphabet) {
        return alphabet.charAt(random.nextInt(alphabet.length()));
    }
}
