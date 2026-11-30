package com.credi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Unit tests for {@link CrediApplication} verifying bootstrap annotations, construction, and main delegation.
 */
class CrediApplicationTest {

    /**
     * Positive-path tests verifying application class instantiation and Spring Boot launcher delegation.
     */
    @Nested
    class GoodPathTests {

        /**
         * Verifies {@link CrediApplication#main(String[])} delegates to {@link SpringApplication#run}.
         */
        @Test
        void mainDelegatesToSpringApplicationRunWithoutStartingContext() {
            // Arrange
            String[] args = new String[] {"--spring.profiles.active=test"};
            try (MockedStatic<SpringApplication> mocked = mockStatic(SpringApplication.class)) {
                mocked.when(() -> SpringApplication.run(CrediApplication.class, args))
                        .thenReturn((ConfigurableApplicationContext) null);

                // Act
                CrediApplication.main(args);

                // Assert
                mocked.verify(() -> SpringApplication.run(CrediApplication.class, args));
            }
        }
    }

    /**
     * Error-path tests verifying main propagates startup failures when SpringApplication fails.
     */
    @Nested
    class BadPathTests {

        /**
         * Verifies startup exceptions thrown by {@link SpringApplication#run} propagate cleanly.
         */
        @Test
        void mainPropagatesStartupFailure() {
            // Arrange
            String[] args = new String[0];
            try (MockedStatic<SpringApplication> mocked = mockStatic(SpringApplication.class)) {
                mocked.when(() -> SpringApplication.run(CrediApplication.class, args))
                        .thenThrow(new IllegalStateException("Mock startup failure"));

                // Act
                Throwable thrown = catchThrowable(() -> CrediApplication.main(args));

                // Assert
                assertThat(thrown)
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("Mock startup failure");
            }
        }
    }

    /**
     * Neutral-path tests verifying SpringBootApplication metadata and default constructor.
     */
    @Nested
    class NeutralPathTests {

        /**
         * Verifies {@link CrediApplication} instantiates cleanly and carries {@link SpringBootApplication}.
         */
        @Test
        void applicationClassIsAnnotatedAndInstantiable() {
            // Arrange
            Class<CrediApplication> appClass = CrediApplication.class;

            // Act
            CrediApplication instance = new CrediApplication();
            SpringBootApplication annotation = appClass.getAnnotation(SpringBootApplication.class);

            // Assert
            assertThat(instance).isNotNull();
            assertThat(annotation).isNotNull();
        }
    }
}
