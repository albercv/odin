package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.ExchangeAuthorizationCode;
import com.e2d.odin.application.oauth.OAuthError;
import com.e2d.odin.application.oauth.OAuthSettings;
import com.e2d.odin.application.oauth.RefreshAccessToken;
import com.e2d.odin.application.oauth.TokenPair;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Canje de códigos y renovación (RFC 6749 §4.1.3 y §6), solo con formulario, como manda el estándar. */
@Hidden
@RestController
public class OAuthTokenController {

    private final OAuthSettings settings;
    private final ExchangeAuthorizationCode exchange;
    private final RefreshAccessToken refresh;

    public OAuthTokenController(OAuthSettings settings, ExchangeAuthorizationCode exchange,
            RefreshAccessToken refresh) {
        this.settings = settings;
        this.exchange = exchange;
        this.refresh = refresh;
    }

    @PostMapping(path = "/oauth/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Map<String, Object>> token(@RequestParam MultiValueMap<String, String> form) {
        settings.issuer();
        String grantType = single(form, "grant_type");
        TokenPair pair = switch (grantType == null ? "" : grantType) {
            case "authorization_code" -> exchange.execute(single(form, "code"), single(form, "client_id"),
                    single(form, "redirect_uri"), single(form, "code_verifier"), resource(form));
            case "refresh_token" -> refresh.execute(single(form, "refresh_token"), single(form, "client_id"),
                    resource(form));
            default -> throw new OAuthError("unsupported_grant_type",
                    "Solo se admiten authorization_code y refresh_token.");
        };
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Pragma", "no-cache")
                .body(Map.of("access_token", pair.accessToken(), "token_type", "Bearer",
                        "expires_in", pair.expiresInSeconds(), "refresh_token", pair.refreshToken()));
    }

    private static Optional<String> resource(MultiValueMap<String, String> form) {
        return Optional.ofNullable(single(form, "resource"));
    }

    /** Un parámetro repetido es un error (RFC 6749 §3.2). */
    private static String single(MultiValueMap<String, String> form, String name) {
        List<String> values = form.getOrDefault(name, List.of());
        if (values.size() > 1) {
            throw new OAuthError("invalid_request", "El parámetro " + name + " viene repetido.");
        }
        return values.isEmpty() || values.get(0).isEmpty() ? null : values.get(0);
    }
}
