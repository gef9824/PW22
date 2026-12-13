package it.biblioteca.catalogo.dto;

import java.util.List;

import org.hibernate.validator.constraints.UniqueElements;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Inserimento e modifica (sostituzione completa) di un titolo. {@code isbn} ed {@code editore} sono facoltativi; almeno un autore. */
public record TitoloRichiesta(
        @Pattern(regexp = "[0-9]{13}", message = "L'ISBN deve avere 13 cifre.") String isbn,
        @NotBlank @Size(max = 255) String titolo,
        @Size(max = 120) String editore,
        @Min(1450) @Max(2100) Integer annoPubblicazione,
        @NotNull @Positive @Max(65535) Integer genereId,
        @NotEmpty @UniqueElements List<@NotNull @Positive Integer> autoreIds) {

    public TitoloRichiesta {
        isbn = vuotoANull(isbn);
        titolo = titolo == null ? null : titolo.strip();
        editore = vuotoANull(editore);
    }

    private static String vuotoANull(String valore) {
        if (valore == null) {
            return null;
        }
        String pulito = valore.strip();
        return pulito.isEmpty() ? null : pulito;
    }
}
