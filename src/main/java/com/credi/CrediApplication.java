package com.credi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Credi commercial credit and collection platform backend.
 *
 * <p>Bootstraps Spring Web, Spring Data JPA, Spring Security, Flyway migrations,
 * and deterministic time configuration for Lima commercial credit operations.</p>
 */
@SpringBootApplication
public class CrediApplication {

    /**
     * Constructs the application bootstrap instance required by Spring Boot.
     */
    public CrediApplication() {
    }

    /**
     * Launches the Spring Boot application context.
     *
     * @param args command-line arguments passed to the JVM process
     */
    public static void main(String[] args) {
        SpringApplication.run(CrediApplication.class, args);
    }
}
