package com.credi.billing.application.dto;

/**
 * Optional request payload for triggering billing cut-off list generation.
 *
 * @param cycleDate optional target cycle date ({@code YYYY-MM-DD})
 * @param referenceDate optional alias reference date ({@code YYYY-MM-DD})
 */
public record GenerateCutoffsRequest(String cycleDate, String referenceDate) {
}
