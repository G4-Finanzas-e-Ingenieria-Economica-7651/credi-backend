package com.credi.iam.application.dto;

/**
 * Non-enumerating guidance and tracking metadata returned after recording a password recovery request.
 *
 * @param message non-secret confirmation message
 * @param supportNote operational support instruction
 * @param trackingCode public tracking code such as {@code SOL-2026-XXXX}
 * @param supportChannel official Credi support channel instructions
 * @param slaHours committed service SLA window in hours
 */
public record RecoverPasswordResponse(
        String message,
        String supportNote,
        String trackingCode,
        String supportChannel,
        Integer slaHours) {

    private static final int DEFAULT_SLA_HOURS = 24;

    /**
     * Legacy two-argument constructor preserving compatibility with existing unit tests.
     *
     * @param message non-secret confirmation message
     * @param supportNote operational support instruction
     */
    public RecoverPasswordResponse(String message, String supportNote) {
        this(message, supportNote, null, null, DEFAULT_SLA_HOURS);
    }
}
