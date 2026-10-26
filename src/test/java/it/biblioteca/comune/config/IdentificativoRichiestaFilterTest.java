package it.biblioteca.comune.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Il filtro di X-Request-Id: accetta solo un UUID, altrimenti ne crea uno; MDC vale durante la richiesta e poi e' vuoto. */
class IdentificativoRichiestaFilterTest {

    private static final String FORMA_UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private MockMvc mvc;

    @BeforeEach
    void prepara() {
        mvc = MockMvcBuilders.standaloneSetup(new ControllerDiProva()).addFilters(new IdentificativoRichiestaFilter()).build();
    }

    private String idDelCorpo(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString();
    }

    @Test
    void unUuidValidoEUsatoNeiLogERimandatoNellaRisposta() throws Exception {
        String id = UUID.randomUUID().toString();
        MvcResult r = mvc.perform(get("/prova/id").header("X-Request-Id", id)).andReturn();
        assertThat(r.getResponse().getHeader("X-Request-Id")).isEqualTo(id);
        assertThat(idDelCorpo(r)).as("valore di MDC durante la richiesta").isEqualTo(id);
    }

    @Test
    void senzaIntestazioneNeCreaUnoNuovoPerOgniRichiesta() throws Exception {
        MvcResult prima = mvc.perform(get("/prova/id")).andReturn();
        MvcResult seconda = mvc.perform(get("/prova/id")).andReturn();
        String a = prima.getResponse().getHeader("X-Request-Id");
        String b = seconda.getResponse().getHeader("X-Request-Id");
        assertThat(a).matches(FORMA_UUID);
        assertThat(b).matches(FORMA_UUID).isNotEqualTo(a);
        assertThat(idDelCorpo(prima)).isEqualTo(a);
    }

    @Test
    void unValoreCheNonEUnUuidSiSostituisceEnonEntraNeiLog() throws Exception {
        for (String sbagliato : new String[] { "abc", "1-1-1-1-1", "", "x".repeat(300),
                "00000000-0000-0000-0000-00000000000g", "falso\nINFO riga inventata", UUID.randomUUID() + " " }) {
            MvcResult r = mvc.perform(get("/prova/id").header("X-Request-Id", sbagliato)).andReturn();
            String id = r.getResponse().getHeader("X-Request-Id");
            assertThat(id).as("per %s", sbagliato).matches(FORMA_UUID);
            assertThat(idDelCorpo(r)).isEqualTo(id);
        }
    }

    @Test
    void aFineRichiestaMdcEVuotoAncheSeLaRichiestaFallisce() {
        try {
            mvc.perform(get("/prova/errore").header("X-Request-Id", UUID.randomUUID().toString()));
        } catch (Exception atteso) {
            // il controller lancia: il filtro deve comunque ripulire
        }
        assertThat(MDC.get("requestId")).isNull();
    }

    @RestController
    static class ControllerDiProva {

        @GetMapping("/prova/id")
        String id() {
            return MDC.get("requestId");
        }

        @GetMapping("/prova/errore")
        String errore() {
            throw new IllegalStateException("errore di prova");
        }
    }
}
