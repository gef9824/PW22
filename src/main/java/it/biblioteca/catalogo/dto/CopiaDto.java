package it.biblioteca.catalogo.dto;

import it.biblioteca.catalogo.entity.Copia;

public record CopiaDto(Integer id, String codiceInventario, TitoloSinteticoDto titolo, boolean ritirata,
        boolean inPrestito) {

    public static CopiaDto da(Copia c, boolean inPrestito) {
        return new CopiaDto(c.getId(), c.getCodiceInventario(), TitoloSinteticoDto.da(c.getTitolo()), c.isRitirata(),
                inPrestito);
    }
}
