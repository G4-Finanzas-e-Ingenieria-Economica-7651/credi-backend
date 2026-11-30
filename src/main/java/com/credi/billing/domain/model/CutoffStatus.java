package com.credi.billing.domain.model;

/**
 * Settlement lifecycle state of a client's periodic billing statement ({@code corte}).
 */
public enum CutoffStatus {
    GENERADO,
    VENCIDO,
    PAGADO
}
