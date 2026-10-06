package it.biblioteca.catalogo.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.catalogo.dto.AutoreDto;
import it.biblioteca.catalogo.dto.AutoreRichiesta;
import it.biblioteca.catalogo.dto.CriterioRicerca;
import it.biblioteca.catalogo.dto.GenereDto;
import it.biblioteca.catalogo.dto.GenereRichiesta;
import it.biblioteca.catalogo.dto.OrdineRicerca;
import it.biblioteca.catalogo.dto.RisultatoRicerca;
import it.biblioteca.catalogo.dto.TitoloDto;
import it.biblioteca.catalogo.dto.TitoloRichiesta;
import it.biblioteca.catalogo.entity.Autore;
import it.biblioteca.catalogo.entity.Genere;
import it.biblioteca.catalogo.entity.Titolo;
import it.biblioteca.catalogo.repository.AutoreRepository;
import it.biblioteca.catalogo.repository.CopiaRepository;
import it.biblioteca.catalogo.repository.CopiaRepository.ConteggioCopie;
import it.biblioteca.catalogo.repository.GenereRepository;
import it.biblioteca.catalogo.repository.ParametriFullText;
import it.biblioteca.catalogo.repository.RicercaTitoliRepository;
import it.biblioteca.catalogo.repository.RicercaTitoliRepository.Filtro;
import it.biblioteca.catalogo.repository.RicercaTitoliRepository.IdTrovati;
import it.biblioteca.catalogo.repository.TitoloRepository;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RichiestaNonValidaException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;

/** Ricerca e consultazione del catalogo (UC-01) e gestione di titoli, autori e generi (UC-02, RB-05). */
@Service
public class TitoloService {

    private static final int AUTORI_MASSIMI = 20;

    private final TitoloRepository titoli;
    private final GenereRepository generi;
    private final AutoreRepository autori;
    private final CopiaRepository copie;
    private final RicercaTitoliRepository ricerca;
    private final ParametriFullText fullText;

    public TitoloService(TitoloRepository titoli, GenereRepository generi, AutoreRepository autori,
            CopiaRepository copie, RicercaTitoliRepository ricerca, ParametriFullText fullText) {
        this.titoli = titoli;
        this.generi = generi;
        this.autori = autori;
        this.copie = copie;
        this.ricerca = ricerca;
        this.fullText = fullText;
    }

    // ------------------------------------------------------------------ ricerca e consultazione

    /**
     * EP-20. Per TITOLO e AUTORE i termini di meno di 3 caratteri o nella lista di InnoDB sono scartati e restituiti;
     * se non ne resta nessuno la risposta e' un elenco vuoto, non un errore (API-18).
     */
    @Transactional(readOnly = true)
    public RisultatoRicerca cerca(CriterioRicerca criterio, String q, Short genereId, boolean soloDisponibili,
            OrdineRicerca ordine, int pagina, int dimensione) {
        List<String> ignorati = List.of();
        String booleano = null;
        String isbn = null;
        switch (criterio) {
            case TITOLO, AUTORE -> {
                if (q == null || q.isBlank()) {
                    throw new RichiestaNonValidaException("q", "Indica cosa cercare.");
                }
                TerminiDiRicerca termini = TerminiDiRicerca.analizza(q, fullText.lunghezzaMinima(), fullText.stopword());
                ignorati = termini.ignorati();
                if (termini.nessunTermineUtile()) {
                    return new RisultatoRicerca(List.of(), pagina, dimensione, 0, 0, ignorati);
                }
                booleano = termini.espressioneBooleana();
            }
            case ISBN -> {
                if (q == null || q.isBlank()) {
                    throw new RichiestaNonValidaException("q", "Indica cosa cercare.");
                }
                isbn = q.replaceAll("[\\s-]", "");
                if (!isbn.matches("[0-9]{13}")) {
                    throw new RichiestaNonValidaException("q", "L'ISBN deve avere 13 cifre.");
                }
            }
            case GENERE -> {
                if (genereId == null) {
                    throw new RichiestaNonValidaException("genereId", "Indica il genere.");
                }
            }
        }

        IdTrovati trovati = ricerca.cerca(new Filtro(criterio, booleano, isbn, genereId, soloDisponibili, ordine),
                pagina, dimensione);
        List<TitoloDto> contenuto = trovati.ids().isEmpty() ? List.of() : titoliInOrdine(trovati.ids());
        int totalePagine = (int) ((trovati.totale() + dimensione - 1) / dimensione);
        return new RisultatoRicerca(contenuto, pagina, dimensione, trovati.totale(), totalePagine, ignorati);
    }

    /** EP-21. */
    @Transactional(readOnly = true)
    public TitoloDto scheda(Integer id) {
        Titolo titolo = titoli.findConAutoriById(id)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.TITOLO_NON_TROVATO));
        return dto(titolo);
    }

    /** EP-22: ordinati per nome. */
    @Transactional(readOnly = true)
    public List<GenereDto> generi() {
        return generi.findAllByOrderByNomeAscIdAsc().stream().map(GenereDto::da).toList();
    }

    /** EP-23: inizio del cognome, al massimo 20 autori. */
    @Transactional(readOnly = true)
    public List<AutoreDto> cercaAutori(String q) {
        String prefisso = q.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return autori.cercaPerCognome(prefisso, PageRequest.of(0, AUTORI_MASSIMI)).stream().map(AutoreDto::da).toList();
    }

    // ------------------------------------------------------------------ scritture (UC-02)

    /** EP-24: due autori omonimi sono ammessi. */
    @Transactional
    public AutoreDto creaAutore(AutoreRichiesta richiesta) {
        return AutoreDto.da(autori.saveAndFlush(new Autore(richiesta.cognome(), richiesta.nome())));
    }

    /** EP-25: 409 se esiste gia' un genere con questo nome (senza distinguere maiuscole e accenti). */
    @Transactional
    public GenereDto creaGenere(GenereRichiesta richiesta) {
        generi.findByNome(richiesta.nome()).ifPresent(g -> {
            throw new RegolaDiBusinessViolataException(CodiceErrore.GENERE_GIA_PRESENTE);
        });
        return GenereDto.da(generi.saveAndFlush(new Genere(richiesta.nome())));
    }

    /** EP-26: nasce senza copie. Controlli nell'ordine di 2.4: genere (404), autori (404), ISBN (409). */
    @Transactional
    public TitoloDto inserisci(TitoloRichiesta richiesta) {
        Genere genere = trovaGenere(richiesta.genereId());
        Set<Autore> autoriDelTitolo = trovaAutori(richiesta.autoreIds());
        verificaIsbn(richiesta.isbn(), null);
        Titolo titolo = new Titolo(richiesta.isbn(), richiesta.titolo(), richiesta.editore(), anno(richiesta), genere,
                autoriDelTitolo);
        return dto(titoli.saveAndFlush(titolo));
    }

    /** EP-27: sostituzione completa. 404 titolo, genere, autori; poi 409 ISBN. */
    @Transactional
    public TitoloDto modifica(Integer id, TitoloRichiesta richiesta) {
        Titolo titolo = titoli.findConAutoriById(id)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.TITOLO_NON_TROVATO));
        Genere genere = trovaGenere(richiesta.genereId());
        Set<Autore> autoriDelTitolo = trovaAutori(richiesta.autoreIds());
        verificaIsbn(richiesta.isbn(), id);
        titolo.sostituisci(richiesta.isbn(), richiesta.titolo(), richiesta.editore(), anno(richiesta), genere,
                autoriDelTitolo);
        titoli.flush();
        return dto(titolo);
    }

    // ------------------------------------------------------------------ interni

    private static Short anno(TitoloRichiesta richiesta) {
        return richiesta.annoPubblicazione() == null ? null : richiesta.annoPubblicazione().shortValue();
    }

    private Genere trovaGenere(Integer id) {
        return generi.findById(id.shortValue())
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.GENERE_NON_TROVATO));
    }

    private Set<Autore> trovaAutori(List<Integer> ids) {
        Map<Integer, Autore> trovati = autori.findAllById(ids).stream()
                .collect(Collectors.toMap(Autore::getId, Function.identity()));
        Set<Autore> risultato = new LinkedHashSet<>();
        for (Integer id : ids) {
            Autore autore = trovati.get(id);
            if (autore == null) {
                throw new RisorsaNonTrovataException(CodiceErrore.AUTORE_NON_TROVATO);
            }
            risultato.add(autore);
        }
        return risultato;
    }

    /** RB-05: l'ISBN e' unico; la garanzia finale e' uq_titolo_isbn. */
    private void verificaIsbn(String isbn, Integer escludiTitoloId) {
        if (isbn == null) {
            return;
        }
        titoli.findByIsbn(isbn).filter(t -> !t.getId().equals(escludiTitoloId)).ifPresent(t -> {
            throw new RegolaDiBusinessViolataException(CodiceErrore.ISBN_GIA_PRESENTE);
        });
    }

    /** I titoli della pagina, nell'ordine degli id, con i conteggi di Q-03 in una sola interrogazione. */
    private List<TitoloDto> titoliInOrdine(List<Integer> ids) {
        Map<Integer, Titolo> perId = new HashMap<>();
        titoli.findConAutoriByIdIn(ids).forEach(t -> perId.put(t.getId(), t));
        Map<Integer, ConteggioCopie> conteggi = new HashMap<>();
        copie.contaPerTitoli(ids).forEach(c -> conteggi.put(c.getTitoloId(), c));
        return ids.stream().map(id -> {
            ConteggioCopie c = conteggi.get(id);
            return TitoloDto.da(perId.get(id), c == null ? 0 : c.getDisponibili(), c == null ? 0 : c.getInServizio());
        }).toList();
    }

    private TitoloDto dto(Titolo titolo) {
        Set<Integer> uno = new HashSet<>(List.of(titolo.getId()));
        ConteggioCopie c = copie.contaPerTitoli(uno).stream().findFirst().orElse(null);
        return TitoloDto.da(titolo, c == null ? 0 : c.getDisponibili(), c == null ? 0 : c.getInServizio());
    }
}
