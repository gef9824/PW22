package it.biblioteca.catalogo.entity;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Esemplare fisico di un titolo (RB-05, RB-06). Si ritira dal servizio ma non si cancella (M-07). */
@Entity
@Table(name = "copia")
public class Copia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "titolo_id", nullable = false)
    private Titolo titolo;

    @Column(name = "codice_inventario", nullable = false, length = 20)
    private String codiceInventario;

    @Column(nullable = false)
    private boolean ritirata;

    protected Copia() {
    }

    public Copia(Titolo titolo, String codiceInventario) {
        this.titolo = titolo;
        this.codiceInventario = codiceInventario;
    }

    public Integer getId() {
        return id;
    }

    public Titolo getTitolo() {
        return titolo;
    }

    public String getCodiceInventario() {
        return codiceInventario;
    }

    public boolean isRitirata() {
        return ritirata;
    }

    /**
     * Ritira la copia dal servizio. Il servizio ha gia' escluso, o appena chiuso, il prestito aperto (C-09).
     * Una copia gia' ritirata non si ritira di nuovo: 409 {@code COPIA_RITIRATA}.
     */
    public void ritira() {
        if (ritirata) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.COPIA_RITIRATA);
        }
        ritirata = true;
    }
}
