package it.biblioteca.comune.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Clock;
import java.time.LocalDate;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/**
 * Data di nascita obbligatoria, successiva al 1900-01-01 e passata (rispetto al Clock dell'applicazione). E' una regola
 * di formato (400), non di business.
 */
@Documented
@Constraint(validatedBy = DataNascitaValida.Validatore.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface DataNascitaValida {
    String message() default "La data di nascita deve essere una data passata successiva al 1900.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validatore implements ConstraintValidator<DataNascitaValida, LocalDate> {
        private static final LocalDate MINIMA = LocalDate.of(1900, 1, 1);

        private final Clock clock;

        public Validatore(Clock clock) {
            this.clock = clock;
        }

        @Override
        public boolean isValid(LocalDate valore, ConstraintValidatorContext contesto) {
            return valore != null && valore.isAfter(MINIMA) && valore.isBefore(LocalDate.now(clock));
        }
    }
}
