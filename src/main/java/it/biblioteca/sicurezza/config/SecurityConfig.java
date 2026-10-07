package it.biblioteca.sicurezza.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

import it.biblioteca.sicurezza.service.ServizioToken;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sicurezza dell'applicazione (2.1 §2.1.6): token JWT nel cookie, nessuna sessione lato server, CSRF con cookie
 * leggibile dal JavaScript, gerarchia dei ruoli. Chi puo' fare che cosa sta in {@link RegoleDiAccesso}.
 */
@Configuration
public class SecurityConfig {

    /**
     * Content-Security-Policy: solo risorse dello stesso sito, nessuno script e nessuno stile scritti nell'HTML. Le immagini
     * {@code data:} servono alle icone di Bootstrap (barra di navigazione e campi non validi) che sono nel suo CSS.
     */
    public static final String POLITICA_DI_CONTENUTO = "default-src 'self'; img-src 'self' data:; object-src 'none'; "
            + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    /** D-08: BIBLIOTECARIO include OPERATORE; AMMINISTRATORE non include altri ruoli. */
    @Bean
    static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.withDefaultRolePrefix().role("BIBLIOTECARIO").implies("OPERATORE").build();
    }

    @Bean
    GestoreAccessi gestoreAccessi(JsonMapper jsonMapper, Clock clock, ServizioToken servizioToken) {
        return new GestoreAccessi(jsonMapper, clock, servizioToken);
    }

    @Bean
    SecurityFilterChain catenaDiSicurezza(HttpSecurity http, ServizioToken servizioToken, GestoreAccessi gestore,
            JwtDecoder decoder) throws Exception {
        CookieCsrfTokenRepository csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookiePath("/");
        csrf.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));

        JwtGrantedAuthoritiesConverter autorita = new JwtGrantedAuthoritiesConverter();
        autorita.setAuthoritiesClaimName(ServizioToken.CLAIM_RUOLI);
        autorita.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter convertitore = new JwtAuthenticationConverter();
        convertitore.setJwtGrantedAuthoritiesConverter(autorita);

        // Il filtro del token si costruisce a mano invece di usare oauth2ResourceServer(): quella configurazione
        // esclude dal CSRF ogni richiesta con un bearer token, e qui il token e' nel cookie, quindi il CSRF non
        // si applicherebbe a nessuna richiesta autenticata (trovato dai test, V-14).
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
        provider.setJwtAuthenticationConverter(convertitore);
        BearerTokenAuthenticationFilter filtroDelToken = new BearerTokenAuthenticationFilter(new ProviderManager(provider));
        filtroDelToken.setBearerTokenResolver(new CookieBearerTokenResolver(servizioToken));
        filtroDelToken.setAuthenticationEntryPoint(gestore);

        http
                // Nessuna sessione lato server. Non si usa sessionManagement(STATELESS): il suo SessionManagementFilter
                // rigenera il token CSRF a ogni richiesta con il token e cancella il cookie XSRF-TOKEN (trovato dai test, V-14).
                .sessionManagement(AbstractHttpConfigurer::disable)
                .securityContext(c -> c.securityContextRepository(new RequestAttributeSecurityContextRepository()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                // A-03: cookie XSRF-TOKEN leggibile dal JavaScript, intestazione X-XSRF-TOKEN su ogni POST e PUT.
                // Gestore semplice (senza codifica XOR): il valore del cookie e' quello da rinviare.
                .csrf(c -> c.csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                // Intestazioni: nessuna risposta si conserva (Cache-Control: no-store, anche per le password provvisorie) e
                // la pagina carica solo risorse dello stesso sito, senza script ne' stili scritti nell'HTML (nessun 'unsafe-inline').
                .headers(h -> h
                        .cacheControl(Customizer.withDefaults())
                        .contentSecurityPolicy(c -> c.policyDirectives(POLITICA_DI_CONTENUTO)))
                .exceptionHandling(e -> e.authenticationEntryPoint(gestore).accessDeniedHandler(gestore))
                .addFilter(filtroDelToken)
                .authorizeHttpRequests(RegoleDiAccesso::applica)
                .addFilterBefore(new ControlloAccessoFilter(servizioToken, gestore), CsrfFilter.class)
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
        return http.build();
    }
}
