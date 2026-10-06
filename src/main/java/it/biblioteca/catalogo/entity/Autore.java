package it.biblioteca.catalogo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Due autori possono essere omonimi (2.2, §2.2.3): nessuna unicita' sul nome. */
@Entity
@Table(name = "autore")
public class Autore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 80)
    private String cognome;

    @Column(length = 80)
    private String nome;

    protected Autore() {
    }

    public Autore(String cognome, String nome) {
        this.cognome = cognome;
        this.nome = nome;
    }

    public Integer getId() {
        return id;
    }

    public String getCognome() {
        return cognome;
    }

    public String getNome() {
        return nome;
    }
}
