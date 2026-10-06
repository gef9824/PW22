package it.biblioteca.prestiti.dto;

import it.biblioteca.catalogo.dto.TitoloSinteticoDto;
import it.biblioteca.catalogo.entity.Copia;

/** La copia di un prestito: identificativo, codice di inventario e titolo ({@code id} e testo). */
public record CopiaPrestataDto(Integer id, String codiceInventario, TitoloSinteticoDto titolo) {

    public static CopiaPrestataDto da(Copia c) {
        return new CopiaPrestataDto(c.getId(), c.getCodiceInventario(), TitoloSinteticoDto.da(c.getTitolo()));
    }
}
