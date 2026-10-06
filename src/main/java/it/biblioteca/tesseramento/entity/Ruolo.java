package it.biblioteca.tesseramento.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "ruolo")
public class Ruolo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Byte id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NomeRuolo nome;

    protected Ruolo() {
    }

    public Byte getId() {
        return id;
    }

    public NomeRuolo getNome() {
        return nome;
    }
}
