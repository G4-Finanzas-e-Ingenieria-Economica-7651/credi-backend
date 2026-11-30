package com.credi.iam.application.dto;

/**
 * Non-secret confirmation returned after a successful self-service password update.
 *
 * @param message confirmation message in Spanish
 */
public record ChangePasswordResponse(String message) {
}
