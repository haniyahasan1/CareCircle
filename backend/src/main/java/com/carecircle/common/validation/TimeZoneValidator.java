package com.carecircle.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.ZoneId;
import java.util.Set;

/** Checks values annotated with {@link ValidTimeZone} against the JDK's list of zone ids. */
public class TimeZoneValidator implements ConstraintValidator<ValidTimeZone, String> {

    // ZoneId.getAvailableZoneIds() builds a fresh copy of ~600 ids on every call, so build the
    // set once. Each check is then a single O(1) hash lookup.
    private static final Set<String> ZONE_IDS = Set.copyOf(ZoneId.getAvailableZoneIds());

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // null is left to @NotBlank, so each annotation checks one thing
        return value == null || ZONE_IDS.contains(value);
    }
}
