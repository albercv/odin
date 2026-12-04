package com.e2d.odin.application.oauth;

/** Error del protocolo OAuth, con su código de RFC 6749 ({@code invalid_grant}, {@code invalid_request}…). */
public class OAuthError extends RuntimeException {

    private final String error;

    public OAuthError(String error, String description) {
        super(description);
        this.error = error;
    }

    public String error() {
        return error;
    }

    public String description() {
        return getMessage();
    }

    static OAuthError invalidGrant() {
        return new OAuthError("invalid_grant", "El código o el token no son válidos o han caducado.");
    }
}
