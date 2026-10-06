package it.biblioteca.tesseramento.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

/** Account di iscritto o di personale (A-06: un solo account per persona). {@code passwordHash} non esce mai in un DTO. */
@Entity
@Table(name = "utente")
public class Utente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 60)
    private String nome;

    @Column(nullable = false, length = 60)
    private String cognome;

    @Column(name = "data_nascita", nullable = false)
    private LocalDate dataNascita;

    @Column(name = "codice_fiscale", nullable = false, length = 16, columnDefinition = "char(16)")
    private String codiceFiscale;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "cambio_password_richiesto", nullable = false)
    private boolean cambioPasswordRichiesto;

    @Column(nullable = false)
    private boolean attivo = true;

    @Column(name = "creato_il", nullable = false)
    private LocalDateTime creatoIl;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "utente_ruolo", joinColumns = @JoinColumn(name = "utente_id"),
            inverseJoinColumns = @JoinColumn(name = "ruolo_id"))
    private Set<Ruolo> ruoli = new HashSet<>();

    protected Utente() {
    }

    public Utente(String nome, String cognome, LocalDate dataNascita, String codiceFiscale, String email,
            String passwordHash, boolean cambioPasswordRichiesto, LocalDateTime creatoIl) {
        this.nome = nome;
        this.cognome = cognome;
        this.dataNascita = dataNascita;
        this.codiceFiscale = codiceFiscale;
        this.email = email;
        this.passwordHash = passwordHash;
        this.cambioPasswordRichiesto = cambioPasswordRichiesto;
        this.creatoIl = creatoIl;
    }

    public Integer getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public String getCognome() {
        return cognome;
    }

    public LocalDate getDataNascita() {
        return dataNascita;
    }

    public String getCodiceFiscale() {
        return codiceFiscale;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isCambioPasswordRichiesto() {
        return cambioPasswordRichiesto;
    }

    public boolean isAttivo() {
        return attivo;
    }

    public LocalDateTime getCreatoIl() {
        return creatoIl;
    }

    public Set<Ruolo> getRuoli() {
        return ruoli;
    }

    /** Nomi dei ruoli, senza dipendere dall'ordine di caricamento. */
    public Set<NomeRuolo> nomiRuoli() {
        Set<NomeRuolo> nomi = EnumSet.noneOf(NomeRuolo.class);
        ruoli.forEach(r -> nomi.add(r.getNome()));
        return nomi;
    }

    public boolean haRuolo(NomeRuolo nome) {
        return ruoli.stream().anyMatch(r -> r.getNome() == nome);
    }

    /** Personale: almeno uno tra OPERATORE, BIBLIOTECARIO e AMMINISTRATORE (EP-14, EP-15). */
    public boolean personale() {
        return ruoli.stream().anyMatch(r -> r.getNome().diServizio());
    }

    public void correggiAnagrafica(String nome, String cognome, LocalDate dataNascita, String codiceFiscale,
            String email) {
        this.nome = nome;
        this.cognome = cognome;
        this.dataNascita = dataNascita;
        this.codiceFiscale = codiceFiscale;
        this.email = email;
    }

    public void cambiaEmail(String email) {
        this.email = email;
    }

    public void impostaPassword(String passwordHash, boolean cambioPasswordRichiesto) {
        this.passwordHash = passwordHash;
        this.cambioPasswordRichiesto = cambioPasswordRichiesto;
    }

    public void sostituisciRuoli(Set<Ruolo> nuovi) {
        ruoli.clear();
        ruoli.addAll(nuovi);
    }

    public void aggiungiRuolo(Ruolo ruolo) {
        ruoli.add(ruolo);
    }

    public void imposta(boolean attivo) {
        this.attivo = attivo;
    }
}
