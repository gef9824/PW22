package it.biblioteca.prenotazioni.dto;

import java.time.LocalDateTime;

import it.biblioteca.prenotazioni.entity.Prenotazione;
import it.biblioteca.prenotazioni.entity.StatoPrenotazione;
import it.biblioteca.prenotazioni.entity.TipoSpazio;
import it.biblioteca.tesseramento.dto.UtenteSinteticoDto;

/**
 * Prenotazione. {@code annullabile} e {@code limiteAnnullamento} sono calcolati con l'istante letto dal
 * servizio: {@code limiteAnnullamento} è {@code inizioFascia - 119 minuti}, il primo istante in cui l'annullamento non è
 * più accettato (per le 10:00 è 08:01:00). {@code utente} c'è solo nell'elenco
 * per il check-in (altrove è null).
 */
public record PrenotazioneDto(Integer id, RisorsaPrenotataDto risorsa, LocalDateTime inizioFascia,
        StatoPrenotazione stato, LocalDateTime creataIl, LocalDateTime annullataIl, LocalDateTime checkInIl,
        boolean annullabile, LocalDateTime limiteAnnullamento, UtenteSinteticoDto utente) {

    public record SpazioPrenotatoDto(Byte id, String nome, TipoSpazio tipo) {
    }

    public record RisorsaPrenotataDto(Short id, String codice, SpazioPrenotatoDto spazio) {
    }

    public static PrenotazioneDto da(Prenotazione p, LocalDateTime ora, boolean conUtente) {
        var risorsa = p.getRisorsa();
        var spazio = risorsa.getSpazio();
        return new PrenotazioneDto(p.getId(),
                new RisorsaPrenotataDto(risorsa.getId(), risorsa.getCodice(),
                        new SpazioPrenotatoDto(spazio.getId(), spazio.getNome(), spazio.getTipo())),
                p.getInizioFascia(), p.getStato(), p.getCreataIl(), p.getAnnullataIl(), p.getCheckInIl(),
                p.annullabile(ora), p.fascia().limiteAnnullamento(),
                conUtente ? UtenteSinteticoDto.da(p.getUtente()) : null);
    }
}
