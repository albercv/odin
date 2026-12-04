package com.e2d.odin.application.oauth;

import java.util.Optional;

/** Los parámetros de {@code /oauth/authorize}, tal como llegan. */
public record AuthorizationRequest(String responseType, String clientId, String redirectUri, String codeChallenge,
        String codeChallengeMethod, Optional<String> resource) {
}
