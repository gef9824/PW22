package it.biblioteca.comune.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.comune.config.ConfigurazioneTempo;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@ExtendWith(OutputCaptureExtension.class)
class GestoreErroriTest {

    private MockMvc mvc;

    @BeforeEach
    void prepara() {
        Clock fisso = Clock.fixed(Instant.parse("2026-10-06T08:30:00Z"), ConfigurazioneTempo.FUSO);
        LocalValidatorFactoryBean validatore = new LocalValidatorFactoryBean();
        validatore.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new ControllerDiProva(), new ControllerDiErrori())
                .setControllerAdvice(new GestoreErrori(fisso))
                .setValidator(validatore)
                .build();
    }

    @Test
    void risorsaNonTrovataRispondeConIlFormatoUnico404() throws Exception {
        mvc.perform(get("/prova/404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codice").value("UTENTE_NON_TROVATO"))
                .andExpect(jsonPath("$.messaggio").value("Utente inesistente."))
                .andExpect(jsonPath("$.istante").value("2026-10-06T10:30:00"))
                .andExpect(jsonPath("$.percorso").value("/prova/404"))
                .andExpect(jsonPath("$.campi").doesNotExist());
    }

    @Test
    void regolaViolataRispondeConIlCodiceDelServizio409() throws Exception {
        mvc.perform(get("/prova/409"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codice").value("TESSERA_NON_VALIDA"))
                .andExpect(jsonPath("$.messaggio").value("Tessera scaduta il 01/02/2026."));
    }

    @Test
    void corpoNonValidoDa400ConElencoDeiCampi() throws Exception {
        mvc.perform(post("/prova/corpo").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"\",\"cognome\":\"" + "x".repeat(61) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codice").value("RICHIESTA_NON_VALIDA"))
                .andExpect(jsonPath("$.campi.length()").value(2))
                .andExpect(jsonPath("$.campi[?(@.campo=='nome')]").exists())
                .andExpect(jsonPath("$.campi[?(@.campo=='cognome')]").exists());
    }

    @Test
    void jsonIllegibileDa400() throws Exception {
        mvc.perform(post("/prova/corpo").contentType(MediaType.APPLICATION_JSON).content("{non json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codice").value("RICHIESTA_NON_VALIDA"))
                .andExpect(jsonPath("$.campi").isEmpty());
    }

    @Test
    void parametroDiTipoErratoDa400() throws Exception {
        mvc.perform(get("/prova/numero").param("n", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campi[0].campo").value("n"));
    }

    @Test
    void parametroMancanteDa400() throws Exception {
        mvc.perform(get("/prova/numero"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campi[0].campo").value("n"));
    }

    @Test
    void ogniVincoloDiUnicitaTraduceNelSuo409() throws Exception {
        String[][] attesi = {
                { "uq_utente_cf", "CODICE_FISCALE_GIA_REGISTRATO" },
                { "uq_utente_email", "EMAIL_GIA_REGISTRATA" },
                { "uq_genere_nome", "GENERE_GIA_PRESENTE" },
                { "uq_titolo_isbn", "ISBN_GIA_PRESENTE" },
                { "uq_copia_inventario", "CODICE_INVENTARIO_GIA_PRESENTE" },
                { "uq_prestito_copia_aperto", "COPIA_GIA_IN_PRESTITO" },
                { "uq_spazio_nome", "SPAZIO_GIA_PRESENTE" },
                { "uq_risorsa_codice", "RISORSA_GIA_PRESENTE" },
                { "uq_prenotazione_slot", "RISORSA_GIA_PRENOTATA" },
                { "uq_tessera_utente", "TESSERA_GIA_ATTIVA" } };
        for (String[] atteso : attesi) {
            mvc.perform(get("/prova/vincolo").param("nome", atteso[0]))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.codice").value(atteso[1]));
        }
    }

    @Test
    void vincoloSconosciutoDaUn500SenzaIlMessaggioDelDatabase(CapturedOutput log) throws Exception {
        mvc.perform(get("/prova/vincolo").param("nome", "uq_sconosciuto"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codice").value("ERRORE_INTERNO"));
        assertThat(log.getOut()).contains("Vincolo non previsto su GET /prova/vincolo").contains("DataIntegrityViolationException");
        assertThat(log.getOut()).as("il messaggio del database ha il valore duplicato").doesNotContain("Duplicate entry");
    }

    @Test
    @DisplayName("Un errore non previsto sulle API dà un 500 generico e lo stack trace va nel log")
    void erroreNonPrevistoSulleApiDa500EStackTraceNelLog(CapturedOutput log) throws Exception {
        mvc.perform(get("/api/prova/errore"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.codice").value("ERRORE_INTERNO"))
                .andExpect(jsonPath("$.messaggio").value("Si è verificato un errore interno. Riprova tra poco."))
                .andExpect(jsonPath("$.percorso").value("/api/prova/errore"))
                .andExpect(jsonPath("$.campi").doesNotExist())
                .andExpect(content().string(not(containsString("dettaglio-interno-riservato"))));
        assertThat(log.getOut()).contains("ERROR").contains("Errore non previsto su GET /api/prova/errore")
                .contains("IllegalStateException: dettaglio-interno-riservato").contains("GestoreErroriTest");
    }

    @Test
    @DisplayName("Fuori da /api un errore non previsto prosegue verso la pagina di errore del contenitore")
    void fuoriDaApiErroreNonPrevistoVaAllaPaginaDiErrore() {
        assertThatThrownBy(() -> mvc.perform(get("/prova/errore"))).hasRootCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void gliErroriConUnoStatoProprioNonDiventanoUn500() throws Exception {
        mvc.perform(post("/prova/404")).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/api/prova/non-esiste")).andExpect(status().isNotFound());
        mvc.perform(post("/prova/corpo").contentType(MediaType.TEXT_PLAIN).content("x")).andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("Gli errori 4xx si registrano con metodo, percorso, codice e nomi dei campi, mai con i valori")
    void errori4xxNelLogSenzaValoriDeiCampi(CapturedOutput log) throws Exception {
        mvc.perform(get("/prova/404").param("q", "valore-riservato"));
        assertThat(log.getOut()).contains("GET /prova/404 -> 404 UTENTE_NON_TROVATO").doesNotContain("valore-riservato");

        mvc.perform(post("/prova/corpo").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nome\":\"\",\"cognome\":\"" + "SEGRETO".repeat(10) + "\"}"));
        assertThat(log.getOut()).contains("POST /prova/corpo -> 400 RICHIESTA_NON_VALIDA, campi: ").contains("nome").contains("cognome")
                .doesNotContain("SEGRETO");
    }

    @RestController
    static class ControllerDiErrori {

        @GetMapping({ "/prova/errore", "/api/prova/errore" })
        void errore() {
            throw new IllegalStateException("dettaglio-interno-riservato");
        }
    }

    @RestController
    @RequestMapping("/prova")
    static class ControllerDiProva {

        record Corpo(@NotBlank String nome, @Size(max = 60) String cognome) {
        }

        @GetMapping("/404")
        void nonTrovato() {
            throw new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO);
        }

        @GetMapping("/409")
        void regola() {
            throw new RegolaDiBusinessViolataException(CodiceErrore.TESSERA_NON_VALIDA,
                    "Tessera scaduta il 01/02/2026.");
        }

        @PostMapping("/corpo")
        void corpo(@Valid @RequestBody Corpo corpo) {
        }

        @GetMapping("/numero")
        void numero(@org.springframework.web.bind.annotation.RequestParam int n) {
        }

        @GetMapping("/vincolo")
        void vincolo(@org.springframework.web.bind.annotation.RequestParam String nome) {
            throw new DataIntegrityViolationException("violazione",
                    new SQLIntegrityConstraintViolationException(
                            "Duplicate entry 'x' for key 'tabella." + nome + "'"));
        }
    }
}
