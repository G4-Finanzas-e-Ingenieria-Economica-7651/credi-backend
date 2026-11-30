package com.credi.shared.domain.valueobject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Resolved billing cycle cut-off timestamp and payment due date for a credit purchase.
 *
 * @param cutOffDateTime exact cut-off date and time closing the billing cycle
 * @param paymentDate scheduled payment due date corresponding to that cut-off
 */
public record CycleResolution(LocalDateTime cutOffDateTime, LocalDate paymentDate) {

    /**
     * Validates that both cut-off timestamp and payment date are present.
     *
     * @param cutOffDateTime exact cycle cut-off timestamp
     * @param paymentDate cycle payment due date
     */
    public CycleResolution {
        Objects.requireNonNull(cutOffDateTime, "Cut-off timestamp must not be null.");
        Objects.requireNonNull(paymentDate, "Payment date must not be null.");
    }
}
