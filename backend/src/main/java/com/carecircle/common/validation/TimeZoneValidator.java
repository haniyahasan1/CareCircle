package com.carecircle.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.ZoneId;

/** Checks values annotated with {@link ValidTimeZone} against the JDK's list of zone ids. */
public class TimeZoneValidator implements ConstraintValidator<ValidTimeZone, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // null is left to @NotBlank, so each annotation checks one thing
        return value == null || ZoneId.getAvailableZoneIds().contains(value);
    }
}
