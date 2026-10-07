package it.biblioteca.prenotazioni.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Risorsa prenotabile: un posto o l'intera sala per gruppi. Si chiude ({@code attiva = false}), non si cancella. */
@Entity
@Table(name = "risorsa")
public class Risorsa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "spazio_id", nullable = false)
    private Spazio spazio;

    @Column(nullable = false, length = 20)
    private String codice;

    @Column(nullable = false)
    private Short capienza;

    @Column(nullable = false)
    private boolean attiva = true;

    protected Risorsa() {
    }

    public Risorsa(Spazio spazio, String codice, int capienza) {
        this.spazio = spazio;
        this.codice = codice;
        this.capienza = (short) capienza;
    }

    public Short getId() {
        return id;
    }

    public Spazio getSpazio() {
        return spazio;
    }

    public String getCodice() {
        return codice;
    }

    public int getCapienza() {
        return capienza;
    }

    public boolean isAttiva() {
        return attiva;
    }

    public void modifica(String codice, int capienza) {
        this.codice = codice;
        this.capienza = (short) capienza;
    }

    public void imposta(boolean attiva) {
        this.attiva = attiva;
    }
}
