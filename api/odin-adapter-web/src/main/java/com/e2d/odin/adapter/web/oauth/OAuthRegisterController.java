package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.OAuthSettings;
import com.e2d.odin.application.oauth.RegisterClient;
import com.e2d.odin.application.oauth.RegisteredClient;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Hidden;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Registro dinámico de clientes (RFC 7591), sin estado: solo clientes públicos con vueltas permitidas. */
@Hidden
@RestController
public class OAuthRegisterController {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RegistrationRequest(@JsonProperty("redirect_uris") List<String> redirectUris,
            @JsonProperty("token_endpoint_auth_method") String tokenEndpointAuthMethod) {
    }

    private final RegisterClient register;
    private final OAuthSettings settings;
    private final Clock clock;

    public OAuthRegisterController(RegisterClient register, OAuthSettings settings, Clock clock) {
        this.register = register;
        this.settings = settings;
        this.clock = clock;
    }

    @PostMapping("/oauth/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody RegistrationRequest request) {
        RejectedRedirects.log("registro", request.redirectUris(), settings);
        RegisteredClient client = register.execute(request.redirectUris(),
                Optional.ofNullable(request.tokenEndpointAuthMethod()));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("client_id", client.clientId(),
                "client_id_issued_at", clock.instant().getEpochSecond(),
                "redirect_uris", client.redirectUris(),
                "token_endpoint_auth_method", "none",
                "grant_types", List.of("authorization_code", "refresh_token"),
                "response_types", List.of("code")));
    }
}
