package com.dexentric.expense.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.ArrayList;
import java.util.List;

/** Checks that a string is one of the names of an enum, and reports the allowed names if not. */
public class ValidEnumValidator implements ConstraintValidator<ValidEnum, String> {

    private List<String> allowed = new ArrayList<>();

    // Runs once: read the enum's constant names from the annotation.
    @Override
    public void initialize(ValidEnum annotation) {
        for (Enum<?> constant : annotation.enumClass().getEnumConstants()) {
            allowed.add(constant.name());
        }
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || allowed.contains(value)) {
            return true;
        }
        // Replace the generic message with one that lists the allowed values.
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate("must be one of: " + String.join(", ", allowed))
                .addConstraintViolation();
        return false;
    }
}
