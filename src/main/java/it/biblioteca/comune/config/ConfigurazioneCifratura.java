package it.biblioteca.comune.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Hash delle password (RNF-01): BCrypt. Sta in {@code comune} perche' lo usano sia tesseramento sia sicurezza. */
@Configuration
public class ConfigurazioneCifratura {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}
