package com.credi.billing.domain.model;

/**
 * Discriminator indicating whether a billed statement line stems from a single-payment
 * purchase or a scheduled installment.
 */
public enum CutoffItemType {
    COMPRA,
    CUOTA
}
