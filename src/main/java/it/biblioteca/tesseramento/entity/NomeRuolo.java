package it.biblioteca.tesseramento.entity;

/** Ruoli degli account. BIBLIOTECARIO include OPERATORE (RoleHierarchy); AMMINISTRATORE non include altri ruoli. */
public enum NomeRuolo {
    UTENTE, OPERATORE, BIBLIOTECARIO, AMMINISTRATORE;

    /** Ruoli del personale: quelli di servizio. UTENTE no. */
    public boolean diServizio() {
        return this != UTENTE;
    }
}
