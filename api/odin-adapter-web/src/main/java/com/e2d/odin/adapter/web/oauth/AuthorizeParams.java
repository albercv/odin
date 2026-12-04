package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.AuthorizationRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Los parámetros de la petición de autorización tal como llegan; la página los reenvía como campos ocultos. */
record AuthorizeParams(String responseType, String clientId, String redirectUri, String codeChallenge,
        String codeChallengeMethod, String state, String resource) {

    static AuthorizeParams from(Map<String, String> query) {
        return new AuthorizeParams(query.get("response_type"), query.get("client_id"), query.get("redirect_uri"),
                query.get("code_challenge"), query.get("code_challenge_method"), query.get("state"),
                query.get("resource"));
    }

    AuthorizationRequest toRequest() {
        return new AuthorizationRequest(responseType, clientId, redirectUri, codeChallenge, codeChallengeMethod,
                Optional.ofNullable(resource).filter(r -> !r.isEmpty()));
    }

    Map<String, String> hiddenFields() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("response_type", responseType);
        fields.put("client_id", clientId);
        fields.put("redirect_uri", redirectUri);
        fields.put("code_challenge", codeChallenge);
        fields.put("code_challenge_method", codeChallengeMethod);
        fields.put("state", state);
        fields.put("resource", resource);
        fields.values().removeIf(v -> v == null);
        return fields;
    }
}
