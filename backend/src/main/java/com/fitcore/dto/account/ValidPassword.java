package com.fitcore.dto.account;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.lang.annotation.*;
import java.nio.charset.StandardCharsets;

@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidPassword.Validator.class)
public @interface ValidPassword {
    String message() default "Password must contain 12 or more characters and at most 72 UTF-8 bytes";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
    int min() default 12;

    class Validator implements ConstraintValidator<ValidPassword, String> {
        private int min;
        @Override public void initialize(ValidPassword annotation) { min = annotation.min(); }
        @Override public boolean isValid(String value, ConstraintValidatorContext context) {
            return value != null && !value.isBlank() && value.codePointCount(0, value.length()) >= min
                    && value.getBytes(StandardCharsets.UTF_8).length <= 72;
        }
    }
}
