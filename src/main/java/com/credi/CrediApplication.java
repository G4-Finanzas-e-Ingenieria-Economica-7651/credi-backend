package com.credi;

import com.credi.shared.infrastructure.config.ClockConfig;
import java.util.TimeZone;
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
     * Pins the JVM default timezone to {@code America/Lima} (so {@code TIMESTAMP} columns read the same on any host)
     * and launches the Spring Boot application context.
     *
     * @param args command-line arguments passed to the JVM process
     */
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(ClockConfig.LIMA_ZONE));
        SpringApplication.run(CrediApplication.class, args);
    }
}
