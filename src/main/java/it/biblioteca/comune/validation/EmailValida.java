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
import jakarta.validation.constraints.Size;

/** Email nella forma x@y.z, al massimo 254 caratteri (2.4.2). */
@Documented
@Constraint(validatedBy = {})
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
@ReportAsSingleViolation
@NotNull
@Size(max = 254)
@Pattern(regexp = "[^@\\s]+@[^@\\s]+\\.[^@\\s]+")
public @interface EmailValida {
    String message() default "L'email non è valida (forma nome@dominio.it, al massimo 254 caratteri).";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
