package com.carecircle.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The value must be an IANA time zone id such as "America/Toronto" or "Europe/London".
 * A custom Bean Validation constraint: works with @Valid like @NotBlank or @Email.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = TimeZoneValidator.class)
public @interface ValidTimeZone {

    String message() default "must be a valid time zone, e.g. America/Toronto";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
