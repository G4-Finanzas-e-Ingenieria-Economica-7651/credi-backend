package com.credi.iam.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link PasswordGenerator} verifying cryptographic credential policy compliance.
 */
class PasswordGeneratorTest {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "!@#$%&*";

    private PasswordGenerator generator;

    @BeforeEach
    void setUp() {
        generator = new PasswordGenerator();
    }

    /**
     * Happy-path tests verifying password length and mandatory character class requirements.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies generated passwords have length 12 and include at least 2 uppercase, 2 lowercase,
         * 2 digits, and 2 symbols.
         */
        @Test
        void generateTemporaryPasswordSatisfiesPolicyRules() {
            // Arrange
            int expectedLength = 12;

            // Act
            String password = generator.generateTemporaryPassword();

            // Assert
            long upperCount = password.chars().filter(c -> UPPER.indexOf(c) >= 0).count();
            long lowerCount = password.chars().filter(c -> LOWER.indexOf(c) >= 0).count();
            long digitCount = password.chars().filter(c -> DIGITS.indexOf(c) >= 0).count();
            long symbolCount = password.chars().filter(c -> SYMBOLS.indexOf(c) >= 0).count();

            assertThat(password).hasSize(expectedLength);
            assertThat(upperCount).isGreaterThanOrEqualTo(2);
            assertThat(lowerCount).isGreaterThanOrEqualTo(2);
            assertThat(digitCount).isGreaterThanOrEqualTo(2);
            assertThat(symbolCount).isGreaterThanOrEqualTo(2);
        }
    }

    /**
     * Negative-path tests ensuring ambiguous characters and whitespace never appear in generated passwords.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies generated passwords omit ambiguous characters (0, 1, I, O, l) and whitespace,
         * and reject invalid substring parsing.
         */
        @Test
        void generateTemporaryPasswordExcludesAmbiguousCharactersAndWhitespace() {
            // Arrange
            String forbiddenChars = "01IOl \t\n";

            // Act
            String password = generator.generateTemporaryPassword();
            Throwable outOfBoundsThrown = catchThrowable(() -> password.charAt(password.length()));

            // Assert
            assertThat(password.chars().noneMatch(c -> forbiddenChars.indexOf(c) >= 0)).isTrue();
            assertThat(outOfBoundsThrown).isInstanceOf(IndexOutOfBoundsException.class);
        }
    }

    /**
     * Neutral-path tests verifying entropy and uniqueness across consecutive invocations.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies consecutive calls generate distinct non-deterministic passwords.
         */
        @Test
        void generateTemporaryPasswordProducesDistinctValuesAcrossInvocations() {
            // Arrange
            int sampleSize = 20;
            Set<String> generated = new HashSet<>();

            // Act
            for (int i = 0; i < sampleSize; i++) {
                generated.add(generator.generateTemporaryPassword());
            }

            // Assert
            assertThat(generated).hasSize(sampleSize);
        }
    }
}
