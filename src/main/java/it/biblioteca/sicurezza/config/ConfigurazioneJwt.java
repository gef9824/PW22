package it.biblioteca.sicurezza.config;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Chiave e codifica dei token (D-03, A-01): HS256 con una chiave simmetrica di almeno 256 bit, letta in Base64 da
 * {@code BIBLIOTECA_JWT_KEY}. Se manca, solo nei profili {@code local} e {@code test} se ne genera una per lo sviluppo
 * (i token non sopravvivono al riavvio); negli altri profili l'applicazione non parte.
 */
@Configuration
public class ConfigurazioneJwt {

    private static final Logger LOG = LoggerFactory.getLogger(ConfigurazioneJwt.class);
    private static final int BYTE_MINIMI = 32;

    @Bean
    public SecretKey chiaveJwt(@Value("${biblioteca.sicurezza.chiave-jwt:}") String valore, Environment ambiente) {
        byte[] byteChiave;
        if (valore == null || valore.isBlank()) {
            if (!ambiente.acceptsProfiles(Profiles.of("local", "test"))) {
                throw new IllegalStateException("Manca la variabile d'ambiente BIBLIOTECA_JWT_KEY "
                        + "(chiave Base64 di almeno 32 byte). Vedi il README.");
            }
            byteChiave = new byte[BYTE_MINIMI];
            new SecureRandom().nextBytes(byteChiave);
            LOG.warn("BIBLIOTECA_JWT_KEY non impostata: generata una chiave per lo sviluppo. "
                    + "I token emessi non sopravvivono al riavvio.");
        } else {
            try {
                byteChiave = Base64.getDecoder().decode(valore.strip());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("BIBLIOTECA_JWT_KEY non e' in Base64 valido.");
            }
            if (byteChiave.length < BYTE_MINIMI) {
                throw new IllegalStateException("BIBLIOTECA_JWT_KEY deve essere di almeno 32 byte (256 bit) in Base64.");
            }
        }
        return new SecretKeySpec(byteChiave, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey chiaveJwt) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(chiaveJwt));
    }

    /** La scadenza si controlla con il Clock dell'applicazione e senza tolleranza: 8 ore sono 8 ore (C-03). */
    @Bean
    public JwtDecoder jwtDecoder(SecretKey chiaveJwt, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(chiaveJwt).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator scadenza = new JwtTimestampValidator(Duration.ZERO);
        scadenza.setClock(clock);
        decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(scadenza));
        return decoder;
    }
}
