package it.biblioteca.comune.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Codice fiscale: 16 caratteri alfanumerici maiuscoli (2.4.2). Si controlla il formato, non la cifra di controllo. */
@Documented
@Constraint(validatedBy = {})
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
@ReportAsSingleViolation
@NotNull
@Pattern(regexp = "[A-Z0-9]{16}")
public @interface CodiceFiscaleValido {
    String message() default "Il codice fiscale deve avere 16 caratteri alfanumerici.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
