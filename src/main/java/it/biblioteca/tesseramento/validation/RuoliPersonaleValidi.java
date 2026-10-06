package it.biblioteca.tesseramento.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

/** Elenco di ruoli senza duplicati e con almeno un ruolo di servizio (EP-16, EP-17); UTENTE si puo' aggiungere. */
@Documented
@Constraint(validatedBy = RuoliPersonaleValidi.Validatore.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface RuoliPersonaleValidi {
    String message() default "Indica almeno un ruolo di servizio (OPERATORE, BIBLIOTECARIO, AMMINISTRATORE), senza duplicati.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validatore implements ConstraintValidator<RuoliPersonaleValidi, List<NomeRuolo>> {
        @Override
        public boolean isValid(List<NomeRuolo> ruoli, ConstraintValidatorContext contesto) {
            if (ruoli == null || ruoli.isEmpty() || ruoli.contains(null)) {
                return false;
            }
            return new HashSet<>(ruoli).size() == ruoli.size() && ruoli.stream().anyMatch(NomeRuolo::diServizio);
        }
    }
}
