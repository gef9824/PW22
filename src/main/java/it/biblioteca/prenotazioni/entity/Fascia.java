package it.biblioteca.prenotazioni.entity;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;

/**
 * Fascia oraria di prenotazione: oggetto valore, non entita' (C-04, M-01). E' l'istante di inizio di un'ora piena
 * tra le 9:00 e le 18:00, dal lunedi' al sabato (RB-13). Contiene in un solo punto tutti i confronti con l'orologio di
 * RB-14, RB-17 e RB-19, cosi' le soglie in minuti (16 per il check-in, il job e la disponibilita', 119 per
 * l'annullamento) non si ripetono nelle query. Non legge mai l'orologio: riceve {@code ora} (C-03).
 */
public record Fascia(LocalDateTime inizio) {

    /** RB-19: il check-in vale fino a hh:15:59, da hh:16:00 la prenotazione e' una mancata presentazione. */
    public static final int MINUTI_CHECK_IN = 16;
    /** RB-17: annullamento fino a 2 ore prima, al minuto: {@code ora < inizio - 119 minuti} (08:00:59 per le 10:00). */
    public static final int MINUTI_ANNULLAMENTO = 119;
    /** RB-14: ultimo giorno prenotabile, in giorni da oggi. */
    public static final int GIORNI_DI_FINESTRA = 7;

    private static final int PRIMA_ORA = 9;
    private static final int ULTIMA_ORA = 18;

    /** Rifiuta (409 {@code FASCIA_NON_VALIDA}) cio' che non e' un'ora piena tra le 9:00 e le 18:00, o cade di domenica. */
    public static Fascia di(LocalDateTime inizio) {
        if (inizio == null || !valida(inizio)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.FASCIA_NON_VALIDA);
        }
        return new Fascia(inizio);
    }

    /** Vero se {@code inizio} e' l'inizio di una fascia (RB-13). */
    public static boolean valida(LocalDateTime inizio) {
        return inizio.getMinute() == 0 && inizio.getSecond() == 0 && inizio.getNano() == 0
                && inizio.getHour() >= PRIMA_ORA && inizio.getHour() <= ULTIMA_ORA
                && inizio.getDayOfWeek() != DayOfWeek.SUNDAY;
    }

    /** Le fasce di un giorno di apertura (10), dalla prima all'ultima; vuoto di domenica. */
    public static java.util.List<Fascia> delGiorno(LocalDate giorno) {
        if (giorno.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return java.util.List.of();
        }
        java.util.List<Fascia> fasce = new java.util.ArrayList<>();
        for (int ora = PRIMA_ORA; ora <= ULTIMA_ORA; ora++) {
            fasce.add(new Fascia(giorno.atTime(ora, 0)));
        }
        return fasce;
    }

    public LocalDateTime fine() {
        return inizio.plusHours(1);
    }

    /** RB-14: gia' iniziata, cioe' {@code ora >= inizio} (alle 10:00:00 la fascia delle 10:00 e' iniziata). */
    public boolean iniziata(LocalDateTime ora) {
        return !ora.isBefore(inizio);
    }

    /** RB-14: oltre i 7 giorni successivi a oggi (il giorno 7 e' ammesso, l'8 no). */
    public boolean oltreFinestra(LocalDate oggi) {
        return inizio.toLocalDate().isAfter(oggi.plusDays(GIORNI_DI_FINESTRA));
    }

    /** Prenotabile ora: non iniziata e dentro la finestra di 7 giorni (RB-14). */
    public boolean nellaFinestra(LocalDateTime ora) {
        return !iniziata(ora) && !oltreFinestra(ora.toLocalDate());
    }

    /** Da questo istante il check-in e' scaduto (hh:16:00). */
    public LocalDateTime limiteCheckIn() {
        return inizio.plusMinutes(MINUTI_CHECK_IN);
    }

    /** RB-19: check-in valido da hh:00:00 a hh:15:59, cioe' {@code inizio <= ora < inizio + 16 minuti} (Q-10). */
    public boolean checkInValido(LocalDateTime ora) {
        return !ora.isBefore(inizio) && ora.isBefore(limiteCheckIn());
    }

    /** Primo istante in cui l'annullamento non e' piu' accettato: {@code inizio - 119 minuti} (08:01:00 per le 10:00). */
    public LocalDateTime limiteAnnullamento() {
        return inizio.minusMinutes(MINUTI_ANNULLAMENTO);
    }

    /** RB-17 (Q-09): {@code ora < inizio - 119 minuti}: per le 10:00 fino alle 08:00:59, dalle 08:01:00 si rifiuta. */
    public boolean annullabile(LocalDateTime ora) {
        return ora.isBefore(limiteAnnullamento());
    }

    /**
     * Prenotazioni confermate che occupano ancora la risorsa (Q-08): una confermata non ancora chiusa dal job vale solo
     * fino a hh:15:59. Restituisce l'istante {@code limite} da passare alle query: una confermata occupa se la sua
     * fascia comincia dopo {@code limite}, cioe' {@code inizio > ora - 16 minuti}.
     */
    public static LocalDateTime limiteOccupazione(LocalDateTime ora) {
        return ora.minusMinutes(MINUTI_CHECK_IN);
    }
}
