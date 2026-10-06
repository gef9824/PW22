package it.biblioteca.catalogo.entity;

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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Titolo bibliografico. Non si cancella (M-07); nasce senza copie. L'ISBN e' facoltativo e unico (RB-05). */
@Entity
@Table(name = "titolo")
public class Titolo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(length = 13, columnDefinition = "char(13)")
    private String isbn;

    @Column(nullable = false, length = 255)
    private String titolo;

    @Column(length = 120)
    private String editore;

    @Column(name = "anno_pubblicazione")
    private Short annoPubblicazione;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "genere_id", nullable = false)
    private Genere genere;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "titolo_autore", joinColumns = @JoinColumn(name = "titolo_id"),
            inverseJoinColumns = @JoinColumn(name = "autore_id"))
    private Set<Autore> autori = new HashSet<>();

    protected Titolo() {
    }

    public Titolo(String isbn, String titolo, String editore, Short annoPubblicazione, Genere genere,
            Set<Autore> autori) {
        sostituisci(isbn, titolo, editore, annoPubblicazione, genere, autori);
    }

    /** Sostituzione completa dei dati (EP-27). */
    public void sostituisci(String isbn, String titolo, String editore, Short annoPubblicazione, Genere genere,
            Set<Autore> autori) {
        this.isbn = isbn;
        this.titolo = titolo;
        this.editore = editore;
        this.annoPubblicazione = annoPubblicazione;
        this.genere = genere;
        this.autori.clear();
        this.autori.addAll(autori);
    }

    public Integer getId() {
        return id;
    }

    public String getIsbn() {
        return isbn;
    }

    public String getTitolo() {
        return titolo;
    }

    public String getEditore() {
        return editore;
    }

    public Short getAnnoPubblicazione() {
        return annoPubblicazione;
    }

    public Genere getGenere() {
        return genere;
    }

    public Set<Autore> getAutori() {
        return autori;
    }
}
