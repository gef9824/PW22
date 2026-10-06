package it.biblioteca.comune.config;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * Formato di date e istanti delle API (API-01, V-16): le date sono {@code AAAA-MM-GG} (e' gia' il formato predefinito di
 * Jackson 3), gli istanti {@code AAAA-MM-GGThh:mm:ss} in ora locale, senza frazioni di secondo ne' fuso. Senza questa
 * regola un istante letto da {@code Clock} uscirebbe con i microsecondi.
 */
@Configuration
public class ConfigurazioneJson {

    static final DateTimeFormatter ISTANTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    @Bean
    JsonMapperBuilderCustomizer formatoDegliIstanti() {
        return costruttore -> {
            SimpleModule modulo = new SimpleModule("istanti-delle-api");
            modulo.addSerializer(LocalDateTime.class, new SerializzatoreIstante());
            costruttore.addModule(modulo);
        };
    }

    static class SerializzatoreIstante extends ValueSerializer<LocalDateTime> {

        @Override
        public void serialize(LocalDateTime valore, JsonGenerator generatore, SerializationContext contesto) {
            generatore.writeString(valore.truncatedTo(ChronoUnit.SECONDS).format(ISTANTE));
        }
    }
}
