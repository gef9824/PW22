package it.biblioteca.prenotazioni.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Spazio della biblioteca (sala lettura, sala studio, sala per gruppi). Il tipo non cambia. */
@Entity
@Table(name = "spazio")
public class Spazio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Byte id;

    @Column(nullable = false, length = 60)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoSpazio tipo;

    protected Spazio() {
    }

    public Spazio(String nome, TipoSpazio tipo) {
        this.nome = nome;
        this.tipo = tipo;
    }

    public Byte getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public TipoSpazio getTipo() {
        return tipo;
    }

    public void rinomina(String nome) {
        this.nome = nome;
    }
}
