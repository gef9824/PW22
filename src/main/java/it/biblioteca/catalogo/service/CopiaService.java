package it.biblioteca.catalogo.service;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.catalogo.dto.CopiaDto;
import it.biblioteca.catalogo.dto.CopiaRichiesta;
import it.biblioteca.catalogo.entity.Copia;
import it.biblioteca.catalogo.entity.Titolo;
import it.biblioteca.catalogo.repository.CopiaRepository;
import it.biblioteca.catalogo.repository.TitoloRepository;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;

/** Copie dei titoli: inserimento, elenco, ritiro dal servizio, ricerca per codice di inventario. */
@Service
public class CopiaService {

    private final CopiaRepository copie;
    private final TitoloRepository titoli;

    public CopiaService(CopiaRepository copie, TitoloRepository titoli) {
        this.copie = copie;
        this.titoli = titoli;
    }

    /** Ordinate per codice di inventario, con l'indicazione del prestito aperto. */
    @Transactional(readOnly = true)
    public List<CopiaDto> elenca(Integer titoloId) {
        trovaTitolo(titoloId);
        List<Copia> elenco = copie.findByTitoloOrdinate(titoloId);
        Set<Integer> inPrestito = prestitiAperti(elenco);
        return elenco.stream().map(c -> CopiaDto.da(c, inPrestito.contains(c.getId()))).toList();
    }

    /** 404 titolo, poi 409 se il codice di inventario è già usato (senza distinguere le maiuscole). */
    @Transactional
    public CopiaDto aggiungi(Integer titoloId, CopiaRichiesta richiesta) {
        Titolo titolo = trovaTitolo(titoloId);
        copie.findByCodiceInventario(richiesta.codiceInventario()).ifPresent(c -> {
            throw new RegolaDiBusinessViolataException(CodiceErrore.CODICE_INVENTARIO_GIA_PRESENTE);
        });
        Copia copia = copie.saveAndFlush(new Copia(titolo, richiesta.codiceInventario()));
        return CopiaDto.da(copia, false);
    }

    /**
     * Blocca la riga della copia, se esiste, subito dopo quella dell'utente: così prestito, restituzione e ritiro
     * della stessa copia si mettono in fila. Una copia inesistente non è un errore qui, il 404 lo dà il chiamante.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Copia> bloccaPerCodice(String codiceInventario) {
        return copie.findByCodiceInventarioForUpdate(codiceInventario.strip());
    }

    /**
     * La riga della copia è bloccata per prima, così prestito e ritiro simultanei si mettono in fila. Una copia con
     * un prestito aperto non si ritira: prima si registra la restituzione (la restituzione con ritiro chiama questo
     * metodo dopo aver chiuso il prestito, nella stessa transazione).
     */
    @Transactional
    public CopiaDto ritira(Integer copiaId) {
        Copia copia = copie.findByIdForUpdate(copiaId)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.COPIA_NON_TROVATA));
        copia.ritira(); // 409 COPIA_RITIRATA se lo è già; se più sotto scatta l'altro 409 la transazione è annullata
        if (copie.contaPrestitiAperti(copiaId) > 0) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.COPIA_CON_PRESTITO_APERTO);
        }
        copie.flush();
        return CopiaDto.da(copia, false);
    }

    /** Mostra a quale titolo corrisponde il codice letto al banco. */
    @Transactional(readOnly = true)
    public CopiaDto trovaPerCodice(String codiceInventario) {
        Copia copia = copie.findByCodiceInventario(codiceInventario.strip())
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.COPIA_NON_TROVATA));
        return CopiaDto.da(copia, copie.contaPrestitiAperti(copia.getId()) > 0);
    }

    private Titolo trovaTitolo(Integer id) {
        return titoli.findById(id).orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.TITOLO_NON_TROVATO));
    }

    private Set<Integer> prestitiAperti(List<Copia> elenco) {
        if (elenco.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(copie.copieConPrestitoAperto(elenco.stream().map(Copia::getId).toList()));
    }

}
