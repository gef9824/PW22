package it.biblioteca.prenotazioni.dto;

import java.time.LocalDateTime;

/**
 * Una fascia del giorno con il numero di risorse libere. {@code prenotabile}: non iniziata e dentro i 7 giorni
 * successivi; una fascia già iniziata o troppo lontana si mostra comunque, con {@code prenotabile = false}.
 */
public record FasciaDisponibilitaDto(LocalDateTime inizioFascia, long risorseLibere, boolean prenotabile) {
}
