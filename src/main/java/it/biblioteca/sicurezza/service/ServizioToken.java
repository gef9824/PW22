package it.biblioteca.sicurezza.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import it.biblioteca.comune.controller.UtenteCorrente;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Emissione e lettura del token e del suo cookie (A-01, A-02). Claim: soggetto (id dell'utente), ruoli, emissione e
 * scadenza, e {@code cambio_password} solo quando la password e' provvisoria (A-04). Il token vive in un cookie
 * {@code HttpOnly}, {@code SameSite=Lax} e {@code Secure} con HTTPS.
 */
@Component
public class ServizioToken {

    public static final String COOKIE = "BIBLIOTECA_TOKEN";
    public static final String CLAIM_RUOLI = "ruoli";
    public static final String CLAIM_CAMBIO_PASSWORD = "cambio_password";

    private static final String ATTRIBUTO_RICHIESTA = ServizioToken.class.getName() + ".JWT";

    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final Clock clock;
    private final Duration durata;

    public ServizioToken(JwtEncoder encoder, JwtDecoder decoder, Clock clock,
            @Value("${biblioteca.sicurezza.durata-token:PT8H}") Duration durata) {
        this.encoder = encoder;
        this.decoder = decoder;
        this.clock = clock;
        this.durata = durata;
    }

    public String emetti(Integer utenteId, Collection<NomeRuolo> ruoli, boolean cambioPasswordRichiesto) {
        Instant adesso = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .subject(String.valueOf(utenteId))
                .issuedAt(adesso)
                .expiresAt(adesso.plus(durata))
                .claim(CLAIM_RUOLI, ruoli.stream().map(Enum::name).sorted().toList());
        if (cambioPasswordRichiesto) {
            claims.claim(CLAIM_CAMBIO_PASSWORD, true);
        }
        JwsHeader intestazione = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(intestazione, claims.build())).getTokenValue();
    }

    /** Il token valido della richiesta (firma e scadenza controllate); vuoto se manca o non e' valido. */
    @SuppressWarnings("unchecked")
    public Optional<Jwt> leggi(HttpServletRequest richiesta) {
        Object memorizzato = richiesta.getAttribute(ATTRIBUTO_RICHIESTA);
        if (memorizzato != null) {
            return (Optional<Jwt>) memorizzato;
        }
        Optional<Jwt> esito = Optional.empty();
        Cookie cookie = WebUtils.getCookie(richiesta, COOKIE);
        if (cookie != null && cookie.getValue() != null && !cookie.getValue().isBlank()) {
            try {
                esito = Optional.of(decoder.decode(cookie.getValue()));
            } catch (JwtException e) {
                esito = Optional.empty();
            }
        }
        richiesta.setAttribute(ATTRIBUTO_RICHIESTA, esito);
        return esito;
    }

    public boolean haCookie(HttpServletRequest richiesta) {
        return WebUtils.getCookie(richiesta, COOKIE) != null;
    }

    public static boolean cambioPasswordRichiesto(Jwt jwt) {
        return Boolean.TRUE.equals(jwt.getClaim(CLAIM_CAMBIO_PASSWORD));
    }

    public static List<NomeRuolo> ruoli(Jwt jwt) {
        List<String> nomi = jwt.getClaimAsStringList(CLAIM_RUOLI);
        return nomi == null ? List.of() : nomi.stream().map(NomeRuolo::valueOf).toList();
    }

    public static Integer utenteId(Jwt jwt) {
        return UtenteCorrente.id(jwt);
    }

    public ResponseCookie cookie(String token, HttpServletRequest richiesta) {
        return base(token, richiesta).maxAge(durata).build();
    }

    public ResponseCookie cookieDiUscita(HttpServletRequest richiesta) {
        return base("", richiesta).maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String valore, HttpServletRequest richiesta) {
        return ResponseCookie.from(COOKIE, valore)
                .httpOnly(true)
                .secure(richiesta.isSecure())
                .sameSite("Lax")
                .path("/");
    }
}
