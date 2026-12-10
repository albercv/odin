package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.adapter.web.security.ClientAddress;
import com.e2d.odin.adapter.web.security.LoginRateLimiter;
import com.e2d.odin.adapter.web.security.TooManyAttemptsException;
import com.e2d.odin.application.oauth.AuthorizeWithAccessKey;
import com.e2d.odin.application.oauth.OAuthError;
import com.e2d.odin.application.oauth.OAuthSettings;
import com.e2d.odin.domain.shared.UnauthorizedException;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * El punto de autorización: enseña la página de la clave y, con una clave válida, vuelve a la IA con un código de un
 * solo uso (303, con {@code state} e {@code iss}). Tiene su propio límite de intentos.
 */
@Hidden
@RestController
public class OAuthAuthorizeController {

    /** «odin_» y el prefijo de 8: lo que identifica la clave sin tocar su secreto. */
    private static final int LIMITER_KEY_LENGTH = 13;

    private final OAuthSettings settings;
    private final AuthorizeWithAccessKey authorize;
    private final ClientAddress addresses;
    private final LoginRateLimiter limiter;

    public OAuthAuthorizeController(OAuthSettings settings, AuthorizeWithAccessKey authorize,
            ClientAddress addresses, Clock clock) {
        this.settings = settings;
        this.authorize = authorize;
        this.addresses = addresses;
        this.limiter = LoginRateLimiter.forConnector(clock);
    }

    @GetMapping("/oauth/authorize")
    public ResponseEntity<String> show(@RequestParam Map<String, String> query) {
        AuthorizeParams params = AuthorizeParams.from(query);
        return rejection(params).orElseGet(() -> AuthorizePage.form(HttpStatus.OK, params, null));
    }

    @PostMapping("/oauth/authorize")
    public ResponseEntity<String> submit(@RequestParam Map<String, String> form, HttpServletRequest http) {
        AuthorizeParams params = AuthorizeParams.from(form);
        Optional<ResponseEntity<String>> rejection = rejection(params);
        if (rejection.isPresent()) {
            return rejection.get();
        }
        String key = form.getOrDefault("access_key", "").strip();
        String limiterKey = key.substring(0, Math.min(key.length(), LIMITER_KEY_LENGTH));
        String ip = addresses.of(http);
        try {
            limiter.check(limiterKey, ip);
            return redirect(params, Map.of("code", authorize.execute(params.toRequest(), key)));
        } catch (TooManyAttemptsException e) {
            return AuthorizePage.form(HttpStatus.TOO_MANY_REQUESTS, params,
                    "Demasiados intentos. Espera un minuto y vuelve a probar.");
        } catch (UnauthorizedException e) {
            limiter.recordFailure(limiterKey, ip);
            return AuthorizePage.form(HttpStatus.UNAUTHORIZED, params, "La clave no es válida o ya no está en uso. "
                    + "Pide una nueva a quien administra Odín en tu empresa.");
        }
    }

    /** Sin vuelta permitida, página de error; con ella, los demás errores vuelven a la IA (RFC 6749 §4.1.2.1). */
    private Optional<ResponseEntity<String>> rejection(AuthorizeParams params) {
        try {
            authorize.checkRedirect(params.toRequest());
        } catch (OAuthError e) {
            if (!settings.allowsRedirect(params.redirectUri())) {
                RejectedRedirects.log("autorización", java.util.Collections.singletonList(params.redirectUri()),
                        settings);
            }
            return Optional.of(AuthorizePage.invalid());
        }
        try {
            authorize.checkRequest(params.toRequest());
            return Optional.empty();
        } catch (OAuthError e) {
            return Optional.of(redirect(params, Map.of("error", e.error(), "error_description", e.description())));
        }
    }

    private ResponseEntity<String> redirect(AuthorizeParams params, Map<String, String> result) {
        Map<String, String> query = new LinkedHashMap<>(result);
        if (params.state() != null) {
            query.put("state", params.state());
        }
        query.put("iss", settings.issuer());
        String target = params.redirectUri() + (params.redirectUri().contains("?") ? "&" : "?")
                + query.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(),
                        StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        return ResponseEntity.status(HttpStatus.SEE_OTHER).headers(AuthorizePage.headers("'none'"))
                .location(URI.create(target)).build();
    }
}
