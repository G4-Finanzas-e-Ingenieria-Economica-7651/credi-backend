package com.credi.shared.domain.validation;

import com.credi.shared.domain.exception.BusinessRuleViolationException;
import java.util.regex.Pattern;

/**
 * Shared input format constants and validation helpers enforced across DTOs and application services.
 */
public final class InputValidation {

    /** Peruvian mobile (+51 9XXXXXXXX) or Lima landline (01 XXXXXXX) regex. */
    public static final String PERUVIAN_PHONE_REGEX =
            "^(?:\\+?51[\\s-]?)?(?:9\\d{2}[\\s-]?\\d{3}[\\s-]?\\d{3}|0?1[\\s-]?\\d{3}[\\s-]?\\d{4})$";

    /** Validation message for invalid Peruvian phone numbers. */
    public static final String PERUVIAN_PHONE_MESSAGE =
            "Ingresa un celular o teléfono peruano válido (ej. +51 987 654 321, 987654321 o 01 4455667).";

    /** Person name regex allowing Unicode letters, spaces, dots, hyphens, and apostrophes. */
    public static final String PERSON_NAME_REGEX = "^[\\p{L}][\\p{L}\\s'.-]{0,119}$";

    /** Validation message for invalid person names. */
    public static final String PERSON_NAME_MESSAGE =
            "El nombre solo puede contener letras, espacios, puntos, guiones o apóstrofos.";

    /** Portal username regex (3 to 120 allowed identifier characters). */
    public static final String USERNAME_REGEX = "^[A-Za-z0-9._@-]{3,120}$";

    /** Validation message for invalid portal usernames. */
    public static final String USERNAME_MESSAGE =
            "El usuario debe tener entre 3 y 120 caracteres válidos (letras, números, '.', '_', '-' o '@').";

    /** Catalog product code regex (2 to 30 alphanumeric or hyphen characters). */
    public static final String PRODUCT_CODE_REGEX = "^[A-Za-z0-9-]{2,30}$";

    /** Validation message for invalid catalog product codes. */
    public static final String PRODUCT_CODE_MESSAGE =
            "El código del producto debe tener entre 2 y 30 caracteres alfanuméricos o guiones.";

    /** Electronic payment operation reference regex (4 to 30 alphanumeric or hyphen characters). */
    public static final String OPERATION_NUMBER_REGEX = "^[A-Za-z0-9-]{4,30}$";

    /** Validation message for invalid operation reference numbers. */
    public static final String OPERATION_NUMBER_MESSAGE =
            "Para Yape/Plin o POS ingresa un número de operación válido (4 a 30 caracteres alfanuméricos o guiones).";

    /** Peruvian 8-digit DNI regex. */
    public static final String DNI_REGEX = "^\\d{8}$";

    /** Peruvian Foreigner Card (CE) regex (9 to 12 alphanumeric characters). */
    public static final String CE_REGEX = "^[A-Za-z0-9]{9,12}$";

    /** Other identity document regex (6 to 20 alphanumeric or hyphen characters). */
    public static final String OTHER_DOC_REGEX = "^[A-Za-z0-9-]{6,20}$";

    public static final Pattern PERUVIAN_PHONE_PATTERN = Pattern.compile(PERUVIAN_PHONE_REGEX);
    public static final Pattern PERSON_NAME_PATTERN = Pattern.compile(PERSON_NAME_REGEX);
    public static final Pattern USERNAME_PATTERN = Pattern.compile(USERNAME_REGEX);
    public static final Pattern PRODUCT_CODE_PATTERN = Pattern.compile(PRODUCT_CODE_REGEX);
    public static final Pattern OPERATION_NUMBER_PATTERN = Pattern.compile(OPERATION_NUMBER_REGEX);
    public static final Pattern DNI_PATTERN = Pattern.compile(DNI_REGEX);
    public static final Pattern CE_PATTERN = Pattern.compile(CE_REGEX);
    public static final Pattern OTHER_DOC_PATTERN = Pattern.compile(OTHER_DOC_REGEX);

    private InputValidation() {
    }

    /**
     * Trims a non-null string preserving {@code null}.
     *
     * @param value raw input string
     * @return trimmed string or {@code null}
     */
    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    /**
     * Trims a string and converts blank values to {@code null}.
     *
     * @param value raw input string
     * @return trimmed non-blank string or {@code null}
     */
    public static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /**
     * Checks whether the trimmed value is a valid Peruvian mobile or Lima landline number.
     *
     * @param value raw phone string
     * @return {@code true} if valid
     */
    public static boolean isValidPeruvianPhone(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null && PERUVIAN_PHONE_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Checks whether the trimmed value is a valid person name without digits or special symbols.
     *
     * @param value raw name string
     * @return {@code true} if valid
     */
    public static boolean isValidPersonName(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null && PERSON_NAME_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Checks whether the trimmed value is a valid portal username.
     *
     * @param value raw username string
     * @return {@code true} if valid
     */
    public static boolean isValidUsername(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null && USERNAME_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Checks whether the trimmed value is a valid catalog product code.
     *
     * @param value raw product code
     * @return {@code true} if valid
     */
    public static boolean isValidProductCode(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null && PRODUCT_CODE_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Checks whether the trimmed value is a valid electronic operation number.
     *
     * @param value raw operation reference
     * @return {@code true} if valid
     */
    public static boolean isValidOperationNumber(String value) {
        String trimmed = trimToNull(value);
        return trimmed != null && OPERATION_NUMBER_PATTERN.matcher(trimmed).matches();
    }

    /**
     * Trims and validates a Peruvian phone number, throwing a Spanish domain error when invalid.
     *
     * @param value raw phone input
     * @return trimmed valid phone number
     * @throws BusinessRuleViolationException if null, blank, or invalid format
     */
    public static String requireValidPeruvianPhone(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null || !PERUVIAN_PHONE_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessRuleViolationException("INVALID_PHONE", PERUVIAN_PHONE_MESSAGE);
        }
        return trimmed;
    }

    /**
     * Trims and validates a person name, throwing a Spanish domain error when invalid.
     *
     * @param value raw person name
     * @param fieldLabel human-readable Spanish field label
     * @return trimmed valid name
     * @throws BusinessRuleViolationException if null, blank, or invalid format
     */
    public static String requireValidPersonName(String value, String fieldLabel) {
        String trimmed = trimToNull(value);
        if (trimmed == null || !PERSON_NAME_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessRuleViolationException(
                    "INVALID_PERSON_NAME",
                    "El campo " + fieldLabel + " solo puede contener letras, espacios, puntos, guiones o apóstrofos.");
        }
        return trimmed;
    }

    /**
     * Trims and validates a portal username, throwing a Spanish domain error when invalid.
     *
     * @param value raw username input
     * @return trimmed valid username
     * @throws BusinessRuleViolationException if null, blank, or invalid format
     */
    public static String requireValidUsername(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null || !USERNAME_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessRuleViolationException("INVALID_USERNAME", USERNAME_MESSAGE);
        }
        return trimmed;
    }

    /**
     * Trims and validates a catalog product code, throwing a Spanish domain error when invalid.
     *
     * @param value raw product code input
     * @return trimmed valid product code
     * @throws BusinessRuleViolationException if null, blank, or invalid format
     */
    public static String requireValidProductCode(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null || !PRODUCT_CODE_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessRuleViolationException("INVALID_PRODUCT_CODE", PRODUCT_CODE_MESSAGE);
        }
        return trimmed;
    }
}
