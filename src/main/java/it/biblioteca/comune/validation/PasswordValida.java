package it.biblioteca.comune.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** Password da 8 a 72 byte in UTF-8 (RNF-09; BCrypt non legge oltre 72 byte). Nessun altro vincolo. */
@Documented
@Constraint(validatedBy = PasswordValida.Validatore.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface PasswordValida {
    String message() default "La password deve avere da 8 a 72 caratteri (byte).";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validatore implements ConstraintValidator<PasswordValida, String> {
        @Override
        public boolean isValid(String valore, ConstraintValidatorContext contesto) {
            if (valore == null) {
                return false;
            }
            int byteUtf8 = valore.getBytes(StandardCharsets.UTF_8).length;
            return byteUtf8 >= 8 && byteUtf8 <= 72;
        }
    }
}
