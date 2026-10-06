package it.biblioteca.catalogo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "genere")
public class Genere {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @Column(nullable = false, length = 60)
    private String nome;

    protected Genere() {
    }

    public Genere(String nome) {
        this.nome = nome;
    }

    public Short getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }
}
